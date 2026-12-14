package io.github.vaneshik.sqlantipatterns;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.calcite.schema.SchemaPlus;
import org.apache.calcite.sql.JoinType;
import org.apache.calcite.sql.SqlCall;
import org.apache.calcite.sql.SqlDataTypeSpec;
import org.apache.calcite.sql.SqlIdentifier;
import org.apache.calcite.sql.SqlJoin;
import org.apache.calcite.sql.SqlKind;
import org.apache.calcite.sql.SqlNode;
import org.apache.calcite.sql.SqlNodeList;
import org.apache.calcite.sql.SqlNumericLiteral;
import org.apache.calcite.sql.SqlSelect;
import org.apache.calcite.sql.SqlUtil;
import org.apache.calcite.sql.SqlWith;
import org.apache.calcite.sql.SqlWithItem;
import org.apache.calcite.sql.fun.SqlStdOperatorTable;
import org.apache.calcite.sql.util.SqlBasicVisitor;
import org.apache.calcite.sql.validate.SqlValidatorUtil;

/** Translate PostgreSQL grouping dependencies for Calcite on the validation tree only. */
final class PostgresGrouping {
    private record Source(Map<String, PostgresSchema.Column> columns, Set<String> primary) {}

    // At this point calls such as SUM are still unresolved. Their arguments
    // are evaluated before grouping and must not become extra group keys.
    private static final Set<String> AGGREGATES = PostgresPlanner.LIBRARY.getOperatorList().stream()
            .filter(op -> op.isAggregator()).map(op -> op.getName().toUpperCase(Locale.ROOT))
            .collect(Collectors.toUnmodifiableSet());

    private final Map<String, Source> sources = new HashMap<>();
    private final Set<String> common = new HashSet<>();
    private final Map<String, String> mergedOwners = new HashMap<>();
    private boolean complete = true;

    PostgresGrouping(SqlNode from, SchemaPlus schema, List<SqlWithItem> visible) {
        bind(from, schema, visible);
        if (!(from instanceof SqlJoin join)) {
            return;
        }
        if (join.getCondition() instanceof SqlNodeList using) {
            for (SqlNode node : using) {
                if (node instanceof SqlIdentifier key && key.isSimple()) {
                    common.add(key.getSimple());
                }
            }
        }
        String left = SqlValidatorUtil.alias(join.getLeft());
        String right = SqlValidatorUtil.alias(join.getRight());
        if (!complete || !sources.containsKey(left) || !sources.containsKey(right)) {
            return;
        }
        var a = sources.get(left).columns();
        var b = sources.get(right).columns();
        if (join.isNatural()) {
            common.addAll(a.keySet());
            common.retainAll(b.keySet());
        }
        // PostgreSQL prefers a plain input Var for USING. A coercion can switch
        // sides, and FULL JOIN produces a COALESCE rather than either input.
        if (join.getJoinType() != JoinType.FULL) {
            for (String name : common) {
                var x = a.get(name);
                var y = b.get(name);
                if (x != null && y != null && x.postgresType().equals(y.postgresType())
                        && !x.postgresType().equals("opaque") && x.modifier() == y.modifier()
                        && !x.hasUnsupportedCollation() && !y.hasUnsupportedCollation()) {
                    mergedOwners.put(name, join.getJoinType() == JoinType.RIGHT ? right : left);
                }
            }
        }
    }

    Set<String> common() {
        return common;
    }

    private void bind(SqlNode from, SchemaPlus schema, List<SqlWithItem> visible) {
        if (from instanceof SqlJoin join) {
            bind(join.getLeft(), schema, visible);
            bind(join.getRight(), schema, visible);
            return;
        }
        var source = source(from, schema, visible);
        if (source == null) {
            complete = false;
        } else {
            sources.put(SqlValidatorUtil.alias(from), source);
        }
    }

    private static Source source(SqlNode from, SchemaPlus schema, List<SqlWithItem> visible) {
        if (!(SqlUtil.stripAs(from) instanceof SqlIdentifier table)) {
            return null;
        }
        for (int i = visible.size() - 1; i >= 0; i--) {
            var cte = visible.get(i);
            if (cte.name.names.equals(table.names)) {
                if (cte.recursive.booleanValue() || cte.columnList != null
                        || from instanceof SqlCall alias && alias.operandCount() != 2) {
                    return null;
                }
                return projected(cte.query, schema, visible.subList(0, i));
            }
        }
        var owner = table.isSimple() ? schema : schema.getSubSchema(table.names.getFirst());
        if (owner == null || !(owner.getTable(table.names.getLast()) instanceof PostgresSchema.KeyMetadata keys)) {
            return null;
        }
        var columns = new HashMap<String, PostgresSchema.Column>();
        var primary = new HashSet<String>();
        var fields = keys.columns();
        var key = keys.primaryKey();
        for (int i = 0; i < fields.size(); i++) {
            var field = fields.get(i);
            String name = field.name();
            if (from instanceof SqlCall alias && i + 2 < alias.operandCount()
                    && alias.operand(i + 2) instanceof SqlIdentifier renamed) {
                name = renamed.getSimple();
            }
            if (columns.put(name, field) != null) {
                return null;
            }
            if (key.contains(field.name())) {
                primary.add(name);
            }
        }
        return new Source(columns, primary);
    }

    // Direct projections preserve their field types. PostgreSQL does not
    // grant grouping by a CTE's underlying primary key.
    private static Source projected(SqlNode query, SchemaPlus schema, List<SqlWithItem> visible) {
        if (query instanceof SqlWith nested) {
            var scope = new java.util.ArrayList<>(visible);
            nested.withList.forEach(item -> scope.add((SqlWithItem) item));
            return projected(nested.body, schema, scope);
        }
        if (!(query instanceof SqlSelect select) || select.getFrom() == null
                || !(SqlUtil.stripAs(select.getFrom()) instanceof SqlIdentifier)) {
            return null;
        }
        var input = source(select.getFrom(), schema, visible);
        if (input == null) {
            return null;
        }
        var columns = new HashMap<String, PostgresSchema.Column>();
        for (SqlNode field : select.getSelectList()) {
            if (!(SqlUtil.stripAs(field) instanceof SqlIdentifier ref) || ref.isStar()
                    || ref.names.size() > 2 || !ref.isSimple()
                    && !ref.names.getFirst().equals(SqlValidatorUtil.alias(select.getFrom()))) {
                return null;
            }
            var column = input.columns().get(ref.names.getLast());
            if (column == null || columns.put(SqlValidatorUtil.alias(field), column) != null) {
                return null;
            }
        }
        return new Source(columns, Set.of());
    }

    private String owner(SqlIdentifier column) {
        String name = column.names.getLast();
        if (column.names.size() == 2) {
            String alias = column.names.getFirst();
            return sources.containsKey(alias) && sources.get(alias).columns().containsKey(name) ? alias : null;
        }
        if (!complete || !column.isSimple()) {
            return null;
        }
        if (common.contains(name)) {
            return mergedOwners.get(name);
        }
        String owner = null;
        for (var entry : sources.entrySet()) {
            if (entry.getValue().columns().containsKey(name)) {
                if (owner != null) {
                    return null;
                }
                owner = entry.getKey();
            }
        }
        return owner;
    }

    private SqlNode resolveAlias(SqlNode key, SqlNodeList fields) {
        if (key instanceof SqlCall call && (call.getKind() == SqlKind.GROUPING_SETS
                || call.getKind() == SqlKind.ROLLUP || call.getKind() == SqlKind.CUBE)) {
            for (int i = 0; i < call.operandCount(); i++) {
                call.setOperand(i, resolveAlias(call.operand(i), fields));
            }
        }
        // Only a stand-alone output name can act as an alias. An input name wins.
        if (key instanceof SqlIdentifier id && id.isSimple() && complete && !sources.containsKey(id.getSimple())
                && sources.values().stream().noneMatch(t -> t.columns().containsKey(id.getSimple()))) {
            var matches = fields.stream().filter(f -> f.getKind() == SqlKind.AS
                    && id.getSimple().equals(SqlValidatorUtil.alias(f))).toList();
            if (matches.size() == 1) {
                var value = SqlUtil.stripAs(matches.getFirst());
                if (value instanceof SqlIdentifier || value instanceof SqlCall && !value.isA(SqlKind.QUERY)) {
                    return SqlNode.clone(value);
                }
            }
        }
        return key;
    }

    void expand(SqlSelect select, SqlNodeList order) {
        if (order != null) {
            order.accept(new SqlBasicVisitor<Void>() {
                @Override
                public Void visit(SqlCall call) {
                    if (call.isA(SqlKind.QUERY)) {
                        return null;
                    }
                    // Both substring(varchar, ...) and substring(varchar::text, ...)
                    // invoke PostgreSQL's text overload. Keep casts that can truncate.
                    if (call.getOperator() == SqlStdOperatorTable.SUBSTRING
                            && call.operand(0) instanceof SqlCall cast && cast.getKind() == SqlKind.CAST
                            && cast.operand(0) instanceof SqlIdentifier id && cast.operand(1) instanceof SqlDataTypeSpec spec
                            && spec.getTypeName().isSimple() && !spec.getTypeName().isComponentQuoted(0)
                            && spec.getTypeName().getSimple().equals("text")) {
                        var origin = sources.get(owner(id));
                        if (origin != null && Set.of("text", "varchar").contains(
                                origin.columns().get(id.names.getLast()).postgresType())) {
                            call.setOperand(0, id);
                        }
                    }
                    return super.visit(call);
                }
            });
        }
        var group = select.getGroup();
        var fields = select.getSelectList();
        for (int i = 0; i < group.size(); i++) {
            group.set(i, resolveAlias(group.get(i), fields));
        }
        var grouped = new HashMap<String, Set<String>>();
        var mergedRefs = new HashSet<List<String>>();
        for (SqlNode key : group) {
            if (key instanceof SqlNumericLiteral ordinal && ordinal.isInteger()
                    && ordinal.toString().matches("[1-9][0-9]{0,5}") && ordinal.intValue(true) <= fields.size()
                    && fields.stream().noneMatch(f -> f instanceof SqlIdentifier id && id.isStar())) {
                key = SqlUtil.stripAs(fields.get(ordinal.intValue(true) - 1));
            }
            if (key instanceof SqlIdentifier column && !column.isStar()) {
                var alias = owner(column);
                if (alias != null) {
                    grouped.computeIfAbsent(alias, k -> new HashSet<>()).add(column.names.getLast());
                    mergedRefs.add(column.names);
                }
            } else if (key.getKind() == SqlKind.GROUPING_SETS || key.getKind() == SqlKind.ROLLUP
                    || key.getKind() == SqlKind.CUBE || key.getKind() == SqlKind.GROUP_BY_DISTINCT) {
                return;
            }
        }
        // A primary key determines the other columns of this occurrence of the table,
        // even on the nullable side of a join. An equal key of a neighbour does not.
        var dependent = new SqlBasicVisitor<Void>() {
            @Override
            public Void visit(SqlCall call) {
                if (call.isA(SqlKind.QUERY) || call.getKind() == SqlKind.FILTER || call.getKind() == SqlKind.WITHIN_GROUP
                        || call.getOperator().isAggregator() || AGGREGATES.contains(call.getOperator().getName().toUpperCase(Locale.ROOT))) {
                    return null;
                }
                return super.visit(call);
            }

            @Override
            public Void visit(SqlIdentifier column) {
                if (column.isStar()) {
                    return null;
                }
                var alias = owner(column);
                // A qualified outer reference is constant during one correlated
                // execution. Do not turn an empty grouping set into a normal group.
                if (complete && !grouped.isEmpty() && column.names.size() == 2
                        && !sources.containsKey(column.names.getFirst()) && mergedRefs.add(column.names)) {
                    group.add(SqlNode.clone(column));
                    return null;
                }
                var names = grouped.get(alias);
                if (names != null) {
                    var primary = sources.get(alias).primary();
                    String name = column.names.getLast();
                    // Calcite represents an unqualified USING key as COALESCE even on a LEFT JOIN.
                    if (!primary.isEmpty() && names.containsAll(primary) && mergedRefs.add(column.names)
                            && (names.add(name) || alias.equals(mergedOwners.get(name)))) {
                        group.add(SqlNode.clone(column));
                    }
                }
                return null;
            }
        };
        for (SqlNode field : fields) {
            SqlUtil.stripAs(field).accept(dependent);
        }
        if (select.getHaving() != null) {
            select.getHaving().accept(dependent);
        }
        if (order != null) {
            for (SqlNode term : order) {
                while (term.getKind() == SqlKind.DESCENDING || term.getKind() == SqlKind.NULLS_FIRST
                        || term.getKind() == SqlKind.NULLS_LAST) {
                    term = ((SqlCall) term).operand(0);
                }
                if (term instanceof SqlIdentifier id && id.isSimple()
                        && fields.stream().anyMatch(f -> id.getSimple().equals(SqlValidatorUtil.alias(f)))) {
                    continue;
                }
                term.accept(dependent);
            }
        }
    }
}
