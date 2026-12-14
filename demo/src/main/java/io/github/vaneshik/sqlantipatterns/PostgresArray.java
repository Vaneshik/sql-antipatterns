package io.github.vaneshik.sqlantipatterns;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.apache.calcite.rel.type.RelDataType;
import org.apache.calcite.sql.SqlCall;
import org.apache.calcite.sql.SqlCallBinding;
import org.apache.calcite.sql.SqlCharStringLiteral;
import org.apache.calcite.sql.SqlCollectionTypeNameSpec;
import org.apache.calcite.sql.SqlDataTypeSpec;
import org.apache.calcite.sql.SqlFunction;
import org.apache.calcite.sql.SqlFunctionCategory;
import org.apache.calcite.sql.SqlKind;
import org.apache.calcite.sql.SqlOperatorBinding;
import org.apache.calcite.sql.SqlOperatorTable;
import org.apache.calcite.sql.type.OperandTypes;
import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.sql.type.SqlTypeUtil;
import org.apache.calcite.sql.util.SqlOperatorTables;

/** PostgreSQL anyarray and anycompatiblearray calls. A dimension can be missing even in a NOT NULL array. */
final class PostgresArray extends SqlFunction {
    static final Map<String, PostgresArray> OPERATORS = Map.ofEntries(
            Map.entry("pg_plan_slice", new PostgresArray("ARRAY[:]")),
            Map.entry("pg_plan_slice_from", new PostgresArray("ARRAY[lower:]")),
            Map.entry("pg_plan_slice_to", new PostgresArray("ARRAY[:upper]")),
            Map.entry("pg_plan_slice_from_to", new PostgresArray("ARRAY[lower:upper]")),
            Map.entry("pg_plan_like_any", new PostgresArray("LIKE ANY")),
            Map.entry("pg_plan_like_all", new PostgresArray("LIKE ALL")),
            Map.entry("pg_plan_not_like_any", new PostgresArray("NOT LIKE ANY")),
            Map.entry("pg_plan_not_like_all", new PostgresArray("NOT LIKE ALL")),
            Map.entry("pg_plan_ilike_any", new PostgresArray("ILIKE ANY")),
            Map.entry("pg_plan_ilike_all", new PostgresArray("ILIKE ALL")),
            Map.entry("pg_plan_not_ilike_any", new PostgresArray("NOT ILIKE ANY")),
            Map.entry("pg_plan_not_ilike_all", new PostgresArray("NOT ILIKE ALL")));
    static final SqlOperatorTable FUNCTIONS = SqlOperatorTables.of(List.of(
            "array_ndims", "array_dims", "array_lower", "array_upper", "array_length", "array_position",
            "array_positions", "array_append", "array_prepend", "array_remove", "array_replace",
            "array_cat", "array_to_string").stream().map(PostgresArray::new).toList());

    private PostgresArray(String name) {
        super(name, SqlKind.OTHER_FUNCTION, null, null, OperandTypes.VARIADIC, SqlFunctionCategory.SYSTEM);
    }

    static boolean invalidLiteral(SqlCall call) {
        if (call.getKind() != SqlKind.CAST || !(call.operand(0) instanceof SqlCharStringLiteral literal)
                || !(call.operand(1) instanceof SqlDataTypeSpec spec)
                || !(spec.getTypeNameSpec() instanceof SqlCollectionTypeNameSpec type)) {
            return false;
        }
        var element = switch (type.getElementTypeName().getTypeName().names.getLast().toLowerCase(Locale.ROOT)) {
            case "integer", "int4" -> SqlTypeName.INTEGER;
            case "bigint", "int8" -> SqlTypeName.BIGINT;
            case "smallint", "int2" -> SqlTypeName.SMALLINT;
            default -> null;
        };
        return !new Literal(literal.getNlsString().getValue(), element).valid();
    }

    // The SQL parser returns one string. PostgreSQL parses its array structure
    // before planning, even in an unused WITH item. A comma in quotes is data.
    private static final class Literal {
        private static final Pattern BOUND = Pattern.compile("\\[([+-]?[0-9]+)(?::([+-]?[0-9]+))?]");
        private final String text;
        private final SqlTypeName integer;
        private final int[] widths = new int[6]; // PostgreSQL MAXDIM
        private int offset;

        Literal(String text, SqlTypeName integer) {
            this.text = text;
            this.integer = integer;
        }

        private char current() {
            return offset < text.length() ? text.charAt(offset) : 0;
        }

        private void spaces() {
            while (PostgresTypes.inputSpace(current())) {
                offset++;
            }
        }

        boolean valid() {
            spaces();
            int dimensions = 0;
            while (current() == '[') {
                var match = BOUND.matcher(text).region(offset, text.length());
                if (dimensions == widths.length || !match.lookingAt()) {
                    return false;
                }
                try {
                    int lo = match.group(2) == null ? 1 : Integer.parseInt(match.group(1));
                    int hi = Integer.parseInt(match.group(match.group(2) == null ? 1 : 2));
                    if (hi < lo || hi == Integer.MAX_VALUE || (long) hi - lo >= Integer.MAX_VALUE) {
                        return false;
                    }
                    widths[dimensions++] = hi - lo + 1;
                } catch (NumberFormatException overflow) {
                    return false;
                }
                offset = match.end();
                spaces();
            }
            if (dimensions > 0) {
                if (current() != '=') {
                    return false;
                }
                offset++;
                spaces();
            }
            int depth = array(0);
            spaces();
            return depth >= 0 && (dimensions == 0 || depth == dimensions) && offset == text.length();
        }

        // All siblings must have the same depth and the same extent on each axis.
        private int array(int level) {
            if (level == widths.length || current() != '{') {
                return -1;
            }
            offset++;
            spaces();
            if (level == 0 && current() == '}') {
                offset++;
                return 0;
            }
            int width = 0;
            int depth = -1;
            while (true) {
                int next = current() == '{' ? array(level + 1) : element() ? level + 1 : -1;
                if (next < 0 || width > 0 && depth != next) {
                    return -1;
                }
                depth = next;
                width++;
                spaces();
                if (current() != ',') {
                    break;
                }
                offset++;
                spaces();
            }
            if (current() != '}' || widths[level] != 0 && widths[level] != width) {
                return -1;
            }
            widths[level] = width;
            offset++;
            return depth;
        }

        private boolean element() {
            boolean quoted = current() == '"';
            boolean escaped = false;
            if (quoted) {
                offset++;
            }
            var value = new StringBuilder();
            while (offset < text.length()) {
                char ch = current();
                if (quoted ? ch == '"' : ch == ',' || ch == '}') {
                    break;
                }
                if (!quoted && (ch == '"' || ch == '{')) {
                    return false;
                }
                if (ch == '\\') {
                    escaped = true;
                    if (++offset == text.length()) {
                        return false;
                    }
                }
                value.append(current());
                offset++;
            }
            if (quoted) {
                if (current() != '"') {
                    return false;
                }
                offset++;
            } else if (value.isEmpty()) {
                return false;
            }
            return integer == null || !quoted && !escaped && PostgresTypes.stripInputSpace(value.toString()).equalsIgnoreCase("NULL")
                    || PostgresNumber.integerInput(value.toString(), integer);
        }
    }

    private static boolean index(RelDataType type) {
        return switch (type.getSqlTypeName()) {
            case SMALLINT, INTEGER, NULL -> true;
            default -> false;
        };
    }

    private static boolean text(RelDataType type) {
        return SqlTypeUtil.isCharacter(type) || type.getSqlTypeName() == SqlTypeName.NULL;
    }

    private static boolean subscript(RelDataType type) {
        return SqlTypeUtil.isNumeric(type) || type.getSqlTypeName() == SqlTypeName.NULL;
    }

    private boolean patterns(RelDataType input, RelDataType array) {
        var element = array.getComponentType();
        boolean unknown = array.getSqlTypeName() == SqlTypeName.NULL;
        if (!unknown && array.getSqlTypeName() != SqlTypeName.ARRAY) {
            return false;
        }
        return text(input) && (unknown || SqlTypeUtil.isCharacter(element))
                || !getName().contains("ILIKE") && (SqlTypeUtil.isBinary(input) || input.getSqlTypeName() == SqlTypeName.NULL)
                        && (unknown || SqlTypeUtil.isBinary(element));
    }

    static boolean sameElements(RelDataType a, RelDataType b) {
        if (a.getSqlTypeName() == SqlTypeName.NULL || b.getSqlTypeName() == SqlTypeName.NULL) {
            return a.getSqlTypeName() == SqlTypeName.ARRAY || b.getSqlTypeName() == SqlTypeName.ARRAY;
        }
        if (a.getSqlTypeName() != SqlTypeName.ARRAY || b.getSqlTypeName() != SqlTypeName.ARRAY) {
            return false;
        }
        var x = a.getComponentType();
        var y = b.getComponentType();
        return x.getSqlTypeName() != SqlTypeName.OTHER && (x.getSqlTypeName() == y.getSqlTypeName()
                || SqlTypeUtil.isCharacter(x) && SqlTypeUtil.isCharacter(y));
    }

    private RelDataType commonElement(SqlOperatorBinding binding) {
        boolean prepend = getName().equals("array_prepend");
        var array = binding.getOperandType(prepend ? 1 : 0);
        if (array.getSqlTypeName() != SqlTypeName.ARRAY) {
            return null;
        }
        RelDataType element = array.getComponentType();
        for (int i = 0; i < (getName().equals("array_replace") ? 2 : 1); i++) {
            var value = binding.getOperandType(prepend ? 0 : i + 1);
            if (value.getSqlTypeName() == SqlTypeName.NULL) {
                continue;
            }
            if (SqlTypeUtil.isNumeric(element) && SqlTypeUtil.isNumeric(value)) {
                element = binding.getTypeFactory().leastRestrictive(List.of(element, value));
                if (element == null) {
                    return null;
                }
            } else if (element.getSqlTypeName() == SqlTypeName.OTHER || element.getSqlTypeName() != value.getSqlTypeName()
                    && !(SqlTypeUtil.isCharacter(element) && SqlTypeUtil.isCharacter(value))) {
                return null;
            }
        }
        return element;
    }

    @Override
    public boolean checkOperandTypes(SqlCallBinding binding, boolean fail) {
        int n = binding.getOperandCount();
        var first = n == 0 ? null : binding.getOperandType(0);
        boolean array = first != null && first.getSqlTypeName() == SqlTypeName.ARRAY;
        boolean valid = switch (getName()) {
            case "ARRAY[:]" -> n == 1 && array;
            case "ARRAY[lower:]", "ARRAY[:upper]" -> n == 2 && array && subscript(binding.getOperandType(1));
            case "ARRAY[lower:upper]" -> n == 3 && array
                    && subscript(binding.getOperandType(1)) && subscript(binding.getOperandType(2));
            case "LIKE ANY", "LIKE ALL", "NOT LIKE ANY", "NOT LIKE ALL",
                    "ILIKE ANY", "ILIKE ALL", "NOT ILIKE ANY", "NOT ILIKE ALL" ->
                    n == 2 && patterns(first, binding.getOperandType(1));
            case "array_ndims", "array_dims" -> n == 1 && array;
            case "array_lower", "array_upper", "array_length" -> n == 2 && array && index(binding.getOperandType(1));
            case "array_position" -> (n == 2 || n == 3 && index(binding.getOperandType(2))) && commonElement(binding) != null;
            case "array_replace" -> n == 3 && commonElement(binding) != null;
            case "array_to_string" -> (n == 2 || n == 3 && text(binding.getOperandType(2)))
                    && array && text(binding.getOperandType(1));
            case "array_cat" -> n == 2 && sameElements(first, binding.getOperandType(1));
            default -> n == 2 && commonElement(binding) != null;
        };
        if (!valid && fail) {
            throw binding.newValidationSignatureError();
        }
        return valid;
    }

    @Override
    public RelDataType inferReturnType(SqlOperatorBinding binding) {
        var factory = binding.getTypeFactory();
        var type = switch (getName()) {
            case "ARRAY[:]", "ARRAY[lower:]", "ARRAY[:upper]", "ARRAY[lower:upper]" -> binding.getOperandType(0);
            case "LIKE ANY", "LIKE ALL", "NOT LIKE ANY", "NOT LIKE ALL",
                    "ILIKE ANY", "ILIKE ALL", "NOT ILIKE ANY", "NOT ILIKE ALL" -> factory.createSqlType(SqlTypeName.BOOLEAN);
            case "array_positions" -> factory.createArrayType(factory.createSqlType(SqlTypeName.INTEGER), -1);
            case "array_cat" -> binding.getOperandType(binding.getOperandType(0).getSqlTypeName() == SqlTypeName.NULL ? 1 : 0);
            case "array_append", "array_prepend", "array_remove", "array_replace" ->
                    factory.createArrayType(factory.createTypeWithNullability(commonElement(binding), true), -1);
            case "array_to_string", "array_dims" -> factory.createSqlType(SqlTypeName.VARCHAR);
            default -> factory.createSqlType(SqlTypeName.INTEGER);
        };
        return factory.createTypeWithNullability(type, true);
    }
}
