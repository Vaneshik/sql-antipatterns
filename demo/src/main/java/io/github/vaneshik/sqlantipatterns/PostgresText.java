package io.github.vaneshik.sqlantipatterns;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.apache.calcite.rel.type.RelDataType;
import org.apache.calcite.sql.SqlCallBinding;
import org.apache.calcite.sql.SqlCharStringLiteral;
import org.apache.calcite.sql.SqlFunction;
import org.apache.calcite.sql.SqlFunctionCategory;
import org.apache.calcite.sql.SqlKind;
import org.apache.calcite.sql.SqlOperatorBinding;
import org.apache.calcite.sql.type.OperandTypes;
import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.sql.type.SqlTypeUtil;

/** String overloads where permissive implicit conversion changes PostgreSQL validity or result type. */
final class PostgresText extends SqlFunction {
    static final Map<String, PostgresText> FUNCTIONS = List.of("length", "octet_length", "char_length", "character_length",
            "ascii", "initcap", "concat", "concat_ws", "format", "convert_to", "convert_from", "is_normalized").stream()
            .collect(Collectors.toUnmodifiableMap(Function.identity(), PostgresText::new));

    private PostgresText(String name) {
        super(name, SqlKind.OTHER_FUNCTION, null, null, OperandTypes.VARIADIC, SqlFunctionCategory.STRING);
    }

    private static boolean text(RelDataType type) {
        return SqlTypeUtil.isCharacter(type) || type.getSqlTypeName() == SqlTypeName.NULL;
    }

    private static boolean encodedBytes(SqlCallBinding binding) {
        var type = binding.getOperandType(0);
        // A bare string literal can be resolved as bytea. A typed text expression cannot.
        return SqlTypeUtil.isBinary(type) || type.getSqlTypeName() == SqlTypeName.NULL
                || binding.operand(0) instanceof SqlCharStringLiteral s && !s.getNlsString().getValue().contains("\\");
    }

    @Override
    public boolean checkOperandTypes(SqlCallBinding binding, boolean fail) {
        int n = binding.getOperandCount();
        var input = n == 0 ? null : binding.getOperandType(0);
        boolean valid = n > 0 && switch (getName()) {
            case "concat" -> true;
            case "concat_ws" -> n >= 2 && text(input);
            case "format" -> text(input);
            case "convert_to" -> n == 2 && text(input) && text(binding.getOperandType(1));
            case "convert_from" -> n == 2 && encodedBytes(binding) && text(binding.getOperandType(1));
            case "is_normalized" -> text(input) && (n == 1 || n == 2 && text(binding.getOperandType(1)));
            case "length", "octet_length" -> n == 1 && (text(input) || SqlTypeUtil.isBinary(input))
                    || n == 2 && getName().equals("length") && encodedBytes(binding) && text(binding.getOperandType(1));
            default -> n == 1 && text(input);
        };
        if (!valid && fail) {
            throw binding.newValidationSignatureError();
        }
        return valid;
    }

    @Override
    public RelDataType inferReturnType(SqlOperatorBinding binding) {
        var type = switch (getName()) {
            case "ascii", "length", "octet_length", "char_length", "character_length" -> SqlTypeName.INTEGER;
            case "convert_to" -> SqlTypeName.VARBINARY;
            case "is_normalized" -> SqlTypeName.BOOLEAN;
            default -> SqlTypeName.VARCHAR;
        };
        var factory = binding.getTypeFactory();
        boolean nullable = switch (getName()) {
            case "concat" -> false;
            case "concat_ws", "format" -> binding.getOperandType(0).isNullable();
            default -> binding.getOperandType(0).isNullable()
                    || binding.getOperandCount() > 1 && binding.getOperandType(1).isNullable();
        };
        return factory.createTypeWithNullability(factory.createSqlType(type), nullable);
    }
}
