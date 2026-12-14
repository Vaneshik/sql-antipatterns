"""Factor total predicates without assuming that FALSE and UNKNOWN are interchangeable."""
import re

from pglast import ast, enums, scan
from pglast.parser import ParseError

from before_join import bounded_number
from dependencies import bindings, column, conjuncts, equality_domain
from expressions import and_terms, column_type, operand_domain, render_edit, require_total
from postgres_ast import _select


def _total(expr, sources):
    if isinstance(expr, ast.BoolExpr):
        for arg in expr.args:
            _total(arg, sources)
        return
    if isinstance(expr, ast.A_Expr):
        ref = column(expr.lexpr, sources)
        if ref and column_type(ref, sources) == "DECIMAL" and (
                expr.kind == enums.A_Expr_Kind.AEXPR_BETWEEN
                or expr.kind == enums.A_Expr_Kind.AEXPR_OP and len(expr.name) == 1
                and expr.name[0].sval in ("=", "<>", "<=", ">=", "<", ">")):
            values = expr.rexpr if isinstance(expr.rexpr, tuple) else (expr.rexpr,)
            for value in values:
                if (isinstance(value, ast.A_Const) and isinstance(value.val, ast.Float)
                        and re.fullmatch(r"-?\d{1,15}\.\d{1,12}", value.val.fval)):
                    continue
                if operand_domain(value, {}, {}) != "integer":
                    raise ValueError("unverified decimal comparison")
            return
    require_total(expr, sources, {})


def _literal_list(terms, sources):
    left, values = None, []
    for term in terms:
        if (not isinstance(term, ast.A_Expr) or term.kind != enums.A_Expr_Kind.AEXPR_OP
                or term.name != (ast.String(sval="="),) or not isinstance(term.rexpr, ast.A_Const)):
            return None
        ref = column(term.lexpr, sources)
        if not ref or left and ref != column(left, sources):
            return None
        domain = equality_domain(ref, sources)
        if (domain == "text" and isinstance(term.rexpr.val, ast.String)
                or domain == "integer" and isinstance(term.rexpr.val, ast.Integer)):
            left = term.lexpr
            values.append(term.rexpr)
        else:
            return None
    return ast.A_Expr(kind=enums.A_Expr_Kind.AEXPR_IN, name=(ast.String(sval="="),),
                      lexpr=left, rexpr=tuple(values))


def _factor(expr, sources, edits):
    if (isinstance(expr, ast.A_Expr) and expr.kind == enums.A_Expr_Kind.AEXPR_LIKE
            and isinstance(expr.rexpr, ast.A_Const) and isinstance(expr.rexpr.val, ast.String)
            and not set(expr.rexpr.val.sval).intersection("%_\\")
            and expr.name[0].sval in ("~~", "!~~")):
        ref = column(expr.lexpr, sources)
        if (ref and equality_domain(ref, sources) == "text"
                and sources[ref[0]][0]["pg_types"][ref[1]][0] in ("text", "varchar")):
            edits.append("literal-like")
            expr.kind = enums.A_Expr_Kind.AEXPR_OP
            expr.name = (ast.String(sval="=" if expr.name[0].sval == "~~" else "<>"),)
        return expr
    if not isinstance(expr, ast.BoolExpr):
        return expr
    children = tuple(_factor(e, sources, edits) for e in expr.args)
    if expr.boolop != enums.BoolExprType.OR_EXPR:
        expr.args = children
        return expr
    branches = [list(conjuncts(c)) for c in children]
    shared = [t for t in branches[0] if all(t in other for other in branches[1:])]
    if not shared:
        listed = _literal_list(children, sources)
        if listed:
            edits.append("literal-list")
            return listed
        expr.args = children
        return expr
    edits.append("common-filter")
    parts = [[t for t in terms if t not in shared] for terms in branches]
    if not all(parts):
        # A OR (A AND B) = A, also for A = UNKNOWN.
        return and_terms(shared)
    terms = tuple(and_terms(p) for p in parts)
    remaining = _literal_list(terms, sources) or ast.BoolExpr(boolop=expr.boolop, args=terms)
    return and_terms([*shared, remaining])


def _output(value, sources):
    if isinstance(value, ast.ColumnRef):
        return isinstance(value.fields[-1], ast.A_Star) or column(value, sources) is not None
    if (not isinstance(value, ast.FuncCall) or len(value.funcname) != 1 or value.agg_distinct
            or value.over or value.agg_filter or value.agg_order or value.func_variadic or value.agg_within_group):
        return False
    kind = value.funcname[0].sval
    if value.agg_star:
        return kind == "count"
    if len(value.args or ()) != 1:
        return False
    arg = value.args[0]
    if kind in ("min", "max", "count"):
        return column(arg, sources) is not None
    return kind in ("sum", "avg") and any(bounded_number(arg, sources, a) == "DECIMAL" for a in sources)


def simplify(sql, nodes):
    try:
        query = _select(sql)
        if (not query or query.withClause or query.op or query.intoClause or query.lockingClause
                or not query.fromClause or query.limitCount or query.limitOffset or query.havingClause
                or query.windowClause or query.distinctClause and query.distinctClause != (None,)
                or not isinstance(query.whereClause, (ast.BoolExpr, ast.A_Expr))):
            return None
        tables = {tuple(n["table"]): n for n in nodes.values() if n.get("table")}
        sources = bindings(query, tables, check_collation=False)
        if (not all(t.get("builtin_predicates") for t, _ in sources.values())
                or not all(_output(t.val, sources) for t in query.targetList)
                or any(not column(g, sources) for g in query.groupClause or ())
                or any(t.name in ("SQL_COMMENT", "C_COMMENT") for t in scan(sql))):
            return None
        _total(query.whereClause, sources)
        edits = []
        query.whereClause = _factor(query.whereClause, sources, edits)
        if edits:
            return render_edit(query, "common-filter" if "common-filter" in edits else edits[-1])
    except (ValueError, KeyError, IndexError, ParseError, StopIteration, RecursionError):
        pass
    return None
