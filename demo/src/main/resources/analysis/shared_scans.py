"""Share the input of closed one-row aggregates without sharing their filters."""
from pglast import ast, enums, scan
from pglast.parser import ParseError
from pglast.visitors import Skip, Visitor

from before_join import _aggregate
from dependencies import bindings, column, conjuncts, equality_domain, group_row_bound, range_tables
from expressions import and_terms, column_parts, column_type, inner_sources, predicate_fields, qualify, render_edit
from materialized import _bounds
from postgres_ast import _select
from predicates import _total
from ranges import index_kind
from sources import _star, whole_input


def _global(query):
    return (isinstance(query, ast.SelectStmt) and query.fromClause and query.targetList
            and not (query.op or query.withClause or query.intoClause or query.distinctClause or query.groupClause
                     or query.havingClause or query.windowClause or query.sortClause or query.lockingClause
                     or query.limitCount or query.limitOffset or query.valuesLists))


def _validate(call, sources, compared):
    if (not isinstance(call, ast.FuncCall) or len(call.funcname) != 1
            or call.agg_filter or call.agg_order or call.agg_within_group or call.over or call.func_variadic):
        raise ValueError("not a scalar aggregate")
    if call.agg_star and call.funcname[0].sval == "count":
        return
    if len(call.args or ()) != 1:
        raise ValueError("expected one argument")
    ref = column(call.args[0], sources)
    if not ref:
        raise ValueError("computed or correlated argument")
    table = sources[ref[0]][0]
    if (compared and call.funcname[0].sval in ("min", "max") and not call.agg_distinct
            and column_type(ref, sources) in ("REAL", "DOUBLE", "DECIMAL")):
        # An ordinary comparison cannot observe the sign of tied zeros or
        # the display scale of equal decimals. Do not project these extrema.
        return
    # A formerly unchosen CASE arm may run now. Integer totals need an
    # actual bound on their input, not a row-count estimate.
    bound = group_row_bound(table, set()) if len(sources) == 1 else None
    if not _aggregate(call, sources, ref[0], bound):
        raise ValueError("partial aggregate")


def _align(query, original, tables):
    """Resolve names in the source scope before replacing aliases, including ON."""
    if query.fromClause == original.fromClause:
        return
    sources = bindings(query, tables, check_collation=False)
    before = [t for item in query.fromClause for t in range_tables(item)]
    after = [t for item in original.fromClause for t in range_tables(item)]
    rename = {a: b for (_, a, _), (_, b, _) in zip(before, after, strict=True)}
    for expr in (query.fromClause, query.whereClause, query.targetList):
        qualify(expr, sources, rename)
    for (a, _, _), (b, _, _) in zip(before, after, strict=True):
        a.alias = b.alias
    if query.fromClause != original.fromClause:
        raise ValueError("different inputs after binding")


def _covered(conditions, sources):
    """A row outside the union of mandatory integer intervals reaches no aggregate."""
    ranges = []
    for terms in conditions:
        block = {}
        for term in terms:
            if not isinstance(term, ast.A_Expr) or not isinstance(term.lexpr, ast.ColumnRef):
                continue
            bounds = _bounds(term)
            if not bounds or term.kind != enums.A_Expr_Kind.AEXPR_BETWEEN and term.name != (ast.String(sval="="),):
                continue
            key, low, high = bounds
            ref = column(key, sources)
            if ref and low <= high and equality_domain(ref, sources) == "integer":
                block[ref] = (low, high, term)
        ranges.append(block)
    for ref in ranges[0]:
        if not all(ref in r for r in ranges):
            continue
        merged = []
        exclusive = True
        for low, high in sorted(r[ref][:2] for r in ranges):
            if merged and low <= merged[-1][1] + 1:
                exclusive &= low > merged[-1][1]
                merged[-1] = merged[-1][0], max(merged[-1][1], high)
            else:
                merged.append((low, high))
        checks = []
        for low, high in merged:
            test = _select(f"SELECT 1 WHERE v BETWEEN {low} AND {high}").whereClause
            test.lexpr.fields = column_parts(*ref)
            checks.append(test)
        cover = checks[0] if len(checks) == 1 else ast.BoolExpr(boolop=enums.BoolExprType.OR_EXPR, args=tuple(checks))
        return cover, [r[ref][2] for r in ranges] if exclusive else None
    return None, None


def _combine(parts, tables, *, compared=False):
    first = parts[0]
    if not all(_global(q) for q in parts):
        raise ValueError("different scopes")
    sources = bindings(first, tables, check_collation=False)
    if not all(t.get("builtin_predicates") for t, _ in sources.values()):
        raise ValueError("unverified operators")
    for item in first.fromClause:
        inner_sources(item, sources)
    conditions = []
    for query in parts:
        _align(query, first, tables)
        for target in query.targetList:
            _validate(target.val, sources, compared)
        _total(query.whereClause, sources)
        conditions.append(list(conjuncts(query.whereClause)))
    common = [term for term in conditions[0] if all(term in other for other in conditions[1:])]

    class Indexes(Visitor):
        selective = False

        def visit_ColumnRef(self, ancestors, node):
            alias, name = column(node, sources)
            self.owners.add(alias)
            self.selective |= index_kind(sources[alias][0], name, None) == "column"

    indexes = Indexes()
    residuals = [[t for t in terms if t not in common] for terms in conditions]
    for query, local in zip(parts, residuals, strict=True):
        if local:
            predicate = and_terms(local)
            indexes.owners = set()
            indexes(predicate)
            if len(indexes.owners) > 1:
                # Leaving a join equality only inside FILTER can turn the
                # common input into a Cartesian product.
                raise ValueError("different multi-table conditions")
            for target in query.targetList:
                target.val.agg_filter = predicate
                if target.val.funcname[0].sval in ("min", "max"):
                    # The original extremum may stop at the first qualifying
                    # leaf of the argument's index, even with no filter index.
                    indexes(target.val.args[0])
    warning = " Отдельные ветви могут использовать индекс." if indexes.selective else ""
    if all(residuals):
        cover, exclusive = _covered(residuals, sources)
        repeated = any(len(q.targetList) > 1 for q in parts)
        if cover and (isinstance(cover, ast.A_Expr) or indexes.selective or repeated):
            common.append(cover)
            # With disjoint intervals, a row passing CASE belongs to exactly
            # one branch. Check its remaining predicate once, before sorting
            # or updating any of the aggregates in that branch.
            if exclusive and repeated and all(len(terms) > 1 for terms in residuals):
                arms = []
                for query, terms, guard in zip(parts, residuals, exclusive, strict=True):
                    rest = and_terms([t for t in terms if t is not guard])
                    arms.append(ast.CaseWhen(expr=guard, result=rest))
                    for target in query.targetList:
                        target.val.agg_filter = guard
                common.append(ast.CaseExpr(args=tuple(arms)))
            elif (not exclusive and repeated and any(len(terms) > 1 for terms in residuals)
                  and any(t.val.agg_distinct for q in parts for t in q.targetList)
                  and any(t.get("estimated_rows", 0) >= 10000 for t, _ in sources.values())):
                warning = (" Диапазоны пересекаются. Повторные проверки и сортировка для DISTINCT "
                           "на больших объёмах могут обойтись дороже отдельных проходов.")
        elif len(sources) > 1 and all(len(terms) == 1 for terms in residuals):
            common.append(ast.BoolExpr(boolop=enums.BoolExprType.OR_EXPR, args=tuple(t[0] for t in residuals)))
    return first.fromClause, and_terms(common) if common else None, warning


def _guarded_division(node, ancestors, counts):
    denominator = node.rexpr
    if isinstance(denominator, ast.A_Expr) and denominator.kind == enums.A_Expr_Kind.AEXPR_NULLIF:
        return isinstance(denominator.rexpr, ast.A_Const) and denominator.rexpr.val == ast.Integer(ival=0)
    if isinstance(denominator, ast.TypeCast):
        typ = denominator.typeName
        # A nonnegative scale preserves nonzero integer counts. A negative
        # scale could round them to zero even after the test in CASE.
        if (typ.names[-1].sval != "numeric" or typ.arrayBounds
                or any(not isinstance(m, ast.A_Const) or not isinstance(m.val, ast.Integer) or m.val.ival < 0
                       for m in typ.typmods or ())
                or not isinstance(denominator.arg, ast.ColumnRef) or denominator.arg.fields[-1].sval not in counts):
            return False
        denominator = denominator.arg
    case = ancestors.node
    if (not isinstance(case, ast.CaseExpr) or case.arg or ancestors.member != "defresult"
            or len(case.args) != 1):
        return False
    test = case.args[0].expr
    return (isinstance(test, ast.A_Expr) and test.kind == enums.A_Expr_Kind.AEXPR_OP
            and test.name == (ast.String(sval="="),) and test.lexpr == denominator
            and isinstance(test.rexpr, ast.A_Const) and test.rexpr.val == ast.Integer(ival=0))


def _product(tree, tables):
    """A cross product of global aggregates has exactly one row, even on empty input."""
    if (tree.whereClause or len(tree.fromClause or ()) < 2
            or tree.limitCount and not (isinstance(tree.limitCount, ast.A_Const)
                                        and isinstance(tree.limitCount.val, ast.Integer) and tree.limitCount.val.ival > 0)):
        return None
    parts = []
    for source in tree.fromClause:
        if (not isinstance(source, ast.RangeSubselect) or source.lateral or not source.alias
                or source.alias.colnames or not _global(source.subquery)
                or not all(t.name for t in source.subquery.targetList)):
            return None
        parts.append(source.subquery)
    targets = tuple(t for q in parts for t in q.targetList)
    project_all = len(tree.targetList) == 1 and _star(tree) and not tree.sortClause
    casts = []
    if project_all:
        # All results are observed. Keep a possible overflow on the filtered
        # count, never on a partial count or an unused projection.
        for target in targets:
            cast = target.val
            if not isinstance(cast, ast.TypeCast):
                continue
            typ = cast.typeName
            if (tuple(n.sval for n in typ.names) not in (("pg_catalog", "int2"), ("pg_catalog", "int4"), ("pg_catalog", "int8"))
                    or typ.typmods or typ.arrayBounds or typ.setof or not isinstance(cast.arg, ast.FuncCall)
                    or not cast.arg.agg_star or cast.arg.funcname != (ast.String(sval="count"),)):
                return None
            casts.append((target, cast))
            target.val = cast.arg
    sources, predicate, warning = _combine(parts, tables)
    if project_all:
        for target, cast in casts:
            target.val = cast
        tree.targetList = targets
        tree.fromClause, tree.whereClause = sources, predicate
        tree.limitCount = None
        tree.limitOption = enums.LimitOption.LIMIT_OPTION_DEFAULT
    else:
        # Keep CASE, casts and division above the one-row relation. In particular
        # a division in an unchosen arm must never move into an aggregate.
        first = tree.fromClause[0]
        inputs = {t.name: s.alias.aliasname for s in tree.fromClause for t in s.subquery.targetList}
        counts = {t.name for t in targets if t.val.funcname[0].sval == "count"}
        if len(inputs) != len(targets):
            return None

        class Project(Visitor):
            def visit_A_Expr(self, ancestors, node):
                if (node.kind == enums.A_Expr_Kind.AEXPR_OP and node.name[-1].sval in ("/", "%")
                        and not _guarded_division(node, ancestors, counts)):
                    raise ValueError("unprotected ratio")

            def visit_FuncCall(self, ancestors, node):
                raise ValueError("unverified function in receiver")

            def visit_SubLink(self, ancestors, node):
                raise ValueError("additional projection scope")

            def visit_ColumnRef(self, ancestors, node):
                if (len(node.fields) > 2 or not all(isinstance(part, ast.String) for part in node.fields)
                        or node.fields[-1].sval not in inputs):
                    raise ValueError("not a scalar output")
                if len(node.fields) == 2:
                    name = node.fields[-1].sval
                    if node.fields[0].sval != inputs[name]:
                        raise ValueError("unknown source")
                    node.fields = column_parts(first.alias.aliasname, name)

        Project()(tree.targetList)
        if any(not (isinstance(item.node, ast.ColumnRef) and len(item.node.fields) == 1
                    or isinstance(item.node, ast.A_Const) and isinstance(item.node.val, ast.Integer))
               for item in tree.sortClause or ()):
            return None
        first.subquery.targetList = targets
        first.subquery.whereClause = predicate
        tree.fromClause = (first,)
    return len(parts), warning


def _cutoffs(expr, outer):
    """Only direct comparisons observe the independent scalar results."""
    if isinstance(expr, ast.BoolExpr):
        return [link for part in expr.args for link in _cutoffs(part, outer)]
    if (isinstance(expr, ast.A_Expr) and expr.kind == enums.A_Expr_Kind.AEXPR_OP
            and len(expr.name) == 1 and expr.name[0].sval in ("=", "<>", "<=", ">=", "<", ">")):
        for value, link in ((expr.lexpr, expr.rexpr), (expr.rexpr, expr.lexpr)):
            if (isinstance(link, ast.SubLink) and link.subLinkType == enums.SubLinkType.EXPR_SUBLINK
                    and _global(link.subselect) and len(link.subselect.targetList) == 1
                    and column_type(column(value, outer), outer) in
                    ("SMALLINT", "INTEGER", "BIGINT", "REAL", "DOUBLE", "DECIMAL", "DATE", "TIMESTAMP")):
                return [link]
    predicate_fields(expr, outer)
    return []


def _scalars(tree, tables):
    if tree.sortClause or tree.limitCount or len(tree.fromClause or ()) > 1:
        return None
    outer = {}
    if tree.fromClause:
        if not isinstance(tree.fromClause[0], ast.RangeVar):
            return None
        outer = bindings(tree, tables, check_collation=False)
        if not all(t.get("builtin_predicates") for t, _ in outer.values()):
            return None
    elif tree.whereClause:
        return None
    links = _cutoffs(tree.whereClause, outer)
    compared = bool(links)

    class Collect(Visitor):
        def visit_FuncCall(self, ancestors, node):
            raise ValueError("an outer call can aggregate or expand rows")

        def visit_ColumnRef(self, ancestors, node):
            if not column(node, outer):
                raise ValueError("outer star or unknown field")

        def visit_SubLink(self, ancestors, node):
            if (node.subLinkType != enums.SubLinkType.EXPR_SUBLINK or not _global(node.subselect)
                    or len(node.subselect.targetList) != 1):
                raise ValueError("not a global scalar")
            links.append(node)
            return Skip

    for target in tree.targetList:
        if compared:
            if not (column(target.val, outer) or target.val == _select("SELECT count(*)").targetList[0].val):
                return None
            continue
        if not target.name and not isinstance(target.val, (ast.A_Expr, ast.ColumnRef)):
            return None
        Collect()(target.val)
    if len(links) < 2:
        return None
    parts = [s.subselect for s in links]
    sources, predicate, warning = _combine(parts, tables, compared=compared)
    replacements = {}
    if not outer:
        tree.fromClause, tree.whereClause = sources, predicate
        for link in links:
            replacements[id(link)] = link.subselect.targetList[0].val
    else:
        # Keep the outer relation. If it is empty, the result must be empty too.
        occupied = set(outer) | {f["name"] for t, _ in outer.values() for f in t["fields"]}
        alias = "totals"
        while alias in occupied:
            alias += "_"
        targets = []
        for i, link in enumerate(links, 1):
            call = link.subselect.targetList[0].val
            name = next((t.name for t in targets if t.val == call), None)
            if not name:
                name = f"metric_{i}"
                while name in occupied:
                    name += "_"
                targets.append(ast.ResTarget(name=name, val=call))
            replacements[id(link)] = ast.ColumnRef(fields=column_parts(alias, name))
        join = _select("SELECT * FROM parent CROSS JOIN (SELECT 1) AS totals").fromClause[0]
        join.larg = tree.fromClause[0]
        join.rarg.alias.aliasname = alias
        body = join.rarg.subquery
        body.targetList, body.fromClause, body.whereClause = tuple(targets), sources, predicate
        tree.fromClause = (join,)

    class Replace(Visitor):
        def visit_SubLink(self, ancestors, node):
            return replacements[id(node)]

    Replace()(tree.whereClause if compared else tree.targetList)
    return len(parts), warning


def simplify(sql, nodes):
    try:
        outer = _select(sql)
        tree = whole_input(outer)
        if (not tree or not tree.targetList or tree.op or tree.withClause or tree.intoClause or tree.distinctClause
                or tree.groupClause or tree.havingClause or tree.windowClause
                or tree.lockingClause or tree.limitOffset or tree.valuesLists
                or any(t.name in ("SQL_COMMENT", "C_COMMENT") for t in scan(sql))):
            return None
        tables = {tuple(n["table"]): n for n in nodes.values() if n.get("table")}
        result = _product(tree, tables) if len(tree.fromClause or ()) > 1 else _scalars(tree, tables)
        if not result:
            return None
        count, warning = result
        suggestion = render_edit(outer, "shared-aggregate-preview" if warning else "shared-aggregate-scan")
        if suggestion:
            suggestion["proof"] = f"Независимые подзапросы ({count}) читают одну и ту же входную часть." + warning
        return suggestion
    except (ParseError, ValueError, KeyError, TypeError, IndexError, StopIteration, RecursionError):
        return None
