"""Parse local scripts and an optional declaration of ordinary PostgreSQL tables. No connection is opened."""
import re

from pglast import ast, enums, parse_sql, parser, scan

from dialects import READ_ONLY, inspect

C = enums.ConstrType
SERIAL = {"serial": "int4", "serial4": "int4", "smallserial": "int2", "serial2": "int2",
          "bigserial": "int8", "serial8": "int8"}
TYPES = frozenset(("int2 int4 int8 bool text varchar bpchar numeric float4 float8 date time timetz timestamp "
                   "timestamptz bytea uuid json jsonb interval money regtype").split())


def _modifier(name, args):
    if not args:
        return -1
    if not all(isinstance(a, ast.A_Const) and isinstance(a.val, ast.Integer) for a in args):
        raise ValueError("type modifier")
    n = args[0].val.ival
    if name in ("bpchar", "varchar") and len(args) == 1 and 1 <= n <= 10485760:
        return 4 + n
    if name in ("time", "timetz", "timestamp", "timestamptz") and len(args) == 1 and 0 <= n <= 6:
        return n
    if name == "numeric" and len(args) <= 2 and 1 <= n <= 1000:
        scale = args[1].val.ival if len(args) == 2 else 0
        if 0 <= scale <= n:
            return 4 + (n << 16) + scale
    raise ValueError("unsupported type modifier")


def _column(field, number):
    typ = field.typeName
    names = tuple(n.sval for n in typ.names)
    if (names[:-1] not in ((), ("pg_catalog",)) or typ.setof or typ.pct_type or field.collClause
            or len(typ.arrayBounds or ()) > 1):
        raise ValueError("unsupported column")
    serial = names[-1] in SERIAL
    name = SERIAL.get(names[-1], names[-1])
    if name not in TYPES or serial and (typ.arrayBounds or typ.typmods or len(names) != 1):
        raise ValueError("unknown PostgreSQL type")
    required = serial or any(c.contype in (C.CONSTR_NOTNULL, C.CONSTR_IDENTITY) for c in field.constraints or ())
    return dict(name=field.colname, postgresType="_" + name if typ.arrayBounds else name,
                element=name if typ.arrayBounds else None, modifier=_modifier(name, typ.typmods),
                number=number, notNull=required, collatable=name in ("text", "varchar", "bpchar"), defaultCollation=True)


def _relation(create, number, default_schema):
    if (not isinstance(create, ast.CreateStmt) or create.inhRelations or create.partspec or create.partbound
            or create.ofTypename or create.relation.catalogname or create.if_not_exists):
        raise ValueError("ordinary CREATE TABLE required")
    table = create.relation
    fields, constraints = {}, []
    for item in create.tableElts or ():
        if isinstance(item, ast.ColumnDef):
            if item.colname in fields:
                raise ValueError("duplicate column")
            fields[item.colname] = _column(item, len(fields) + 1)
            constraints.extend((c, [item.colname]) for c in item.constraints or ())
        elif isinstance(item, ast.Constraint):
            constraints.append((item, [k.sval for k in item.keys or ()]))
        else:
            raise ValueError("unknown declaration")
    if not fields:
        raise ValueError("empty table")
    indexes, links = [], []
    for c, names in constraints:
        # A deferred constraint is not a uniqueness proof inside a transaction.
        if c.deferrable or c.contype in (C.CONSTR_ATTR_DEFERRABLE, C.CONSTR_ATTR_DEFERRED):
            raise ValueError("deferred constraint")
        if c.contype == C.CONSTR_FOREIGN:
            local = [f.sval for f in c.fk_attrs] if c.fk_attrs else names
            if (not c.initially_valid or c.skip_validation or c.pktable.catalogname or not local
                    or len(set(local)) != len(local) or not fields.keys() >= set(local)):
                raise ValueError("invalid foreign key")
            links.append((c, local))
            continue
        if c.contype not in (C.CONSTR_PRIMARY, C.CONSTR_UNIQUE):
            continue
        if not names or len(set(names)) != len(names) or not fields.keys() >= set(names):
            raise ValueError("unknown key")
        primary = c.contype == C.CONSTR_PRIMARY
        if primary:
            if any(k["primaryKey"] for k in indexes):
                raise ValueError("duplicate primary key")
            for name in names:
                fields[name]["notNull"] = True
        indexes.append(dict(primaryKey=primary, nullsEqual=c.nulls_not_distinct,
                            attributes=[fields[name]["number"] for name in names]))
    cols = list(fields.values())
    schema = table.schemaname or default_schema
    return dict(id=number, schema=schema, name=table.relname, unqualified=False,
                stable=True, builtinCount=True, hashPressure=False, overloads=[],
                btreeHeads=[cols[i["attributes"][0] - 1]["name"] for i in indexes], columns=cols,
                indexes=indexes, foreignKeys=[], estimatedRows=-1, estimates=[], numericChecks=[]), links


def _schema(ddl):
    statements = parse_sql(ddl)
    path = ["public"]
    if statements and isinstance(statements[0].stmt, ast.VariableSetStmt):
        setting = statements[0].stmt
        if (setting.name != "search_path" or setting.kind != enums.VariableSetKind.VAR_SET_VALUE
                or not setting.args or not all(isinstance(a, ast.A_Const) and isinstance(a.val, ast.String)
                                               and a.val.sval and a.val.sval != "$user" for a in setting.args)):
            raise ValueError("expected a static search_path")
        path = [a.val.sval for a in setting.args]
        statements = statements[1:]
    tables, references = {}, []
    for i, statement in enumerate(statements, 1):
        table, links = _relation(statement.stmt, i, path[0])
        key = table["schema"], table["name"]
        if key in tables or key[0] == "pg_catalog":
            raise ValueError("duplicate or system relation")
        tables[key] = table
        references.extend((table, c, local) for c, local in links)
    if not tables:
        raise ValueError("no table declarations")
    for table in tables.values():
        name = table["name"]
        table["unqualified"] = next((s for s in path if (s, name) in tables), None) == table["schema"]
    visible = {t["name"]: t for t in tables.values() if t["unqualified"]}
    for child, link, local in references:
        ref = link.pktable
        parent = tables.get((ref.schemaname, ref.relname)) if ref.schemaname else visible.get(ref.relname)
        if not parent:
            raise ValueError("unknown referenced table")
        # Preserve the declared pair order even if the unique index orders its keys differently.
        remote = [f.sval for f in link.pk_attrs or ()]
        for index in parent["indexes"]:
            key = [parent["columns"][n - 1]["name"] for n in index["attributes"]]
            if not remote and index["primaryKey"]:
                remote = key
            if len(remote) == len(local) == len(key) and set(remote) == set(key):
                child["foreignKeys"].append(dict(parent=parent["id"], fields=local, referenced=remote))
                break
        else:
            raise ValueError("foreign key without a unique target")
    return list(tables.values())


def _parameters(sql, tokens):
    """Translate value slots only. Keep casts, modulo, JSONB operators and literal contents intact."""
    spans = []
    previous = ""
    for token in tokens:
        if token.name in ("SQL_COMMENT", "C_COMMENT"):
            continue
        text = sql[token.start:token.end + 1]
        if token.name == "PARAM":
            return sql, True
        # PostgreSQL may scan =? or =% as a single custom operator.
        attached = text[-1:] in ("?", "%") and text[:-1] in ("=", "<>", "!=", "<", ">", "<=", ">=")
        if attached or previous in ("=", "<>", "!=", "<", ">", "<=", ">=", "(", ",", "SELECT", "LIMIT", "OFFSET",
                                    "THEN", "ELSE", "LIKE", "ILIKE", "BETWEEN", "AND", "OR"):
            start = token.end if attached else token.start
            if attached or text in ("?", "%", ":"):
                slot = re.match(r"\?|:[a-zA-Z_]\w*|%(?:\([a-zA-Z_]\w*\))?s\b", sql[start:])
                if slot:
                    spans.append((start, start + slot.end()))
        previous = text.upper()
    for i, (start, end) in reversed(list(enumerate(spans, 1))):
        sql = sql[:start] + f"${i}" + sql[end:]
    return sql, bool(spans)


def _structural(sql):
    from review import _count_both_branches, _execution_risks, _missing_group

    hints = []

    def emit(rule, category, title, explanation, recommendation, scope):
        hints.append(dict(ruleId=rule, category=category, title=title, explanation=explanation,
                          recommendation=recommendation, pattern="PostgreSQL AST", status="FOUND", matchedNodeIds=[]))

    query = parse_sql(sql)[0].stmt
    if query.targetList and not query.lockingClause:
        _execution_risks(query, emit)
        _count_both_branches(query, emit)
        _missing_group(query, emit)
    return hints


def _statements(text):
    # pglast.split trims Unicode whitespace, including valid identifier suffixes.
    start = 0
    active = False
    for token in scan(text):
        if token.name == "ASCII_59":
            if active:
                yield slice(start, token.start)
            start = token.end + 1
            active = False
        elif token.name not in ("SQL_COMMENT", "C_COMMENT"):
            active = True
    if active:
        yield slice(start, len(text))


def prepare(files, schema):
    relations = []
    if schema is not None:
        try:
            relations = _schema(schema)
        except (parser.ParseError, ValueError, RecursionError) as error:
            return dict(error="invalid-schema", reason=str(error))
    queries = []
    for pos, text in enumerate(files, 1):
        if len(queries) >= 256:
            return dict(error="too-many-statements")
        try:
            parts = list(_statements(text))
        except parser.ParseError as error:
            queries.append(dict(file=pos, statement=1, line=1, status="parse-error", reason=str(error), syntax=[]))
            continue
        if len(queries) + len(parts) > 256:
            return dict(error="too-many-statements")
        if not parts:
            queries.append(dict(file=pos, statement=1, line=1, status="empty", syntax=[]))
        for index, part in enumerate(parts, 1):
            sql = text[part]
            tokens = scan(sql)
            sql, parameters = _parameters(sql, tokens)
            parsed = inspect(sql, "postgres")
            status = "not-read" if parsed["error"] == READ_ONLY else "parse-error" if parsed["error"] else "syntax"
            offset = next((t.start for t in tokens if t.name not in ("SQL_COMMENT", "C_COMMENT")), 0)
            queries.append(dict(file=pos, statement=index, line=1 + text.count("\n", 0, part.start + offset),
                                reason=parsed["error"] or None,
                                sql=sql, parameters=parameters, status=status, syntax=parsed["findings"],
                                hints=_structural(sql) if status == "syntax" else []))
    return dict(queries=queries, relations=relations)
