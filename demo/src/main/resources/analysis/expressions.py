"""Typed expression guards and PostgreSQL AST builders shared by rewrite rules."""
import re

from pglast import ast, enums
from pglast.stream import IndentedStream
from pglast.visitors import Visitor

from dependencies import column, equality_domain, join_fields
from postgres_ast import _select


def order_for_source(query, alias, sources):
    # The plan gate already checked that the order determines the result.
    # Bind input fields to the preserved source before changing FROM.
    labels = []
    for target in query.targetList:
        value = target.val
        if target.name:
            labels.append(target.name)
        elif isinstance(value, ast.ColumnRef) and isinstance(value.fields[-1], ast.String):
            labels.append(value.fields[-1].sval)
        elif isinstance(value, ast.FuncCall):
            labels.append(value.funcname[-1].sval)
        elif isinstance(value, ast.CoalesceExpr):
            labels.append("coalesce")
    for item in query.sortClause or ():
        key = item.node
        if item.sortby_dir == enums.SortByDir.SORTBY_USING:
            return False
        if isinstance(key, ast.A_Const) and isinstance(key.val, ast.Integer):
            if not 1 <= key.val.ival <= len(query.targetList):
                return False
        elif isinstance(key, ast.ColumnRef):
            if len(key.fields) == 1 and isinstance(key.fields[0], ast.String):
                # PostgreSQL looks for a standalone output label before input names.
                name = key.fields[0].sval
                if labels.count(name) > 1:
                    return False
                if name in labels:
                    continue
            ref = column(key, sources)
            if not ref or ref[0] != alias:
                return False
            key.fields = column_parts(*ref)
        else:
            ordinal = next((i for i, t in enumerate(query.targetList, 1) if t.val == key), None)
            if not ordinal:
                return False
            item.node = ast.A_Const(isnull=False, val=ast.Integer(ival=ordinal))
    return True


def inner_sources(source, sources, edges=None):
    if isinstance(source, ast.RangeVar):
        return {source.alias.aliasname if source.alias else source.relname: source}
    if not isinstance(source, ast.JoinExpr) or source.jointype != enums.JoinType.JOIN_INNER:
        raise ValueError("non-inner source")
    left = inner_sources(source.larg, sources, edges)
    right = inner_sources(source.rarg, sources, edges)
    fields = join_fields(source.quals, sources)
    if not fields or not fields.keys() & left or not fields.keys() & right:
        raise ValueError("join without a total link")
    if edges is not None:
        a, b = fields
        edges[a][b] = source.quals
        edges[b][a] = source.quals
    return left | right


def column_type(ref, sources):
    if not ref:
        raise ValueError("unbound field")
    return next(f["type"] for f in sources[ref[0]][0]["fields"] if f["name"] == ref[1]).split("(")[0]


def predicate_fields(expr, sources):
    """Only total, deterministic tests. Return the fields on which truth depends."""
    if expr is None:
        return set()
    if isinstance(expr, ast.BoolExpr):
        return set().union(*(predicate_fields(x, sources) for x in expr.args))
    if isinstance(expr, ast.ColumnRef):
        ref = column(expr, sources)
        if column_type(ref, sources) == "BOOLEAN":
            return {ref}
    if isinstance(expr, ast.NullTest) and not expr.argisrow:
        ref = column(expr.arg, sources)
        if column_type(ref, sources) != "OTHER":
            return {ref}
    if isinstance(expr, ast.A_Expr) and expr.kind in (enums.A_Expr_Kind.AEXPR_LIKE, enums.A_Expr_Kind.AEXPR_ILIKE):
        require_total(expr, sources, {})
        ref = column(expr.lexpr, sources)
        if ref:
            return {ref}
    if isinstance(expr, ast.A_Expr) and (
            expr.kind in (enums.A_Expr_Kind.AEXPR_BETWEEN, enums.A_Expr_Kind.AEXPR_IN)
            or expr.kind == enums.A_Expr_Kind.AEXPR_OP and len(expr.name) == 1
            and expr.name[0].sval in ("=", "<>", "<", ">", "<=", ">=")):
        ref = column(expr.lexpr, sources)
        typ = column_type(ref, sources)
        bounds = expr.rexpr if isinstance(expr.rexpr, tuple) else (expr.rexpr,)
        if typ in ("DATE", "TIMESTAMP"):
            from ranges import _date

            if all(_date(x) is not None for x in bounds):
                return {ref}
        if not all(isinstance(x, ast.A_Const) for x in bounds):
            raise ValueError("non-literal filter")
        if (typ in ("SMALLINT", "INTEGER", "BIGINT", "DECIMAL", "REAL", "DOUBLE")
                and all(isinstance(x.val, ast.Integer) for x in bounds)):
            return {ref}
        if all(isinstance(x.val, ast.String) for x in bounds):
            if equality_domain(ref, sources) == "text":
                return {ref}
            if typ in ("SMALLINT", "INTEGER", "BIGINT"):
                limit = 1 << {"SMALLINT": 15, "INTEGER": 31, "BIGINT": 63}[typ]
                if all(re.fullmatch(r"[+-]?[0-9]{1,19}", x.val.sval)
                       and -limit <= int(x.val.sval) < limit for x in bounds):
                    return {ref}
    raise ValueError("non-total or unmodelled filter")


def orders_projection(order, targets):
    if not order:
        return True
    names = [target.name or target.val.fields[-1].sval for target in targets]
    covered = set()
    for item in order:
        key = item.node
        if isinstance(key, ast.A_Const) and isinstance(key.val, ast.Integer):
            covered.add(key.val.ival - 1)
        elif isinstance(key, ast.ColumnRef) and len(key.fields) == 1 and isinstance(key.fields[0], ast.String):
            name = key.fields[0].sval
            if names.count(name) != 1:
                return False
            covered.add(names.index(name))
        else:
            return False
    return covered == set(range(len(names)))


def column_parts(alias, name):
    return ast.String(sval=alias), ast.String(sval=name)


def qualify(expr, sources, rename=None):
    class Qualify(Visitor):
        def visit_ColumnRef(self, ancestors, node):
            ref = column(node, sources)
            if ref is None:
                raise ValueError("unknown field")
            node.fields = column_parts(rename[ref[0]] if rename is not None else ref[0], ref[1])

    if expr:
        Qualify()(expr)


def render_edit(query, rule):
    edited = IndentedStream(compact_lists_margin=100)(query)
    if _select(edited) == query:
        return dict(sql=edited, kind=rule, tables=[])
    return None


def and_terms(terms):
    if len(terms) == 1:
        return terms[0]
    return ast.BoolExpr(boolop=enums.BoolExprType.AND_EXPR, args=tuple(terms))


def operand_domain(expr, local, outer):
    if isinstance(expr, ast.A_Const):
        if isinstance(expr.val, ast.Integer):
            return "integer"
        if isinstance(expr.val, ast.String):
            return "text"
    if (isinstance(expr, ast.A_Expr) and expr.kind == enums.A_Expr_Kind.AEXPR_OP
            and expr.name == (ast.String(sval="+"),) and all(isinstance(v, ast.A_Const)
            and isinstance(v.val, ast.Integer) for v in (expr.lexpr, expr.rexpr))
            and -2**31 <= expr.lexpr.val.ival + expr.rexpr.val.ival < 2**31):
        return "integer"
    for scope in (local, outer):
        ref = column(expr, scope)
        if ref:
            table = scope[ref[0]][0]
            typ = next(f["type"] for f in table["fields"] if f["name"] == ref[1]).split("(")[0]
            if typ in ("SMALLINT", "INTEGER", "BIGINT"):
                return "integer"
            if typ in ("VARCHAR", "CHAR") and ref[1] not in table.get("nondefault_collations", ()):
                return "text"
            break
    raise ValueError("unverified operand")


def require_total(expr, local, outer):
    if expr is None:
        return
    if isinstance(expr, ast.BoolExpr):
        for arg in expr.args:
            require_total(arg, local, outer)
        return
    if isinstance(expr, ast.NullTest) and not expr.argisrow:
        operand_domain(expr.arg, local, outer)
        return
    if isinstance(expr, ast.A_Expr):
        if (expr.kind in (enums.A_Expr_Kind.AEXPR_LIKE, enums.A_Expr_Kind.AEXPR_ILIKE)
                and isinstance(expr.rexpr, ast.A_Const) and isinstance(expr.rexpr.val, ast.String)
                and "\\" not in expr.rexpr.val.sval and operand_domain(expr.lexpr, local, outer) == "text"):
            return
        if (expr.kind == enums.A_Expr_Kind.AEXPR_OP and len(expr.name) == 1
                and expr.name[0].sval in ("=", "<>", "<", ">", "<=", ">=")
                and operand_domain(expr.lexpr, local, outer) == operand_domain(expr.rexpr, local, outer)):
            return
        if expr.kind in (enums.A_Expr_Kind.AEXPR_BETWEEN, enums.A_Expr_Kind.AEXPR_IN):
            domain = operand_domain(expr.lexpr, local, outer)
            if all(operand_domain(arg, local, outer) == domain for arg in expr.rexpr):
                return
    raise ValueError("short-circuit could mask an error")


def require_filter(term, sources):
    try:
        predicate_fields(term, sources)
    except ValueError:
        require_total(term, sources, {})
