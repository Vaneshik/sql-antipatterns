package io.github.vaneshik.sqlantipatterns;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.apache.calcite.rel.type.RelDataType;
import org.apache.calcite.rel.type.RelDataTypeFactory;
import org.apache.calcite.schema.SchemaPlus;
import org.apache.calcite.schema.Statistic;
import org.apache.calcite.schema.Statistics;
import org.apache.calcite.schema.impl.AbstractSchema;
import org.apache.calcite.schema.impl.AbstractTable;
import org.apache.calcite.sql.JoinConditionType;
import org.apache.calcite.sql.SqlCall;
import org.apache.calcite.sql.SqlDynamicParam;
import org.apache.calcite.sql.SqlIdentifier;
import org.apache.calcite.sql.SqlJoin;
import org.apache.calcite.sql.SqlKind;
import org.apache.calcite.sql.SqlNode;
import org.apache.calcite.sql.SqlNodeList;
import org.apache.calcite.sql.SqlOrderBy;
import org.apache.calcite.sql.SqlSelect;
import org.apache.calcite.sql.SqlUtil;
import org.apache.calcite.sql.SqlWith;
import org.apache.calcite.sql.SqlWithItem;
import org.apache.calcite.sql.fun.SqlStdOperatorTable;
import org.apache.calcite.sql.parser.SqlParseException;
import org.apache.calcite.sql.parser.SqlParserPos;
import org.apache.calcite.sql.parser.SqlParserUtil;
import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.sql.util.SqlBasicVisitor;
import org.apache.calcite.sql.util.SqlShuttle;
import org.apache.calcite.sql.validate.SqlValidatorUtil;
import org.apache.calcite.tools.Frameworks;
import org.apache.calcite.util.ImmutableBitSet;

public final class PostgresSchema {
    /** Two reads can share a scan only for a plain source with no implicit row policies. */
    public interface StableScan {}

    /** A plain relation where COUNT(*) and its comparison with zero resolve to built-ins. */
    interface CountSource extends StableScan {}

    /** No visible user overload can change the semantics of an aggregate call. */
    interface AggregateSource extends CountSource {}

    interface TextSemantics {
        boolean hasUnsupportedCollation();
    }

    record NullableKey(ImmutableBitSet columns, boolean nullsNotDistinct) {}

    interface KeyMetadata {
        long relationId();
        List<PostgresCatalog.ForeignKey> foreignKeys();
        List<NullableKey> nullableKeys();
        Set<String> primaryKey();
        List<Column> columns();
        List<String> btreeHeads();
        boolean builtinTextEquality();
        boolean builtinPredicates();
        boolean hashPressure();
        double estimatedRows();
        List<PostgresCatalog.Estimate> estimates();
        List<String> numericChecks();
        Set<String> overloads();
    }

    private static Set<List<String>> referencedTables(SqlNode query) {
        Set<List<String>> tables = new LinkedHashSet<>();
        visitSelects(query, (select, visible, order) -> collectTables(select.getFrom(), tables, visible));
        return tables;
    }

    static String proofBarrier(SqlNode query, SchemaPlus schema) {
        Set<String> visible = new HashSet<>();
        for (var name : referencedTables(query)) {
            var owner = name.size() == 1 ? schema : schema.getSubSchema(name.getFirst());
            if (owner == null || !(owner.getTable(name.getLast()) instanceof KeyMetadata table)) {
                continue;
            }
            if (!(table instanceof StableScan)) {
                return "План использует представление, наследование или политику доступа к строкам. "
                        + "Побочные эффекты чтения и кратность строк требуют отдельной проверки.";
            }
            visible.addAll(table.overloads());
        }
        if (visible.isEmpty()) {
            return null;
        }
        boolean comparison = visible.stream().anyMatch(Set.of("=", "<>", "<", ">", "<=", ">=")::contains);
        boolean pattern = visible.stream().anyMatch(Set.of("~~", "!~~", "~~*", "!~~*")::contains);
        if (SqlUtil.containsCall(query, call ->
                visible.contains(call.getOperator().getName().toLowerCase(Locale.ROOT))
                || pattern && call.getKind() == SqlKind.LIKE
                || comparison && (call.isA(SqlKind.COMPARISON) || call.getKind() == SqlKind.BETWEEN
                        || call.getKind() == SqlKind.CASE || call.getKind() == SqlKind.NULLIF
                        || call.getKind() == SqlKind.IN || call.getKind() == SqlKind.NOT_IN
                        || call.getKind() == SqlKind.ALL || call.getKind() == SqlKind.SOME
                        || call instanceof SqlJoin join && (join.isNatural() || join.getConditionType() == JoinConditionType.USING)))) {
            return "В search_path видны пользовательские перегрузки функций или операторов запроса. "
                    + "Семантика встроенных операций не гарантирована.";
        }
        return null;
    }

    // Only the syntax check sees PostgreSQL parameter numbers. Preserve the
    // JDBC text for Calcite, including question marks in literals and comments.
    private static String nativeStatement(String text, PostgresPlanner.Parsed parsed) {
        if (!text.contains("?") || !parsed.sql().equals(text)) {
            return text;
        }
        var markers = new java.util.TreeMap<Integer, Integer>(java.util.Comparator.reverseOrder());
        parsed.query().accept(new SqlBasicVisitor<Void>() {
            @Override
            public Void visit(SqlDynamicParam parameter) {
                var pos = parameter.getParserPosition();
                int offset = SqlParserUtil.lineColToIndex(text, pos.getLineNum(), pos.getColumnNum());
                if (offset >= 0 && offset < text.length() && text.charAt(offset) == '?') {
                    markers.put(offset, parameter.getIndex() + 1);
                }
                return null;
            }
        });
        var copy = new StringBuilder(text);
        markers.forEach((offset, index) -> copy.replace(offset, offset + 1, "$" + index));
        return copy.toString();
    }

    public static SchemaPlus load(Connection connection, String sql) throws SQLException, SqlParseException {
        if (!"PostgreSQL".equals(connection.getMetaData().getDatabaseProductName())) {
            throw new IllegalArgumentException("MVP поддерживает подключения PostgreSQL.");
        }
        String queryText = Analyzer.statement(sql);
        var parsed = PostgresPlanner.parse(queryText);
        // Babel also accepts other dialects, including LIMIT offset, count.
        // Validate the native read statement before looking up its tables.
        String syntaxError = DialectAnalysis.inspect(nativeStatement(queryText, parsed), "postgres").error();
        if (!syntaxError.isEmpty()) {
            throw new SqlParseException(syntaxError, SqlParserPos.ZERO, new int[0][], new String[0], null);
        }
        var query = parsed.query();
        var tables = referencedTables(query);
        boolean estimateDistinct = tables.size() == 1 && SqlUtil.containsCall(query, call ->
                call.getFunctionQuantifier() != null && call.getOperator().getName().equalsIgnoreCase("count"))
                || tables.size() == 2 && SqlUtil.containsCall(query, call ->
                        call instanceof SqlSelect select && select.isDistinct() && select.getWhere() != null);
        boolean division = SqlUtil.containsCall(query, call -> call.getKind() == SqlKind.DIVIDE);
        SchemaPlus root = create(PostgresCatalog.read(connection, List.copyOf(tables), estimateDistinct, division));
        PostgresRoutine.register(connection, query, root);
        return root;
    }

    static SchemaPlus create(List<PostgresCatalog.Relation> relations) throws SQLException {
        SchemaPlus root = Frameworks.createRootSchema(true);
        boolean hasUnsupportedCollation = relations.stream().flatMap(t -> t.columns().stream())
                .anyMatch(Column::hasUnsupportedCollation);
        for (var relation : relations) {
            var columns = relation.columns();
            List<ImmutableBitSet> keys = new ArrayList<>();
            List<NullableKey> nullableKeys = new ArrayList<>();
            Set<String> primary = new LinkedHashSet<>();
            var positions = new HashMap<Integer, Integer>();
            for (int i = 0; i < columns.size(); i++) {
                positions.put(columns.get(i).number(), i);
            }
            for (var index : relation.indexes()) {
                var fields = ImmutableBitSet.builder();
                for (int number : index.attributes()) {
                    var position = positions.get(number);
                    if (position == null) {
                        throw new SQLException("В ключе PostgreSQL встретилась неизвестная позиция столбца.");
                    }
                    fields.set(position);
                }
                var key = fields.build();
                if (key.stream().allMatch(i -> columns.get(i).notNull())) {
                    keys.add(key);
                    if (index.primaryKey()) {
                        key.forEach(i -> primary.add(columns.get(i).name()));
                    }
                } else {
                    nullableKeys.add(new NullableKey(key, index.nullsEqual()));
                }
            }
            boolean unsupportedCollation = columns.stream().anyMatch(Column::hasUnsupportedCollation);
            class Relation extends AbstractTable implements TextSemantics, KeyMetadata {
                @Override
                public long relationId() {
                    return relation.id();
                }

                @Override
                public List<PostgresCatalog.ForeignKey> foreignKeys() {
                    return relation.foreignKeys();
                }

                @Override
                public boolean hasUnsupportedCollation() {
                    return unsupportedCollation;
                }

                private boolean trusted(ImmutableBitSet key) {
                    // A join can take its comparison collation from the other operand.
                    return !hasUnsupportedCollation || key.stream().noneMatch(i -> columns.get(i).collatable());
                }

                @Override
                public List<NullableKey> nullableKeys() {
                    return nullableKeys.stream().filter(key -> trusted(key.columns())).toList();
                }

                @Override
                public Set<String> primaryKey() {
                    return Set.copyOf(primary);
                }

                @Override
                public List<Column> columns() {
                    return columns;
                }

                @Override
                public List<String> btreeHeads() {
                    return relation.btreeHeads();
                }

                @Override
                public boolean builtinTextEquality() {
                    return !relation.overloads().contains("=") && !hasUnsupportedCollation;
                }

                @Override
                public boolean builtinPredicates() {
                    return relation.builtinPredicates();
                }

                @Override
                public boolean hashPressure() {
                    return relation.hashPressure();
                }

                @Override
                public double estimatedRows() {
                    return relation.estimatedRows();
                }

                @Override
                public List<PostgresCatalog.Estimate> estimates() {
                    return relation.estimates();
                }

                @Override
                public List<String> numericChecks() {
                    return relation.numericChecks();
                }

                @Override
                public Set<String> overloads() {
                    return relation.overloads();
                }

                @Override
                public RelDataType getRowType(RelDataTypeFactory factory) {
                    var builder = factory.builder();
                    for (Column column : columns) {
                        builder.add(column.name(), column.type(factory)).nullable(!column.notNull());
                    }
                    return builder.build();
                }

                @Override
                public Statistic getStatistic() {
                    return Statistics.of(null, keys.stream().filter(this::trusted).toList(), List.of(), List.of());
                }
            }
            class PlainTable extends Relation implements StableScan {}
            class CountTable extends PlainTable implements CountSource {}
            class AggregateTable extends CountTable implements AggregateSource {}
            Relation table = relation.stable() ? new PlainTable() : new Relation();
            if (relation.stable() && relation.builtinCount()) {
                table = relation.builtinAggregates() ? new AggregateTable() : new CountTable();
            }
            SchemaPlus schema = root.getSubSchema(relation.schema());
            if (schema == null) {
                schema = root.add(relation.schema(), new AbstractSchema());
            }
            schema.add(relation.name(), table);
            if (relation.unqualified()) {
                root.add(relation.name(), table);
            }
        }
        return root;
    }

    private interface SelectVisitor {
        void visit(SqlSelect select, List<SqlWithItem> visible, SqlNodeList order);
    }

    // A non-recursive CTE comes into scope only after its own definition.
    private static void visitSelects(SqlNode query, SelectVisitor action) {
        query.accept(new SqlBasicVisitor<Void>() {
            private final List<SqlWithItem> visible = new ArrayList<>();
            private SqlOrderBy ordering;

            @Override
            public Void visit(SqlCall call) {
                if (call instanceof SqlOrderBy order) {
                    var outer = ordering;
                    ordering = order;
                    super.visit(call);
                    ordering = outer;
                    return null;
                }
                if (call instanceof SqlWith with) {
                    int outer = visible.size();
                    boolean recursive = ((SqlWithItem) with.withList.get(0)).recursive.booleanValue();
                    if (recursive) {
                        for (SqlNode node : with.withList) {
                            visible.add((SqlWithItem) node);
                        }
                    }
                    for (SqlNode node : with.withList) {
                        SqlWithItem item = (SqlWithItem) node;
                        item.query.accept(this);
                        if (!recursive) {
                            visible.add(item);
                        }
                    }
                    with.body.accept(this);
                    visible.subList(outer, visible.size()).clear();
                    return null;
                }
                if (call instanceof SqlSelect select) {
                    SqlNode ordered = ordering == null ? null : ordering.query;
                    while (ordered instanceof SqlWith with) {
                        ordered = with.body;
                    }
                    action.visit(select, visible, ordered == select ? ordering.orderList : select.getOrderList());
                }
                return super.visit(call);
            }
        });
    }

    // PostgreSQL lets a derived table refer to an unaliased aggregate by name.
    // Calcite generates EXPR$n and rejects duplicate labels in a WITH item, so
    // introduce only unambiguous aliases on the copy used for validation.
    static void labelOutputs(SqlSelect select, SchemaPlus schema) {
        var fields = select.getSelectList();
        var names = new HashSet<String>();
        var ambiguous = new HashSet<String>();
        var implicit = new HashMap<Integer, String>();
        for (int i = 0; i < fields.size(); i++) {
            var expression = fields.get(i);
            var origin = expression;
            while (origin instanceof SqlCall wrapper && (wrapper.getKind() == SqlKind.CAST
                    || wrapper.getKind() == SqlKind.FILTER || wrapper.getKind() == SqlKind.OVER)) {
                origin = wrapper.operand(0);
            }
            String label = SqlValidatorUtil.alias(expression);
            if (origin != expression && origin instanceof SqlIdentifier column && !column.isStar()) {
                label = column.names.getLast();
                implicit.put(i, label);
            } else if (origin instanceof SqlCall aggregate) {
                String name = aggregate.getOperator().getName().toLowerCase(Locale.ROOT);
                if (List.of("count", "min", "max", "sum", "avg", "bool_and", "bool_or").contains(name)
                        || schema.getFunctions(name).stream().anyMatch(PostgresRoutine.class::isInstance)) {
                    label = name;
                    implicit.put(i, label);
                }
            }
            if (label != null && !names.add(label)) {
                ambiguous.add(label);
            }
        }
        implicit.forEach((i, label) -> {
            if (!ambiguous.contains(label)) {
                var pos = fields.get(i).getParserPosition();
                fields.set(i, SqlStdOperatorTable.AS.createCall(pos, fields.get(i), new SqlIdentifier(label, pos)));
            }
        });
    }

    static void resolveNames(SqlNode query, SchemaPlus schema) {
        visitSelects(query, (select, visible, order) -> {
            if (select.getFrom() == null) {
                return;
            }
            if (select.getGroup() != null || select.getFrom() instanceof SqlJoin join && select.getWhere() != null
                    && (join.getConditionType() == JoinConditionType.USING || join.isNatural())) {
                var scope = new PostgresGrouping(select.getFrom(), schema, visible);
                if (select.getFrom() instanceof SqlJoin join && select.getWhere() != null) {
                    qualifyUsing(select, join, scope.common());
                }
                if (select.getGroup() != null) {
                    scope.expand(select, order);
                }
            }
        });
    }

    private static void qualifyUsing(SqlSelect select, SqlJoin join, Set<String> common) {
        String left = SqlValidatorUtil.alias(join.getLeft());
        String right = SqlValidatorUtil.alias(join.getRight());
        if (left == null || right == null || common.isEmpty()) {
            return;
        }
        select.setWhere(select.getWhere().accept(new SqlShuttle() {
            @Override
            public SqlNode visit(SqlCall call) {
                return call.isA(SqlKind.QUERY) ? call : super.visit(call);
            }

            @Override
            public SqlNode visit(SqlIdentifier id) {
                if (!id.isSimple() || !common.contains(id.getSimple())) {
                    return id;
                }
                var pos = id.getParserPosition();
                return SqlStdOperatorTable.COALESCE.createCall(pos,
                        new SqlIdentifier(List.of(left, id.getSimple()), pos),
                        new SqlIdentifier(List.of(right, id.getSimple()), pos));
            }
        }));
    }

    private static void collectTables(SqlNode node, Set<List<String>> tables, List<SqlWithItem> visible) {
        if (node == null) {
            return;
        }
        if (node instanceof SqlIdentifier identifier) {
            if (identifier.names.size() > 2) {
                throw new IllegalArgumentException("Используйте table или schema.table.");
            }
            if (!identifier.isSimple() || visible.stream().noneMatch(cte -> cte.name.names.equals(identifier.names))) {
                tables.add(identifier.names);
            }
        } else if (node instanceof SqlJoin join) {
            collectTables(join.getLeft(), tables, visible);
            collectTables(join.getRight(), tables, visible);
        } else if (node.getKind() == SqlKind.AS) {
            collectTables(((SqlCall) node).operand(0), tables, visible);
        }
    }

    static SqlTypeName typeName(String postgresType) {
        return switch (postgresType) {
            case "int2" -> SqlTypeName.SMALLINT;
            case "int4" -> SqlTypeName.INTEGER;
            case "int8" -> SqlTypeName.BIGINT;
            case "bool" -> SqlTypeName.BOOLEAN;
            case "text", "varchar" -> SqlTypeName.VARCHAR;
            case "bpchar" -> SqlTypeName.CHAR;
            case "numeric" -> SqlTypeName.DECIMAL;
            case "float4" -> SqlTypeName.REAL;
            case "float8" -> SqlTypeName.DOUBLE;
            case "date" -> SqlTypeName.DATE;
            case "uuid" -> SqlTypeName.UUID;
            case "bytea" -> SqlTypeName.VARBINARY;
            case "time" -> SqlTypeName.TIME;
            case "timetz" -> SqlTypeName.TIME_TZ;
            case "timestamp" -> SqlTypeName.TIMESTAMP;
            case "timestamptz" -> SqlTypeName.TIMESTAMP_WITH_LOCAL_TIME_ZONE;
            // Opaque columns retain ordinals and nullability without inventing comparison semantics.
            default -> SqlTypeName.OTHER;
        };
    }

    record Column(String name, String postgresType, boolean notNull, int number, int modifier, String element,
                  boolean collatable, boolean defaultCollation) {
        boolean hasUnsupportedCollation() {
            // bpchar ignores trailing spaces. Locale-sensitive functions also differ between deterministic collations.
            return postgresType.equals("bpchar") || "bpchar".equals(element)
                    || collatable && (!defaultCollation || postgresType.equals("opaque"));
        }

        RelDataType type(RelDataTypeFactory factory) {
            if (postgresType.equals("json") || postgresType.equals("jsonb")) {
                return new PostgresJson(postgresType.equals("jsonb"), !notNull);
            }
            if (postgresType.equals("money") || postgresType.equals("interval") || postgresType.equals("regtype")) {
                return new PostgresValue(PostgresValue.Domain.valueOf(postgresType.toUpperCase(Locale.ROOT)), !notNull);
            }
            if (element != null) {
                var cell = new Column(name, element, false, number, modifier, null, collatable, defaultCollation).type(factory);
                return factory.createArrayType(factory.createTypeWithNullability(cell, true), -1);
            }
            SqlTypeName type = typeName(postgresType);
            if ((type == SqlTypeName.CHAR || type == SqlTypeName.VARCHAR) && modifier >= 4) {
                return factory.createSqlType(type, modifier - 4);
            }
            if (type == SqlTypeName.DECIMAL && modifier >= 4) {
                int precision = ((modifier - 4) >> 16) & 0xffff;
                int scale = ((modifier - 4) & 0x7ff) << 21 >> 21;
                if (scale < 0 || scale > precision) {
                    return factory.createSqlType(SqlTypeName.OTHER);
                }
                RelDataType decimal = factory.createSqlType(type, precision, scale);
                if (decimal.getPrecision() != precision || decimal.getScale() != scale) {
                    return factory.createSqlType(SqlTypeName.OTHER);
                }
                return decimal;
            }
            if (type == SqlTypeName.DECIMAL) {
                return PostgresTypes.numeric(factory);
            }
            if (type == SqlTypeName.TIMESTAMP || type == SqlTypeName.TIMESTAMP_WITH_LOCAL_TIME_ZONE
                    || type == SqlTypeName.TIME || type == SqlTypeName.TIME_TZ) {
                return factory.createSqlType(type, modifier >= 0 ? modifier : 6);
            }
            return factory.createSqlType(type);
        }
    }
}
