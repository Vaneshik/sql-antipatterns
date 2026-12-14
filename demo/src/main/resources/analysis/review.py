"""Diagnostics, cost hypotheses and guarded SQL edits for a single PostgreSQL query block."""
from decimal import Decimal, InvalidOperation
import operator

from pglast import ast, enums, scan
from pglast.parser import ParseError
from pglast.stream import RawStream
from pglast.visitors import Skip, Visitor

from dependencies import Dependencies, bindings, column, conjuncts, covers_key, join_fields
from expressions import column_type
from postgres_ast import _select
from sources import _plain, repeated_filter


def _alias(table):
    return table.alias.aliasname if table.alias else table.relname


def _fanout(query, nodes, emit):
    """Recognize independent, non-unique branches grouped at the parent's grain."""
    if len(query.fromClause or ()) != 1 or not query.groupClause:
        return
    root = query.fromClause[0]
    branches = []
    while isinstance(root, ast.JoinExpr):
        if (root.jointype not in (enums.JoinType.JOIN_LEFT, enums.JoinType.JOIN_INNER)
                or not isinstance(root.rarg, ast.RangeVar)):
            return
        branches.append(root)
        root = root.larg
    if len(branches) < 2 or not isinstance(root, ast.RangeVar):
        return
    sources = bindings(query, nodes)
    parent = _alias(root)
    group = [column(g, sources) for g in query.groupClause]
    if None in group or any(alias != parent for alias, _ in group):
        return
    if not covers_key(sources[parent][0], {field for _, field in group}, set()):
        return
    if query.whereClause:
        class ParentFilter(Visitor):
            def visit_ColumnRef(self, ancestors, node):
                ref = column(node, sources)
                if not ref or ref[0] != parent:
                    raise ValueError("filter constrains details")

            def visit_SubLink(self, ancestors, node):
                raise ValueError("nested predicate")

        ParentFilter()(query.whereClause)
    many = []
    for join in reversed(branches):
        child = _alias(join.rarg)
        keys = join_fields(join.quals, sources)
        if not keys or set(keys) != {parent, child}:
            return
        if not covers_key(sources[child][0], keys[child], keys[child]):
            many.append(child)
    if len(many) < 2:
        return
    for target in query.targetList:
        call = target.val
        if (not isinstance(call, ast.FuncCall) or len(call.funcname) != 1
                or call.funcname[0].sval not in ("sum", "count") or call.agg_distinct
                or call.over or call.agg_filter or len(call.args or ()) != 1):
            continue
        ref = column(call.args[0], sources)
        if ref and ref[0] in many:
            other = next(alias for alias in many if alias != ref[0])
            emit("join-fanout", "RISK", "Размножение строк перед агрегацией",
                 f"Для одного ключа {parent} две строки {ref[0]} и три строки {other} дают 2 × 3 = 6 сочетаний. "
                 f"Каждое значение {ref[0]}.{ref[1]} попадёт в {call.funcname[0].sval.upper()} трижды.",
                 "Если вы считаете независимые показатели, сначала сгруппируйте каждую детализацию по ключу родителя. "
                 "Для подсчёта самих сочетаний исходный запрос допустим.", "Aggregate")
            return


def _missing_group(query, emit):
    """A join back on MAX/MIN alone does not identify the group it came from."""
    if len(query.fromClause or ()) != 1 or query.whereClause:
        return
    join = query.fromClause[0]
    if (not isinstance(join, ast.JoinExpr) or join.jointype != enums.JoinType.JOIN_INNER
            or not isinstance(join.rarg, ast.RangeSubselect) or not join.rarg.alias
            or join.rarg.alias.colnames or join.rarg.lateral):
        return
    on = join.quals
    if (not isinstance(on, ast.A_Expr) or on.kind != enums.A_Expr_Kind.AEXPR_OP
            or on.name != (ast.String(sval="="),)):
        return
    alias = join.rarg.alias.aliasname
    sub = join.rarg.subquery
    if (not isinstance(sub, ast.SelectStmt) or not sub.groupClause or sub.limitCount or sub.havingClause
            or not all(isinstance(g, ast.ColumnRef) for g in sub.groupClause)):
        return
    for expr, other in ((on.lexpr, on.rexpr), (on.rexpr, on.lexpr)):
        if not all(isinstance(c, ast.ColumnRef) and len(c.fields) == 2
                   and all(isinstance(x, ast.String) for x in c.fields) for c in (expr, other)):
            continue
        if expr.fields[0].sval != alias or other.fields[0].sval == alias:
            continue
        for field in sub.targetList:
            call = field.val
            if (field.name == expr.fields[1].sval and isinstance(call, ast.FuncCall)
                    and len(call.funcname) == 1 and call.funcname[0].sval in ("min", "max")
                    and not call.over and len(call.args or ()) == 1 and isinstance(call.args[0], ast.ColumnRef)
                    and call.args[0].fields[-1] == other.fields[-1] and call.args[0] not in sub.groupClause):
                group = ", ".join(RawStream()(g) for g in sub.groupClause)
                emit("missing-group-key", "RISK", "Соединение только по экстремуму",
                     f"Подзапрос группирует по {group}, но ON проверяет только {RawStream()(expr)}. "
                     "Если максимум или минимум совпадёт в двух группах, возможна подстановка чужой строки.",
                     "Для поиска записи в своей группе свяжите также ключи группировки. "
                     "Задайте правило выбора при равных значениях.", "Join")
                return


def _scalar_risk(sub, tables):
    """A scalar subquery can return no rows, but never a second row."""
    if (sub.op or sub.withClause or sub.distinctClause or sub.limitCount or sub.limitOffset
            or sub.windowClause or not sub.fromClause or len(sub.targetList or ()) != 1):
        return None
    sources = bindings(sub, tables, check_collation=False)

    class Local(Visitor):
        def visit_ColumnRef(self, ancestors, node):
            if not column(node, sources):
                raise ValueError("unresolved or correlated field")

        def visit_SubLink(self, ancestors, node):
            raise ValueError("another subquery can constrain the result")

    Local()(sub)
    facts = Dependencies(sub, sources)
    fixed, singleton = facts.closure(set(), sub.havingClause)
    if singleton:
        return None
    if sub.groupClause:
        keys = {column(key, sources) for key in sub.groupClause}
        if None not in keys and not keys <= fixed:
            return "GROUP BY может вернуть по строке для нескольких групп."
        return None
    ref = column(sub.targetList[0].val, sources)
    if not ref or sub.havingClause:
        return None
    if len(sources) == 1 and sources[ref[0]][0].get("builtin_predicates"):
        from materialized import _bounds

        interval = _bounds(sub.whereClause)
        if (interval and column(interval[0], sources) == ref and interval[1] < interval[2]
                and column_type(ref, sources) in ("INTEGER", "BIGINT")):
            return "Диапазон допускает несколько значений, а запрос ожидает одно."
    for term in conjuncts(sub.whereClause):
        if (isinstance(term, ast.A_Expr) and term.kind in (enums.A_Expr_Kind.AEXPR_LIKE, enums.A_Expr_Kind.AEXPR_ILIKE)
                and isinstance(term.rexpr, ast.A_Const) and isinstance(term.rexpr.val, ast.String)
                and any(c in term.rexpr.val.sval for c in ("%", "_")) and "\\" not in term.rexpr.val.sval):
            return "Шаблону могут соответствовать несколько строк, а уникальный ключ не зафиксирован."
    join = sub.fromClause[0]
    if len(sources) == 2 and isinstance(join, ast.JoinExpr) and join.jointype == enums.JoinType.JOIN_INNER:
        keys = join_fields(join.quals, sources)
        for owner, names in (keys or {}).items():
            # A projected join key has the same value on both sides. Either
            # side can contribute multiple occurrences of that value.
            if owner == ref[0] and ref[1] not in names:
                continue
            fields = names | {name for alias, name in fixed if alias == owner}
            required = {name for alias, name in facts.required if alias == owner}
            if not covers_key(sources[owner][0], fields, required):
                return "JOIN может повторить выбранное значение. Даже две одинаковые строки недопустимы."
    return None


def _scalar_cardinality(query, tables, emit):
    class Scalars(Visitor):
        reason = None

        def visit_SubLink(self, ancestors, node):
            if not self.reason and node.subLinkType == enums.SubLinkType.EXPR_SUBLINK:
                try:
                    self.reason = _scalar_risk(node.subselect, tables)
                except (ValueError, KeyError, StopIteration):
                    pass
            return Skip

    for scope, part in (("Project", query.targetList), ("Filter", query.whereClause)):
        if part:
            check = Scalars()
            check(part)
            if check.reason:
                emit("scalar-cardinality", "RISK", "Подзапрос на месте одного значения",
                     check.reason + " При второй строке PostgreSQL вернёт ошибку 21000.",
                     "Проверьте ключ отбора. Если нужны все совпадения, уточните условие через IN или EXISTS.", scope)
                return


def _lookup(query, nodes, emit):
    if (len(query.fromClause or ()) != 1 or not isinstance(query.fromClause[0], ast.RangeVar)
            or query.whereClause or query.groupClause or query.havingClause or query.sortClause
            or query.distinctClause or query.limitCount or query.limitOffset or query.windowClause):
        return None
    lookups = [t for t in query.targetList if isinstance(t.val, ast.SubLink)]
    if len(lookups) < 2:
        return None
    left = query.fromClause[0]
    outer = bindings(query, nodes)
    parent = _alias(left)
    fields = []
    right = predicate = None
    for t in query.targetList:
        if isinstance(t.val, ast.ColumnRef):
            # A bare * would expose new columns; a bare name might become ambiguous.
            if len(t.val.fields) != 2 or t.val.fields[0].sval != parent:
                return None
            continue
        if not isinstance(t.val, ast.SubLink) or t.val.subLinkType != enums.SubLinkType.EXPR_SUBLINK or not t.name:
            return None
        sub = t.val.subselect
        if not _plain(sub, where=True) or not isinstance(sub.fromClause[0], ast.RangeVar):
            return None
        table = sub.fromClause[0]
        if right is not None and (table != right or sub.whereClause != predicate):
            return None
        right, predicate = table, sub.whereClause
        alias = _alias(right)
        if alias == parent or table.relname == left.relname:
            return None
        local = bindings(sub, nodes)
        field = column(sub.targetList[0].val, local)
        if not field:
            return None
        fields.append((t, field[1]))
    keys = join_fields(predicate, {**outer, **local})
    if not keys:
        return None
    if not covers_key(local[alias][0], keys[alias], keys[alias]):
        names = ", ".join(f"{alias}.{name}" for name in sorted(keys[alias]))
        emit("lookup-many", "RISK", "Скалярный поиск без гарантии уникальности",
             f"Для полей {names} не подтверждено ограничение уникальности. "
             "Два совпадения вызовут ошибку скалярного подзапроса, а JOIN размножит строку.",
             "Проверьте ключ поиска и ожидаемое число совпадений.", "Project")
        return None
    for target, name in fields:
        target.val = ast.ColumnRef(fields=(ast.String(sval=alias), ast.String(sval=name)))
    query.fromClause = (ast.JoinExpr(jointype=enums.JoinType.JOIN_LEFT, isNatural=False,
                                     larg=left, rarg=right, quals=predicate, rtindex=0),)
    edited = RawStream()(query)
    if _select(edited) == query:
        return dict(kind="scalar-lookup", sql=edited, tables=[])
    return None


def _literal_integer(node):
    """Evaluate only closed int4 arithmetic, checking each intermediate value."""
    if isinstance(node, ast.A_Const) and isinstance(node.val, ast.Integer):
        return node.val.ival
    if (not isinstance(node, ast.A_Expr) or node.kind != enums.A_Expr_Kind.AEXPR_OP
            or len(node.name) != 1 or node.name[0].sval not in ("+", "-", "*", "/", "%")):
        return None
    a, b = _literal_integer(node.lexpr), _literal_integer(node.rexpr)
    if a is None or b is None:
        return None
    op = node.name[0].sval
    if op in ("/", "%"):
        # PostgreSQL truncates integer division towards zero.
        quotient = abs(a) // abs(b) * (-1 if (a < 0) != (b < 0) else 1)
        value = quotient if op == "/" else a - quotient * b
    else:
        value = a + b if op == "+" else a - b if op == "-" else a * b
    if not -(2**31) <= value < 2**31:
        raise OverflowError
    return value


def _zero_guard(term, sources):
    """Direct comparisons which are false at zero, including reversed operands."""
    def number(node):
        if isinstance(node, ast.A_Const):
            if isinstance(node.val, ast.Integer):
                return node.val.ival
            if isinstance(node.val, ast.Float):
                try:
                    return Decimal(node.val.fval)
                except InvalidOperation:
                    return None
        return None

    if isinstance(term, ast.NullTest) and term.nulltesttype == enums.NullTestType.IS_NULL:
        return column(term.arg, sources)
    if not isinstance(term, ast.A_Expr):
        return None
    if term.kind == enums.A_Expr_Kind.AEXPR_BETWEEN:
        low, high = map(number, term.rexpr)
        if low is not None and high is not None and not low <= 0 <= high:
            return column(term.lexpr, sources)
    if term.kind != enums.A_Expr_Kind.AEXPR_OP or len(term.name) != 1:
        return None
    op = {"=": operator.eq, "<>": operator.ne, ">": operator.gt, ">=": operator.ge,
          "<": operator.lt, "<=": operator.le}.get(term.name[0].sval)
    if op:
        left, right = number(term.lexpr), number(term.rexpr)
        if right is not None and not op(0, right):
            return column(term.lexpr, sources)
        if left is not None and not op(left, 0):
            return column(term.rexpr, sources)
    return None


def _zero_divisor(query, nodes, emit):
    """Report unguarded column denominators, never invent a value for division by zero."""
    try:
        sources = bindings(query, nodes, check_collation=False)
    except ValueError:
        return
    if not all(table.get("builtin_division") and table.get("builtin_predicates") for table, _ in sources.values()):
        return
    guarded, candidates = set(), {}

    class Divisors(Visitor):
        def visit_CaseExpr(self, ancestors, node):
            return Skip

        visit_CoalesceExpr = visit_SubLink = visit_BoolExpr = visit_CaseExpr

        def visit_FuncCall(self, ancestors, node):
            if node.agg_filter:
                return Skip

        def visit_A_Expr(self, ancestors, node):
            if (node.kind != enums.A_Expr_Kind.AEXPR_OP or node.name != (ast.String(sval="/"),)
                    or isinstance(node.lexpr, ast.A_Const) and node.lexpr.isnull):
                return
            denom = node.rexpr
            if (isinstance(denom, ast.A_Expr) and denom.kind == enums.A_Expr_Kind.AEXPR_OP
                    and denom.name == (ast.String(sval="*"),) and denom.lexpr == denom.rexpr):
                denom = denom.lexpr
            ref = column(denom, sources)
            if ref and column_type(ref, sources) in ("SMALLINT", "INTEGER", "BIGINT", "DECIMAL", "REAL", "DOUBLE"):
                candidates.setdefault(ref, self.scope)

    inspect = Divisors()
    inspect.scope = "Filter"
    for term in conjuncts(query.whereClause):
        inspect(term)
        guarded.add(_zero_guard(term, sources))
    for scope, expr in (("Project", query.targetList), ("Sort", query.sortClause)):
        if expr:
            inspect.scope = scope
            inspect(expr)
    for alias in {ref[0] for ref in candidates}:
        table, _ = sources[alias]
        for expression in table.get("numeric_checks", ()):
            try:
                check = _select("SELECT 1 WHERE " + expression)
                if check:
                    guarded.update(_zero_guard(term, {alias: sources[alias]}) for term in conjuncts(check.whereClause))
            except ParseError:
                continue
    for ref, scope in candidates.items():
        if ref in guarded:
            continue
        if scope == "Filter":
            emit("zero-divisor", "RISK", "Деление в фильтре без проверки нуля",
                 f"Если {ref[0]}.{ref[1]} равно нулю, при числителе, отличном от NULL, возможна ошибка 22012.",
                 "Проверьте ограничения данных. Если ноль должен давать NULL, используйте NULLIF(делитель, 0).",
                 "Filter")
        elif ref[1] in sources[ref[0]][0].get("sampled_zero", ()):
            # A sample is evidence of a risk, never a proof that a particular
            # row survives WHERE, a join or the current snapshot.
            filtered = len(sources) > 1 or query.whereClause or query.havingClause or query.limitCount or query.limitOffset
            emit("sampled-zero-divisor", "FINDING" if filtered else "RISK", "Ноль в статистике делителя",
                 f"В статистике поля {ref[0]}.{ref[1]} встречается ноль. Если такая строка попадёт в вычисление "
                 "и числитель не равен NULL, возможна ошибка 22012.",
                 "Проверьте актуальные данные и ожидаемый результат при делении на ноль.", scope)


def _execution_risks(query, emit):
    class Constants(Visitor):
        def visit_CaseExpr(self, ancestors, node):
            return Skip

        def visit_CoalesceExpr(self, ancestors, node):
            return Skip

        def visit_SubLink(self, ancestors, node):
            return Skip

        def visit_A_Expr(self, ancestors, node):
            if _literal_integer(node) is not None:
                return Skip

    try:
        for expr in (query.whereClause, query.havingClause, query.targetList):
            if expr:
                Constants()(expr)
    except ZeroDivisionError:
        emit("constant-zero-divisor", "RISK", "Нулевой делитель в константном выражении",
             "Встроенная целочисленная операция PostgreSQL при вычислении даст ошибку 22012.",
             "Проверьте формулу делителя и ожидаемый результат при нуле.", "Filter")
    except OverflowError:
        emit("constant-overflow", "RISK", "Переполнение целого в константном выражении",
             "Промежуточный результат выходит за границы integer. В PostgreSQL возможна ошибка 22003.",
             "Проверьте тип операндов до вычисления выражения.", "Filter")
    if query.whereClause or len(query.fromClause or ()) != 1:
        return
    join = query.fromClause[0]
    if (not isinstance(join, ast.JoinExpr) or join.jointype != enums.JoinType.JOIN_FULL
            or not isinstance(join.larg, ast.RangeVar) or not isinstance(join.rarg, ast.RangeVar)):
        return
    on = join.quals
    if (isinstance(on, ast.A_Expr) and on.kind == enums.A_Expr_Kind.AEXPR_NOT_DISTINCT
            or isinstance(on, ast.BoolExpr) and on.boolop == enums.BoolExprType.OR_EXPR
            and any(isinstance(t, ast.NullTest) for t in on.args)):
        emit("full-join-condition", "RISK", "Условие FULL JOIN может не поддерживаться",
             "В PostgreSQL 17 для FULL JOIN обычно нужно обязательное условие, пригодное "
             "для хеширования или слияния. План Calcite сам по себе этого не гарантирует.",
             "Проверьте соединение в PostgreSQL. Замена на обычное равенство изменит поведение NULL.", "Join")


def _count_both_branches(query, emit):
    class Counts(Visitor):
        found = False

        def visit_SubLink(self, ancestors, node):
            return Skip

        def visit_FuncCall(self, ancestors, call):
            if (call.funcname != (ast.String(sval="count"),) or call.agg_distinct
                    or call.agg_filter or call.over or len(call.args or ()) != 1):
                return
            case = call.args[0]
            if (isinstance(case, ast.CaseExpr) and len(case.args) == 1
                    and all(isinstance(v, ast.A_Const) and isinstance(v.val, ast.Integer)
                            for v in (case.args[0].result, case.defresult))):
                self.found = True

    counts = Counts()
    counts(query.targetList)
    if counts.found:
        emit("count-case-both", "FINDING", "COUNT учитывает обе ветви CASE",
             "Обе ветви возвращают числа. Даже ноль отличается от NULL и увеличивает счётчик.",
             "Для подсчёта только подходящих строк используйте COUNT(*) FILTER (WHERE условие).", "Aggregate")


def review(sql, analysis):
    findings = []
    nodes = analysis["nodes"]
    root = nodes[str(analysis["root"])]

    def emit(rule, category, title, explanation, recommendation, scope, alternative=None):
        node = root
        while not node["kind"].endswith(scope) and len(node["inputs"]) == 1:
            node = nodes[str(node["inputs"][0])]
        findings.append(dict(ruleId=rule, category=category, title=title, explanation=explanation,
                             recommendation=recommendation, alternativeSql=alternative,
                             nodeId=node["id"] if node["kind"].endswith(scope) else root["id"]))

    try:
        query = _select(sql)
        if not query or query.intoClause or query.lockingClause:
            return [], None
        if query.op:
            from set_ops import simplify

            return [], simplify(sql, query, nodes)
        if not query.targetList:
            return [], None
        _execution_risks(query, emit)
        if query.distinctClause and query.distinctClause != (None,):
            from distinct_on import inspect

            inspect(sql, nodes, emit)
            return findings, None
        # Identical scalar lookups can have distinct scan IDs. Never conflate
        # scans of two schemas or change the DAG passed to the symbolic solver.
        unique = {tuple(n["table"]): n for n in nodes.values() if n.get("table")}
        from ranges import inspect_ranges

        if query.withClause:
            # Only inspect independent CTEs. A reference to an earlier CTE
            # must never borrow a same-named table's metadata.
            if not query.withClause.recursive:
                names = {c.ctename for c in query.withClause.ctes}
                for cte in query.withClause.ctes:
                    body = cte.ctequery
                    if (isinstance(body, ast.SelectStmt) and not body.withClause and body.whereClause
                            and len(body.fromClause or ()) == 1 and isinstance(body.fromClause[0], ast.RangeVar)
                            and body.fromClause[0].relname not in names):
                        inspect_ranges(body, unique, emit)
            return findings, None
        _missing_group(query, emit)
        _fanout(query, unique, emit)
        _count_both_branches(query, emit)
        if any(node.get("scalars") for node in nodes.values()):
            _scalar_cardinality(query, unique, emit)
        if "/" in sql and query.fromClause:
            _zero_divisor(query, unique, emit)
        if not findings and (edit := repeated_filter(sql, query, unique, emit)):
            return findings, edit
        if any(isinstance(t.val, ast.SubLink) for t in query.targetList):
            if not any(t.name in ("SQL_COMMENT", "C_COMMENT") for t in scan(sql)):
                edit = _lookup(query, unique, emit)
                if edit:
                    return findings, edit
        calendar = inspect_ranges(query, unique, emit, sql)
        if calendar:
            return findings, calendar
        if query.whereClause:
            from set_ops import anti_membership

            edit = anti_membership(sql, query, unique, emit)
            if edit:
                return findings, edit
        if query.distinctClause or query.groupClause:
            from set_ops import join_existence

            edit = join_existence(sql, query, unique)
            if edit:
                return findings, edit
    except (ParseError, ValueError, RecursionError, StopIteration, OverflowError):
        # Unsupported scope or literal. No inferred rewrite.
        pass
    return sorted(findings, key=lambda finding: finding["category"] != "RISK"), None
