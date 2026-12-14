package io.github.vaneshik.sqlantipatterns;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.apache.calcite.avatica.util.TimeUnit;
import org.apache.calcite.rel.type.RelDataType;
import org.apache.calcite.sql.SqlCall;
import org.apache.calcite.sql.SqlCallBinding;
import org.apache.calcite.sql.SqlCharStringLiteral;
import org.apache.calcite.sql.SqlFunction;
import org.apache.calcite.sql.SqlFunctionCategory;
import org.apache.calcite.sql.SqlIdentifier;
import org.apache.calcite.sql.SqlIntervalQualifier;
import org.apache.calcite.sql.SqlKind;
import org.apache.calcite.sql.SqlLiteral;
import org.apache.calcite.sql.SqlNumericLiteral;
import org.apache.calcite.sql.SqlOperatorBinding;
import org.apache.calcite.sql.SqlSyntax;
import org.apache.calcite.sql.type.OperandTypes;
import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.sql.type.SqlTypeUtil;

/** Resolve the timezone-changing PostgreSQL overloads without converting a timestamp to a date. */
final class PostgresTime extends SqlFunction {
    private static final Map<String, SqlTypeName> CLOCKS = Map.of(
            "current_timestamp", SqlTypeName.TIMESTAMP_WITH_LOCAL_TIME_ZONE, "current_time", SqlTypeName.TIME_TZ,
            "localtimestamp", SqlTypeName.TIMESTAMP, "localtime", SqlTypeName.TIME);
    static final Map<String, PostgresTime> FUNCTIONS = Stream.concat(
            Set.of("date_trunc", "date_bin", "timezone", "extract", "date_part").stream(), CLOCKS.keySet().stream())
            .collect(Collectors.toUnmodifiableMap(Function.identity(), PostgresTime::new));

    private PostgresTime(String name) {
        super(name, SqlKind.OTHER_FUNCTION, null, null, OperandTypes.VARIADIC, SqlFunctionCategory.TIMEDATE);
    }

    @Override
    public SqlSyntax getSyntax() {
        return CLOCKS.containsKey(getName()) ? SqlSyntax.FUNCTION_ID : SqlSyntax.FUNCTION;
    }

    @Override
    public boolean isDynamicFunction() {
        return CLOCKS.containsKey(getName());
    }

    static SqlLiteral interval(SqlCall call) {
        var seen = new HashSet<String>();
        TimeUnit unit = null;
        long total = 0;
        for (var operand : call.getOperandList()) {
            if (!(operand instanceof SqlCall arg) || arg.getKind() != SqlKind.ARGUMENT_ASSIGNMENT
                    || !(arg.operand(1) instanceof SqlIdentifier name) || !name.isSimple() || !seen.add(name.getSimple())
                    || !(arg.operand(0) instanceof SqlNumericLiteral amount) || !amount.toString().matches("[0-9]{1,9}")) {
                return null;
            }
            String key = name.getSimple();
            TimeUnit dimension = switch (key) {
                case "years", "months" -> TimeUnit.MONTH;
                case "weeks", "days" -> TimeUnit.DAY;
                case "hours", "mins", "secs" -> TimeUnit.SECOND;
                default -> null;
            };
            // Calendar days do not always last 24 hours. Never turn months
            // into days, or days into seconds, on the validation tree.
            if (dimension == null || unit != null && unit != dimension) {
                return null;
            }
            unit = dimension;
            total += amount.intValue(true) * switch (key) {
                case "years" -> 12L;
                case "weeks" -> 7L;
                case "hours" -> 3600L;
                case "mins" -> 60L;
                default -> 1L;
            };
        }
        if (unit == null || total > 999999999) {
            return null;
        }
        var pos = call.getParserPosition();
        return SqlLiteral.createInterval(1, Long.toString(total), new SqlIntervalQualifier(unit, 9, null, 6, pos), pos);
    }

    private static boolean text(RelDataType type) {
        return SqlTypeUtil.isCharacter(type) || type.getSqlTypeName() == SqlTypeName.NULL;
    }

    private static boolean timestamp(SqlCallBinding binding, int index, boolean infer) {
        return switch (binding.getOperandType(index).getSqlTypeName()) {
            case DATE, TIMESTAMP, TIMESTAMP_WITH_LOCAL_TIME_ZONE -> true;
            case NULL -> infer;
            default -> infer && binding.operand(index) instanceof SqlCharStringLiteral value
                    && value.getNlsString().getValue().matches("[0-9]{4}-[0-9]{2}-[0-9]{2}");
        };
    }

    @Override
    public boolean checkOperandTypes(SqlCallBinding binding, boolean fail) {
        int n = binding.getOperandCount();
        var first = n == 0 ? null : binding.getOperandType(0);
        boolean valid = switch (getName()) {
            case "current_timestamp", "current_time", "localtimestamp", "localtime" -> n == 0 || n == 1
                    && binding.operand(0) instanceof SqlNumericLiteral value
                    && value.toString().matches("[0-9]{1,9}");
            // date_trunc(text, unknown) is ambiguous between clock and interval families.
            case "date_trunc" -> n == 2 && text(first)
                    && (timestamp(binding, 1, false) || PostgresValue.interval(binding.getOperandType(1)))
                    || n == 3 && text(first) && timestamp(binding, 1, true) && text(binding.getOperandType(2));
            case "extract", "date_part" -> n == 2 && text(first)
                    && (SqlTypeUtil.isDatetime(binding.getOperandType(1)) || PostgresValue.interval(binding.getOperandType(1)));
            case "date_bin" -> n == 3 && (SqlTypeUtil.isInterval(first)
                    || binding.operand(0) instanceof SqlCharStringLiteral value
                    && value.getNlsString().getValue().matches("(?i)[1-9][0-9]{0,8} +(second|minute|hour|day|week)s?"))
                    && timestamp(binding, 1, true) && timestamp(binding, 2, true);
            default -> n == 2 && (text(first) || SqlTypeUtil.isInterval(first)) && timestamp(binding, 1, true);
        };
        if (!valid && fail) {
            throw binding.newValidationSignatureError();
        }
        return valid;
    }

    @Override
    public RelDataType inferReturnType(SqlOperatorBinding binding) {
        var factory = binding.getTypeFactory();
        if (CLOCKS.containsKey(getName())) {
            // PostgreSQL caps larger requested precisions at microseconds.
            int scale = binding.getOperandCount() == 0 ? 6 : Math.min(6, binding.getOperandLiteralValue(0, Integer.class));
            return factory.createSqlType(CLOCKS.get(getName()), scale);
        }
        var input = binding.getOperandType(1);
        boolean nullable = false;
        for (int i = 0; i < binding.getOperandCount(); i++) {
            nullable |= binding.getOperandType(i).isNullable();
        }
        // PostgreSQL 14+ returns numeric for EXTRACT, but date_part keeps float8.
        if (getName().equals("extract") || getName().equals("date_part")) {
            var result = getName().equals("extract") ? PostgresTypes.numeric(factory) : factory.createSqlType(SqlTypeName.DOUBLE);
            return factory.createTypeWithNullability(result, nullable);
        }
        if (PostgresValue.interval(input)) {
            return factory.createTypeWithNullability(input, nullable);
        }
        boolean local = input.getSqlTypeName() == SqlTypeName.TIMESTAMP;
        boolean zoned = switch (getName()) {
            case "timezone" -> local;
            case "date_trunc" -> !local || binding.getOperandCount() == 3;
            default -> {
                var origin = binding.getOperandType(2).getSqlTypeName();
                yield input.getSqlTypeName() == SqlTypeName.TIMESTAMP_WITH_LOCAL_TIME_ZONE
                        || origin == SqlTypeName.TIMESTAMP_WITH_LOCAL_TIME_ZONE
                        || !local && origin != SqlTypeName.TIMESTAMP;
            }
        };
        var type = zoned ? SqlTypeName.TIMESTAMP_WITH_LOCAL_TIME_ZONE : SqlTypeName.TIMESTAMP;
        return factory.createTypeWithNullability(factory.createSqlType(type, 6), nullable);
    }
}
