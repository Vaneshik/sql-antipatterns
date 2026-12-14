package io.github.vaneshik.sqlantipatterns;

import java.util.Map;
import org.apache.calcite.rel.type.RelDataType;
import org.apache.calcite.sql.SqlCallBinding;
import org.apache.calcite.sql.SqlCharStringLiteral;
import org.apache.calcite.sql.SqlFunction;
import org.apache.calcite.sql.SqlFunctionCategory;
import org.apache.calcite.sql.SqlKind;
import org.apache.calcite.sql.SqlOperatorBinding;
import org.apache.calcite.sql.type.OperandTypes;
import org.apache.calcite.sql.type.SqlTypeName;

/** Integer bit operators. A shift takes an int4 distance and keeps the width of the left operand. */
final class PostgresBitwise extends SqlFunction {
    static final Map<String, PostgresBitwise> OPERATORS = Map.of(
            "pg_plan_bit_and", new PostgresBitwise("&"), "pg_plan_bit_or", new PostgresBitwise("|"),
            "pg_plan_bit_xor", new PostgresBitwise("#"), "pg_plan_bit_not", new PostgresBitwise("~"),
            "pg_plan_shift_left", new PostgresBitwise("<<"), "pg_plan_shift_right", new PostgresBitwise(">>"));

    private PostgresBitwise(String name) {
        super(name, SqlKind.OTHER_FUNCTION, null, null, OperandTypes.VARIADIC, SqlFunctionCategory.NUMERIC);
    }

    private static boolean integer(SqlTypeName type) {
        return type == SqlTypeName.SMALLINT || type == SqlTypeName.INTEGER || type == SqlTypeName.BIGINT;
    }

    private static boolean unknown(SqlCallBinding binding, int index, SqlTypeName type) {
        return binding.getOperandType(index).getSqlTypeName() == SqlTypeName.NULL
                || binding.operand(index) instanceof SqlCharStringLiteral literal
                && PostgresNumber.integerInput(literal.getNlsString().getValue(), type);
    }

    private boolean shift() {
        return getName().equals("<<") || getName().equals(">>");
    }

    @Override
    public boolean checkOperandTypes(SqlCallBinding binding, boolean fail) {
        boolean valid = false;
        if (getName().equals("~")) {
            valid = binding.getOperandCount() == 1 && integer(binding.getOperandType(0).getSqlTypeName());
        } else if (binding.getOperandCount() == 2) {
            var a = binding.getOperandType(0).getSqlTypeName();
            var b = binding.getOperandType(1).getSqlTypeName();
            if (shift()) {
                valid = integer(a) && (b == SqlTypeName.SMALLINT || b == SqlTypeName.INTEGER
                        || unknown(binding, 1, SqlTypeName.INTEGER))
                        || b == SqlTypeName.INTEGER && unknown(binding, 0, b);
            } else {
                valid = integer(a) && (integer(b) || unknown(binding, 1, a)) || integer(b) && unknown(binding, 0, b);
            }
        }
        if (!valid && fail) {
            throw binding.newValidationSignatureError();
        }
        return valid;
    }

    @Override
    public RelDataType inferReturnType(SqlOperatorBinding binding) {
        var a = binding.getOperandType(0);
        var b = binding.getOperandCount() == 1 ? a : binding.getOperandType(1);
        var factory = binding.getTypeFactory();
        var type = a;
        if (!integer(a.getSqlTypeName())) {
            type = b;
        } else if (!shift() && integer(b.getSqlTypeName())) {
            type = factory.leastRestrictive(java.util.List.of(a, b));
        }
        return factory.createTypeWithNullability(type, a.isNullable() || b.isNullable());
    }
}
