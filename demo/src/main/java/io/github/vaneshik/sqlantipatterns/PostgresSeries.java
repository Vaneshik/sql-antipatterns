package io.github.vaneshik.sqlantipatterns;

import java.util.ArrayList;
import java.util.List;
import org.apache.calcite.rel.type.RelDataType;
import org.apache.calcite.sql.JoinConditionType;
import org.apache.calcite.sql.JoinType;
import org.apache.calcite.sql.SqlCall;
import org.apache.calcite.sql.SqlCallBinding;
import org.apache.calcite.sql.SqlCharStringLiteral;
import org.apache.calcite.sql.SqlFunction;
import org.apache.calcite.sql.SqlFunctionCategory;
import org.apache.calcite.sql.SqlIdentifier;
import org.apache.calcite.sql.SqlJoin;
import org.apache.calcite.sql.SqlKind;
import org.apache.calcite.sql.SqlLiteral;
import org.apache.calcite.sql.SqlNode;
import org.apache.calcite.sql.SqlNodeList;
import org.apache.calcite.sql.SqlOperatorBinding;
import org.apache.calcite.sql.SqlSelect;
import org.apache.calcite.sql.SqlTableFunction;
import org.apache.calcite.sql.SqlUnresolvedFunction;
import org.apache.calcite.sql.SqlUtil;
import org.apache.calcite.sql.fun.SqlStdOperatorTable;
import org.apache.calcite.sql.type.OperandTypes;
import org.apache.calcite.sql.type.ReturnTypes;
import org.apache.calcite.sql.type.SqlReturnTypeInference;
import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.sql.type.SqlTypeUtil;
import org.apache.calcite.sql.util.SqlShuttle;

/** A single set-returning projection expands each input row after aggregation. */
final class PostgresSeries extends SqlFunction implements SqlTableFunction {
    static final PostgresSeries INSTANCE = new PostgresSeries();

    private PostgresSeries() {
        super("generate_series", SqlKind.OTHER_FUNCTION, ReturnTypes.CURSOR, null, OperandTypes.VARIADIC,
                SqlFunctionCategory.USER_DEFINED_TABLE_FUNCTION);
    }

    private static boolean series(SqlCall call) {
        return call.getOperator() instanceof SqlUnresolvedFunction fn && fn.getNameAsId().isSimple()
                && fn.getName().equals("generate_series");
    }

    static void lower(SqlSelect select) {
        var fields = select.getSelectList();
        if (fields.size() != 1 || select.getGroup() != null || select.getHaving() != null || select.isDistinct()) {
            return;
        }
        SqlNode value = SqlUtil.stripAs(fields.get(0));
        if (value.getKind() == SqlKind.CAST) {
            value = ((SqlCall) value).operand(0);
        }
        if (!(value instanceof SqlCall function) || !series(function)) {
            return;
        }
        var pos = function.getParserPosition();
        var args = new ArrayList<>(function.getOperandList());
        SqlNode input = null;
        if (select.getFrom() != null || select.getWhere() != null) {
            var bounds = SqlNode.clone(select);
            var items = new SqlNodeList(pos);
            for (int i = 0; i < args.size(); i++) {
                if (args.get(i) instanceof SqlCharStringLiteral) {
                    continue;
                }
                String name = "arg" + i;
                items.add(SqlStdOperatorTable.AS.createCall(pos, args.get(i), new SqlIdentifier(name, pos)));
                args.set(i, new SqlIdentifier(List.of("$bounds", name), pos));
            }
            if (items.isEmpty()) {
                return;
            }
            bounds.setSelectList(items);
            input = SqlStdOperatorTable.AS.createCall(pos, bounds, new SqlIdentifier("$bounds", pos));
            select.setWhere(null);
        }
        var table = SqlStdOperatorTable.COLLECTION_TABLE.createCall(pos, INSTANCE.createCall(pos, args));
        if (input != null) {
            table = SqlStdOperatorTable.LATERAL.createCall(pos, table);
        }
        var rows = SqlStdOperatorTable.AS.createCall(pos, table, new SqlIdentifier("$series", pos));
        select.setFrom(input == null ? rows : new SqlJoin(pos, input, SqlLiteral.createBoolean(false, pos),
                JoinType.CROSS.symbol(pos), rows, JoinConditionType.NONE.symbol(pos), null));
        fields.set(0, fields.get(0).accept(new SqlShuttle() {
            @Override
            public SqlNode visit(SqlCall call) {
                return call == function ? new SqlIdentifier(List.of("$series", "generate_series"), pos) : super.visit(call);
            }
        }));
    }

    @Override
    public boolean checkOperandTypes(SqlCallBinding b, boolean fail) {
        if (element(b) != null) {
            return true;
        }
        if (fail) {
            throw b.newValidationSignatureError();
        }
        return false;
    }

    private static RelDataType element(SqlOperatorBinding b) {
        if (b.getOperandCount() < 2 || b.getOperandCount() > 3) {
            return null;
        }
        var args = b.collectOperandTypes();
        var factory = b.getTypeFactory();
        if (args.stream().allMatch(SqlTypeUtil::isExactNumeric)) {
            if (args.stream().anyMatch(t -> t.getSqlTypeName() == SqlTypeName.DECIMAL)) {
                return PostgresTypes.numeric(factory);
            }
            return factory.createSqlType(args.stream().anyMatch(t -> t.getSqlTypeName() == SqlTypeName.BIGINT)
                    ? SqlTypeName.BIGINT : SqlTypeName.INTEGER);
        }
        if (args.size() != 3 || !SqlTypeUtil.isInterval(args.get(2))
                && (!literal(b, 2) || literal(b, 0) && literal(b, 1))) {
            return null;
        }
        boolean local = false, zoned = false;
        for (int i = 0; i < 2; i++) {
            var type = args.get(i).getSqlTypeName();
            if (type == SqlTypeName.TIMESTAMP_WITH_LOCAL_TIME_ZONE) {
                zoned = true;
            } else if (type == SqlTypeName.TIMESTAMP) {
                local = true;
            } else if (type != SqlTypeName.DATE && !literal(b, i)) {
                return null;
            }
        }
        // With only dates PostgreSQL prefers timestamptz. An explicit timestamp selects its own overload.
        return factory.createSqlType(local && !zoned ? SqlTypeName.TIMESTAMP : SqlTypeName.TIMESTAMP_WITH_LOCAL_TIME_ZONE, 6);
    }

    private static boolean literal(SqlOperatorBinding b, int i) {
        return SqlTypeUtil.isCharacter(b.getOperandType(i)) && b.isOperandLiteral(i, false);
    }

    @Override
    public SqlReturnTypeInference getRowTypeInference() {
        return b -> b.getTypeFactory().builder().add("generate_series", element(b)).build();
    }
}
