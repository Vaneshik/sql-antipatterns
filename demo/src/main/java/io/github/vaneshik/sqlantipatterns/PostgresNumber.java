package io.github.vaneshik.sqlantipatterns;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.apache.calcite.rel.type.RelDataType;
import org.apache.calcite.sql.SqlCallBinding;
import org.apache.calcite.sql.SqlCharStringLiteral;
import org.apache.calcite.sql.SqlFunction;
import org.apache.calcite.sql.SqlFunctionCategory;
import org.apache.calcite.sql.SqlKind;
import org.apache.calcite.sql.SqlNumericLiteral;
import org.apache.calcite.sql.SqlOperatorBinding;
import org.apache.calcite.sql.type.OperandTypes;
import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.sql.type.SqlTypeUtil;

/** PostgreSQL chooses numeric or double precision by overload, independently of Calcite's arithmetic rules. */
final class PostgresNumber extends SqlFunction {
    static final Map<String, PostgresNumber> FUNCTIONS = List.of("abs", "round", "trunc", "sign", "sqrt", "ln",
            "exp", "floor", "ceil", "ceiling", "sin", "cos", "degrees", "radians", "pow", "power", "log").stream()
            .collect(Collectors.toUnmodifiableMap(Function.identity(), PostgresNumber::new));

    private PostgresNumber(String name) {
        super(name.toUpperCase(Locale.ROOT), SqlKind.OTHER_FUNCTION, null, null,
                OperandTypes.VARIADIC, SqlFunctionCategory.NUMERIC);
    }

    // PostgreSQL 16+ accepts base prefixes and digit separators. Leading
    // zeroes alone are decimal, and the negative bound is one unit wider.
    static boolean integerInput(String value, SqlTypeName target) {
        String text = PostgresTypes.stripInputSpace(value);
        boolean negative = text.startsWith("-");
        if (negative || text.startsWith("+")) {
            text = text.substring(1);
        }
        if (text.isEmpty() || text.startsWith("_") || text.endsWith("_") || text.contains("__")) {
            return false;
        }
        int base = text.startsWith("0") && text.length() > 1 ? switch (text.charAt(1)) {
            case 'x', 'X' -> 16;
            case 'o', 'O' -> 8;
            case 'b', 'B' -> 2;
            default -> 10;
        } : 10;
        String digits = text.substring(base == 10 ? 0 : 2).replace("_", "");
        if (!digits.chars().allMatch(c -> c < 128 && Character.digit(c, base) >= 0)) {
            return false;
        }
        try {
            long parsed = Long.parseLong(negative ? "-" + digits : digits, base);
            return switch (target) {
                case SMALLINT -> parsed == (short) parsed;
                case INTEGER -> parsed == (int) parsed;
                case BIGINT -> true;
                default -> false;
            };
        } catch (NumberFormatException overflow) {
            return false;
        }
    }

    private static boolean literal(SqlCallBinding binding, int index, boolean scale) {
        if (binding.getOperandType(index).getSqlTypeName() == SqlTypeName.NULL) {
            return true;
        }
        // The PostgreSQL scanner treats 1e-5 as numeric. Only an explicit
        // floating-point cast or expression is inexact for two-argument LOG.
        if (!scale && binding.operand(index) instanceof SqlNumericLiteral) {
            return true;
        }
        if (!(binding.operand(index) instanceof SqlCharStringLiteral text)) {
            return false;
        }
        String value = PostgresTypes.stripInputSpace(text.getNlsString().getValue());
        try {
            if (scale) {
                return integerInput(value, SqlTypeName.INTEGER);
            } else if (!List.of("nan", "inf", "-inf", "+inf", "infinity", "-infinity", "+infinity")
                    .contains(value.toLowerCase(Locale.ROOT))) {
                new BigDecimal(value);
            }
            return true;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    @Override
    public boolean checkOperandTypes(SqlCallBinding binding, boolean fail) {
        int n = binding.getOperandCount();
        boolean ok = false;
        if (getName().equals("POWER") || getName().equals("POW")) {
            ok = n == 2 && (SqlTypeUtil.isNumeric(binding.getOperandType(0)) || literal(binding, 0, false))
                    && (SqlTypeUtil.isNumeric(binding.getOperandType(1)) || literal(binding, 1, false));
        } else if (getName().equals("LOG") && n == 2) {
            ok = (SqlTypeUtil.isExactNumeric(binding.getOperandType(0)) || literal(binding, 0, false))
                    && (SqlTypeUtil.isExactNumeric(binding.getOperandType(1)) || literal(binding, 1, false));
        } else if (n == 1) {
            // TRUNC also accepts hardware addresses, so an untyped literal is ambiguous.
            ok = SqlTypeUtil.isNumeric(binding.getOperandType(0)) || !getName().equals("TRUNC") && literal(binding, 0, false);
        } else if (n == 2 && (getName().equals("ROUND") || getName().equals("TRUNC"))) {
            var places = binding.getOperandType(1).getSqlTypeName();
            ok = (SqlTypeUtil.isExactNumeric(binding.getOperandType(0)) || literal(binding, 0, false))
                    && (places == SqlTypeName.INTEGER || places == SqlTypeName.SMALLINT || literal(binding, 1, true));
        }
        if (!ok && fail) {
            throw binding.newValidationSignatureError();
        }
        return ok;
    }

    @Override
    public RelDataType inferReturnType(SqlOperatorBinding binding) {
        var factory = binding.getTypeFactory();
        var input = binding.getOperandType(0);
        var kind = input.getSqlTypeName();
        RelDataType result;
        if (getName().equals("POWER") || getName().equals("POW")) {
            var other = binding.getOperandType(1);
            // Two integer inputs prefer float8. A numeric operand selects
            // exact arithmetic unless the other operand is floating-point.
            boolean exact = (kind == SqlTypeName.DECIMAL || other.getSqlTypeName() == SqlTypeName.DECIMAL)
                    && !SqlTypeUtil.isApproximateNumeric(input) && !SqlTypeUtil.isApproximateNumeric(other);
            result = exact ? PostgresTypes.numeric(factory) : factory.createSqlType(SqlTypeName.DOUBLE);
        } else if (binding.getOperandCount() == 2 || kind == SqlTypeName.DECIMAL
                && !List.of("SIN", "COS", "DEGREES", "RADIANS").contains(getName())) {
            result = PostgresTypes.numeric(factory);
        } else if (getName().equals("ABS") && (SqlTypeName.INT_TYPES.contains(kind) || kind == SqlTypeName.REAL)) {
            result = input;
        } else {
            result = factory.createSqlType(SqlTypeName.DOUBLE);
        }
        return factory.createTypeWithNullability(result, input.isNullable()
                || binding.getOperandCount() == 2 && binding.getOperandType(1).isNullable());
    }
}
