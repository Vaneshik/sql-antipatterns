"""Mandatory equality paths in one PostgreSQL inner-join block."""
from collections import defaultdict, deque

from pglast import ast, enums, scan
from pglast.parser import ParseError
from pglast.stream import RawStream
from pglast.visitors import Visitor

from dependencies import Dependencies, bindings, column, conjuncts, covers_key, equality_domain, join_fields
from expressions import and_terms, column_parts, render_edit, require_total
from postgres_ast import _select
from ranges import expensive_probe


def _conditions(source):
    if isinstance(source, ast.RangeVar):
        return
    if not isinstance(source, ast.JoinExpr) or source.jointype != enums.JoinType.JOIN_INNER:
        raise ValueError("a null-extended row need not satisfy ON")
    yield from _conditions(source.larg)
    yield from _conditions(source.rarg)
    if source.quals:
        yield source, "quals"


def _path(edges, start, end):
    prev = {start: None}
    todo = deque([start])
    while todo:
        current = todo.popleft()
        if current == end:
            chain = []
            while current:
                chain.append(RawStream()(ast.ColumnRef(fields=column_parts(*current))))
                current = prev[current]
            return " = ".join(reversed(chain))
        for other in edges[current]:
            if other not in prev:
                prev[other] = current
                todo.append(other)
    return None


def _edge(term, sources):
    if (isinstance(term, ast.A_Expr) and term.kind == enums.A_Expr_Kind.AEXPR_OP
            and term.name == (ast.String(sval="="),)):
        left, right = column(term.lexpr, sources), column(term.rexpr, sources)
        # A zero-length path is not a witness. x = x filters out NULL.
        if (left and right and left != right and equality_domain(left, sources) == "integer"
                and equality_domain(right, sources) == "integer"):
            return left, right
    return None


def _transparent(value, sources):
    if isinstance(value, ast.ColumnRef):
        return isinstance(value.fields[-1], ast.A_Star) or column(value, sources) is not None
    if (not isinstance(value, ast.FuncCall) or len(value.funcname) != 1
            or value.over or value.agg_filter or value.agg_order or value.agg_within_group or value.func_variadic
            or value.funcname[0].sval not in ("min", "max", "count")):
        return False
    return value.agg_star or len(value.args or ()) == 1 and column(value.args[0], sources) is not None


def _share_aggregate(query, sources, scopes):
    """Make aggregate calls identical when their integer arguments agree on every input row."""
    groups = defaultdict(list)
    for target in query.targetList:
        call = target.val
        if (not isinstance(call, ast.FuncCall) or call.agg_star
                or call.funcname[0].sval == "count" and not call.agg_distinct):
            continue
        ref = column(call.args[0], sources)
        if equality_domain(ref, sources) == "integer":
            typ = sources[ref[0]][0]["pg_types"][ref[1]]
            groups[call.funcname[0].sval, call.agg_distinct, tuple(typ)].append((ref, call))
    if not any(len(group) > 1 for group in groups.values()):
        return None
    edges = defaultdict(list)
    for owner, attr in scopes:
        for term in conjuncts(getattr(owner, attr)):
            edge = _edge(term, sources)
            if edge:
                x, y = edge
                edges[x].append(y)
                edges[y].append(x)
    for group in groups.values():
        for i, (ref, call) in enumerate(group):
            for other, earlier in group[:i]:
                if other == ref:
                    continue
                proof = _path(edges, ref, other)
                if proof:
                    call.args = earlier.args
                    result = render_edit(query, "shared-key-aggregate")
                    if not result:
                        raise ValueError("aggregate replacement did not round-trip")
                    result["proof"] = proof
                    return result
    return None


def _foreign_links(join, sources):
    fields = join_fields(join.quals, sources)
    if not fields:
        return
    for leaf, keep in ((join.larg, join.rarg), (join.rarg, join.larg)):
        if not isinstance(leaf, ast.RangeVar):
            continue
        parent = leaf.alias.aliasname if leaf.alias else leaf.relname
        if parent not in fields:
            continue
        child = next(a for a in fields if a != parent)
        p, c = sources[parent][0], sources[child][0]
        if not covers_key(p, fields[parent], fields[parent]):
            continue
        pairs = set()
        for term in conjuncts(join.quals):
            a, b = column(term.lexpr, sources), column(term.rexpr, sources)
            pairs.add((a[1], b[1]) if a[0] == parent else (b[1], a[1]))
        for fk in c.get("foreign_keys", ()):
            # Compare pairs, not sets of columns. A swapped composite key
            # can still be unique and point to a completely different row.
            if (fk["parent"] == p["relation_id"]
                    and pairs == set(zip(fk["referenced"], fk["fields"], strict=True))):
                yield parent, child, dict(pairs), keep


def _without(node, join, keep):
    if node is join:
        return keep
    if isinstance(node, ast.JoinExpr):
        node.larg = _without(node.larg, join, keep)
        node.rarg = _without(node.rarg, join, keep)
    return node


def _parent_uses(query, sources, scopes, join, parent, child, mapping):
    p, c = sources[parent][0], sources[child][0]
    changes = []

    class Uses(Visitor):
        def visit_ColumnRef(self, ancestors, node):
            ref = column(node, sources)
            if not ref:
                raise ValueError("unbound or expanded field")
            if ref[0] != parent:
                return
            name = mapping.get(ref[1])
            if name is None or p["pg_types"][ref[1]] != c["pg_types"][name]:
                raise ValueError("observable parent field")
            changes.append((node, ref[1], name))

    for expr in (query.targetList, query.groupClause, query.havingClause,
                 *(getattr(n, attr) for n, attr in scopes if n is not join)):
        if expr:
            Uses()(expr)
    return changes


def _remove_parent(query, sources, scopes):
    if not any(t.get("foreign_keys") for t, _ in sources.values()):
        return None
    for join, _ in reversed(scopes):
        if not isinstance(join, ast.JoinExpr):
            continue
        for parent, child, mapping, keep in _foreign_links(join, sources):
            try:
                changes = _parent_uses(query, sources, scopes, join, parent, child, mapping)
            except ValueError:
                continue
            # A missing point lookup can prevent a full scan of the detail
            # table. The constraint proves equivalence, not the cost of a miss.
            preview = False
            if expensive_probe(sources[child][0], mapping.values()):
                fixed, _ = Dependencies(query, sources).closure(set())
                preview = all((child, field) in fixed for field in mapping.values())
            for node, old, new in changes:
                for target in query.targetList:
                    if target.val is node and not target.name and old != new:
                        target.name = old
                node.fields = column_parts(child, new)
            query.fromClause = tuple(_without(t, join, keep) for t in query.fromClause)
            # A foreign key need not have a parent when any component is
            # NULL. The original strict equality rejected those occurrences.
            terms = list(conjuncts(query.whereClause))
            for field in sources[child][0]["fields"]:
                if field["nullable"] and field["name"] in mapping.values():
                    arg = ast.ColumnRef(fields=column_parts(child, field["name"]))
                    terms.append(ast.NullTest(arg=arg, nulltesttype=enums.NullTestType.IS_NOT_NULL, argisrow=False))
            query.whereClause = and_terms(terms) if terms else None
            result = render_edit(query, "foreign-key-preview" if preview else "foreign-key-join")
            if not result:
                raise ValueError("foreign-key edit did not round-trip")
            result["proof"] = f"Проверенный внешний ключ {child} → {parent} покрывает все равенства соединения."
            if preview:
                result["proof"] += (" Если ключ не найден, исходный JOIN может пропустить чтение деталей. "
                                    "После замены возможен полный просмотр большой таблицы без индекса по связи.")
            return result
    return None


def simplify(sql, nodes):
    try:
        query = _select(sql)
        if (not query or query.withClause or query.op or query.intoClause or query.lockingClause
                or query.windowClause or query.limitCount or query.limitOffset or query.sortClause
                or query.distinctClause or not query.fromClause):
            return None
        tables = {tuple(n["table"]): n for n in nodes.values() if n.get("table")}
        sources = bindings(query, tables, check_collation=False)
        if (len(sources) < 2 or not all(t.get("builtin_predicates") for t, _ in sources.values())
                or any(not _transparent(t.val, sources) for t in query.targetList)
                or any(not column(g, sources) for g in query.groupClause or ())
                or any(t.name in ("SQL_COMMENT", "C_COMMENT") for t in scan(sql))):
            return None
        having = query.havingClause
        if having and not (isinstance(having, ast.A_Expr) and having.kind == enums.A_Expr_Kind.AEXPR_OP
                and len(having.name) == 1 and having.name[0].sval in ("=", "<>", "<=", ">=", "<", ">")
                and isinstance(having.lexpr, ast.FuncCall) and _transparent(having.lexpr, sources)
                and having.lexpr.funcname[0].sval == "count"
                and isinstance(having.rexpr, ast.A_Const) and isinstance(having.rexpr.val, ast.Integer)):
            return None
        scopes = [item for source in query.fromClause for item in _conditions(source)]
        if query.whereClause:
            scopes.append((query, "whereClause"))
        shared = _share_aggregate(query, sources, scopes)
        if shared or any(table.get("unsupported_collation") for table, _ in sources.values()):
            return shared
        for owner, attr in scopes:
            require_total(getattr(owner, attr), sources, {})
        pruned = _remove_parent(query, sources, scopes)
        if pruned or having:
            return pruned
        # Only retained conjuncts enter the graph. Every deletion must still
        # have a nonempty witness after all the other deletions in this pass.
        edges = defaultdict(list)
        proof = None
        removed = 0
        for owner, attr in scopes:
            terms = list(conjuncts(getattr(owner, attr)))
            keep = []
            for i, term in enumerate(terms):
                edge = _edge(term, sources)
                if edge:
                    x, y = edge
                    path = _path(edges, x, y)
                    if path and (owner is query or keep or i + 1 < len(terms)):
                        removed += 1
                        proof = proof or path
                        continue
                    edges[x].append(y)
                    edges[y].append(x)
                keep.append(term)
            if len(keep) != len(terms):
                setattr(owner, attr, and_terms(keep) if keep else None)
        if not removed:
            return None
        result = render_edit(query, "transitive-equality")
        if result:
            result["proof"] = f"Условие следует из цепочки {proof}. Удалено равенств — {removed}."
        return result
    except (ValueError, KeyError, IndexError, StopIteration, ParseError, RecursionError):
        return None
