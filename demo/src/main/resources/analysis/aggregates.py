"""One SELECT scope. PostgreSQL owns the edit locations, Calcite scans supply key and NULL facts."""
from pglast import ast, enums, scan
from pglast.parser import ParseError
from pglast.stream import RawStream
from pglast.visitors import Skip, Visitor

from before_join import simplify as before_join
from dependencies import Dependencies, bindings, column, conjuncts, equality_domain
from expressions import column_parts, column_type, inner_sources, orders_projection, predicate_fields, render_edit, require_total
from postgres_ast import _select, parentheses
from sources import _plain


def _group_column(key, query, sources):
    if isinstance(key, ast.A_Const) and isinstance(key.val, ast.Integer):
        i = key.val.ival
        if (0 < i <= len(query.targetList) and not any(
                isinstance(t.val, ast.ColumnRef) and isinstance(t.val.fields[-1], ast.A_Star)
                for t in query.targetList[:i])):
            return column(query.targetList[i - 1].val, sources)
        return None
    ref = column(key, sources)
    if (ref or not isinstance(key, ast.ColumnRef) or len(key.fields) != 1
            or not isinstance(key.fields[0], ast.String)):
        return ref
    name = key.fields[0].sval
    # Input names win in GROUP BY, even if an output has the same label.
    if name in sources or any(f["name"] == name for table, _ in sources.values() for f in table["fields"]):
        return None
    matches = [t for t in query.targetList if t.name == name]
    return column(matches[0].val, sources) if len(matches) == 1 else None


def _shorter_group(sql, query, group, sources, tokens):
    keys = {}
    for alias, (table, _) in sources.items():
        primary = set(table.get("primary", []))
        if primary and primary < {name for owner, name in group if owner == alias}:
            keys[alias] = primary
    if not keys:
        return None
    # Keep every other relation's group keys. PostgreSQL does not transfer
    # this permission along ON equalities, even for an inner join.
    i = next(i + 2 for i, t in enumerate(tokens) if t.name == "GROUP_P" and tokens[i + 1].name == "BY")
    start = tokens[i].start
    kept, parts = [], []
    for item, (alias, name) in zip(query.groupClause, group, strict=True):
        first = tokens[i].start
        if isinstance(item, ast.ColumnRef) and item.location == first:
            i += 2 * len(item.fields) - 1
        elif isinstance(item, ast.A_Const) and tokens[i].name == "ICONST":
            i += 1
        else:
            return None
        end = tokens[i - 1].end + 1
        if alias not in keys or name in keys[alias]:
            kept.append(item)
            parts.append(sql[first:end])
        i += 1
    query.groupClause = tuple(kept)
    return start, end, ", ".join(parts)


def _rule(call, sources, group, facts):
    if (len(call.funcname) != 1 or len(call.args or ()) != 1 or call.over
            or call.agg_order or call.agg_within_group or call.func_variadic):
        return None
    kind = call.funcname[0].sval
    arg = call.args[0]
    if (kind == "count" and not call.agg_distinct and isinstance(arg, ast.A_Const)
            and isinstance(arg.val, ast.Integer)):
        return "count-rows"
    ref = column(arg, sources)
    if ref is None:
        return None
    alias, name = ref
    table, _ = sources[alias]
    field = next(f for f in table["fields"] if f["name"] == name)
    # Equal collated strings or decimals can still have different representations.
    exact = field["type"] in ("SMALLINT", "INTEGER", "BIGINT", "DATE")
    if kind in ("min", "max") and call.agg_distinct and exact:
        return "extremum-distinct"
    if kind != "count" or field["type"] == "OTHER":
        return None
    if not call.agg_distinct:
        return "count-rows" if facts.nonnull(ref, call.agg_filter) else None
    if (exact or equality_domain(ref, sources) == "text") and facts.unique_in_group(ref, group, call.agg_filter):
        return "count-key" if facts.nonnull(ref, call.agg_filter) else "count-nullable-key"
    return None


def _same_difference(expr, sources):
    """Every comparison needs the same subtraction, including when it overflows."""
    difference = None
    for term in conjuncts(expr):
        if (not isinstance(term, ast.A_Expr) or term.kind != enums.A_Expr_Kind.AEXPR_OP
                or len(term.name) != 1 or term.name[0].sval not in ("=", "<>", "<=", ">=", "<", ">")):
            return False
        x, limit = term.lexpr, term.rexpr
        if isinstance(limit, ast.TypeCast) and limit.typeName.names == (
                ast.String(sval="pg_catalog"), ast.String(sval="int4")) and not limit.typeName.arrayBounds:
            limit = limit.arg
        if (not isinstance(limit, ast.A_Const) or not isinstance(limit.val, ast.Integer)
                or not isinstance(x, ast.A_Expr) or x.kind != enums.A_Expr_Kind.AEXPR_OP
                or x.name != (ast.String(sval="-"),) or difference and x != difference
                or any(column_type(column(a, sources), sources) != "INTEGER" for a in (x.lexpr, x.rexpr))):
            return False
        difference = x
    return difference is not None


def _conditional_predicate(expr, sources):
    if isinstance(expr, ast.A_Expr):
        x = expr.lexpr
        if (expr.kind == enums.A_Expr_Kind.AEXPR_IN and isinstance(x, ast.FuncCall)
                and x.funcname == (ast.String(sval="pg_catalog"), ast.String(sval="extract"))
                and len(x.args or ()) == 2 and isinstance(x.args[0], ast.A_Const)
                and x.args[0].val == ast.String(sval="dow")
                and column_type(column(x.args[1], sources), sources) in ("DATE", "TIMESTAMP")
                and all(isinstance(v, ast.A_Const) and isinstance(v.val, ast.Integer) for v in expr.rexpr)):
            return
    try:
        predicate_fields(expr, sources)
    except ValueError:
        require_total(expr, sources, {})


def _share(expr):
    """A plain COUNT(*) detects an empty input. A plain SUM already propagates its NULL."""
    if (not isinstance(expr, ast.A_Expr) or expr.kind != enums.A_Expr_Kind.AEXPR_OP
            or expr.name != (ast.String(sval="/"),)):
        return None
    total = expr.rexpr
    if (not isinstance(total, ast.FuncCall) or total.over or total.agg_filter or total.agg_order
            or total.agg_distinct or total.agg_within_group or total.func_variadic):
        return None
    if not (total.funcname == (ast.String(sval="count"),) and total.agg_star
            or total.funcname == (ast.String(sval="sum"),) and len(total.args or ()) == 1):
        return None
    value = expr.lexpr
    if (isinstance(value, ast.A_Expr) and value.kind == enums.A_Expr_Kind.AEXPR_OP
            and value.name == (ast.String(sval="*"),)):
        scale, value = (value.lexpr, value.rexpr) if isinstance(value.lexpr, ast.A_Const) else (value.rexpr, value.lexpr)
        if not isinstance(scale, ast.A_Const) or not isinstance(scale.val, (ast.Integer, ast.Float)):
            return None
    if isinstance(value, ast.TypeCast):
        names = [name.sval for name in value.typeName.names]
        if (names[:-1] not in ([], ["pg_catalog"]) or names[-1] not in ("numeric", "float4", "float8", "int8")
                or value.typeName.arrayBounds or value.typeName.typmods):
            return None
        value = value.arg
    return value if isinstance(value, ast.FuncCall) and value.funcname == (ast.String(sval="sum"),) else None


def _conditional(sql, query, sources, tokens):
    """Turn a single searched CASE into an aggregate FILTER, retaining implicit output labels."""
    if query.havingClause or not all(t.get("builtin_predicates") for t, _ in sources.values()):
        return None
    flags = False
    ratio = None
    changes = {}
    calls = []

    class Collect(Visitor):
        def visit_SelectStmt(self, ancestors, node):
            raise ValueError("nested aggregate scope")

        def visit_FuncCall(self, ancestors, node):
            # COUNT keeps its name when wrapped in an unaliased CAST or arithmetic.
            if target.name or node is target.val or node is numerator or node.funcname == (ast.String(sval="count"),):
                calls.append((target, node, node is numerator))

    for target in query.targetList:
        numerator = None
        if (not query.groupClause and not query.distinctClause
                and all(t.get("builtin_division") for t, _ in sources.values())):
            numerator = _share(target.val)
        Collect()(target.val)
    for target, call, share in calls:
        if (len(call.funcname) != 1 or len(call.args or ()) != 1
                or call.over or call.agg_filter or call.agg_order or call.agg_within_group or call.func_variadic):
            continue
        kind, case = call.funcname[0].sval, call.args[0]
        if (kind not in ("sum", "count", "avg", "min", "max") or not isinstance(case, ast.CaseExpr)
                or case.arg or len(case.args) != 1):
            continue
        arm, other = case.args[0], case.defresult
        value = arm.result
        null_else = other is None or isinstance(other, ast.A_Const) and other.isnull
        # A global SUM on empty input returns NULL, unlike COUNT. Ordinary
        # keys here exclude grouping sets that might emit an empty group.
        flag = (kind == "sum" and (query.groupClause or share) and not call.agg_distinct
                and all(isinstance(g, (ast.ColumnRef, ast.FuncCall)) for g in query.groupClause or ())
                and isinstance(value, ast.A_Const) and value.val == ast.Integer(ival=1)
                and isinstance(other, ast.A_Const) and other.val == ast.Integer(ival=0))
        star = (flag or kind == "count" and not call.agg_distinct and null_else
                and isinstance(value, ast.A_Const) and isinstance(value.val, ast.Integer))
        if not star:
            ref = column(value, sources)
            if not null_else or not ref or column_type(ref, sources) not in (
                    "SMALLINT", "INTEGER", "BIGINT", "DECIMAL", "VARCHAR", "DATE", "TIMESTAMP"):
                continue
        # A partial subtraction is safe only when both aggregates consume the
        # very same rows and must evaluate it. A page could stop either one early.
        full = not query.limitOffset and (not query.limitCount or isinstance(query.limitCount, ast.A_Const)
                                          and query.limitCount.isnull)
        if not (flag and full and target.val is call and _same_difference(arm.expr, sources)):
            _conditional_predicate(arm.expr, sources)
        label = ""
        if star:
            if flag:
                flags = True
                if share and target.val.rexpr.agg_star:
                    # The old numerator was NULL on empty input. Only a bare
                    # COUNT(*) is zero exactly then, so no real division error is hidden.
                    total = target.val.rexpr
                    target.val.rexpr = _select("SELECT NULLIF(count(*), 0)").targetList[0].val
                    changes[total.location] = "NULLIF(count(*), 0)"
                    ratio = "conditional-share"
                elif share:
                    # Preserve a real zero in the denominator. The unchanged
                    # SUM is NULL on empty input, so strict division stays NULL.
                    ratio = ratio or "conditional-ratio"
                elif not target.name:
                    target.name = "sum"
                    label = " AS sum"
            call.funcname = (ast.String(sval="count"),)
            call.args = None
            call.agg_star = True
        else:
            call.args = (value,)
        call.agg_filter = arm.expr
        changes[call.location] = RawStream()(call) + label
    if changes:
        # Preserve native spelling outside each call. For instance, PostgreSQL
        # prints FLOAT as DOUBLE PRECISION, two distinct Calcite types.
        pairs = parentheses(tokens)
        for i in reversed(range(len(tokens))):
            start = tokens[i].start
            if start in changes:
                end = tokens[pairs[i + 1]].end + 1
                sql = sql[:start] + changes[start] + sql[end:]
        if _select(sql) != query:
            raise ValueError("conditional aggregate did not round-trip")
        kind = ratio or ("conditional-count" if flags else "conditional-filter")
        return dict(sql=sql, kind=kind, tables=[])
    return None


def _distinct_values(query, sources):
    """Offer two aggregate levels only for a simple scan with many expected duplicates."""
    if (len(sources) != 1 or len(query.targetList) != 1 or query.whereClause or query.havingClause
            or query.distinctClause or query.sortClause or query.limitCount or query.limitOffset):
        return None
    target = query.targetList[0]
    call = target.val
    if (not isinstance(call, ast.FuncCall) or call.funcname != (ast.String(sval="count"),)
            or not call.agg_distinct or len(call.args or ()) != 1 or call.agg_filter
            or call.over or call.agg_order or call.agg_within_group or call.func_variadic):
        return None
    arg = call.args[0]
    ref = column(arg, sources)
    if not ref:
        return None
    table = sources[ref[0]][0]
    rows = table.get("estimated_rows", 0)
    ndv = table.get("distinct_estimates", {}).get(ref[1], 0)
    domain = equality_domain(ref, sources)
    # A sorted input or nearly unique values can make an explicit stage
    # slower. Estimates affect selection only, never the NULL/uniqueness proof.
    if (not domain or rows < 10000 or not 0 < ndv <= rows * .25
            or domain == "integer" and (not table.get("hash_pressure") or ndv > rows * .05)):
        return None
    from ranges import index_kind

    if index_kind(table, ref[1], None) == "column":
        return None
    counted = _select("SELECT count(*) FROM (SELECT 1) AS distinct_values")
    counted.targetList[0].name = target.name
    counted.fromClause[0].subquery = query
    query.targetList = (ast.ResTarget(val=arg),)
    query.distinctClause = (None,)
    query.whereClause = ast.NullTest(arg=arg, nulltesttype=enums.NullTestType.IS_NOT_NULL, argisrow=False)
    result = render_edit(counted, "count-distinct-values")
    if result:
        result["proof"] = f"По оценке PostgreSQL, около {ndv:.0f} разных значений на {rows:.0f} строк."
    return result


def count_difference(sql, nodes):
    """COUNT over (A EXCEPT B EXCEPT C ...) counts groups contributed only by A."""
    try:
        query = _select(sql)
        if (not _plain(query) or not isinstance(query.fromClause[0], ast.RangeSubselect)
                or any(t.name in ("SQL_COMMENT", "C_COMMENT") for t in scan(sql))):
            return None
        receiver = query.targetList[0].val
        if (not isinstance(receiver, ast.FuncCall) or receiver.funcname != (ast.String(sval="count"),)
                or not receiver.agg_star or receiver.over or receiver.agg_order or receiver.agg_filter):
            return None
        source = query.fromClause[0]
        if source.lateral or source.alias and source.alias.colnames:
            return None
        branches, operations = [], []
        node = source.subquery
        while node.op == enums.SetOperation.SETOP_EXCEPT and not node.all:
            if node.sortClause or node.withClause or node.limitCount or node.limitOffset or node.lockingClause:
                return None
            operations.append(node)
            branches.append(node.rarg)
            node = node.larg
        if len(operations) < 2:
            return None
        branches.append(node)
        tables = {tuple(n["table"]): n for n in nodes.values() if n.get("table")}
        signature = None
        for i, branch in enumerate(reversed(branches)):
            if (branch.op or not branch.fromClause or branch.withClause or branch.groupClause or branch.havingClause
                    or branch.sortClause or branch.limitCount or branch.limitOffset or branch.windowClause
                    or branch.intoClause or branch.lockingClause or branch.distinctClause not in (None, (None,))):
                return None
            sources = bindings(branch, tables, check_collation=False)
            if not all(t.get("builtin_predicates") for t, _ in sources.values()):
                return None
            for item in branch.fromClause:
                inner_sources(item, sources)
            require_total(branch.whereClause, sources, {})
            types = []
            for j, field in enumerate(branch.targetList, 1):
                ref = column(field.val, sources)
                if not ref:
                    return None
                table = sources[ref[0]][0]
                typ = table["pg_types"][ref[1]]
                if typ[0] in ("text", "varchar", "bpchar"):
                    # Preserve the identical comparison domain, including collation.
                    types.append((table["table"], ref[1], typ))
                elif typ[0] in ("int2", "int4", "int8", "date", "bool", "uuid"):
                    types.append(typ)
                else:
                    return None
                field.name = f"key_{j}"
            if signature is not None and types != signature:
                return None
            signature = types
            branch.distinctClause = None
            flag = ast.A_Const(isnull=False, val=ast.Boolean(boolval=i == 0))
            branch.targetList += (ast.ResTarget(name="in_first", val=flag),)
        for op in operations:
            op.op, op.all = enums.SetOperation.SETOP_UNION, True
        grouped = _select("SELECT 1 FROM (SELECT 1) AS candidates HAVING bool_and(candidates.in_first)")
        grouped.fromClause[0].subquery = source.subquery
        grouped.groupClause = tuple(ast.ColumnRef(fields=column_parts("candidates", f"key_{j}"))
                                    for j in range(1, len(signature) + 1))
        source.subquery = grouped
        return render_edit(query, "count-difference")
    except (ParseError, RecursionError, ValueError, KeyError, IndexError, StopIteration):
        return None


def existence(sql, nodes):
    """Fold a zero/one threshold only when short-circuiting the count is unobservable."""
    try:
        query = _select(sql)
        if (not query or query.withClause or query.op or query.intoClause or query.lockingClause
                or len(query.fromClause or ()) != 1 or not isinstance(query.fromClause[0], ast.RangeVar)
                or not query.whereClause or query.groupClause or query.havingClause or query.windowClause
                or query.distinctClause and query.distinctClause != (None,)
                or not all(isinstance(t.val, ast.ColumnRef) for t in query.targetList)):
            return None
        if (query.limitOffset or query.limitCount or query.sortClause) and (
                not query.sortClause or any(isinstance(t.val.fields[-1], ast.A_Star) for t in query.targetList)
                or not orders_projection(query.sortClause, query.targetList)):
            return None
        tables = {tuple(n["table"]): n for n in nodes.values() if n.get("table")}
        sources = bindings(query, tables, check_collation=False)
        tokens = scan(sql)
        if any(t.name in ("SQL_COMMENT", "C_COMMENT") for t in tokens):
            return None
        positions = {t.start: i for i, t in enumerate(tokens)}
        edits = []

        def fold(expr):
            if isinstance(expr, ast.BoolExpr):
                expr.args = tuple(fold(x) for x in expr.args)
                return expr
            if (not isinstance(expr, ast.A_Expr) or expr.kind != enums.A_Expr_Kind.AEXPR_OP
                    or len(expr.name) != 1 or not (isinstance(expr.lexpr, ast.SubLink) or isinstance(expr.rexpr, ast.SubLink))):
                require_total(expr, sources, {})
                return expr
            reverse = isinstance(expr.rexpr, ast.SubLink)
            link, value = (expr.rexpr, expr.lexpr) if reverse else (expr.lexpr, expr.rexpr)
            if (link.subLinkType != enums.SubLinkType.EXPR_SUBLINK or not isinstance(value, ast.A_Const)
                    or not isinstance(value.val, ast.Integer)):
                raise ValueError("not a scalar threshold")
            op = expr.name[0].sval
            if reverse:
                op = {"<": ">", ">": "<", "<=": ">=", ">=": "<=", "=": "=", "<>": "<>"}[op]
            test = op, value.val.ival
            negated = test in (("=", 0), ("<=", 0), ("<", 1))
            if not negated and test not in ((">", 0), ("<>", 0), (">=", 1)):
                raise ValueError("threshold depends on multiplicity")
            inner = link.subselect
            if not _plain(inner, where=True) or not isinstance(inner.fromClause[0], ast.RangeVar):
                raise ValueError("non-scalar input")
            call = inner.targetList[0].val
            if (not isinstance(call, ast.FuncCall) or call.funcname != (ast.String(sval="count"),)
                    or not call.agg_star or call.over or call.agg_filter or call.agg_order or call.args):
                raise ValueError("not COUNT(*)")
            nested = bindings(inner, tables, check_collation=False)
            if nested.keys() & sources.keys() or not all(
                    t.get("builtin_predicates") for t, _ in [*nested.values(), *sources.values()]):
                raise ValueError("ambiguous count scope")
            require_total(inner.whereClause, nested, sources)
            i, j = positions[call.location], positions[expr.location]
            amount = tokens[j - 1 if reverse else j + 1]
            if tokens[i + 3].name != "ASCII_41" or amount.name != "ICONST":
                raise ValueError("noncanonical count span")
            edits.append((amount.start if reverse else link.location, link.location, "NOT EXISTS " if negated else "EXISTS "))
            edits.append((call.location, tokens[i + 3].end + 1, "1"))
            if not reverse:
                edits.append((tokens[j].start, amount.end + 1, ""))
            inner.targetList[0].val = ast.A_Const(isnull=False, val=ast.Integer(ival=1))
            link.subLinkType = enums.SubLinkType.EXISTS_SUBLINK
            return ast.BoolExpr(boolop=enums.BoolExprType.NOT_EXPR, args=(link,)) if negated else link

        query.whereClause = fold(query.whereClause)
        if not edits:
            return None
        for start, end, text in sorted(edits, reverse=True):
            sql = sql[:start] + text + sql[end:]
        if _select(sql) == query:
            return dict(sql=sql.rstrip(), kind="count-exists", tables=[])
    except (ParseError, RecursionError, ValueError, KeyError, IndexError, StopIteration):
        pass
    return None


def simplify(sql, nodes):
    try:
        query = _select(sql)
        if (not query or not query.fromClause or query.withClause or query.op or query.intoClause
                or query.lockingClause or query.windowClause or query.groupDistinct):
            return None
        tokens = scan(sql)
        if any(t.name in ("SQL_COMMENT", "C_COMMENT") for t in tokens):
            return None
        if (len(query.fromClause) == 1 and isinstance(query.fromClause[0], ast.RangeSubselect)
                and isinstance(query.fromClause[0].subquery, ast.SelectStmt) and query.fromClause[0].subquery.op):
            from grouped_sets import aggregate_branches

            return aggregate_branches(query, query.fromClause[0], nodes)
        if (len(query.fromClause) == 1 and isinstance(query.fromClause[0], ast.RangeSubselect)
                and query.groupClause and not query.whereClause and not query.havingClause
                and not query.distinctClause and not query.limitCount and not query.limitOffset):
            source = query.fromClause[0]
            body = source.subquery
            if (source.lateral or not isinstance(body, ast.SelectStmt) or body.withClause or body.op
                    or not body.groupClause or body.groupDistinct or body.windowClause or body.sortClause
                    or body.lockingClause or body.intoClause or not body.fromClause
                    or any(not isinstance(t.val, ast.ColumnRef) and not (isinstance(t.val, ast.FuncCall)
                           and t.val.funcname == (ast.String(sval="count"),) and t.val.agg_star
                           and not t.val.over and not t.val.agg_filter) for t in query.targetList)):
                return None
            sources = bindings(body, nodes, check_collation=False)
            group = [_group_column(g, body, sources) for g in body.groupClause]
            if None in group:
                return None
            return before_join(body, group, sources, consumer=query)
        # Repeated scans have independent aliases but identical catalog facts.
        tables = {tuple(n["table"]): n for n in nodes.values() if n.get("table")}
        sources = bindings(query, tables, check_collation=False)
        group = [_group_column(g, query, sources) for g in query.groupClause or ()]
        # FILTER moves the identical predicate. It does not derive equality
        # from a CHAR value or require a group expression to be a column.
        restricted = None in group or any(t.get("unsupported_collation") for t, _ in sources.values())
        conditional = "case" in sql.lower()
        if restricted:
            if group and None not in group and not conditional:
                return before_join(query, group, sources)
            return _conditional(sql, query, sources, tokens) if conditional else None
        facts = Dependencies(query, sources)
        positions = {t.start: i for i, t in enumerate(tokens)}
        candidates = {}

        class Inspect(Visitor):
            nested = False

            def visit_SubLink(self, ancestors, node):
                # The outer aggregate still sees a subset of its original input.
                # Identically named columns inside the subquery have a different scope.
                self.nested = True
                return Skip

            def visit_SelectStmt(self, ancestors, node):
                if node is not query:
                    raise ValueError("nested scope")

            def visit_GroupingFunc(self, ancestors, node):
                raise ValueError("group keys observed")

            def visit_FuncCall(self, ancestors, node):
                rule = _rule(node, sources, group, facts)
                if rule:
                    candidates.setdefault(rule, []).append(node)

        checked_scope = Inspect()
        checked_scope(query)
        if checked_scope.nested and not candidates:
            return None
        edits = []
        if not candidates and conditional:
            filtered = _conditional(sql, query, sources, tokens)
            if filtered:
                return filtered
        if candidates:
            # One explanation per suggestion, including every occurrence of the same kind.
            rule = next(k for k in ("count-key", "count-nullable-key", "extremum-distinct", "count-rows") if k in candidates)
            for call in candidates[rule]:
                i = positions[call.location] + 1
                if tokens[i].name != "ASCII_40":
                    return None
                if rule in ("extremum-distinct", "count-nullable-key"):
                    if tokens[i + 1].name != "DISTINCT":
                        return None
                    edits.append((tokens[i + 1].start, tokens[i + 2].start, ""))
                else:
                    close = next(t for t in tokens[i + 1:] if t.name == "ASCII_41")
                    edits.append((tokens[i].end + 1, close.start, "*"))
                    call.args = None
                    call.agg_star = True
                call.agg_distinct = False
        elif group:
            edit = _shorter_group(sql, query, group, sources, tokens)
            if not edit:
                return before_join(query, group, sources)
            edits.append(edit)
            rule = "group-primary-key"
        else:
            return _distinct_values(query, sources)
        for start, end, text in sorted(edits, reverse=True):
            sql = sql[:start] + text + sql[end:]
        checked = _select(sql)
        if checked == query:
            if rule == "count-rows" and group and len(sources) == 2 and not checked_scope.nested:
                # Only COUNT's argument changed. The same group and input
                # bindings can now collapse identical row counts before JOIN.
                try:
                    grouped = before_join(checked, group, sources)
                except ValueError:
                    grouped = None
                if grouped and grouped["kind"] in ("partial-aggregate", "aggregate-before-join"):
                    return grouped
            return dict(sql=sql, kind=rule, tables=[])
    except (ParseError, RecursionError, ValueError, KeyError, IndexError, StopIteration):
        return None
    return None
