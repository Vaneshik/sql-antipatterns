"""Remove a column-only layer only when its output names and scope are accounted for."""
from collections import Counter, defaultdict

from pglast import ast, enums, scan
from pglast.parser import ParseError
from pglast.visitors import Skip, Visitor

from dependencies import bindings, column, conjuncts, equality_domain
from expressions import column_parts, operand_domain, render_edit, require_filter
from postgres_ast import _select
from sources import _plain


def _simple(query, *, top=False):
    return (query.fromClause and not (query.op or query.withClause and not top or query.distinctClause or query.intoClause
            or query.groupClause or query.havingClause or query.windowClause or query.sortClause
            or query.limitCount or query.limitOffset or query.lockingClause))


def _projection(query, *, top=False):
    if (not _simple(query, top=top) or query.whereClause or len(query.fromClause) != 1
            or not isinstance(query.fromClause[0], ast.RangeVar)):
        return None
    source = query.fromClause[0]
    if not source.inh or source.alias and source.alias.colnames:
        return None
    alias = source.alias.aliasname if source.alias else source.relname
    names = []
    for field in query.targetList:
        ref = field.val
        if (not isinstance(ref, ast.ColumnRef) or len(ref.fields) > 2
                or not all(isinstance(part, ast.String) for part in ref.fields)
                or len(ref.fields) == 2 and ref.fields[0].sval != alias
                or field.name and field.name != ref.fields[-1].sval):
            return None
        names.append(ref.fields[-1].sval)
    if len(set(names)) != len(names):
        return None
    return source, names


def _label(field):
    if field.name:
        return field.name
    value = field.val
    while isinstance(value, ast.TypeCast):
        value = value.arg
    if isinstance(value, ast.ColumnRef) and isinstance(value.fields[-1], ast.String):
        return value.fields[-1].sval
    return None


def _only_cte(query):
    if query.withClause and not query.withClause.recursive and len(query.withClause.ctes) == 1:
        cte = query.withClause.ctes[0]
        if (isinstance(cte.ctequery, ast.SelectStmt) and not cte.ctematerialized and not cte.aliascolnames
                and not cte.search_clause and not cte.cycle_clause and not cte.ctequery.intoClause
                and not cte.ctequery.lockingClause):
            return cte
    return None


def _nested(tree):
    changed = False
    for current in tree.withClause.ctes:
        body = current.ctequery
        item = _only_cte(body)
        if not item:
            continue
        source = _projection(body, top=True)
        if not source or source[0].schemaname or source[0].relname != item.ctename:
            continue
        if [_label(field) for field in item.ctequery.targetList or ()] == source[1]:
            current.ctequery = item.ctequery
            changed = True
    return render_edit(tree, "projection-cte") if changed else None


def _reference(expr, sources):
    if not isinstance(expr, ast.TypeCast):
        return column(expr, sources)
    ref = column(expr.arg, sources)
    if not ref or expr.typeName.typmods or expr.typeName.arrayBounds:
        return None
    typ = sources[ref[0]][0]["pg_types"][ref[1]][0]
    if typ in ("int2", "int4", "int8") and expr.typeName.names == (
            ast.String(sval="pg_catalog"), ast.String(sval=typ)):
        return ref
    return None


def _self_filter(query, tables, hidden):
    """x IN (SELECT x FROM the_same_table WHERE P(x)) needs no second scan.

    Every passing non-NULL row witnesses its own membership. Other rows with
    the same x cannot change P(x), which must depend only on this value.
    """
    link = query.whereClause
    if (not _simple(query, top=True) or len(query.fromClause) != 1
            or not isinstance(query.fromClause[0], ast.RangeVar)
            or not all(isinstance(t.val, ast.ColumnRef) for t in query.targetList)
            or not isinstance(link, ast.SubLink) or link.subLinkType != enums.SubLinkType.ANY_SUBLINK
            or link.operName or not _plain(link.subselect, where=True)):
        return False
    inner = link.subselect
    if query.withClause:
        item = _only_cte(query)
        wrapper = _projection(inner)
        if (not item or not wrapper or wrapper[0].schemaname or wrapper[0].relname != item.ctename
                or not _plain(item.ctequery, where=True) or wrapper[1] != [_label(item.ctequery.targetList[0])]):
            return False
        inner = item.ctequery
        hidden = hidden | {item.ctename}
    a, b = query.fromClause[0], inner.fromClause[0]
    if (not isinstance(b, ast.RangeVar) or a.relname != b.relname or a.schemaname != b.schemaname
            or a.inh != b.inh or not a.schemaname and a.relname in hidden):
        return False
    outer, nested = bindings(query, tables, check_collation=False), bindings(inner, tables, check_collation=False)
    key = _reference(link.testexpr, outer)
    other = _reference(inner.targetList[0].val, nested)
    if not key or not other or key[1] != other[1] or not outer[key[0]][0].get("builtin_predicates"):
        return False
    domain = equality_domain(key, outer)
    if not domain:
        return False
    term = inner.whereClause
    if term is None:
        term = ast.NullTest(arg=link.testexpr, nulltesttype=enums.NullTestType.IS_NOT_NULL, argisrow=False)
    else:
        if (not isinstance(term, ast.A_Expr) or _reference(term.lexpr, nested) != other
                or not (term.kind == enums.A_Expr_Kind.AEXPR_BETWEEN
                        or term.kind == enums.A_Expr_Kind.AEXPR_OP and len(term.name) == 1
                        and term.name[0].sval in ("=", "<>", "<=", "<", ">", ">="))):
            return False
        values = term.rexpr if isinstance(term.rexpr, tuple) else (term.rexpr,)
        if not all(operand_domain(value, {}, {}) == domain for value in values):
            return False
        term.lexpr = link.testexpr
    query.whereClause = term
    query.withClause = None
    return True


def _narrow(query, wanted, tables, hidden):
    if [_label(field) for field in query.targetList or ()] == wanted:
        return True
    # Pruning a value that can fail or call a function would change evaluation.
    # A DISTINCT, ordinal GROUP BY or ORDER BY can also observe a discarded field.
    if not _simple(query) or not all(isinstance(f.val, ast.ColumnRef) for f in query.targetList):
        return False

    class Scope(Visitor):
        def visit_RangeVar(self, ancestors, node):
            if not node.schemaname and node.relname in hidden:
                raise ValueError("star belongs to another CTE")

    Scope()(query.fromClause)
    sources = bindings(query, tables, check_collation=False)
    output = defaultdict(list)
    for field in query.targetList:
        ref = field.val
        if isinstance(ref.fields[-1], ast.A_Star):
            if len(ref.fields) > 2 or field.name:
                return False
            aliases = sources if len(ref.fields) == 1 else [ref.fields[0].sval]
            for alias in aliases:
                for item in sources[alias][0]["fields"]:
                    name = item["name"]
                    output[name].append(ast.ResTarget(val=ast.ColumnRef(fields=column_parts(alias, name))))
        elif column(ref, sources):
            output[_label(field)].append(field)
        else:
            return False
    if any(len(output[name]) != 1 for name in wanted):
        return False
    query.targetList = tuple(output[name][0] for name in wanted)
    return True


def _uses(tree):
    uses = Counter()

    class Uses(Visitor):
        def visit_RangeVar(self, ancestors, node):
            if not node.schemaname:
                uses[node.relname] += 1

        def visit_CommonTableExpr(self, ancestors, node):
            if not isinstance(node.ctequery, ast.SelectStmt) or node.search_clause or node.cycle_clause:
                raise ValueError("modifying or recursive WITH")

    Uses()(tree)
    return uses


def _adjacent(tree, tables, uses):
    ctes = tree.withClause.ctes
    kept = []
    hidden = set()
    for current in ctes:
        projection = _projection(current.ctequery)
        if kept and projection:
            previous = kept[-1]
            table, names = projection
            # Adjacency keeps every name in the definition bound to the same scope.
            if (not table.schemaname and table.relname == previous.ctename and uses[previous.ctename] == 1
                    and not any(c.ctematerialized or c.aliascolnames for c in (previous, current))
                    and _narrow(previous.ctequery, names, tables, hidden)):
                kept.pop()
                current.ctequery = previous.ctequery
        kept.append(current)
        hidden.add(current.ctename)
    if len(kept) == len(ctes):
        return None
    tree.withClause.ctes = tuple(kept)
    return render_edit(tree, "projection-cte")


def _derived(tree, tables):
    wrappers, bare = {}, set()

    class Scope(Visitor):
        def visit_SelectStmt(self, ancestors, node):
            if node is not tree:
                raise ValueError("nested consumer")

        def visit_WithClause(self, ancestors, node):
            return Skip

        def visit_JoinExpr(self, ancestors, node):
            if node.isNatural or node.usingClause or node.alias:
                raise ValueError("implicit join columns")

        def visit_RangeSubselect(self, ancestors, node):
            item = _projection(node.subquery)
            if not item or not node.alias or node.alias.colnames or node.lateral:
                raise ValueError("non-transparent source")
            wrappers[id(node)] = (node, *item)
            return Skip

        def visit_ColumnRef(self, ancestors, node):
            if len(node.fields) > 2 or not all(isinstance(part, ast.String) for part in node.fields):
                raise ValueError("whole row or star")
            if len(node.fields) == 1:
                bare.add(node.fields[0].sval)

    Scope()(tree)
    if not wrappers:
        return None
    ctes = {c.ctename for c in tree.withClause.ctes} if tree.withClause else set()
    for node, source, names in wrappers.values():
        # A newly exposed field must not capture an unqualified reference.
        if node.alias.aliasname in bare:
            return None
        extra = bare - set(names)
        if extra:
            if not source.schemaname and source.relname in ctes:
                return None
            bound = bindings(node.subquery, tables, check_collation=False)
            table, _ = next(iter(bound.values()))
            if any(f["name"] in extra for f in table["fields"]):
                return None
        source.alias = node.alias

    class Flatten(Visitor):
        def visit_RangeSubselect(self, ancestors, node):
            if id(node) in wrappers:
                return wrappers[id(node)][1]

    Flatten()(tree)
    return render_edit(tree, "projection-source")


def _requested_fields(tree, cte):
    body = cte.ctequery
    fields, bare, readers = set(), set(), set()

    class Demand(Visitor):
        def visit_SelectStmt(self, ancestors, node):
            if node is body:
                return Skip

        def visit_RangeVar(self, ancestors, node):
            if not node.schemaname and node.relname == cte.ctename:
                if node.alias and node.alias.colnames:
                    raise ValueError("renamed CTE columns")
                readers.add(node.alias.aliasname if node.alias else node.relname)

        def visit_JoinExpr(self, ancestors, node):
            if node.isNatural or node.usingClause or node.alias:
                raise ValueError("implicit output fields")

        def visit_ColumnRef(self, ancestors, node):
            if not all(isinstance(part, ast.String) for part in node.fields):
                raise ValueError("expanded row")
            # Count even same-named references in unrelated scopes. They
            # can only keep extra columns, never hide a real dependency.
            fields.add(node.fields[-1].sval)
            if len(node.fields) == 1:
                bare.add(node.fields[0].sval)

    Demand()(tree)
    return set() if bare & readers else fields


def _narrow_shared(tree, tables, uses):
    """Keep the union of columns observed by every reader of a shared CTE."""
    hidden = {c.ctename for c in tree.withClause.ctes}
    removed = 0
    for cte in tree.withClause.ctes:
        body = cte.ctequery
        if (uses[cte.ctename] < 2 or cte.aliascolnames or cte.search_clause or cte.cycle_clause
                or cte.ctematerialized == enums.CTEMaterialize.CTEMaterializeNever):
            continue
        projection = _projection(body)
        if not projection:
            continue
        source, names = projection
        if not source.schemaname and source.relname in hidden:
            continue
        bindings(body, tables, check_collation=False)
        fields = _requested_fields(tree, cte)
        if not fields.intersection(names):
            continue
        kept = tuple(t for name, t in zip(names, body.targetList, strict=True) if name in fields)
        removed += len(names) - len(kept)
        body.targetList = kept
    if removed:
        result = render_edit(tree, "narrow-shared-cte")
        if not result:
            raise ValueError("narrowed CTE did not round-trip")
        result["proof"] = f"Неиспользуемых полей в общих CTE — {removed}."
        return result
    return None


def _shared_membership(tree, tables, uses):
    """Share a closed key lookup across independent query blocks of a WITH list."""
    hidden = {c.ctename for c in tree.withClause.ctes}
    lookups = []
    for cte in tree.withClause.ctes:
        body = cte.ctequery
        if body.withClause:
            continue
        for link in conjuncts(body.whereClause):
            if (not isinstance(link, ast.SubLink) or link.subLinkType != enums.SubLinkType.ANY_SUBLINK
                    or link.operName or not isinstance(link.testexpr, ast.ColumnRef)
                    or not _plain(link.subselect, where=True)):
                continue
            select = link.subselect
            source = select.fromClause[0]
            if (not isinstance(source, ast.RangeVar) or not select.whereClause
                    or not source.schemaname and source.relname in hidden):
                continue
            inputs = bindings(select, tables, check_collation=False)
            if not column(select.targetList[0].val, inputs) or not next(iter(inputs.values()))[0].get("builtin_predicates"):
                continue
            # Even an unqualified reference in the nested filter must resolve
            # locally before this SELECT can leave its original lexical scope.
            require_filter(select.whereClause, inputs)
            lookups.append((cte.ctename, link))
    for _, first in lookups:
        body = first.subselect
        group = [(owner, item) for owner, item in lookups if item.subselect == body]
        if len({owner for owner, _ in group}) < 2:
            continue
        name = "lookup_keys"
        i = 0
        while name in hidden or name in uses:
            i += 1
            name = f"lookup_keys_{i}"
        cte = _select("WITH x AS (SELECT 1) SELECT 1").withClause.ctes[0]
        cte.ctename, cte.ctequery = name, body
        tree.withClause.ctes = (cte, *tree.withClause.ctes)
        for _, link in group:
            receiver = _select("SELECT * FROM x")
            receiver.fromClause[0].relname = name
            link.subselect = receiver
        return render_edit(tree, "shared-membership")
    return None


def _join_projections(tree, tables, uses):
    if (tree.op or not tree.fromClause
            or len(tree.fromClause) == 1 and not isinstance(tree.fromClause[0], ast.JoinExpr)):
        return None
    ctes = {c.ctename: c for c in tree.withClause.ctes}
    removed = set()

    class Expand(Visitor):
        def visit_RangeSubselect(self, ancestors, node):
            return Skip

        def visit_SelectStmt(self, ancestors, node):
            return Skip

        def visit_RangeVar(self, ancestors, node):
            cte = ctes.get(node.relname)
            if (node.schemaname or not cte or uses[node.relname] != 1 or not node.inh
                    or cte.aliascolnames or cte.ctematerialized or node.alias and node.alias.colnames):
                return
            source = _projection(cte.ctequery)
            if not source or not source[0].schemaname and source[0].relname in ctes:
                return
            removed.add(node.relname)
            alias = node.alias or ast.Alias(aliasname=node.relname)
            return ast.RangeSubselect(lateral=False, subquery=cte.ctequery, alias=alias)

    tree.fromClause = Expand()(tree.fromClause)
    if not removed:
        return None
    remaining = tuple(c for name, c in ctes.items() if name not in removed)
    if remaining:
        tree.withClause.ctes = remaining
    else:
        tree.withClause = None
    # Apply the same column-capture and whole-row checks as a derived table.
    edit = _derived(tree, tables)
    if edit:
        edit["kind"] = "projection-join"
    return edit


def simplify(sql, nodes, *, cte_only=False):
    try:
        tree = _select(sql)
        if (not tree or tree.intoClause or tree.lockingClause or tree.withClause and tree.withClause.recursive
                or any(t.name in ("SQL_COMMENT", "C_COMMENT") for t in scan(sql))):
            return None
        tables = {tuple(n["table"]): n for n in nodes.values() if n.get("table")}
        if cte_only:
            if not tree.withClause:
                return None
            uses = _uses(tree)
            edit = _adjacent(tree, tables, uses)
            if edit:
                return edit
            return (_nested(tree) or _shared_membership(tree, tables, uses)
                    or _narrow_shared(tree, tables, uses) or _join_projections(tree, tables, uses))
        ctes = tree.withClause.ctes if tree.withClause else ()
        hidden = {c.ctename for c in ctes}
        if any(_self_filter(body, tables, hidden) for body in (tree, *(c.ctequery for c in ctes))):
            return render_edit(tree, "self-filter")
        if not tree.op and tree.fromClause and not isinstance(tree.fromClause[0], ast.RangeVar):
            return _derived(tree, tables)
    except (ValueError, KeyError, ParseError, StopIteration, RecursionError):
        pass
    return None
