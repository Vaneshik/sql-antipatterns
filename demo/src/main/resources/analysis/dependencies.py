"""Column identities and functional dependencies within one PostgreSQL SELECT block."""
import re

from pglast import ast, enums


def range_tables(source, extended=False):
    """Yield visible table aliases and whether an enclosing join can synthesize NULLs."""
    if isinstance(source, ast.JoinExpr):
        if source.alias or source.isNatural or source.usingClause:
            raise ValueError("merged or renamed join fields")
        j = enums.JoinType
        yield from range_tables(source.larg, extended or source.jointype in (j.JOIN_RIGHT, j.JOIN_FULL))
        yield from range_tables(source.rarg, extended or source.jointype in (j.JOIN_LEFT, j.JOIN_FULL))
        return
    if (not isinstance(source, ast.RangeVar) or source.catalogname
            or source.alias and source.alias.colnames):
        raise ValueError("not a direct table")
    yield source, source.alias.aliasname if source.alias else source.relname, extended


def bindings(query, nodes, *, check_collation=True):
    sources = {}
    for item in query.fromClause:
        for source, alias, extended in range_tables(item):
            scans = [n for n in nodes.values() if n.get("table") and n["table"][-1] == source.relname
                     and (not source.schemaname or n["table"][:-1] == [source.schemaname])]
            if (alias in sources or len(scans) != 1 or not scans[0].get("builtin_aggregates")
                    or check_collation and scans[0].get("unsupported_collation")):
                raise ValueError("ambiguous or unsupported metadata")
            sources[alias] = (scans[0], extended)
    return sources


def column(expr, sources):
    if (not isinstance(expr, ast.ColumnRef) or len(expr.fields) > 2
            or not all(isinstance(part, ast.String) for part in expr.fields)):
        return None
    name = expr.fields[-1].sval
    aliases = [expr.fields[0].sval] if len(expr.fields) == 2 else sources
    matches = [(alias, name) for alias in aliases if alias in sources
               and any(f["name"] == name for f in sources[alias][0]["fields"])]
    return matches[0] if len(matches) == 1 else None


def equality_domain(ref, sources):
    table = sources[ref[0]][0]
    typ = next(f["type"] for f in table["fields"] if f["name"] == ref[1])
    if typ in ("SMALLINT", "INTEGER", "BIGINT"):
        return "integer"
    if table.get("builtin_text_equality") and re.fullmatch(r"VARCHAR(?:\(\d+\))?", typ):
        return "text"
    return None


def covers_key(table, fields, nonnull):
    """Ordinary UNIQUE determines a row only when all key components are non-NULL."""
    for kind, keys in table["keys"].items():
        for key in keys:
            names = {table["fields"][i]["name"] for i in key}
            if names and names <= fields and (kind == "strict" or names <= nonnull):
                return True
    return False


def group_row_bound(table, fixed):
    """Upper bound for a single base relation after fixing the grouping fields."""
    bounds = []
    for key in table["keys"]["strict"]:
        size = 1
        for i in key:
            field = table["fields"][i]
            if field["name"] in fixed:
                continue
            domain = {"BOOLEAN": 2, "SMALLINT": 2**16, "INTEGER": 2**32}.get(field["type"])
            if not domain:
                break
            # A nullable strict key comes from UNIQUE NULLS NOT DISTINCT.
            size *= domain + int(field["nullable"])
        else:
            bounds.append(size)
    return min(bounds, default=None)


def conjuncts(expr):
    if isinstance(expr, ast.BoolExpr) and expr.boolop == enums.BoolExprType.AND_EXPR:
        for term in expr.args:
            yield from conjuncts(term)
    elif expr is not None:
        yield expr


def _equal(expr):
    return (isinstance(expr, ast.A_Expr) and expr.kind == enums.A_Expr_Kind.AEXPR_OP
            and expr.name == (ast.String(sval="="),))


def join_fields(expr, sources):
    """All conjuncts must be ordinary equalities between the same two table aliases."""
    result = {}
    for term in conjuncts(expr):
        if not _equal(term):
            return None
        pair = {}
        domain = None
        for arg in (term.lexpr, term.rexpr):
            ref = column(arg, sources)
            if not ref or len(arg.fields) != 2:
                return None
            current = equality_domain(ref, sources)
            if not current or domain and current != domain:
                return None
            domain = current
            pair[ref[0]] = ref[1]
        if len(pair) != 2 or result and result.keys() != pair.keys():
            return None
        for alias, name in pair.items():
            result.setdefault(alias, set()).add(name)
    return result or None


def _predicate(expr, sources):
    """Facts required for the predicate to be TRUE, not merely non-false."""
    required, constants, equalities = set(), set(), []
    for term in conjuncts(expr):
        if isinstance(term, ast.NullTest) and term.nulltesttype == enums.NullTestType.IS_NOT_NULL:
            ref = column(term.arg, sources)
            if ref:
                required.add(ref)
        elif (isinstance(term, ast.A_Expr) and term.kind == enums.A_Expr_Kind.AEXPR_OP
              and len(term.name) == 1 and term.name[0].sval in ("=", "<>", ">", ">=", "<", "<=")):
            equality = _equal(term)
            left, right = term.lexpr, term.rexpr
            if isinstance(left, ast.A_Const):
                left, right = right, left
            a, b = column(left, sources), column(right, sources)
            domain = equality_domain(a, sources) if a else None
            if not domain or not equality and not sources[a[0]][0].get("builtin_predicates"):
                continue
            if b and equality_domain(b, sources) == domain:
                if equality:
                    equalities.append((a, b))
                required.update((a, b))
            elif isinstance(right, ast.A_Const) and (
                    domain == "integer" and isinstance(right.val, ast.Integer)
                    or domain == "text" and isinstance(right.val, ast.String)):
                required.add(a)
                if equality:
                    constants.add(a)
    return required, constants, equalities


class Dependencies:
    """Prove that fixing a group and an argument determines every input occurrence."""

    def __init__(self, query, sources):
        self.sources = sources
        self.required = {(alias, f["name"]) for alias, (table, extended) in sources.items()
                         if not extended for f in table["fields"] if not f["nullable"]}
        self.constants = set()
        self.equalities = []
        self.optional = {}

        def require(expr):
            required, constants, edges = _predicate(expr, sources)
            self.required.update(required)
            self.constants.update(constants)
            self.equalities.extend(edges)

        def visit(node):
            if isinstance(node, ast.RangeVar):
                return {node.alias.aliasname if node.alias else node.relname}
            if node.jointype == enums.JoinType.JOIN_INNER:
                require(node.quals)
                return visit(node.larg) | visit(node.rarg)
            if node.jointype == enums.JoinType.JOIN_FULL:
                # Neither subtree is guaranteed to have produced a real row.
                return set()
            left, right = node.larg, node.rarg
            if node.jointype == enums.JoinType.JOIN_RIGHT:
                left, right = right, left
            preserved = visit(left)
            # ON does not constrain a null-extended row. Record only the forward
            # dependency: a fixed preserved tuple has zero or one matching rows.
            if isinstance(right, ast.RangeVar):
                alias = right.alias.aliasname if right.alias else right.relname
                fields = join_fields(node.quals, sources)
                if fields and alias in fields and fields.keys() - {alias} <= preserved:
                    if covers_key(sources[alias][0], fields[alias], fields[alias]):
                        self.optional[alias] = preserved
                return preserved | {alias}
            return preserved

        for source in query.fromClause:
            visit(source)
        require(query.whereClause)

    def nonnull(self, ref, predicate):
        return ref in self.required or ref in _predicate(predicate, self.sources)[0]

    def unique_in_group(self, ref, group, predicate):
        # COUNT(DISTINCT x) ignores rows where x is NULL. The same condition
        # must remain in the output as COUNT(x) unless x is independently non-NULL.
        _, unique = self.closure(set(group) | {ref}, predicate, {ref})
        return unique

    def closure(self, columns, predicate=None, nonnull=()):
        """Return all determined fields and whether they identify an input occurrence."""
        required, constants, edges = _predicate(predicate, self.sources)
        present = self.required | required | set(nonnull)
        fixed = self.constants | constants | set(columns)
        edges.extend(self.equalities)
        determined = set()
        while True:
            previous = len(fixed), len(determined)
            for a, b in edges:
                if a in fixed or b in fixed:
                    fixed.update((a, b))
            for alias, (table, extended) in self.sources.items():
                if alias in determined:
                    continue
                if extended:
                    if alias not in self.optional or not self.optional[alias] <= determined:
                        continue
                else:
                    known = {name for owner, name in fixed if owner == alias}
                    valid = {name for owner, name in present if owner == alias}
                    if not covers_key(table, known, valid):
                        continue
                determined.add(alias)
                fixed.update((alias, f["name"]) for f in table["fields"])
            if len(determined) == len(self.sources):
                return fixed, True
            if previous == (len(fixed), len(determined)):
                return fixed, False
