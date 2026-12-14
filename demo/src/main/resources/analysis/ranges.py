"""Calendar predicates and independent count buckets. Keep general cost advice separate from verified edits."""
from collections import defaultdict
from datetime import date, timedelta
import re

from pglast import ast, enums, scan
from pglast.parser import ParseError
from pglast.stream import RawStream

from dependencies import bindings, column, conjuncts
from expressions import and_terms, render_edit, require_filter
from postgres_ast import _select
from sources import _plain


def _literal(node, cast=None):
    if (cast and isinstance(node, ast.TypeCast) and node.typeName.names[-1].sval == cast
            and tuple(n.sval for n in node.typeName.names[:-1]) in ((), ("pg_catalog",))
            and not node.typeName.typmods and not node.typeName.arrayBounds):
        node = node.arg
    if isinstance(node, ast.A_Const):
        if isinstance(node.val, ast.String):
            return node.val.sval
        if isinstance(node.val, ast.Integer):
            return node.val.ival
    return None


def _bucket(expr):
    if (isinstance(expr, ast.TypeCast) and not expr.typeName.arrayBounds
            and tuple(n.sval for n in expr.typeName.names) in (("date",), ("pg_catalog", "date"))):
        return "cast", expr.arg
    if (isinstance(expr, ast.FuncCall) and not (expr.over or expr.agg_distinct or expr.agg_filter
                                               or expr.agg_order or expr.func_variadic)):
        name = tuple(n.sval for n in expr.funcname)
        if name in (("date",), ("pg_catalog", "date")) and len(expr.args or ()) == 1:
            return "cast", expr.args[0]
        if len(expr.args or ()) == 2:
            field = str(_literal(expr.args[0], "text")).lower()
            if name in (("date_trunc",), ("pg_catalog", "date_trunc")) and field in ("day", "week", "month", "quarter", "year"):
                return field, expr.args[1]
            if name == ("pg_catalog", "extract") and field == "year":
                return "extract-year", expr.args[1]
    return None, None


def _type(table, field):
    return next(f["type"] for f in table["fields"] if f["name"] == field)


def index_kind(table, field, kind):
    plain = False
    for sql in table.get("btree", []):
        try:
            expr = _select("SELECT " + sql).targetList[0].val
        except ParseError:
            continue
        bucket, arg = _bucket(expr)
        col = arg if bucket else expr
        if isinstance(col, ast.ColumnRef) and col.fields == (ast.String(sval=field),):
            if bucket and bucket == kind:
                return "expression"
            if not bucket:
                plain = True
    return "column" if plain else "unknown"


def expensive_probe(table, fields):
    return (table.get("estimated_rows", 0) >= 10000
            and not any(index_kind(table, name, None) == "column" for name in fields))


def _calendar(condition, sources):
    if (not isinstance(condition, ast.A_Expr) or condition.kind != enums.A_Expr_Kind.AEXPR_OP
            or condition.name != (ast.String(sval="="),)):
        return
    kind, col = _bucket(condition.lexpr)
    ref = column(col, sources)
    if not ref:
        return
    table = sources[ref[0]][0]
    typ = _type(table, ref[1])
    if not re.fullmatch(r"TIMESTAMP\([0-6]\)", typ) and not (kind == "extract-year" and typ == "DATE"):
        return
    index = index_kind(table, ref[1], kind)
    if index == "expression":
        return
    value = _literal(condition.rexpr, "date" if kind == "cast" else "timestamp")
    if kind == "extract-year" and isinstance(value, int) and 1 <= value < 9999:
        start, end = date(value, 1, 1), date(value + 1, 1, 1)
    elif kind != "extract-year" and isinstance(value, str) and re.fullmatch(r"[0-9]{4}-[0-9]{2}-[0-9]{2}", value):
        start = date.fromisoformat(value)
        if kind in ("day", "cast"):
            end = start + timedelta(days=1)
        elif kind == "week" and start.weekday() == 0:
            end = start + timedelta(days=7)
        elif kind in ("month", "quarter", "year") and start.day == 1:
            step = {"month": 1, "quarter": 3, "year": 12}[kind]
            if (start.month - 1) % step:
                return
            year, month = divmod(start.month - 1 + step, 12)
            end = date(start.year + year, month + 1, 1)
        else:
            return
    else:
        return
    name = RawStream()(col)
    literal = "DATE" if typ == "DATE" else "TIMESTAMP"
    predicate = f"{name} >= {literal} '{start}' AND {name} < {literal} '{end}'"
    detail = ("Найден B-tree с этим первым полем." if index == "column"
              else "Обычный B-tree с этим первым полем не подтверждён.")
    guarded = kind in ("month", "quarter", "year")
    if guarded:
        # PostgreSQL's minimum timestamp is 4714-11-24 BC. Rounding it
        # down to month/quarter/year can raise 22008. A plain range hides it.
        original = RawStream()(condition)
        predicate = f"({predicate}) OR ({name} < TIMESTAMP '0001-01-01' AND {original})"
        detail += " Для дат до нашей эры исходное условие сохраняет возможную ошибку округления."
    return predicate, detail, guarded


def _calendar_edit(query, sql, sources, original, predicate, guarded):
    if (not sql or len(sources) != 1 or not isinstance(query.fromClause[0], ast.RangeVar)
            or query.groupClause or query.havingClause or query.sortClause or query.windowClause or query.distinctClause
            or query.limitCount or query.limitOffset or any(t.name in ("SQL_COMMENT", "C_COMMENT") for t in scan(sql))):
        return None
    table, _ = next(iter(sources.values()))
    if not table.get("builtin_predicates") or table.get("estimated_rows", 0) < 10000:
        return None
    if guarded and query.whereClause is not original:
        return None
    for target in query.targetList:
        call = target.val
        if not (isinstance(call, ast.ColumnRef) or isinstance(call, ast.FuncCall)
                and call.funcname == (ast.String(sval="count"),) and call.agg_star and not call.over and not call.agg_filter):
            return None
    terms = []
    for term in conjuncts(query.whereClause):
        if term is original:
            terms.extend(conjuncts(_select("SELECT 1 WHERE " + predicate).whereClause))
        else:
            require_filter(term, sources)
            terms.append(term)
    query.whereClause = and_terms(terms)
    return render_edit(query, "calendar-range")


def _date(node):
    value = _literal(node, "date")
    if not isinstance(value, str) or not re.fullmatch(r"[0-9]{4}-[0-9]{2}-[0-9]{2}", value):
        return None
    return date.fromisoformat(value).toordinal()


def _interval(expr, sources):
    if isinstance(expr, ast.A_Expr) and expr.kind == enums.A_Expr_Kind.AEXPR_BETWEEN:
        col = expr.lexpr
        lo, hi = map(_date, expr.rexpr)
        closed = True
    elif (isinstance(expr, ast.BoolExpr) and expr.boolop == enums.BoolExprType.AND_EXPR
          and len(expr.args) == 2):
        a, b = expr.args
        if not all(isinstance(v, ast.A_Expr) and v.kind == enums.A_Expr_Kind.AEXPR_OP for v in (a, b)):
            return None
        if a.name == (ast.String(sval="<"),) or a.name == (ast.String(sval="<="),):
            a, b = b, a
        if (a.lexpr != b.lexpr or a.name != (ast.String(sval=">="),)
                or b.name not in ((ast.String(sval="<"),), (ast.String(sval="<="),))):
            return None
        col, lo, hi = a.lexpr, _date(a.rexpr), _date(b.rexpr)
        closed = b.name[0].sval == "<="
    else:
        return None
    ref = column(col, sources)
    if not ref or lo is None or hi is None:
        return None
    typ = _type(sources[ref[0]][0], ref[1])
    if typ == "DATE" or re.fullmatch(r"TIMESTAMP\([0-6]\)", typ):
        # All endpoints are midnight. Nonempty intersections always contain a midnight.
        return ref, lo, hi if closed else hi - 1
    return None


def _overlap(intervals, emit):
    for (_, field), ranges in intervals.items():
        if len(ranges) < 2:
            continue
        import z3
        point = z3.Int("calendar_day")
        solver = z3.Solver()
        solver.set(timeout=150)
        solver.add(z3.AtLeast(*(z3.And(point >= lo, point <= hi) for _, lo, hi in ranges), 2))
        if solver.check() != z3.sat:
            continue
        witness = solver.model()[point].as_long()
        labels = [label for label, lo, hi in ranges if lo <= witness <= hi]
        emit("overlapping-buckets", "RISK", "Пересечение периодов подсчёта",
             f"При {field} = {date.fromordinal(witness)} 00:00:00 одна строка попадёт в оба счётчика "
             f"«{labels[0]}» и «{labels[1]}». Пример подобран Z3 по условиям, без чтения данных.",
             "Если периоды должны быть взаимоисключающими, используйте границы >= и <. "
             "Для накопительных показателей пересечение допустимо.", "Aggregate")
        return


def _count_predicate(call):
    if (not isinstance(call, ast.FuncCall) or call.funcname != (ast.String(sval="count"),)
            or call.over or call.agg_distinct or call.agg_order):
        return None
    if call.agg_star:
        return call.agg_filter
    if not call.agg_filter and len(call.args or ()) == 1 and isinstance(call.args[0], ast.CaseExpr):
        case = call.args[0]
        if (not case.arg and len(case.args) == 1 and _literal(case.args[0].result) is not None
                and (not case.defresult or isinstance(case.defresult, ast.A_Const) and case.defresult.isnull)):
            return case.args[0].expr
    return None


def inspect_ranges(query, nodes, emit, sql=None):
    if query.whereClause and query.fromClause:
        # A calendar condition uses only a DATE or TIMESTAMP. Unrelated
        # fixed-width text columns must not cancel subsequent diagnostics.
        sources = bindings(query, nodes, check_collation=False)
        candidates = [(term, match) for term in conjuncts(query.whereClause)
                      if (match := _calendar(term, sources))]
        for term, (predicate, detail, guarded) in candidates:
            if len(candidates) == 1:
                try:
                    replacement = _calendar_edit(query, sql, sources, term, predicate, guarded)
                    if replacement:
                        replacement["proof"] = detail
                        return replacement
                except ValueError:
                    pass
            emit("calendar-range", "COST", "Функция над датой в фильтре", detail,
                 "Сравните планы, заменив только это условие в WHERE. Верхняя граница не включается.",
                 "Filter", predicate)
        return
    if query.groupClause or query.havingClause or query.windowClause or query.distinctClause:
        return
    intervals = defaultdict(list)
    if query.fromClause:
        if len(query.fromClause) != 1 or not isinstance(query.fromClause[0], ast.RangeVar):
            return
        sources = bindings(query, nodes)
        for i, t in enumerate(query.targetList, 1):
            value = _interval(_count_predicate(t.val), sources)
            if value:
                ref, lo, hi = value
                intervals[ref].append((t.name or str(i), lo, hi))
    elif not (query.whereClause or query.sortClause or query.limitCount or query.limitOffset):
        # Only independent global counts over the same base table are interchangeable.
        parts = []
        relation = None
        for target in query.targetList:
            if (not target.name or not isinstance(target.val, ast.SubLink)
                    or target.val.subLinkType != enums.SubLinkType.EXPR_SUBLINK):
                return
            sub = target.val.subselect
            if (not _plain(sub, where=True) or not isinstance(sub.fromClause[0], ast.RangeVar)
                    or relation is not None and sub.fromClause[0] != relation):
                return
            relation = sub.fromClause[0]
            count = sub.targetList[0].val
            if (not isinstance(count, ast.FuncCall) or count.funcname != (ast.String(sval="count"),)
                    or not count.agg_star or count.agg_filter or count.over or count.agg_order):
                return
            sources = bindings(sub, nodes)
            value = _interval(sub.whereClause, sources)
            if not value:
                return
            ref, lo, hi = value
            intervals[ref].append((target.name, lo, hi))
            parts.append((target, count, sub.whereClause))
        if len(parts) >= 2 and len(intervals) == 1:
            for target, count, predicate in parts:
                count.agg_filter = predicate
                target.val = count
            query.fromClause = (relation,)
            candidate = RawStream()(query)
            if _select(candidate) == query:
                table = sources[ref[0]][0]
                note = ("Есть ведущий столбец B-tree. Отдельные поиски могут быть быстрее."
                        if index_kind(table, ref[1], None) == "column" else "Сравните стоимость одного и нескольких проходов.")
                emit("shared-count-scan", "COST", "Повторные подсчёты по одной таблице",
                     f"Подзапросов к {relation.relname} с разными периодами — {len(parts)}. {note}",
                     "Вариант с FILTER сохраняет исходные границы. Сравните планы перед заменой.", "Project", candidate)
    _overlap(intervals, emit)
