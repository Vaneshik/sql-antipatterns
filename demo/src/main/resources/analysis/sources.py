"""Remove transparent PostgreSQL sources. Retain the original text of every surviving expression."""
from collections import Counter
from copy import deepcopy

from pglast import ast, enums, scan
from pglast.parser import ParseError
from pglast.visitors import Visitor

from dependencies import bindings, column, conjuncts
from expressions import and_terms, qualify, render_edit, require_filter, require_total
from postgres_ast import _select, parentheses


def _plain(query, *, where=False, top=False):
    return (isinstance(query, ast.SelectStmt) and len(query.fromClause or ()) == 1
            and len(query.targetList or ()) == 1
            and not (query.op or query.distinctClause or query.intoClause or query.groupClause
                     or query.havingClause or query.windowClause or query.sortClause or query.limitCount
                     or query.limitOffset or query.lockingClause or query.valuesLists)
            and (top or not query.withClause) and (where or not query.whereClause))


def _star(query, alias=None):
    value = query.targetList[0].val
    fields = (ast.String(sval=alias), ast.A_Star()) if alias else (ast.A_Star(),)
    return not query.targetList[0].name and isinstance(value, ast.ColumnRef) and value.fields == fields


def whole_input(query):
    """Descend only when there is one consumer and it observes every row and column."""
    while _plain(query, top=True):
        source = query.fromClause[0]
        if not isinstance(source, (ast.RangeSubselect, ast.RangeVar)) or source.alias and source.alias.colnames:
            break
        name = source.alias.aliasname if source.alias else getattr(source, "relname", None)
        if not _star(query) and not _star(query, name):
            break
        if query.withClause:
            if (query.withClause.recursive or len(query.withClause.ctes) != 1
                    or not isinstance(source, ast.RangeVar) or source.schemaname or not source.inh):
                break
            cte = query.withClause.ctes[0]
            if (source.relname != cte.ctename or cte.aliascolnames or cte.search_clause or cte.cycle_clause
                    or not isinstance(cte.ctequery, ast.SelectStmt)):
                break
            query = cte.ctequery
        elif isinstance(source, ast.RangeSubselect) and not source.lateral:
            query = source.subquery
        else:
            break
    return query


def repeated_filter(sql, query, tables, emit):
    """Compare mandatory predicates only after resolving a transparent SELECT * scope."""
    if (query.withClause or sql.lower().count("where") < 2
            or any(t.name in ("SQL_COMMENT", "C_COMMENT") for t in scan(sql))):
        return None

    class Literals(Visitor):
        def visit_A_Expr(self, ancestors, node):
            if (node.kind == enums.A_Expr_Kind.AEXPR_OP and node.name == (ast.String(sval="+"),)
                    and all(isinstance(x, ast.A_Const) and isinstance(x.val, ast.Integer)
                            for x in (node.lexpr, node.rexpr))):
                n = node.lexpr.val.ival + node.rexpr.val.ival
                if -2**31 <= n < 2**31:
                    return ast.A_Const(isnull=False, val=ast.Integer(ival=n))

    class Repeats(Visitor):
        removed = 0
        simple = True
        existence = False
        partial = False

        def visit_FuncCall(self, ancestors, node):
            if (len(node.funcname) != 1 or node.funcname[0].sval not in ("min", "max", "count")
                    or node.over or node.agg_order):
                raise ValueError("unverified function")

        def visit_SubLink(self, ancestors, node):
            if node.subLinkType != enums.SubLinkType.EXISTS_SUBLINK:
                raise ValueError("observable subquery values")
            self.existence = True
            self.simple = False

        def visit_TypeCast(self, ancestors, node):
            self.partial = True

        def visit_A_Expr(self, ancestors, node):
            if node.kind == enums.A_Expr_Kind.AEXPR_OP:
                if len(node.name) != 1 or node.name[0].sval not in ("=", "<>", "<=", ">=", "<", ">"):
                    self.partial |= not isinstance(Literals()(deepcopy(node)), ast.A_Const)
            elif node.kind not in (enums.A_Expr_Kind.AEXPR_IN, enums.A_Expr_Kind.AEXPR_BETWEEN):
                self.partial = True

        def visit_SelectStmt(self, ancestors, node):
            if (node.withClause or node.op or node.intoClause or node.lockingClause or node.limitCount
                    or node.limitOffset or node.windowClause or node.distinctClause):
                raise ValueError("observable source order or scope")
            if not node.whereClause:
                return
            known = []
            for source in node.fromClause or ():
                # Direct FROM entries cannot be NULL-extended by a surrounding join.
                if (not isinstance(source, ast.RangeSubselect) or not source.alias or source.alias.colnames
                        or source.lateral or not _plain(source.subquery, where=True) or not _star(source.subquery)
                        or not isinstance(source.subquery.fromClause[0], ast.RangeVar)):
                    continue
                sub = source.subquery
                inner = bindings(sub, tables, check_collation=False)
                alias, (table, _) = next(iter(inner.items()))
                if not table.get("builtin_predicates"):
                    continue
                for term in conjuncts(sub.whereClause):
                    # The exact same comparison is repeated, including CHAR padding.
                    ref = column(term.lexpr, inner) if isinstance(term, ast.A_Expr) else None
                    if not (ref and table["pg_types"][ref[1]][0] == "bpchar"
                            and ref[1] not in table.get("nondefault_collations", ())
                            and term.kind == enums.A_Expr_Kind.AEXPR_IN
                            and all(isinstance(v, ast.A_Const) and isinstance(v.val, ast.String) for v in term.rexpr)):
                        require_filter(term, inner)
                    bound = deepcopy(term)
                    qualify(bound, inner, {alias: source.alias.aliasname})
                    known.append(Literals()(bound))
            if not known:
                return
            kept = []
            for term in conjuncts(node.whereClause):
                if Literals()(deepcopy(term)) in known:
                    self.removed += 1
                else:
                    kept.append(term)
            node.whereClause = and_terms(kept) if kept else None
            if node is not tree or len(node.fromClause) != 1 or node.sortClause or node.groupClause or node.havingClause:
                self.simple = False
            elif all(isinstance(t.val, ast.ColumnRef) for t in node.targetList):
                require_total(node.whereClause, {node.fromClause[0].alias.aliasname: (table, False)}, {})
            else:
                self.simple = False

    tree = deepcopy(query)
    check = Repeats()
    try:
        check(tree)
        if not check.removed or check.existence and check.partial:
            return None
        result = render_edit(tree, "duplicate-source-filter")
        if not result or check.simple:
            return result
        emit("duplicate-source-filter", "COST", "Повтор фильтра из подзапроса",
             f"Подзапрос уже проверил эти условия. Повторных проверок — {check.removed}. "
             "Двойной учёт селективности может занизить оценку числа строк перед JOIN.",
             "Сравните оценку и фактическое число строк. При одинаковых ключах проверьте порядок выдачи.",
             "Filter", result["sql"] + ";")
    except (ValueError, KeyError, TypeError, IndexError, StopIteration, RecursionError):
        pass
    return None


def _identity(query, *, top=False):
    if not _plain(query, top=top) or not _star(query):
        return None
    source = query.fromClause[0]
    while isinstance(source, ast.RangeSubselect):
        if source.lateral or (source.alias and source.alias.colnames):
            return None
        inner = source.subquery
        if not _plain(inner) or not _star(inner):
            return None
        source = inner.fromClause[0]
    if (isinstance(source, ast.RangeVar) and not source.schemaname and source.inh
            and not source.alias):
        return source
    return None


def _peel(tree, sql, tokens, positions):
    # Only a suffix of the non-recursive WITH list can disappear without changing scope.
    source = _identity(tree, top=True)
    if source is None or source is not tree.fromClause[0]:
        return None
    ctes = tree.withClause.ctes
    name = source.relname
    keep = len(ctes)
    while keep > 1:
        cte = ctes[keep - 1]
        if (cte.ctename != name or cte.aliascolnames or cte.ctematerialized
                or cte.search_clause or cte.cycle_clause):
            break
        inner = _identity(cte.ctequery)
        if inner is None or inner.relname != ctes[keep - 2].ctename:
            break
        name = inner.relname
        keep -= 1
    if keep == len(ctes):
        return None
    start = tokens[positions[ctes[keep].location] - 1].start
    tree.withClause.ctes = ctes[:keep]
    source.relname = name
    return sql[:start].rstrip() + '\nSELECT * FROM "' + name.replace('"', '""') + '"'


def _after_cte(cte, tokens, positions):
    # The next token is either a separating comma or the start of the main query.
    depth = 0
    for i in range(positions[cte.location], len(tokens)):
        token = tokens[i]
        depth += (token.name == "ASCII_40") - (token.name == "ASCII_41")
        if depth == 0 and token.name == "ASCII_41":
            return tokens[i + 1].start
    raise ValueError("unclosed WITH item")


def _unused(tree, sql, tokens, positions, refs):
    # Even references in other scopes count as uses. Shadowing can thus only hide a finding.
    ctes = tree.withClause.ctes
    kept = [c for c in ctes if refs[c.ctename]]
    if len(kept) == len(ctes):
        return None
    bodies = [sql[c.location:_after_cte(c, tokens, positions)].rstrip() for c in kept]
    tail = sql[_after_cte(ctes[-1], tokens, positions):]
    if not kept:
        tree.withClause = None
        return tail
    tree.withClause.ctes = tuple(kept)
    return sql[:ctes[0].location] + ",\n".join(bodies) + "\n" + tail


def _set_projection(tree, sql, tokens, positions):
    """Keep the original set expression and its output-level ordering verbatim."""
    if (len(tree.fromClause or ()) != 1 or len(tree.targetList or ()) != 1 or not _star(tree)
            or tree.distinctClause or tree.whereClause or tree.groupClause or tree.havingClause
            or tree.windowClause or tree.lockingClause or (tree.limitCount or tree.limitOffset) and not tree.sortClause):
        return None
    source = tree.fromClause[0]
    if (not isinstance(source, ast.RangeSubselect) or source.lateral or source.alias and source.alias.colnames
            or not isinstance(source.subquery, ast.SelectStmt) or not source.subquery.op):
        return None
    body = source.subquery
    if body.withClause or body.sortClause or body.limitCount or body.limitOffset or body.lockingClause:
        return None
    arms = [body]
    for arm in arms:
        if arm.op:
            arms.extend((arm.larg, arm.rarg))
        elif (len(arm.fromClause or ()) != 1 or not isinstance(arm.fromClause[0], ast.RangeVar)
              or not arm.targetList or any(not isinstance(t.val, ast.ColumnRef) for t in arm.targetList)
              or arm.intoClause or arm.lockingClause):
            return None
    for item in tree.sortClause or ():
        key = item.node
        if not (isinstance(key, ast.A_Const) and isinstance(key.val, ast.Integer)
                or isinstance(key, ast.ColumnRef) and len(key.fields) == 1):
            return None
    start = positions[_after_cte(tree.withClause.ctes[-1], tokens, positions)] if tree.withClause else 0
    if [t.name for t in tokens[start:start + 4]] != ["SELECT", "ASCII_42", "FROM", "ASCII_40"]:
        return None
    close = parentheses(tokens)[start + 3]
    end = close
    if source.alias:
        end += 2 if tokens[close + 1].name == "AS" else 1
    edited = (sql[:tokens[start].start] + sql[tokens[start + 3].end + 1:tokens[close].start].strip()
              + " " + sql[tokens[end].end + 1:].lstrip()).rstrip()
    body.withClause, body.sortClause = tree.withClause, tree.sortClause
    body.limitCount, body.limitOffset, body.limitOption = tree.limitCount, tree.limitOffset, tree.limitOption
    if _select(edited) == body:
        return dict(kind="set-projection", sql=edited, tables=[])
    return None


def _safe_filter(expr):
    # These tests cannot execute user expressions. The actual count need not be known.
    if isinstance(expr, ast.BoolExpr):
        return all(_safe_filter(arg) for arg in expr.args)
    return isinstance(expr, ast.NullTest) and isinstance(expr.arg, ast.ColumnRef)


def _count(cte):
    q = cte.ctequery
    if (cte.aliascolnames or not _plain(q, where=True)
            or not q.targetList[0].name or (q.whereClause and not _safe_filter(q.whereClause))):
        return None
    target = q.targetList[0]
    f = target.val
    if (not isinstance(f, ast.FuncCall) or f.funcname != (ast.String(sval="count"),)
            or not f.agg_star or f.over or f.agg_filter or f.args or f.agg_order):
        return None
    table = q.fromClause[0]
    if isinstance(table, ast.RangeVar) and not table.schemaname:
        return table.relname, target.name
    return None


def _nonnegative(expr, columns):
    if isinstance(expr, ast.BoolExpr) and expr.boolop == enums.BoolExprType.AND_EXPR:
        return all(_nonnegative(arg, columns) for arg in expr.args)
    return (isinstance(expr, ast.A_Expr) and expr.kind == enums.A_Expr_Kind.AEXPR_OP
            and expr.name == (ast.String(sval=">="),) and isinstance(expr.lexpr, ast.ColumnRef)
            and len(expr.lexpr.fields) == 2 and all(isinstance(x, ast.String) for x in expr.lexpr.fields)
            and tuple(x.sval for x in expr.lexpr.fields) in columns
            and isinstance(expr.rexpr, ast.A_Const) and isinstance(expr.rexpr.val, ast.Integer)
            and expr.rexpr.val.ival == 0)


def _drop_counts(tree, query, sql, tokens, positions, refs):
    if not _plain(query, where=True, top=query is tree):
        return None
    ctes = tree.withClause.ctes
    by_name = {c.ctename: c for c in ctes}
    columns, tables, removed = set(), set(), set()
    left = query.fromClause[0]
    while isinstance(left, ast.JoinExpr):
        right = left.rarg
        if (left.jointype != enums.JoinType.JOIN_INNER or left.isNatural or left.usingClause
                or left.quals or left.alias or not isinstance(right, ast.RangeVar)
                or right.schemaname or not right.inh or (right.alias and right.alias.colnames)
                or right.relname not in by_name or refs[right.relname] != 1):
            return None
        count = _count(by_name[right.relname])
        if not count or count[0] in by_name:
            return None
        columns.add((right.alias.aliasname if right.alias else right.relname, count[1]))
        tables.add(count[0])
        removed.add(right.relname)
        start = positions[right.location] - 2
        if tokens[start].name != "CROSS" or tokens[start + 1].name != "JOIN":
            return None
        left = left.larg
    if not removed or not isinstance(left, (ast.RangeSubselect, ast.RangeVar)):
        return None
    alias = left.alias.aliasname if left.alias else getattr(left, "relname", None)
    if not alias or not _star(query, alias) or (query.whereClause and not _nonnegative(query.whereClause, columns)):
        return None
    # A sole reference to each removed CTE was the right operand just proved redundant.
    keep = len(removed)
    if {c.ctename for c in ctes[:keep]} != removed:
        return None
    query.fromClause = (left,)
    query.whereClause = None
    end = len(sql)
    if query is not tree:
        end = next(t.start for t in tokens[start:] if t.name == "ASCII_41")
    reduced = sql[:tokens[start].start].rstrip() + '\n' + sql[end:]
    if keep == len(ctes):
        tree.withClause = None
        reduced = reduced[_after_cte(ctes[-1], tokens, positions):]
    else:
        tree.withClause.ctes = ctes[keep:]
        reduced = sql[:ctes[0].location] + reduced[ctes[keep].location:]
    return reduced.rstrip(), sorted(tables)


def _flatten(tree, sql, tokens, positions):
    # A base table exposes a named row type and PostgreSQL system columns that a
    # subquery doesn't expose. Refuse whole-row references, locks and system fields.
    edits = []
    names = set()
    wrappers = {}

    class Inspect(Visitor):
        def visit_ColumnRef(self, ancestors, node):
            if len(node.fields) == 1 and isinstance(node.fields[0], ast.String):
                names.add(node.fields[0].sval)
            if isinstance(node.fields[-1], ast.A_Star) and not isinstance(ancestors.node, ast.ResTarget):
                raise ValueError("whole row")
            if isinstance(node.fields[-1], ast.String) and node.fields[-1].sval in (
                    "ctid", "tableoid", "xmin", "xmax", "cmin", "cmax"):
                raise ValueError("system column")

        def visit_LockingClause(self, ancestors, node):
            raise ValueError("row lock")

        def visit_RangeSubselect(self, ancestors, node):
            if not node.alias or node.alias.colnames or node.lateral:
                return
            query = node.subquery
            table = _identity(query)
            if table is not None and table is query.fromClause[0]:
                wrappers[id(node)] = (node, table)

    Inspect()(tree)
    for node, table in wrappers.values():
        i = positions[table.location]
        if (node.alias.aliasname in names or i < 4 or i + 1 >= len(tokens)
                or [t.name for t in tokens[i-4:i]] != ["ASCII_40", "SELECT", "ASCII_42", "FROM"]
                or tokens[i+1].name != "ASCII_41"):
            continue
        edits.append((tokens[i-4].start, tokens[i+1].end + 1, sql[tokens[i].start:tokens[i].end + 1]))
        table.alias = node.alias
    if not edits:
        return None

    class Replace(Visitor):
        def visit_RangeSubselect(self, ancestors, node):
            if id(node) in wrappers and wrappers[id(node)][1].alias:
                return wrappers[id(node)][1]

    Replace()(tree)
    for start, end, relation in sorted(edits, reverse=True):
        sql = sql[:start].rstrip() + " " + relation + " " + sql[end:].lstrip()
    return sql


def simplify(sql):
    try:
        tree = _select(sql)
        if tree is None or tree.intoClause or (tree.withClause and tree.withClause.recursive):
            return None
        tokens = scan(sql)
        if any(t.name in ("SQL_COMMENT", "C_COMMENT") for t in tokens):
            return None
        positions = {t.start: i for i, t in enumerate(tokens)}
        refs = Counter()

        class Sources(Visitor):
            def visit_RangeVar(self, ancestors, node):
                if not node.schemaname:
                    refs[node.relname] += 1

            def visit_CommonTableExpr(self, ancestors, node):
                if not isinstance(node.ctequery, ast.SelectStmt) or node.search_clause or node.cycle_clause:
                    raise ValueError("modifying CTE")

        Sources()(tree)
        if tree.withClause:
            edited = _unused(tree, sql, tokens, positions, refs)
            if edited:
                if _select(edited) == tree:
                    return dict(kind="unused-cte", sql=edited, tables=[])
                return None
            edited = _peel(tree, sql, tokens, positions)
            if edited:
                if _select(edited) == tree:
                    return dict(kind="identity-cte", sql=edited, tables=[])
                return None
            for query in (tree, tree.withClause.ctes[-1].ctequery):
                result = _drop_counts(tree, query, sql, tokens, positions, refs)
                if result:
                    edited, tables = result
                    if _select(edited) == tree:
                        return dict(kind="scalar-count-join", sql=edited, tables=tables)
                    return None
        if projection := _set_projection(tree, sql, tokens, positions):
            return projection
        edited = _flatten(tree, sql, tokens, positions)
        if edited and _select(edited) == tree:
            return dict(kind="identity-source", sql=edited, tables=[])
    except (ParseError, RecursionError, KeyError, ValueError, StopIteration):
        return None
    return None
