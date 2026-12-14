"""PostgreSQL DISTINCT ON chooses one representative per partition, not one row per output value."""
from pglast import ast, enums, scan
from pglast.parser import ParseError
from pglast.stream import RawStream

from dependencies import Dependencies, bindings
from expressions import predicate_fields
from postgres_ast import _select


def _keys(query, *, planning=False):
    if (not query or query.op or query.withClause or query.intoClause or query.groupClause or query.windowClause
            or query.havingClause or query.lockingClause or len(query.fromClause or ()) != 1
            or not isinstance(query.fromClause[0], ast.RangeVar) or not query.distinctClause
            or query.distinctClause == (None,) or query.limitOption == enums.LimitOption.LIMIT_OPTION_WITH_TIES):
        raise ValueError("not a supported DISTINCT ON")
    source = query.fromClause[0]
    if source.alias and source.alias.colnames:
        raise ValueError("renamed input")
    alias = source.alias.aliasname if source.alias else source.relname

    def name(node):
        if (not isinstance(node, ast.ColumnRef) or len(node.fields) > 2
                or len(node.fields) == 2 and node.fields[0] != ast.String(sval=alias)):
            raise ValueError("not a local field")
        last = node.fields[-1]
        return last.sval if isinstance(last, ast.String) else None

    output = [name(t.val) for t in query.targetList]
    labels = [t.name or col for t, col in zip(query.targetList, output)]

    def resolve(node):
        if (planning and isinstance(node, ast.FuncCall) and len(node.funcname) == 1
                and node.funcname[0].sval in ("lower", "upper", "pg_plan_json_get", "pg_plan_json_text",
                                             "pg_plan_json_path", "pg_plan_json_path_text")
                and not (node.over or node.agg_filter or node.agg_order or node.agg_distinct)):
            # An expression can define a partition. It does not certify that
            # the underlying source column identifies a row.
            return node
        if isinstance(node, ast.A_Const) and isinstance(node.val, ast.Integer):
            if None in output or not 1 <= node.val.ival <= len(output):
                raise ValueError("ambiguous ordinal")
            return output[node.val.ival - 1]
        col = name(node)
        if not col:
            raise ValueError("star key")
        if len(node.fields) == 1 and col in labels:
            if labels.count(col) != 1 or None in output:
                raise ValueError("ambiguous output")
            return output[labels.index(col)]
        return col

    partition = [resolve(node) for node in query.distinctClause]
    order = [resolve(term.node) for term in query.sortClause or ()]
    remaining = list(partition)
    for col in order:
        if remaining and col not in partition:
            raise ValueError("ORDER BY does not begin with DISTINCT ON keys")
        remaining = [other for other in remaining if other != col]
    return alias, partition, order, output


def plan(query, reserved):
    """Model the row choice with QUALIFY only in the Calcite copy."""
    from postgres_ast import for_calcite

    alias, partition, order, _ = _keys(query, planning=True)

    def quote(s):
        return '"' + s.replace('"', '""') + '"'

    def field(name):
        if isinstance(name, ast.FuncCall):
            return RawStream()(name)
        return quote(alias) + "." + quote(name)

    parts = ", ".join(map(field, partition))
    keys = []
    for col, term in zip(order, query.sortClause or ()):
        if term.sortby_dir == enums.SortByDir.SORTBY_USING:
            raise ValueError("nonstandard order")
        desc = term.sortby_dir == enums.SortByDir.SORTBY_DESC
        first = term.sortby_nulls == enums.SortByNulls.SORTBY_NULLS_FIRST or (
            desc and term.sortby_nulls == enums.SortByNulls.SORTBY_NULLS_DEFAULT)
        keys.append(field(col) + (" DESC" if desc else " ASC") + (" NULLS FIRST" if first else " NULLS LAST"))
    ordering = " ORDER BY " + ", ".join(keys) if keys else ""
    page = ""
    for marker, value in ((" LIMIT ", query.limitCount), (" OFFSET ", query.limitOffset)):
        if value is not None:
            if not isinstance(value, ast.A_Const) or not isinstance(value.val, ast.Integer) or value.val.ival < 0:
                raise ValueError("nonconstant page")
            page += marker + str(value.val.ival)
    query.distinctClause = query.sortClause = query.limitCount = query.limitOffset = None
    query.limitOption = enums.LimitOption.LIMIT_OPTION_DEFAULT
    base = RawStream()(query)
    if _select(base) != query:
        raise ValueError("unstable planning copy")
    base = for_calcite(base, reserved)["sql"]
    return dict(sql=base + " QUALIFY ROW_NUMBER() OVER (PARTITION BY " + parts + ordering + ") = 1"
                + ordering + page, planOnly=True)


def inspect(sql, nodes, emit=None):
    if "distinct" not in sql.lower():
        return None
    try:
        query = _select(sql)
        alias, partition, order, output = _keys(query)
        sources = bindings(query, nodes)
        columns = {f["name"] for f in sources[alias][0]["fields"]}
        if not set(partition + order) <= columns or not (set(output) - {None}) <= columns:
            return None
        facts = Dependencies(query, sources)
        keys = {(alias, name) for name in partition}
        sort = {(alias, name) for name in order}
        fixed, _ = facts.closure(keys | sort)
        observed = {(alias, name) for name in (columns if None in output else output)}
        if not observed <= fixed and emit:
            emit("distinct-on-order", "RISK", "Выбор строки в DISTINCT ON",
                 "Для строк одной группы порядок не определяет все выводимые значения. "
                 "При равенстве ключей сортировки PostgreSQL может вернуть другую строку.",
                 "Укажите критерий выбора и завершите ORDER BY уникальным ключом.", "Filter")
        if emit or not facts.closure(keys)[1]:
            return None
        if (order or query.limitCount or query.limitOffset) and not facts.closure(sort)[1]:
            return None
        # The partition is already a key. Dropping only ON would merge equal
        # outputs belonging to different keys, so remove the entire modifier.
        predicate_fields(query.whereClause, sources)
        tokens = scan(sql)
        i = next(i for i, t in enumerate(tokens) if t.name == "DISTINCT")
        if tokens[i + 1].name != "ON" or tokens[i + 2].name != "ASCII_40":
            return None
        depth = 0
        for t in tokens[i + 2:]:
            if t.name in ("SQL_COMMENT", "C_COMMENT"):
                return None
            depth += (t.name == "ASCII_40") - (t.name == "ASCII_41")
            if depth == 0:
                end = t.end + 1
                edited = sql[:tokens[i].start] + sql[end + int(sql.startswith(" ", end)):]
                query.distinctClause = None
                if _select(edited) == query:
                    return dict(kind="distinct-on-key", sql=edited, tables=[])
                break
    except (ValueError, KeyError, IndexError, ParseError, StopIteration, RecursionError):
        pass
    return None
