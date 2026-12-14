package io.github.vaneshik.sqlantipatterns;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Locale;
import org.apache.calcite.avatica.util.TimeUnit;
import org.apache.calcite.rel.type.RelDataType;
import org.apache.calcite.rel.type.RelDataTypeFactory;
import org.apache.calcite.rel.type.RelDataTypeSystemImpl;
import org.apache.calcite.sql.SqlBasicTypeNameSpec;
import org.apache.calcite.sql.SqlBinaryOperator;
import org.apache.calcite.sql.SqlCall;
import org.apache.calcite.sql.SqlCallBinding;
import org.apache.calcite.sql.SqlCharStringLiteral;
import org.apache.calcite.sql.SqlCollectionTypeNameSpec;
import org.apache.calcite.sql.SqlDataTypeSpec;
import org.apache.calcite.sql.SqlFunction;
import org.apache.calcite.sql.SqlIntervalQualifier;
import org.apache.calcite.sql.SqlKind;
import org.apache.calcite.sql.SqlNode;
import org.apache.calcite.sql.SqlOperatorBinding;
import org.apache.calcite.sql.fun.SqlStdOperatorTable;
import org.apache.calcite.sql.parser.SqlParserPos;
import org.apache.calcite.sql.type.SqlTypeMappingRule;
import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.sql.type.SqlTypeUtil;
import org.apache.calcite.sql.validate.SqlUserDefinedFunction;
import org.apache.calcite.sql.validate.SqlValidator;
import org.apache.calcite.sql.validate.SqlValidatorScope;
import org.apache.calcite.sql.validate.implicit.TypeCoercionImpl;
import org.apache.calcite.util.Static;

/** PostgreSQL typmods and result families used by the logical planner. */
final class PostgresTypes extends RelDataTypeSystemImpl {
    private static final DateTimeFormatter CALENDAR_DATE = DateTimeFormatter.ofPattern("uuuu-M-d", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);
    static final PostgresTypes INSTANCE = new PostgresTypes();
    static final SqlValidator.Config VALIDATOR = SqlValidator.Config.DEFAULT.withTypeCoercionFactory(Coercion::new);
    static final SqlBinaryOperator PLUS = binary(SqlStdOperatorTable.PLUS);
    static final SqlBinaryOperator MINUS = binary(SqlStdOperatorTable.MINUS);
    static final SqlBinaryOperator CONCAT = binary(SqlStdOperatorTable.CONCAT);

    private static SqlBinaryOperator binary(SqlBinaryOperator standard) {
        boolean minus = standard == SqlStdOperatorTable.MINUS;
        return new SqlBinaryOperator(standard.getName(), standard.getKind(), standard.getLeftPrec(), true,
                standard.getReturnTypeInference(), standard.getOperandTypeInference(), standard.getOperandTypeChecker()) {
            @Override
            public boolean checkOperandTypes(SqlCallBinding binding, boolean throwOnFailure) {
                if (standard == SqlStdOperatorTable.CONCAT) {
                    return PostgresJson.resolve(binding, PostgresJson.CONCAT) || super.checkOperandTypes(binding, throwOnFailure);
                }
                return minus && PostgresJson.resolve(binding, PostgresJson.REMOVE)
                        || temporal(binding, minus) != null || super.checkOperandTypes(binding, throwOnFailure);
            }

            @Override
            public RelDataType inferReturnType(SqlOperatorBinding binding) {
                if (binding instanceof SqlCallBinding sql && sql.getCall().getOperator() instanceof PostgresJson.Operator op) {
                    return op.inferReturnType(binding);
                }
                var result = standard == SqlStdOperatorTable.CONCAT ? null : temporal(binding, minus);
                return result == null ? super.inferReturnType(binding) : result;
            }
        };
    }

    private static RelDataType temporal(SqlOperatorBinding binding, boolean minus) {
        var a = binding.getOperandType(0);
        var b = binding.getOperandType(1);
        if (!SqlTypeUtil.isDatetime(a) && !SqlTypeUtil.isDatetime(b)) {
            return null;
        }
        var factory = binding.getTypeFactory();
        var left = a.getSqlTypeName();
        var right = b.getSqlTypeName();
        if (minus) {
            if (SqlTypeUtil.isCharacter(a) && binding.isOperandLiteral(0, false)) {
                left = right;
            } else if (SqlTypeUtil.isCharacter(b) && binding.isOperandLiteral(1, false)) {
                right = left;
            }
        }
        RelDataType result;
        if (minus && left == SqlTypeName.DATE && right == SqlTypeName.DATE) {
            result = factory.createSqlType(SqlTypeName.INTEGER);
        } else if (minus && (calendar(left) && calendar(right) || left == SqlTypeName.TIME && right == SqlTypeName.TIME)) {
            result = factory.createSqlIntervalType(
                    new SqlIntervalQualifier(TimeUnit.DAY, 9, TimeUnit.SECOND, 6, SqlParserPos.ZERO));
        } else if (left == SqlTypeName.DATE && (right == SqlTypeName.INTEGER || right == SqlTypeName.SMALLINT)
                || !minus && right == SqlTypeName.DATE && (left == SqlTypeName.INTEGER || left == SqlTypeName.SMALLINT)) {
            result = factory.createSqlType(SqlTypeName.DATE);
        } else if (left == SqlTypeName.DATE && SqlTypeUtil.isInterval(b)
                || !minus && right == SqlTypeName.DATE && SqlTypeUtil.isInterval(a)) {
            result = factory.createSqlType(SqlTypeName.TIMESTAMP, 6);
        } else {
            return null;
        }
        return factory.createTypeWithNullability(result, a.isNullable() || b.isNullable());
    }

    private static boolean calendar(SqlTypeName type) {
        return type == SqlTypeName.DATE || type == SqlTypeName.TIMESTAMP
                || type == SqlTypeName.TIMESTAMP_WITH_LOCAL_TIME_ZONE;
    }

    // PostgreSQL's scalar input functions skip ASCII whitespace only.
    // Java strip() also drops e.g. U+2003, turning an invalid input into a valid one.
    static boolean inputSpace(char value) {
        return value == ' ' || value >= '\t' && value <= '\r';
    }

    static String stripInputSpace(String value) {
        int first = 0, end = value.length();
        while (first < end && inputSpace(value.charAt(first))) {
            first++;
        }
        while (end > first && inputSpace(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(first, end);
    }

    // A type-correct CAST can fail during PostgreSQL input conversion, before
    // even an unused CTE is dropped. Keep unfamiliar or locale-specific
    // spellings in the plan, without authorizing removal of the conversion.
    static boolean unverifiedLiteral(SqlCall call) {
        if (call.getKind() != SqlKind.CAST || !(call.operand(0) instanceof SqlCharStringLiteral literal)) {
            return false;
        }
        if (!(call.operand(1) instanceof SqlDataTypeSpec spec)) {
            return true;
        }
        if (spec.getTypeNameSpec() instanceof SqlCollectionTypeNameSpec array) {
            // PostgresArray has already checked shape, quoting and integer input.
            return switch (array.getElementTypeName().getTypeName().names.getLast().toLowerCase(Locale.ROOT)) {
                case "text", "varchar", "integer", "int4", "smallint", "int2", "bigint", "int8" -> false;
                default -> true;
            };
        }
        String raw = literal.getNlsString().getValue();
        String text = stripInputSpace(raw);
        try {
            return switch (spec.getTypeName().names.getLast().toLowerCase(Locale.ROOT)) {
                case "char", "varchar", "text" -> false;
                case "smallint", "int2" -> !PostgresNumber.integerInput(text, SqlTypeName.SMALLINT);
                case "integer", "int4" -> !PostgresNumber.integerInput(text, SqlTypeName.INTEGER);
                case "bigint", "int8" -> !PostgresNumber.integerInput(text, SqlTypeName.BIGINT);
                case "numeric", "decimal" -> (spec.getTypeNameSpec() instanceof SqlBasicTypeNameSpec type
                        && type.getPrecision() >= 0) || !text.matches("[+-]?[0-9]{1,38}([.][0-9]{1,38})?");
                case "bool", "boolean" -> !text.matches("(?i:t|tr|tru|true|f|fa|fal|fals|false|y|ye|yes|n|no|on|of|off|1|0)");
                case "uuid" -> !raw.matches("(?i:[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12})");
                case "date" -> !text.matches("[0-9]{4}-[0-9]{1,2}-[0-9]{1,2}")
                        || LocalDate.parse(text, CALENDAR_DATE).getYear() < 1;
                case "timestamp" -> !text.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}[ T][0-9]{2}:[0-9]{2}:[0-9]{2}")
                        || LocalDateTime.parse(text.replace(' ', 'T')).getYear() < 1;
                default -> true;
            };
        } catch (DateTimeParseException invalid) {
            return true;
        }
    }

    static boolean invalidInput(SqlCall call, boolean adapted) {
        if (call.getKind() != SqlKind.CAST || !(call.operand(0) instanceof SqlCharStringLiteral literal)
                || !(call.operand(1) instanceof SqlDataTypeSpec spec)) {
            return false;
        }
        String name = spec.getTypeName().names.getLast().toLowerCase(Locale.ROOT);
        // A PostgreSQL prefix literal becomes a cast in the private planning
        // copy. Check its input grammar before letting Calcite assign a type.
        if (adapted && (name.equals("bool") || name.equals("int2") || name.equals("int4") || name.equals("int8"))) {
            return unverifiedLiteral(call);
        }
        boolean single = name.equals("float4") || name.equals("real");
        if (!single && !name.equals("double") && !name.equals("float8")) {
            return false;
        }
        String text = stripInputSpace(literal.getNlsString().getValue());
        if (!text.matches("[+-]?(?:[0-9]+(?:[.][0-9]*)?|[.][0-9]+)(?:[eE][+-]?[0-9]+)?")) {
            return adapted && !text.matches("(?i:[+-]?(?:inf(?:inity)?|nan))");
        }
        double value = single ? Float.parseFloat(text) : Double.parseDouble(text);
        return Double.isInfinite(value) || value == 0 && text.split("[eE]", 2)[0].matches(".*[1-9].*");
    }

    private static final class Coercion extends TypeCoercionImpl {
        Coercion(RelDataTypeFactory factory, SqlValidator validator) {
            super(factory, validator);
        }

        @Override
        public boolean userDefinedFunctionCoercion(SqlValidatorScope scope, SqlCall call, SqlFunction function) {
            // Catalog lookups describe actual overloads. Calcite's fallback can
            // invent a conversion from bytea to text for a missing signature.
            if (function instanceof SqlUserDefinedFunction fn && fn.getFunction() instanceof PostgresRoutine) {
                return false;
            }
            return super.userDefinedFunctionCoercion(scope, call, function);
        }

        @Override
        public RelDataType commonTypeForBinaryComparison(RelDataType left, RelDataType right) {
            if (left instanceof PostgresValue || right instanceof PostgresValue) {
                // There is no generic cast rule for OTHER. Matching domains
                // need only agree on nullability, including for IN.
                return left.getFamily() == right.getFamily()
                        ? factory.createTypeWithNullability(left, left.isNullable() || right.isNullable()) : null;
            }
            return super.commonTypeForBinaryComparison(left, right);
        }

        @Override
        public boolean binaryComparisonCoercion(SqlCallBinding binding) {
            // Calcite's comparable-operand checker also handles MIN/MAX.
            if (binding.getOperator() == SqlStdOperatorTable.MIN || binding.getOperator() == SqlStdOperatorTable.MAX) {
                if (binding.getOperandType(0) instanceof PostgresJson) {
                    throw binding.newValidationSignatureError();
                }
                switch (binding.getOperandType(0).getSqlTypeName()) {
                    case BOOLEAN, UUID, VARBINARY -> throw binding.newValidationSignatureError();
                }
            }
            // Calcite can rewrite TRUE = 1 to TRUE = TRUE without inserting a cast.
            if (binding.getOperandCount() == 2) {
                var left = binding.getOperandType(0);
                var right = binding.getOperandType(1);
                if (SqlTypeUtil.isBoolean(left) && SqlTypeUtil.isNumeric(right)
                        || SqlTypeUtil.isBoolean(right) && SqlTypeUtil.isNumeric(left)) {
                    throw binding.newValidationSignatureError();
                }
            }
            return super.binaryComparisonCoercion(binding);
        }

        @Override
        protected boolean needToCast(SqlValidatorScope scope, SqlNode node, RelDataType target, SqlTypeMappingRule rules) {
            // An untyped PostgreSQL string literal can be inferred from its context.
            // A text column, expression or explicit cast already has a type.
            if (node instanceof SqlCharStringLiteral literal) {
                var name = target.getSqlTypeName();
                if ((name == SqlTypeName.SMALLINT || name == SqlTypeName.INTEGER || name == SqlTypeName.BIGINT)
                        && !PostgresNumber.integerInput(literal.getNlsString().getValue(), name)) {
                    throw validator.newValidationError(node, Static.RESOURCE.incompatibleTypes());
                }
            } else {
                var source = validator.deriveType(scope, node);
                if (SqlTypeUtil.isCharacter(source) && incompatible(target)
                        || SqlTypeUtil.isCharacter(target) && incompatible(source)) {
                    throw validator.newValidationError(node, Static.RESOURCE.incompatibleTypes());
                }
            }
            return super.needToCast(scope, node, target, rules);
        }

        private static boolean incompatible(RelDataType type) {
            return SqlTypeUtil.isNumeric(type) || SqlTypeUtil.isBoolean(type) || SqlTypeUtil.isDatetime(type);
        }
    }

    @Override
    public int getMaxPrecision(SqlTypeName type) {
        return switch (type) {
            case TIME, TIME_TZ, TIMESTAMP, TIMESTAMP_WITH_LOCAL_TIME_ZONE -> 6;
            case DECIMAL -> 1000;
            default -> super.getMaxPrecision(type);
        };
    }

    @Override
    public int getMaxScale(SqlTypeName type) {
        return type == SqlTypeName.DECIMAL ? 1000 : super.getMaxScale(type);
    }

    static RelDataType numeric(RelDataTypeFactory factory) {
        // An unconstrained NUMERIC has neither a declared precision nor a zero scale.
        return factory.createSqlType(SqlTypeName.DECIMAL, RelDataType.PRECISION_NOT_SPECIFIED);
    }

    @Override
    public RelDataType deriveDecimalDivideType(RelDataTypeFactory factory, RelDataType left, RelDataType right) {
        // A ratio of numeric totals retains PostgreSQL's unconstrained type.
        // A fixed six-place result would not describe the value of AVG.
        if (left.getSqlTypeName() == SqlTypeName.DECIMAL && right.getSqlTypeName() == SqlTypeName.DECIMAL) {
            // getPrecision() substitutes Calcite's default even for a type without a typmod.
            var result = numeric(factory);
            if (factory.createTypeWithNullability(result, left.isNullable()).equals(left)
                    && factory.createTypeWithNullability(result, right.isNullable()).equals(right)) {
                return result;
            }
        }
        return super.deriveDecimalDivideType(factory, left, right);
    }

    @Override
    public RelDataType deriveSumType(RelDataTypeFactory factory, RelDataType arg) {
        var result = switch (arg.getSqlTypeName()) {
            case SMALLINT, INTEGER -> factory.createSqlType(SqlTypeName.BIGINT);
            case BIGINT, DECIMAL -> numeric(factory);
            default -> super.deriveSumType(factory, arg);
        };
        return factory.createTypeWithNullability(result, arg.isNullable());
    }

    @Override
    public RelDataType deriveAvgAggType(RelDataTypeFactory factory, RelDataType arg) {
        var result = switch (arg.getSqlTypeName()) {
            case SMALLINT, INTEGER, BIGINT, DECIMAL -> numeric(factory);
            case REAL, FLOAT -> factory.createSqlType(SqlTypeName.DOUBLE);
            default -> super.deriveAvgAggType(factory, arg);
        };
        return factory.createTypeWithNullability(result, arg.isNullable());
    }
}
