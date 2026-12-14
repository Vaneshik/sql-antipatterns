"""Preserve group membership and output multiplicity through set operations."""
from copy import deepcopy

from pglast import ast, enums, scan
from pglast.parser import ParseError
from pglast.visitors import Visitor

from dependencies import bindings, column
from expressions import inner_sources, render_edit, require_filter
from postgres_ast import _select
from projections import _label
from sources import _plain


def _union_inputs(node):
    if (node.withClause or node.sortClause or node.limitCount or node.limitOffset or node.intoClause
            or node.lockingClause or node.groupClause or node.havingClause or node.distinctClause or node.windowClause):
        raise ValueError("observable branch boundary")
    if not node.op:
        if not node.fromClause:
            raise ValueError("not a table branch")
        yield node
    elif node.op == enums.SetOperation.SETOP_UNION and node.all:
        yield from _union_inputs(node.larg)
        yield from _union_inputs(node.rarg)
    else:
        raise ValueError("multiplicities not preserved")


def _union_type(expr, sources):
    if isinstance(expr, ast.A_Const) and isinstance(expr.val, (ast.Integer, ast.String)):
        return "literal", type(expr.val)
    ref = column(expr, sources)
    if ref:
        table = sources[ref[0]][0]
        typ, modifier = table["pg_types"][ref[1]]
        if (ref[1] not in table["nondefault_collations"] and
                typ in ("int2", "int4", "int8", "date", "text", "varchar", "bpchar", "numeric")):
            return typ, modifier
    raise ValueError("branch may coerce a value")


def _origin(expr, sources):
    """Same stored column, optionally with the same bounded prefix operation."""
    prefix = None
    if isinstance(expr, ast.FuncCall):
        if (tuple(x.sval for x in expr.funcname) not in (("pg_catalog", "substring"), ("substr",), ("substring",))
                or expr.over or expr.agg_filter or expr.agg_distinct or expr.agg_order or expr.func_variadic
                or len(expr.args or ()) != 3 or not all(isinstance(v, ast.A_Const) and isinstance(v.val, ast.Integer)
                                                        for v in expr.args[1:])):
            raise ValueError("unverified function")
        start, length = (v.val.ival for v in expr.args[1:])
        if start != 1 or not 1 <= length < 2**31 - 1:
            raise ValueError("not a bounded prefix")
        prefix = length
        expr = expr.args[0]
    ref = column(expr, sources)
    if not ref:
        raise ValueError("column is not local")
    table, optional = sources[ref[0]]
    typ = _union_type(expr, sources)[0]
    text = typ in ("varchar", "text", "bpchar")
    if (optional or not table.get("builtin_predicates") or not text and
            (prefix or typ not in ("int2", "int4", "int8"))):
        raise ValueError("no guaranteed base row")
    return (table["relation_id"], ref[1], prefix, text), ref


def _intersection(node, tables, hidden):
    if (node.all or node.withClause or node.sortClause or node.limitCount or node.limitOffset
            or not _plain(node.larg, where=True) or not _plain(node.rarg)):
        return None
    left, right = node.larg, node.rarg
    table, source = left.fromClause[0], right.fromClause[0]
    if (not isinstance(table, ast.RangeVar) or not isinstance(source, ast.RangeSubselect)
            or not source.alias or source.alias.colnames or source.lateral):
        return None
    grouped = source.subquery
    if (not isinstance(grouped, ast.SelectStmt) or not grouped.groupClause or not grouped.fromClause
            or grouped.op or grouped.withClause or grouped.distinctClause or grouped.lockingClause
            or grouped.sortClause or grouped.windowClause or grouped.limitCount or grouped.limitOffset):
        return None
    for relation in (table, *grouped.fromClause):
        if not isinstance(relation, ast.RangeVar) or not relation.schemaname and relation.relname in hidden:
            return None
    key = left.targetList[0]
    label = _label(key)
    predicate = left.whereClause
    if (not label or not isinstance(predicate, ast.A_Expr) or predicate.lexpr != key.val
            or predicate.name != (ast.String(sval="="),)
            or predicate.kind not in (enums.A_Expr_Kind.AEXPR_IN, enums.A_Expr_Kind.AEXPR_OP)):
        return None
    identity, _ = _origin(key.val, bindings(left, tables, check_collation=False))
    literals = predicate.rexpr if isinstance(predicate.rexpr, tuple) else (predicate.rexpr,)
    typ = ast.String if identity[-1] else ast.Integer
    if not all(isinstance(v, ast.A_Const) and isinstance(v.val, typ) for v in literals):
        return None
    value = right.targetList[0].val
    if (not isinstance(value, ast.ColumnRef) or len(value.fields) > 2
            or not all(isinstance(f, ast.String) for f in value.fields)
            or len(value.fields) == 2 and value.fields[0].sval != source.alias.aliasname):
        return None
    matches = [t for t in grouped.targetList if _label(t) == value.fields[-1].sval]
    count = _select("SELECT count(*)").targetList[0].val
    if len(matches) != 1 or any(t is not matches[0] and t.val != count for t in grouped.targetList):
        return None
    inputs = bindings(grouped, tables, check_collation=False)
    other, ref = _origin(matches[0].val, inputs)
    group = [column(g, inputs) for g in grouped.groupClause]
    if identity != other or None in group or ref not in group:
        return None
    require_filter(grouped.whereClause, inputs)
    having = grouped.havingClause
    if having and not (isinstance(having, ast.A_Expr) and having.kind == enums.A_Expr_Kind.AEXPR_OP
                       and having.lexpr == count and len(having.name) == 1 and having.name[0].sval in (">", ">=")
                       and isinstance(having.rexpr, ast.A_Const) and isinstance(having.rexpr.val, ast.Integer)):
        return None
    # Each surviving group has a witness in the left table. Different groups
    # may share a prefix, so DISTINCT belongs *after* the original HAVING.
    right.targetList[0].name = label
    predicate.lexpr = value
    right.whereClause = predicate
    right.distinctClause = (None,)
    return right


def subset(sql, nodes):
    try:
        tree = _select(sql)
        if not tree or any(t.name in ("SQL_COMMENT", "C_COMMENT") for t in scan(sql)):
            return None
        hidden, locations = set(), []

        class Locate(Visitor):
            def visit_CommonTableExpr(self, ancestors, node):
                hidden.add(node.ctename)
                if not isinstance(node.ctequery, ast.SelectStmt):
                    raise ValueError("modifying CTE")

            def visit_SelectStmt(self, ancestors, node):
                if node.lockingClause or node.intoClause or node.withClause and node.withClause.recursive:
                    raise ValueError("not a plain read")
                if node.op == enums.SetOperation.SETOP_INTERSECT:
                    locations.append(node)

        Locate()(tree)
        if len(locations) != 1:
            return None
        tables = {tuple(n["table"]): n for n in nodes.values() if n.get("table")}
        replacement = _intersection(locations[0], tables, hidden)
        if replacement:
            class Replace(Visitor):
                def visit_SelectStmt(self, ancestors, node):
                    if node is locations[0]:
                        return replacement

            return render_edit(Replace()(tree), "intersect-subset")
    except (ValueError, KeyError, IndexError, ParseError, StopIteration, RecursionError):
        pass
    return None


def aggregate_branches(query, source, nodes):
    """A distinct literal tag inside the group key assigns each group to one UNION ALL input."""
    if (not source.alias or source.alias.colnames or source.lateral or not query.groupClause
            or query.whereClause or query.havingClause or query.distinctClause):
        return None
    branches = list(_union_inputs(source.subquery))
    labels = []
    for t in branches[0].targetList:
        if t.name:
            labels.append(t.name)
        elif isinstance(t.val, ast.ColumnRef) and isinstance(t.val.fields[-1], ast.String):
            labels.append(t.val.fields[-1].sval)
        else:
            return None
    if len(set(labels)) != len(labels):
        return None

    def index(expr):
        if (not isinstance(expr, ast.ColumnRef) or len(expr.fields) > 2
                or not all(isinstance(part, ast.String) for part in expr.fields)
                or len(expr.fields) == 2 and expr.fields[0].sval != source.alias.aliasname):
            raise ValueError("unbound set result")
        return labels.index(expr.fields[-1].sval)

    group = {index(g) for g in query.groupClause}
    projection = {index(t.val): i for i, t in enumerate(query.targetList, 1) if isinstance(t.val, ast.ColumnRef)}
    if set(projection) != group or not any(isinstance(t.val, ast.FuncCall) for t in query.targetList):
        return None
    if any(not isinstance(item.node, (ast.A_Const, ast.ColumnRef))
           or isinstance(item.node, ast.ColumnRef) and len(item.node.fields) > 1 for item in query.sortClause or ()):
        return None
    tables = {tuple(n["table"]): n for n in nodes.values() if n.get("table")}
    types, signatures = None, set()
    for branch in branches:
        sources = bindings(branch, tables, check_collation=False)
        if not all(t.get("builtin_predicates") for t, _ in sources.values()):
            return None
        for node in branch.fromClause:
            inner_sources(node, sources)
        require_filter(branch.whereClause, sources)
        values = [t.val for t in branch.targetList]
        current = [_union_type(v, sources) for v in values]
        if types is not None and current != types:
            return None
        types = current
        tags = [i for i in sorted(group) if types[i][0] == "literal"]
        if not tags or len(tags) == len(group):
            return None
        signature = tuple(values[i].val.ival if isinstance(values[i].val, ast.Integer)
                          else values[i].val.sval.rstrip(" ") for i in tags)
        if signature in signatures:
            return None
        signatures.add(signature)
        targets = deepcopy(query.targetList)
        for target in targets:
            call = target.val
            if isinstance(call, ast.ColumnRef):
                i = index(call)
                target.val = values[i]
                target.name = target.name or labels[i]
                continue
            if (not isinstance(call, ast.FuncCall) or len(call.funcname) != 1
                    or call.over or call.agg_filter or call.agg_order or call.agg_within_group or call.func_variadic):
                return None
            kind = call.funcname[0].sval
            if kind == "count" and call.agg_star:
                continue
            if kind not in ("sum", "avg", "count", "min", "max") or len(call.args or ()) != 1:
                return None
            i = index(call.args[0])
            typ, modifier = types[i]
            if typ == "literal" or kind in ("sum", "avg") and not (typ == "numeric" and modifier >= 4):
                return None
            call.args = (values[i],)
        branch.targetList = targets
        # A real grouping field ensures an empty branch emits no global count.
        branch.groupClause = tuple(ast.A_Const(isnull=False, val=ast.Integer(ival=projection[i]))
                                   for i in sorted(group) if i not in tags)
    union = source.subquery
    union.sortClause = query.sortClause
    union.limitCount, union.limitOffset, union.limitOption = query.limitCount, query.limitOffset, query.limitOption
    return render_edit(union, "branch-aggregate")
