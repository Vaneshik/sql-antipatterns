"""Use the selected tokenizer for vocabulary and the parsed tree for warnings."""

from sqlglot import Dialect, Dialects, exp
from sqlglot.errors import ParseError, TokenError


profiles = {d.value or "generic": d.value for d in Dialects}
NULL_COMPARE = "Сравнение с NULL даёт UNKNOWN. Для проверки пропуска используйте IS NULL или IS NOT NULL."
STAR = "SELECT * зависит от состава столбцов. Перечислите нужные поля, если формат результата фиксирован."
DISTINCT_ON = "DISTINCT ON без ORDER BY может выбрать произвольную строку группы."
PAGE = "Ограничение числа строк без ORDER BY не задаёт порядок их выбора."
NOT_IN = "В NOT IN проверьте NULL с обеих сторон. Если совпадения нет, возможен результат UNKNOWN."
READ_ONLY = "Поддержан разбор одного запроса чтения."


def observations(tree):
    for node in tree.walk():
        if isinstance(node, (exp.EQ, exp.NEQ)) and any(
            isinstance(side.unnest(), exp.Null) for side in (node.this, node.expression)
        ):
            yield NULL_COMPARE
        if isinstance(node, exp.Select):
            if any(item.is_star for item in node.expressions):
                yield STAR
            distinct = node.args.get("distinct")
            if distinct and distinct.args.get("on") and not node.args.get("order"):
                yield DISTINCT_ON
        if isinstance(node, exp.Query) and node.args.get("limit") and not node.args.get("order"):
            yield PAGE
        if isinstance(node, exp.Not) and isinstance(node.this, exp.In) and node.this.args.get("query"):
            yield NOT_IN


def postgres(sql, result):
    from pglast import ast, enums, parse_sql, parser, scan
    from pglast.stream import RawStream
    from pglast.visitors import Visitor

    findings = []
    types = {}
    identifiers = set()

    class Inspect(Visitor):
        def visit_SelectStmt(self, ancestors, node):
            if node.intoClause:
                result["error"] = READ_ONLY
            if node.distinctClause and node.distinctClause[0] and not node.sortClause:
                findings.append(DISTINCT_ON)
            if node.limitCount and not node.sortClause:
                findings.append(PAGE)
            for item in node.targetList or ():
                if isinstance(item.val, ast.ColumnRef) and isinstance(item.val.fields[-1], ast.A_Star):
                    findings.append(STAR)

        def visit_CommonTableExpr(self, ancestors, node):
            if not isinstance(node.ctequery, ast.SelectStmt):
                result["error"] = READ_ONLY

        def visit_A_Expr(self, ancestors, node):
            if node.kind == enums.A_Expr_Kind.AEXPR_OP and node.name[-1].sval in ("=", "<>") and any(
                isinstance(side, ast.A_Const) and side.isnull for side in (node.lexpr, node.rexpr)
            ):
                findings.append(NULL_COMPARE)

        def visit_BoolExpr(self, ancestors, node):
            if node.boolop == enums.BoolExprType.NOT_EXPR:
                arg = node.args[0]
                if isinstance(arg, ast.SubLink) and arg.subLinkType == enums.SubLinkType.ANY_SUBLINK and not arg.operName:
                    findings.append(NOT_IN)

        def visit_TypeName(self, ancestors, node):
            if node.location >= 0:
                types[node.location] = RawStream()(node).upper()

        def visit_ColumnRef(self, ancestors, node):
            identifiers.add(node.location)

        def visit_RangeVar(self, ancestors, node):
            identifiers.add(node.location)

    try:
        statements = parse_sql(sql)
        if len(statements) != 1 or not isinstance(statements[0].stmt, ast.SelectStmt):
            return dict(result, error=READ_ONLY)
        Inspect()(statements)
        if result["error"]:
            return result
        words = []
        for token in scan(sql):
            if token.start in types:
                words.append(types[token.start])
            elif token.start not in identifiers and (token.kind != "NO_KEYWORD" or token.name in ("Op", "TYPECAST")):
                words.append(sql[token.start:token.end + 1].upper())
        result.update(keywords=list(dict.fromkeys(words)), findings=list(dict.fromkeys(findings)))
    except parser.ParseError as error:
        message, index = error.args
        if message == "LIMIT #,# syntax is not supported":
            message = "В PostgreSQL используйте LIMIT количество OFFSET смещение."
        offset = len(sql) if index is None else index
        line = 1 + sql.count("\n", 0, offset)
        column = offset - sql.rfind("\n", 0, offset)
        result["error"] = f"Строка {line}, столбец {column}. {message}"
    return result


def inspect(sql, dialect):
    result = dict(dialect=dialect, keywords=[], findings=[], error="")
    if dialect not in profiles:
        return dict(result, error="Неизвестный профиль SQLGlot.")
    if dialect == "postgres":
        return postgres(sql, result)
    engine = Dialect.get_or_raise(profiles[dialect])
    try:
        vocabulary = engine.tokenizer_class.KEYWORDS
        words = []
        for token in engine.tokenize(sql):
            key = token.text.upper()
            if vocabulary.get(key) == token.token_type and key and key[0].isalpha():
                words.append(key)
        result["keywords"] = list(dict.fromkeys(words))
        statements = [s for s in engine.parse(sql) if s is not None]
        if len(statements) != 1:
            return dict(result, error="Выделите один запрос.")
        tree = statements[0]
        if not isinstance(tree, (exp.Query, exp.Values)) or tree.find(exp.DML, exp.DDL, exp.Into, exp.Command):
            return dict(result, error=READ_ONLY)
        result["findings"] = list(dict.fromkeys(observations(tree)))
    except ParseError as error:
        item = error.errors[0]
        result["error"] = f"Строка {item['line']}, столбец {item['col']}. {item['description']}"
    except TokenError as error:
        result["error"] = str(error)
    except RecursionError:
        result["error"] = "Слишком глубокая вложенность для разбора SQLGlot."
    return result
