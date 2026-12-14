package io.github.vaneshik.sqlantipatterns;

import com.fasterxml.jackson.core.JsonFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.apache.calcite.rel.RelNode;
import org.apache.calcite.rel.core.Aggregate;
import org.apache.calcite.rel.core.SetOp;
import org.apache.calcite.rel.core.Sort;
import org.apache.calcite.rel.core.Union;
import org.apache.calcite.rel.type.RelDataType;
import org.apache.calcite.rex.RexCall;
import org.apache.calcite.rex.RexNode;
import org.apache.calcite.rex.RexOver;
import org.apache.calcite.rex.RexShuttle;
import org.apache.calcite.rex.RexSubQuery;
import org.apache.calcite.sql.SqlBasicCall;
import org.apache.calcite.sql.SqlBinaryOperator;
import org.apache.calcite.sql.SqlCallBinding;
import org.apache.calcite.sql.SqlCharStringLiteral;
import org.apache.calcite.sql.SqlFunction;
import org.apache.calcite.sql.SqlFunctionCategory;
import org.apache.calcite.sql.SqlKind;
import org.apache.calcite.sql.SqlNode;
import org.apache.calcite.sql.SqlOperator;
import org.apache.calcite.sql.SqlOperatorBinding;
import org.apache.calcite.sql.SqlOperatorTable;
import org.apache.calcite.sql.SqlSyntax;
import org.apache.calcite.sql.SqlUtil;
import org.apache.calcite.sql.fun.SqlBasicAggFunction;
import org.apache.calcite.sql.fun.SqlItemOperator;
import org.apache.calcite.sql.fun.SqlStdOperatorTable;
import org.apache.calcite.sql.type.BasicSqlType;
import org.apache.calcite.sql.type.OperandTypes;
import org.apache.calcite.sql.type.SqlSingleOperandTypeChecker;
import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.sql.type.SqlTypeUtil;
import org.apache.calcite.sql.util.SqlOperatorTables;
import org.apache.calcite.util.Optionality;

/** Keep JSON and JSONB distinct even though both are opaque to Calcite's algebra. */
final class PostgresJson extends PostgresValue {
    private static final JsonFactory DOCUMENTS = new JsonFactory();
    private final boolean binary;

    PostgresJson(boolean binary, boolean nullable) {
        super(binary ? Domain.JSONB : Domain.JSON, nullable);
        this.binary = binary;
    }

    @Override
    public BasicSqlType createWithNullability(boolean nullable) {
        return nullable == isNullable() ? this : new PostgresJson(binary, nullable);
    }

    private static boolean plain(RelDataType type) {
        return type instanceof PostgresJson json && !json.binary;
    }

    private static boolean jsonb(RelDataType type) {
        return type instanceof PostgresJson json && json.binary;
    }

    private static boolean key(RelDataType type) {
        return SqlTypeUtil.isCharacter(type) || type.getSqlTypeName() == SqlTypeName.INTEGER
                || type.getSqlTypeName() == SqlTypeName.SMALLINT || type.getSqlTypeName() == SqlTypeName.NULL;
    }

    private static final SqlItemOperator STANDARD = (SqlItemOperator) SqlStdOperatorTable.ITEM;
    private static final Operator ACCESS = new Operator("[]");
    static final Operator REMOVE = new Operator("-");
    static final Operator CONCAT = new Operator("||");

    // Keep the resolved overload on the validated SQL tree. Calcite may
    // discard a non-nullable expression before its Rex tree is inspected.
    static boolean resolve(SqlCallBinding binding, Operator operator) {
        if (binding.getCall() instanceof SqlBasicCall call && operator.checkOperandTypes(binding, false)) {
            call.setOperator(operator);
            return true;
        }
        return false;
    }

    static final SqlItemOperator ITEM = new SqlItemOperator("ITEM", STANDARD.getOperandTypeChecker(), STANDARD.offset, STANDARD.safe) {
        @Override
        public boolean checkOperandTypes(SqlCallBinding binding, boolean fail) {
            return resolve(binding, ACCESS) || super.checkOperandTypes(binding, fail);
        }

        @Override
        public RelDataType inferReturnType(SqlOperatorBinding binding) {
            return jsonb(binding.getOperandType(0)) ? new PostgresJson(true, true) : super.inferReturnType(binding);
        }
    };

    private static boolean concatenates(SqlCallBinding binding) {
        var a = binding.getOperandType(0);
        var b = binding.getOperandType(1);
        if (!jsonb(a) && !jsonb(b)) {
            return false;
        }
        int other = jsonb(a) ? 1 : 0;
        var type = binding.getOperandType(other);
        return jsonb(type) || type.getSqlTypeName() == SqlTypeName.NULL
                || binding.operand(other) instanceof SqlCharStringLiteral s && literal(s.getNlsString().getValue(), true);
    }

    // PostgreSQL parses an unknown literal before planning. json preserves
    // escapes, while jsonb converts strings to server text and numbers to numeric.
    private static boolean literal(String value, boolean binary) {
        if (value == null) {
            return false;
        }
        try (var parser = DOCUMENTS.createParser(value)) {
            do {
                var token = parser.nextToken();
                if (token == null) {
                    return false;
                }
                if (binary) {
                    switch (token) {
                        case VALUE_STRING, FIELD_NAME -> {
                            String text = parser.getText();
                            if (text.indexOf('\0') >= 0 || !StandardCharsets.UTF_8.newEncoder().canEncode(text)) {
                                return false;
                            }
                        }
                        case VALUE_NUMBER_INT, VALUE_NUMBER_FLOAT -> {
                            var n = parser.getDecimalValue();
                            if (n.scale() > 16383 || (long) n.precision() - n.scale() > 131072) {
                                return false;
                            }
                        }
                    }
                }
            } while (!parser.getParsingContext().inRoot());
            return parser.nextToken() == null;
        } catch (IOException | NumberFormatException invalid) {
            return false;
        }
    }

    // GROUP BY, DISTINCT and set operations can require equality even if the
    // validator never checks a comparison operator. PostgreSQL has it only for JSONB.
    static boolean comparesPlainJson(RelNode node) {
        if (node instanceof Aggregate group) {
            var input = group.getInput().getRowType().getFieldList();
            if (group.getGroupSet().stream().anyMatch(i -> plain(input.get(i).getType()))
                    || group.getAggCallList().stream().anyMatch(call ->
                    call.isDistinct() && call.getArgList().stream().anyMatch(i -> plain(input.get(i).getType()))
                            || call.getCollation().getKeys().stream().anyMatch(i -> plain(input.get(i).getType())))) {
                return true;
            }
        }
        if (node instanceof Sort sort && sort.getCollation().getKeys().stream()
                .anyMatch(i -> plain(sort.getRowType().getFieldList().get(i).getType()))
                || node instanceof SetOp set && !(set instanceof Union && set.all)
                && set.getRowType().getFieldList().stream().anyMatch(f -> plain(f.getType()))) {
            return true;
        }
        var check = new RexShuttle() {
            boolean invalid;

            @Override
            public RexNode visitCall(RexCall call) {
                invalid |= call.isA(SqlKind.COMPARISON) && call.operands.stream().anyMatch(arg -> plain(arg.getType()));
                return super.visitCall(call);
            }

            @Override
            public RexNode visitOver(RexOver over) {
                invalid |= over.getWindow().partitionKeys.stream().anyMatch(arg -> plain(arg.getType()))
                        || over.getWindow().orderKeys.stream().anyMatch(key -> plain(key.getKey().getType()));
                return super.visitOver(over);
            }

            @Override
            public RexNode visitSubQuery(RexSubQuery query) {
                invalid |= query.operands.stream().anyMatch(arg -> plain(arg.getType())) || comparesPlainJson(query.rel);
                return super.visitSubQuery(query);
            }
        };
        node.accept(check);
        return check.invalid || node.getInputs().stream().anyMatch(PostgresJson::comparesPlainJson);
    }

    static final Map<String, Operator> OPERATORS = Map.ofEntries(
            Map.entry("pg_plan_json_get", new Operator("->")),
            Map.entry("pg_plan_json_text", new Operator("->>")),
            Map.entry("pg_plan_json_path", new Operator("#>")),
            Map.entry("pg_plan_json_path_text", new Operator("#>>")),
            Map.entry("pg_plan_json_delete_path", new Operator("#-")),
            Map.entry("pg_plan_json_any", new Operator("?|")),
            Map.entry("pg_plan_json_all", new Operator("?&")),
            Map.entry("pg_plan_json_key", new Operator("?")),
            Map.entry("pg_plan_json_contains", new Operator("@>")),
            Map.entry("pg_plan_json_contained", new Operator("<@")),
            Map.entry("pg_plan_array_overlap", new Operator("&&")));

    static final class Operator extends SqlBinaryOperator {
        Operator(String name) {
            super(name, SqlKind.OTHER, 40, true, null, null, OperandTypes.ANY_ANY);
        }

        @Override
        public boolean checkOperandTypes(SqlCallBinding binding, boolean fail) {
            RelDataType left = binding.getOperandType(0);
            RelDataType right = binding.getOperandType(1);
            if (this == CONCAT) {
                return concatenates(binding);
            }
            if (List.of("@>", "<@", "&&").contains(getName()) && PostgresArray.sameElements(left, right)) {
                return true;
            }
            if (left instanceof PostgresJson json && switch (getName()) {
                case "&&" -> false;
                case "[]" -> json.binary && key(right);
                case "-" -> json.binary && (key(right) || right.getSqlTypeName() == SqlTypeName.ARRAY
                        && SqlTypeUtil.isCharacter(right.getComponentType()));
                case "->", "->>" -> SqlTypeUtil.isCharacter(right) || right.getSqlTypeName() == SqlTypeName.INTEGER
                        || right.getSqlTypeName() == SqlTypeName.SMALLINT;
                case "#>", "#>>", "#-", "?|", "?&" -> (json.binary || getName().startsWith("#>"))
                        && (right.getSqlTypeName() == SqlTypeName.ARRAY && SqlTypeUtil.isCharacter(right.getComponentType())
                        || SqlTypeUtil.isCharacter(right) && binding.isOperandLiteral(1, false));
                case "?" -> json.binary && SqlTypeUtil.isCharacter(right);
                default -> json.binary && (right instanceof PostgresJson other && other.binary
                        || SqlTypeUtil.isCharacter(right) && binding.isOperandLiteral(1, false));
            }) {
                return true;
            }
            if (fail) {
                throw binding.newValidationSignatureError();
            }
            return false;
        }

        @Override
        public RelDataType inferReturnType(SqlOperatorBinding binding) {
            var factory = binding.getTypeFactory();
            // A missing object key or array element can be NULL even on NOT NULL inputs.
            return switch (getName()) {
                case "[]", "->", "#>", "#-" -> factory.createTypeWithNullability(binding.getOperandType(0), true);
                case "-", "||" -> new PostgresJson(true, binding.getOperandType(0).isNullable()
                        || binding.getOperandType(1).isNullable());
                case "->>", "#>>" -> factory.createTypeWithNullability(factory.createSqlType(SqlTypeName.VARCHAR), true);
                default -> factory.createTypeWithNullability(factory.createSqlType(SqlTypeName.BOOLEAN),
                        binding.getOperandType(0).isNullable() || binding.getOperandType(1).isNullable());
            };
        }
    }

    // Unlike the variadic JSON builders, anyelement requires a known
    // input type. An uncast string or NULL has no such type in PostgreSQL.
    private static final SqlSingleOperandTypeChecker TYPED = new SqlSingleOperandTypeChecker() {
        @Override
        public boolean checkSingleOperandType(SqlCallBinding binding, SqlNode arg, int index, boolean fail) {
            if (!(arg instanceof SqlCharStringLiteral) && !SqlUtil.isNullLiteral(arg, false)) {
                return true;
            }
            if (fail) {
                throw binding.newValidationSignatureError();
            }
            return false;
        }

        @Override
        public String getAllowedSignatures(SqlOperator op, String name) {
            return name + "(<TYPED>)";
        }
    };

    static final List<SqlBasicAggFunction> AGGREGATES = List.of("json", "jsonb").stream()
            .map(type -> SqlBasicAggFunction.create(type + "_agg", SqlKind.OTHER_FUNCTION,
                    binding -> new PostgresJson(type.equals("jsonb"), true), TYPED)
                    .withSyntax(SqlSyntax.ORDERED_FUNCTION)).toList();
    static final List<SqlBasicAggFunction> SORTED = List.of("json", "jsonb").stream()
            .map(type -> SqlBasicAggFunction.create("pg_plan_" + type + "_agg", SqlKind.OTHER_FUNCTION,
                    binding -> new PostgresJson(type.equals("jsonb"), true), TYPED)
                    .withGroupOrder(Optionality.MANDATORY)).toList();
    static final SqlOperatorTable FUNCTIONS = functions();
    static final SqlOperatorTable CASTS = SqlOperatorTables.of(
            new Function("pg_plan_cast_json", "cast", false),
            new Function("pg_plan_cast_jsonb", "cast", true),
            new Function("pg_plan_json_output", "text", false));

    private static SqlOperatorTable functions() {
        var result = new ArrayList<SqlOperator>(OPERATORS.values());
        result.addAll(AGGREGATES);
        for (String op : List.of("path_exists", "path_query_first", "path_query_array")) {
            result.add(new Function("jsonb_" + op, op, true));
        }
        for (String type : List.of("json", "jsonb")) {
            result.add(new Function("to_" + type, "convert", type.equals("jsonb")));
            for (String operation : List.of("array_length", "typeof", "build_object", "build_array",
                    "strip_nulls", "extract_path", "extract_path_text",
                    "array_element", "array_element_text", "object_field", "object_field_text")) {
                result.add(new Function(type + "_" + operation, operation, type.equals("jsonb")));
            }
        }
        return SqlOperatorTables.of(result);
    }

    static final class Function extends SqlFunction {
        private static final Pattern SIMPLE_PATH = Pattern.compile(
                "\\$(?:\\.(?:[A-Za-z_][A-Za-z_0-9]*|\\*)|\\[(?:[0-9]{1,9}|\\*)\\])*+");
        private final String operation;
        private final boolean binary;

        Function(String name, String operation, boolean binary) {
            super(name, SqlKind.OTHER_FUNCTION, null, null, OperandTypes.VARIADIC, SqlFunctionCategory.SYSTEM);
            this.operation = operation;
            this.binary = binary;
        }

        @Override
        public boolean checkOperandTypes(SqlCallBinding binding, boolean fail) {
            int n = binding.getOperandCount();
            var input = n == 0 ? null : binding.getOperandType(0);
            boolean document = input instanceof PostgresJson json && json.binary == binary
                    || n > 0 && (input.getSqlTypeName() == SqlTypeName.NULL
                    || binding.operand(0) instanceof SqlCharStringLiteral s && literal(s.getNlsString().getValue(), binary));
            boolean accepted = switch (operation) {
                case "build_object" -> n % 2 == 0;
                case "build_array" -> true;
                case "convert" -> n == 1 && TYPED.checkOperandTypes(binding, false);
                case "cast" -> n == 1 && (document || input instanceof PostgresJson
                        || SqlTypeUtil.isCharacter(input) && !(binding.operand(0) instanceof SqlCharStringLiteral));
                case "text" -> n == 1 && input instanceof PostgresJson;
                case "path_exists", "path_query_first", "path_query_array" -> n >= 2 && n <= 4
                        && document
                        && (binding.getOperandType(1).getSqlTypeName() == SqlTypeName.NULL
                            || binding.operand(1) instanceof SqlCharStringLiteral path
                                && SIMPLE_PATH.matcher(path.getNlsString().getValue()).matches())
                        && (n < 3 || binding.getOperandType(2).getSqlTypeName() == SqlTypeName.NULL
                            || binding.getOperandType(2) instanceof PostgresJson vars && vars.binary)
                        && (n < 4 || binding.getOperandType(3).getSqlTypeName() == SqlTypeName.NULL
                            || SqlTypeUtil.isBoolean(binding.getOperandType(3)));
                case "typeof", "array_length", "strip_nulls" -> n == 1 && document;
                case "extract_path", "extract_path_text" -> n >= 2 && document
                        && java.util.stream.IntStream.range(1, n).allMatch(i -> SqlTypeUtil.isCharacter(binding.getOperandType(i)));
                case "array_element", "array_element_text" -> n == 2 && document
                        && binding.getOperandType(1).getSqlTypeName() == SqlTypeName.INTEGER;
                default -> n == 2 && document && SqlTypeUtil.isCharacter(binding.getOperandType(1));
            };
            if (!accepted && fail) {
                throw binding.newValidationSignatureError();
            }
            return accepted;
        }

        @Override
        public RelDataType inferReturnType(SqlOperatorBinding binding) {
            var factory = binding.getTypeFactory();
            return switch (operation) {
                case "cast", "convert", "strip_nulls" -> new PostgresJson(binary, binding.getOperandType(0).isNullable());
                case "build_object", "build_array" -> new PostgresJson(binary, false);
                case "array_element", "object_field", "extract_path" -> new PostgresJson(binary, true);
                case "path_query_first", "path_query_array" -> new PostgresJson(true, true);
                case "path_exists" -> factory.createTypeWithNullability(factory.createSqlType(SqlTypeName.BOOLEAN), true);
                case "array_length" -> factory.createTypeWithNullability(factory.createSqlType(SqlTypeName.INTEGER),
                        binding.getOperandType(0).isNullable());
                default -> factory.createTypeWithNullability(factory.createSqlType(SqlTypeName.VARCHAR),
                        operation.endsWith("_text") || binding.getOperandType(0).isNullable());
            };
        }
    }
}
