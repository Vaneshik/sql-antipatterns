"""Source identity for PostgreSQL. These syntax observations do not establish plan equivalence."""
import re

from pglast import ast, enums, parse_sql, scan
from pglast.parser import ParseError
from pglast.visitors import Visitor


def _tokens(sql):
    return [t for t in scan(sql) if t.name not in ("C_COMMENT", "SQL_COMMENT")]


def parentheses(tokens):
    pairs, stack = {}, []
    for i, token in enumerate(tokens):
        if token.name == "ASCII_40":
            stack.append(i)
        elif token.name == "ASCII_41":
            left = stack.pop()
            pairs[i] = left
            pairs[left] = i
    return pairs


def _select(sql):
    statements = parse_sql(sql)
    if len(statements) == 1 and isinstance(statements[0].stmt, ast.SelectStmt):
        return statements[0].stmt
    return None


def _cast_span(node, tokens, indices, pairs):
    """Bounds of one native :: cast, including its type modifier and any earlier casts."""
    i = indices.get(node.location)
    if not i or tokens[i].name != "TYPECAST" or node.typeName.arrayBounds:
        return None
    j = i + 1
    while j + 2 < len(tokens) and tokens[j + 1].name == "ASCII_46":
        j += 2
    if tokens[j].name == "DOUBLE_P" and j + 1 < len(tokens) and tokens[j + 1].name == "PRECISION":
        j += 1
    if j + 1 < len(tokens) and tokens[j + 1].name == "ASCII_40":
        j = pairs[j + 1]
    if j + 3 < len(tokens) and tokens[j + 1].name in ("WITH", "WITHOUT") and tokens[j + 3].name == "ZONE":
        j += 3
    arg = node.arg
    if isinstance(arg, ast.TypeCast) and tokens[indices[arg.location]].name == "TYPECAST":
        previous = _cast_span(arg, tokens, indices, pairs)
        if not previous:
            return None
        start = previous[0]
    elif tokens[i - 1].name == "ASCII_41":
        start = tokens[pairs[i - 1]].start
        location = getattr(arg, "location", None)
        if location is not None:
            start = min(start, location)
    elif isinstance(arg, (ast.ColumnRef, ast.CaseExpr, ast.SQLValueFunction)) and arg.location is not None:
        start = arg.location
    elif isinstance(arg, ast.A_Const):
        start = tokens[i - 1].start
    else:
        return None
    return start, tokens[j].end + 1


def _canonical_plan(tree, sql):
    # A canonical copy can explain a complex cast, but must never become the edited SQL.
    from pglast.stream import RawStream
    rendered = RawStream()(tree)
    return dict(sql=rendered if _select(rendered) == tree else sql, planOnly=True)


def _array_casts(tree):
    """Calcite accepts the PostgreSQL spelling INTEGER ARRAY but not INTEGER[]."""
    from pglast.stream import RawStream

    class Arrays(Visitor):
        found = False

        def visit_TypeCast(self, ancestors, node):
            if not node.typeName.arrayBounds:
                return
            if node.typeName.arrayBounds != (ast.Integer(ival=-1),):
                raise ValueError("unmodelled array bounds")
            self.found = True
            if isinstance(node.arg, ast.A_ArrayExpr) and not node.arg.elements:
                # ARRAY[] requires contextual typing. Both forms denote the same empty array.
                node.arg = ast.A_Const(isnull=False, val=ast.String(sval="{}"))

    arrays = Arrays()
    arrays(tree)
    if not arrays.found:
        return None
    text = RawStream()(tree)
    tokens = _tokens(text)
    for i in reversed(range(1, len(tokens) - 1)):
        if (tokens[i].name == "ASCII_91" and tokens[i+1].name == "ASCII_93"
                and tokens[i-1].name != "ARRAY"):
            text = text[:tokens[i].start] + " ARRAY" + text[tokens[i+1].end + 1:]
    if _select(text) != tree:
        raise ValueError("unstable array cast")
    return text


def _interval(value):
    """Keep calendar months, calendar days and clock time in separate domains."""
    value = value.strip().lower()
    if re.fullmatch(r"[0-9]{1,6}:[0-5][0-9]:[0-5][0-9](?:\.[0-9]{1,6})?", value):
        return f"INTERVAL '{value}' HOUR TO SECOND"
    calendar = re.fullmatch(r"([0-9]{1,6}) +years? +([0-9]{1,6}) +months?", value)
    if calendar:
        return f"INTERVAL '{int(calendar[1]) * 12 + int(calendar[2])}' MONTH"
    clock = re.fullmatch(r"([0-9]{1,6}) +hours? +([0-5]?[0-9]) +min(?:ute)?s?"
                         r"(?: +([0-5]?[0-9]) +sec(?:ond)?s?)?", value)
    if clock:
        return f"INTERVAL '{int(clock[1])}:{int(clock[2]):02}:{int(clock[3] or 0):02}' HOUR TO SECOND"
    match = re.fullmatch(r"([+-]?[0-9]{1,9})(?: *(year|month|week|day|hour|minute|second|millisecond|microsecond)s?)?", value)
    if not match:
        return None
    amount, unit = int(match[1]), match[2] or "second"
    if unit == "week":
        amount, unit = amount * 7, "day"
    elif unit in ("millisecond", "microsecond"):
        from decimal import Decimal
        amount = Decimal(amount).scaleb(-3 if unit == "millisecond" else -6)
        unit = "second"
    return f"INTERVAL '{amount}' {unit.upper()}"


def _plan_operators(tree):
    """Encode PostgreSQL operators on the planning copy. Calcite checks the actual column types."""
    names = {"->": "pg_plan_json_get", "->>": "pg_plan_json_text", "?": "pg_plan_json_key",
             "#>": "pg_plan_json_path", "#>>": "pg_plan_json_path_text", "#-": "pg_plan_json_delete_path",
             "?|": "pg_plan_json_any", "?&": "pg_plan_json_all",
             "@>": "pg_plan_json_contains", "<@": "pg_plan_json_contained", "&&": "pg_plan_array_overlap",
             "&": "pg_plan_bit_and", "|": "pg_plan_bit_or", "#": "pg_plan_bit_xor",
             "<<": "pg_plan_shift_left", ">>": "pg_plan_shift_right", "~": "pg_plan_bit_not",
             "^": "power"}
    patterns = {"~~": "like", "!~~": "not_like", "~~*": "ilike", "!~~*": "not_ilike"}

    def sorted_json(node):
        return (isinstance(node, ast.FuncCall) and len(node.funcname) == 1
                and node.funcname[0].sval in ("json_agg", "jsonb_agg") and node.agg_order
                and not (node.agg_within_group or node.agg_distinct or node.over or node.func_variadic))

    def operator(node):
        if isinstance(node, ast.A_Expr) and node.name and len(node.name) == 1:
            op = node.name[0].sval
            if node.kind == enums.A_Expr_Kind.AEXPR_OP and op in names:
                # Binary ~ is a regular expression test. Unary ~ inverts a bit mask.
                return op if (node.lexpr is None) == (op == "~") else None
            if op in patterns and node.kind in (enums.A_Expr_Kind.AEXPR_OP_ANY, enums.A_Expr_Kind.AEXPR_OP_ALL):
                mode = "any" if node.kind == enums.A_Expr_Kind.AEXPR_OP_ANY else "all"
                return "pg_plan_" + patterns[op] + "_" + mode
        return None

    class Operators(Visitor):
        changed = False

        def encode(self, name, *args):
            call = _select("SELECT " + name + "(1)").targetList[0].val
            call.args = args
            self.changed = True
            return call

        def visit_SelectStmt(self, ancestors, node):
            unnamed = [t for t in node.targetList or () if not t.name and operator(t.val)]
            if len(unnamed) == 1 and not any(t.name == "?column?" for t in node.targetList):
                unnamed[0].name = "?column?"
            for target in node.targetList or ():
                expr = target.val
                if not target.name and sorted_json(expr):
                    target.name = expr.funcname[0].sval
                if (not target.name and isinstance(expr, ast.A_Indirection) and isinstance(expr.arg, ast.ColumnRef)
                        and isinstance(expr.arg.fields[-1], ast.String)
                        and any(isinstance(i, ast.A_Indices) and i.is_slice for i in expr.indirection)):
                    target.name = expr.arg.fields[-1].sval

        def visit_FuncCall(self, ancestors, node):
            if sorted_json(node):
                # Calcite represents an ordered aggregate using a collation.
                # WITHIN GROUP is used only in this private planning form.
                node.funcname[0].sval = "pg_plan_" + node.funcname[0].sval
                node.agg_within_group = True
                self.changed = True

        def visit_A_Indirection(self, ancestors, node):
            if len(node.indirection) != 1 or not isinstance(node.indirection[0], ast.A_Indices):
                return
            sub = node.indirection[0]
            if sub.is_slice:
                # Omitted bounds default to the actual array bounds, even if
                # its first index differs from one. Explicit NULL is distinct.
                suffix = ("_from" if sub.lidx else "") + ("_to" if sub.uidx else "")
                args = [v for v in (sub.lidx, sub.uidx) if v is not None]
                return self.encode("pg_plan_slice" + suffix, node.arg, *args)

        def visit_A_Expr(self, ancestors, node):
            if op := operator(node):
                if op.startswith("pg_plan_"):
                    return self.encode(op, node.lexpr, node.rexpr)
                if op == "~":
                    return self.encode(names[op], node.rexpr)
                if isinstance(node.rexpr, ast.A_Const) and isinstance(node.rexpr.val, ast.String):
                    literal = node.rexpr.val.sval.strip()
                    if op in ("#>", "#>>", "#-", "?|", "?&") and not (
                            literal.startswith(("{", "[")) and literal.endswith("}")):
                        raise ValueError("expected PostgreSQL array literal")
                    if op in ("@>", "<@"):
                        import json

                        json.loads(literal)
                return self.encode(names[op], node.lexpr, node.rexpr)

        def visit_TypeCast(self, ancestors, node):
            parts = [part.sval for part in node.typeName.names or ()]
            if (not parts or parts[:-1] not in ([], ["pg_catalog"])
                    or node.typeName.arrayBounds or node.typeName.typmods):
                return
            if parts[-1] in ("json", "jsonb", "money"):
                return self.encode("pg_plan_cast_" + parts[-1], node.arg)
            if parts[-1] == "text" and operator(node.arg) in ("->", "#>"):
                return self.encode("pg_plan_json_output", node.arg)

    operators = Operators()
    operators(tree)
    if not operators.changed:
        return None
    from pglast.stream import RawStream

    text = RawStream()(tree)
    if _select(text) != tree:
        raise ValueError("unstable operator planning copy")
    return text


def _tied_page(tree, reserved):
    """Model the last peer group with RANK, on top of the original SELECT or DISTINCT."""
    from pglast.stream import RawStream

    if (tree.op or not tree.targetList or tree.intoClause or tree.lockingClause or not tree.sortClause
            or tree.distinctClause and tree.distinctClause != (None,)):
        raise ValueError("unmodelled tied page")
    for bound in (tree.limitCount, tree.limitOffset):
        if bound is not None and not (isinstance(bound, ast.A_Const) and isinstance(bound.val, ast.Integer)
                                      and bound.val.ival >= 0):
            raise ValueError("not a literal page")
    labels = []
    star = None
    for target in tree.targetList:
        if target.name:
            labels.append(target.name)
        elif isinstance(target.val, ast.ColumnRef) and isinstance(target.val.fields[-1], ast.String):
            labels.append(target.val.fields[-1].sval)
        elif (len(tree.targetList) == 1 and isinstance(target.val, ast.ColumnRef)
              and isinstance(target.val.fields[-1], ast.A_Star) and len(tree.fromClause or ()) == 1
              and isinstance(tree.fromClause[0], ast.RangeVar)):
            table = tree.fromClause[0]
            star = table.alias.aliasname if table.alias else table.relname
        else:
            raise ValueError("unnamed output or star")
    if len(set(labels)) != len(labels):
        raise ValueError("ambiguous sort label")
    keys = []
    hidden = []
    for item in tree.sortClause:
        key = item.node
        if item.sortby_dir == enums.SortByDir.SORTBY_USING:
            raise ValueError("custom order")
        if (star and isinstance(key, ast.ColumnRef) and isinstance(key.fields[-1], ast.String)
                and (len(key.fields) == 1 or len(key.fields) == 2 and key.fields[0].sval == star)):
            label = key.fields[-1].sval
        elif isinstance(key, ast.A_Const) and isinstance(key.val, ast.Integer) and 1 <= key.val.ival <= len(labels):
            label = labels[key.val.ival - 1]
        elif (isinstance(key, ast.ColumnRef) and len(key.fields) == 1 and isinstance(key.fields[0], ast.String)
              and key.fields[0].sval in labels):
            label = key.fields[0].sval
        else:
            # A hidden sort value must not be added to DISTINCT.
            matches = [i for i, t in enumerate(tree.targetList) if isinstance(key, ast.ColumnRef) and t.val == key]
            if len(matches) == 1:
                label = labels[matches[0]]
            elif (not matches and not star and not tree.distinctClause and not tree.groupClause
                  and isinstance(key, ast.ColumnRef) and isinstance(key.fields[-1], ast.String)):
                # Rank on a non-projected input, then drop it. Doing this
                # inside SELECT DISTINCT would split equivalence classes.
                label = f"rank_key_{len(hidden) + 1}"
                while label in labels:
                    label += "_"
                hidden.append(ast.ResTarget(name=label, val=key))
            else:
                raise ValueError("sort expression outside the visible output")
        item.node = ast.ColumnRef(fields=(ast.String(sval="ranked_rows"), ast.String(sval=label)))
        if item.sortby_nulls == enums.SortByNulls.SORTBY_NULLS_DEFAULT:
            desc = item.sortby_dir == enums.SortByDir.SORTBY_DESC
            item.sortby_nulls = (enums.SortByNulls.SORTBY_NULLS_FIRST if desc
                                 else enums.SortByNulls.SORTBY_NULLS_LAST)
        keys.append(RawStream()(item))
    count = tree.limitCount.val.ival
    offset = tree.limitOffset.val.ival if tree.limitOffset else 0
    fields = "*"
    if hidden:
        tree.targetList += tuple(hidden)
        fields = ", ".join('ranked_rows."' + name.replace('"', '""') + '"' for name in labels)
    tree.sortClause = tree.limitCount = tree.limitOffset = None
    tree.limitOption = enums.LimitOption.LIMIT_OPTION_DEFAULT
    base = RawStream()(tree)
    if _select(base) != tree:
        raise ValueError("unstable planning copy")
    base = for_calcite(base, reserved)["sql"]
    order = " ORDER BY " + ", ".join(keys)
    # FETCH 0 returns no rows even if OFFSET cuts through a tie.
    last = offset + count if count else 0
    page = f" OFFSET {offset} ROWS" if offset else ""
    return dict(sql=f"SELECT {fields} FROM ({base}) AS ranked_rows QUALIFY RANK() OVER ({order}) <= {last}{order}{page}",
                planOnly=True, withTies=True)


def planning_input(sql, reserved):
    result = for_calcite(sql, reserved)
    if "$" not in sql:
        return result
    try:
        text = result["sql"]
        markers = [t for t in scan(text) if t.name == "PARAM"]
        if markers:
            # The planning copy has positional markers. No edit may reuse it,
            # because two occurrences of the same $n refer to a single value.
            for t in reversed(markers):
                text = text[:t.start] + "?" + text[t.end + 1:]
            result.update(sql=text, parameters=True)
    except ParseError:
        pass
    return result


def for_calcite(sql, reserved):
    """Adapt only the planning copy. Never print it back over native CTEs or intervals."""
    original = dict(sql=sql, planOnly=False)
    try:
        tree = _select(sql)
        if tree is None:
            return original
        tokens = _tokens(sql)
        # PostgreSQL treats %- and !=- as single operators, but splits *-.
        # Only the native scanner can tell an operator from a comment or literal.
        for token in tokens:
            if token.name == "Op" and sql[token.end] in "+-" and sql[token.start:token.end + 1] != "#-":
                return dict(sql=sql, planOnly=True, unsupportedOperator=sql[token.start:token.end + 1])
        if tree.limitOption == enums.LimitOption.LIMIT_OPTION_WITH_TIES:
            return _tied_page(tree, reserved)
        if ("json" in sql.lower() or "like" in sql.lower() or "money" in sql.lower()
                or any(op in sql for op in ("->", "#", "?", "@>", "<@", "&", "|", "<<", ">>", "~", "[", "^"))):
            modeled = _plan_operators(tree)
            if modeled:
                return dict(sql=for_calcite(modeled, reserved)["sql"], planOnly=True)
        if tree.distinctClause and tree.distinctClause != (None,):
            from distinct_on import plan

            return plan(tree, reserved)
        if "[" in sql and (array_sql := _array_casts(tree)):
            return dict(sql=array_sql, planOnly=True)
        if any(t.name in ("TRIM", "AT", "NORMALIZED") for t in tokens):
            # PostgreSQL lowers both TRIM(x, chars) and TRIM(chars FROM x)
            # to btrim(x, chars), and AT TIME ZONE to timezone(zone, value).
            native = _canonical_plan(tree, sql)["sql"]
            if not any(t.name in ("TRIM", "AT", "NORMALIZED") for t in _tokens(native)):
                return dict(sql=for_calcite(native, reserved)["sql"], planOnly=True)
        indices = {token.start: i for i, token in enumerate(tokens)}
        pairs = parentheses(tokens)
        changes = {}
        casts = []
        aliases = set()
        type_names = set()
        plan_only = False

        class Names(Visitor):
            def visit_FuncCall(self, ancestors, node):
                nonlocal plan_only
                if (node.funcname == (ast.String(sval="date_trunc"),) and len(node.args or ()) == 3
                        and node.location in indices):
                    token = tokens[indices[node.location]]
                    changes[token.start] = (token.end + 1, '"date_trunc"')
                    plan_only = True

            def visit_TypeCast(self, ancestors, node):
                nonlocal plan_only
                i = indices.get(node.typeName.location)
                type_names.add(node.typeName.location)
                infix = i is not None and i >= 2 and tokens[i-1].name == "TYPECAST"
                if (not infix and i is not None and i+1 < len(tokens) and tokens[i+1].name == "SCONST"
                        and isinstance(node.arg, ast.A_Const) and isinstance(node.arg.val, ast.String)
                        and len(node.typeName.names or ()) == 1
                        and node.typeName.names[0].sval in ("int2", "int4", "int8", "float4", "float8", "bool")):
                    name = node.typeName.names[0].sval
                    changes[tokens[i].start] = (tokens[i].end + 1, "CAST(")
                    end = tokens[i + 1].end + 1
                    changes[end] = (end, " AS " + name + ")")
                    plan_only = True
                    return
                if (i is not None and tokens[i].name == "INTERVAL" and not node.typeName.typmods
                        and isinstance(node.arg, ast.A_Const) and isinstance(node.arg.val, ast.String)):
                    start, end = (i - 2, i) if infix else (i, i + 1)
                    literal = start if infix else end
                    if (not infix and i >= 4 and i + 1 < len(tokens)
                            and [t.name for t in tokens[i-4:i]] == ["CAST", "ASCII_40", "SCONST", "AS"]
                            and tokens[i+1].name == "ASCII_41"):
                        start, end, literal = i - 4, i + 1, i - 2
                    if literal < len(tokens) and tokens[literal].name == "SCONST":
                        replacement = _interval(node.arg.val.sval)
                        if replacement:
                            changes[tokens[start].start] = (tokens[end].end + 1, replacement)
                            plan_only = True
                            return _select("SELECT " + replacement).targetList[0].val
                # Babel can bind :: to the preceding comparison or conjunction.
                # Make the native operand boundary explicit in the planning copy.
                if infix:
                    casts.append(_cast_span(node, tokens, indices, pairs))

            def visit_CommonTableExpr(self, ancestors, node):
                self.mark(node.location, [node.ctename])
                if node.ctematerialized != enums.CTEMaterialize.CTEMaterializeDefault:
                    node.ctematerialized = enums.CTEMaterialize.CTEMaterializeDefault

            def visit_Alias(self, ancestors, node):
                aliases.add(node.aliasname)

            def visit_ResTarget(self, ancestors, node):
                if node.name:
                    aliases.add(node.name)

            def mark(self, start, names):
                pos = indices.get(start)
                if pos is None:
                    return
                for name in names:
                    if pos >= len(tokens) or not name:
                        return
                    token = tokens[pos]
                    word = sql[token.start:token.end + 1]
                    if word.lower() == name and name in reserved:
                        changes[token.start] = (token.end + 1, '"' + name.replace('"', '""') + '"')
                    pos += 2

            def visit_ColumnRef(self, ancestors, node):
                self.mark(node.location, [part.sval for part in node.fields if isinstance(part, ast.String)])

            def visit_RangeVar(self, ancestors, node):
                self.mark(node.location, [v for v in (node.catalogname, node.schemaname, node.relname) if v])

        names = Names()
        names(tree)
        if None in casts:
            return _canonical_plan(tree, sql)
        for i, token in enumerate(tokens):
            word = sql[token.start:token.end + 1].lower()
            if token.name == "IDENT" and not word.isascii() and not word.startswith('"'):
                # PostgreSQL with UTF-8 folds only ASCII letters in unquoted names.
                raw = sql[token.start:token.end + 1]
                folded = "".join(c.lower() if c.isascii() else c for c in raw)
                changes[token.start] = (token.end + 1, '"' + folded + '"')
            if token.name == "SCONST" and word.startswith("$"):
                # Babel can mistake $$text$$ for an identifier. Verify the
                # adapted tree below and keep the original spelling for edits.
                raw = sql[token.start:token.end + 1]
                width = raw.index("$", 1) + 1
                changes[token.start] = (token.end + 1, "'" + raw[width:-width].replace("'", "''") + "'")
            if i and tokens[i - 1].name == "AS" and word in aliases and token.start not in type_names:
                names.mark(token.start, [word])
        for start, end in casts:
            stop, text = changes.get(start, (start, ""))
            changes[start] = (stop, "(" + text)
            changes[end] = (end, ")")
        for i, token in enumerate(tokens):
            if (token.name == "MATERIALIZED" and i and tokens[i - 1].name in ("AS", "NOT")
                    and i + 1 < len(tokens) and tokens[i + 1].name == "ASCII_40"):
                start = tokens[i - 1].start if tokens[i - 1].name == "NOT" else token.start
                changes[start] = (token.end + 1, " ")
                plan_only = True
        if not changes:
            return original
        quoted = sql
        for start, (end, name) in sorted(changes.items(), reverse=True):
            quoted = quoted[:start] + name + quoted[end:]
        try:
            if _select(quoted) == tree:
                return dict(sql=quoted, planOnly=plan_only)
        except ParseError:
            pass
        return _canonical_plan(tree, sql) if casts else original
    except (ValueError, KeyError, IndexError, ParseError, RecursionError):
        return original


def _scope(node, parent):
    if node.limitCount or node.limitOffset:
        return "page"
    if isinstance(parent, ast.SubLink):
        kind = parent.subLinkType
        if kind == enums.SubLinkType.EXISTS_SUBLINK:
            return "exists"
        if kind in (enums.SubLinkType.ANY_SUBLINK, enums.SubLinkType.ALL_SUBLINK):
            if not parent.operName:
                return "membership"
            if len(parent.operName) == 1 and parent.operName[0].sval in ("=", "<>", "<", ">", "<=", ">="):
                return "quantified"
    if isinstance(parent, ast.SelectStmt) and parent.op != enums.SetOperation.SETOP_NONE and not parent.all:
        return "set"
    if node.groupClause:
        output = [target.val for target in node.targetList]
        for key in node.groupClause:
            if isinstance(key, ast.A_Const) and isinstance(key.val, ast.Integer) and 1 <= key.val.ival <= len(output):
                continue
            if not isinstance(key, ast.ColumnRef) or key not in output:
                return "projection"
        return "group"
    return "projection"


def distinct_site(sql):
    """Bind the ordinary modifier to its owning SelectStmt, even across comments or nested queries."""
    if "distinct" not in sql.lower():
        return None
    try:
        tree = _select(sql)
        if tree is None:
            return None
        sites = []

        class Owners(Visitor):
            def visit_SelectStmt(self, ancestors, node):
                if node.distinctClause:
                    sites.append((node, ancestors.node if ancestors else None))

        Owners()(tree)
        if len(sites) != 1 or sites[0][0].distinctClause != (None,):
            return None
        node, parent = sites[0]
        tokens = _tokens(sql)
        modifiers = [b for a, b in zip(tokens, tokens[1:]) if a.name == "SELECT" and b.name == "DISTINCT"]
        if len(modifiers) != 1:
            return None
        modifier = modifiers[0]
        start, end = modifier.start, modifier.end + 1
        edited = sql[:start] + sql[end + int(sql.startswith(" ", end)):]
        node.distinctClause = None
        if _select(edited) != tree:
            return None
        # The editor and Java use UTF-16 indices, unlike the PostgreSQL token scanner.
        prefix = sql[:start]
        return dict(offset=len(prefix.encode("utf-16-le")) // 2, line=prefix.count("\n") + 1,
                    column=start - prefix.rfind("\n"), context=_scope(node, parent), edited=edited)
    except (ParseError, RecursionError):
        return None
