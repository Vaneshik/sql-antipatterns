package io.github.vaneshik.sqlantipatterns;

import java.util.Map;
import org.apache.calcite.rel.type.RelDataType;
import org.apache.calcite.rel.type.RelDataTypeComparability;
import org.apache.calcite.rel.type.RelDataTypeFamily;
import org.apache.calcite.sql.SqlCallBinding;
import org.apache.calcite.sql.SqlCharStringLiteral;
import org.apache.calcite.sql.SqlFunction;
import org.apache.calcite.sql.SqlFunctionCategory;
import org.apache.calcite.sql.SqlKind;
import org.apache.calcite.sql.SqlOperatorBinding;
import org.apache.calcite.sql.type.BasicSqlType;
import org.apache.calcite.sql.type.OperandTypes;
import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.sql.type.SqlTypeUtil;

/** Native domains retain a distinct identity even where Calcite has no arithmetic for them. */
class PostgresValue extends BasicSqlType {
    // Calcite compares families by identity, including across query blocks.
    enum Domain implements RelDataTypeFamily { JSON, JSONB, INTERVAL, MONEY, REGTYPE }

    private final Domain domain;

    PostgresValue(Domain domain, boolean nullable) {
        super(PostgresTypes.INSTANCE, SqlTypeName.OTHER, nullable);
        this.domain = domain;
        computeDigest();
    }

    @Override
    public BasicSqlType createWithNullability(boolean nullable) {
        return nullable == isNullable() ? this : new PostgresValue(domain, nullable);
    }

    @Override
    protected void generateTypeString(StringBuilder out, boolean detail) {
        out.append(domain);
    }

    @Override
    public RelDataTypeComparability getComparability() {
        return domain == Domain.JSON ? RelDataTypeComparability.NONE : RelDataTypeComparability.ALL;
    }

    @Override
    public RelDataTypeFamily getFamily() {
        return domain;
    }

    static boolean interval(RelDataType type) {
        return SqlTypeUtil.isInterval(type) || type.getFamily() == Domain.INTERVAL;
    }

    static final Map<String, Function> FUNCTIONS = Map.of(
            "pg_typeof", new Function("pg_typeof", Domain.REGTYPE),
            "justify_interval", new Function("justify_interval", Domain.INTERVAL),
            "justify_days", new Function("justify_days", Domain.INTERVAL),
            "justify_hours", new Function("justify_hours", Domain.INTERVAL));
    static final Function MONEY_CAST = new Function("pg_plan_cast_money", Domain.MONEY);

    static final class Function extends SqlFunction {
        private final Domain result;

        private Function(String name, Domain result) {
            super(name, SqlKind.OTHER_FUNCTION, null, null, OperandTypes.VARIADIC, SqlFunctionCategory.SYSTEM);
            this.result = result;
        }

        @Override
        public boolean checkOperandTypes(SqlCallBinding binding, boolean fail) {
            boolean valid = false;
            if (binding.getOperandCount() == 1) {
                var arg = binding.getOperandType(0);
                valid = arg.getSqlTypeName() == SqlTypeName.NULL || switch (result) {
                    case REGTYPE -> true;
                    case INTERVAL -> interval(arg);
                    case MONEY -> arg.getFamily() == Domain.MONEY || switch (arg.getSqlTypeName()) {
                        case INTEGER, BIGINT, DECIMAL -> true;
                        case CHAR, VARCHAR -> !(binding.operand(0) instanceof SqlCharStringLiteral literal)
                                || literal.getNlsString().getValue().matches("[+-]?[0-9]{1,14}([.][0-9]{1,2})?");
                        default -> false;
                    };
                    default -> false;
                };
            }
            if (!valid && fail) {
                throw binding.newValidationSignatureError();
            }
            return valid;
        }

        @Override
        public RelDataType inferReturnType(SqlOperatorBinding binding) {
            return new PostgresValue(result, result != Domain.REGTYPE && binding.getOperandType(0).isNullable());
        }
    }
}
