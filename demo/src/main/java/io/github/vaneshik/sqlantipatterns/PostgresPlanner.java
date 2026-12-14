package io.github.vaneshik.sqlantipatterns;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.calcite.config.CalciteConnectionConfigImpl;
import org.apache.calcite.config.CalciteConnectionProperty;
import org.apache.calcite.plan.Contexts;
import org.apache.calcite.rel.RelNode;
import org.apache.calcite.schema.SchemaPlus;
import org.apache.calcite.sql.SqlBasicFunction;
import org.apache.calcite.sql.SqlBasicTypeNameSpec;
import org.apache.calcite.sql.SqlCall;
import org.apache.calcite.sql.SqlCharStringLiteral;
import org.apache.calcite.sql.SqlCollectionTypeNameSpec;
import org.apache.calcite.sql.SqlDataTypeSpec;
import org.apache.calcite.sql.SqlIntervalQualifier;
import org.apache.calcite.sql.SqlKind;
import org.apache.calcite.sql.SqlLiteral;
import org.apache.calcite.sql.SqlNode;
import org.apache.calcite.sql.SqlOperator;
import org.apache.calcite.sql.SqlOperatorTable;
import org.apache.calcite.sql.SqlSelect;
import org.apache.calcite.sql.SqlUnresolvedFunction;
import org.apache.calcite.sql.SqlUtil;
import org.apache.calcite.sql.SqlUserDefinedTypeNameSpec;
import org.apache.calcite.sql.fun.SqlLibrary;
import org.apache.calcite.sql.fun.SqlBasicAggFunction;
import org.apache.calcite.sql.fun.SqlLibraryOperatorTableFactory;
import org.apache.calcite.sql.fun.SqlLibraryOperators;
import org.apache.calcite.sql.fun.SqlStdOperatorTable;
import org.apache.calcite.sql.parser.SqlParseException;
import org.apache.calcite.sql.parser.SqlParser;
import org.apache.calcite.sql.type.OperandTypes;
import org.apache.calcite.sql.type.ReturnTypes;
import org.apache.calcite.sql.type.SqlTypeFamily;
import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.sql.type.SqlTypeTransforms;
import org.apache.calcite.sql.util.SqlOperatorTables;
import org.apache.calcite.sql.util.SqlShuttle;
import org.apache.calcite.sql.validate.SqlConformance;
import org.apache.calcite.sql.validate.SqlConformanceEnum;
import org.apache.calcite.sql.validate.SqlDelegatingConformance;
import org.apache.calcite.sql2rel.SqlToRelConverter;
import org.apache.calcite.tools.Frameworks;
import org.apache.calcite.tools.Planner;
import org.apache.calcite.tools.RelConversionException;
import org.apache.calcite.tools.ValidationException;

/** PostgreSQL planning copy, type resolution and the corresponding Calcite configuration. */
final class PostgresPlanner {
    private static final Pattern ADJACENT_SIGN = Pattern.compile("[+*/<>=~!@#%^&|?-][+-]");
    private static final Pattern TYPE_PREFIX = Pattern.compile("\\b(?:bool|int[248]|float[48])\\b");
    private static final CalciteConnectionConfigImpl VALIDATION = validationConfig();
    static final SqlOperatorTable LIBRARY = SqlLibraryOperatorTableFactory.INSTANCE
            .getOperatorTable(SqlLibrary.STANDARD, SqlLibrary.POSTGRESQL);
    private static final Map<String, SqlOperator> ALIASES = Map.of(
            "bool_and", SqlLibraryOperators.BOOL_AND, "bool_or", SqlLibraryOperators.BOOL_OR,
            "greatest", SqlLibraryOperators.GREATEST_PG, "least", SqlLibraryOperators.LEAST_PG,
            "lpad", SqlLibraryOperators.LPAD,
            "rpad", SqlLibraryOperators.RPAD, "to_date", SqlLibraryOperators.TO_DATE_PG,
            "substr", SqlLibraryOperators.SUBSTR_POSTGRESQL);
    private static final SqlOperatorTable OPERATORS = SqlOperatorTables.chain(
            PostgresJson.FUNCTIONS, PostgresArray.FUNCTIONS, SqlOperatorTables.of(PostgresValue.FUNCTIONS.values()),
            SqlOperatorTables.of(PostgresText.FUNCTIONS.values()),
            SqlOperatorTables.of(PostgresNumber.FUNCTIONS.values()), SqlOperatorTables.of(PostgresTime.FUNCTIONS.values()),
            SqlOperatorTables.of(PostgresTypes.PLUS, PostgresTypes.MINUS, PostgresTypes.CONCAT, PostgresJson.ITEM,
                    PostgresSeries.INSTANCE,
                    SqlBasicAggFunction.create(SqlKind.AVG, SqlStdOperatorTable.AVG.getReturnTypeInference(),
                            OperandTypes.or(OperandTypes.NUMERIC, OperandTypes.INTERVAL)),
                    SqlBasicAggFunction.create(SqlKind.SUM, SqlStdOperatorTable.SUM.getReturnTypeInference(),
                            OperandTypes.or(OperandTypes.NUMERIC, OperandTypes.INTERVAL))),
            LIBRARY, SqlOperatorTables.of(
            SqlBasicFunction.create("now", ReturnTypes.explicit(SqlTypeName.TIMESTAMP_WITH_LOCAL_TIME_ZONE, 6),
                    OperandTypes.NILADIC).withDynamic(true),
            SqlBasicFunction.create("random", ReturnTypes.DOUBLE, OperandTypes.NILADIC)
                    .withDeterministic(false).withDynamic(true),
            SqlBasicFunction.create("clock_timestamp", ReturnTypes.explicit(SqlTypeName.TIMESTAMP_WITH_LOCAL_TIME_ZONE, 6),
                    OperandTypes.NILADIC).withDeterministic(false).withDynamic(true),
            // PostgreSQL AGE can contain both calendar months and elapsed days.
            // Neither Calcite interval family alone models the whole value.
            SqlBasicFunction.create("age", binding -> new PostgresValue(PostgresValue.Domain.INTERVAL, true),
                    OperandTypes.or(OperandTypes.DATETIME, OperandTypes.family(SqlTypeFamily.DATETIME, SqlTypeFamily.DATETIME))),
            SqlBasicFunction.create("to_timestamp", ReturnTypes.explicit(SqlTypeName.TIMESTAMP_WITH_LOCAL_TIME_ZONE, 6)
                            .andThen(SqlTypeTransforms.TO_NULLABLE),
                    OperandTypes.or(OperandTypes.NUMERIC, OperandTypes.family(SqlTypeFamily.CHARACTER, SqlTypeFamily.CHARACTER))),
            SqlBasicFunction.create("to_char", ReturnTypes.VARCHAR_NULLABLE, OperandTypes.or(
                    OperandTypes.family(SqlTypeFamily.NUMERIC, SqlTypeFamily.CHARACTER),
                    OperandTypes.family(SqlTypeFamily.DATETIME, SqlTypeFamily.CHARACTER),
                    OperandTypes.family(SqlTypeFamily.DATETIME_INTERVAL, SqlTypeFamily.CHARACTER)))));

    private static final Map<String, SqlOperator> PLANNING_OPERATORS = planningOperators();
    private static final SqlOperatorTable PLANNING_TABLE = SqlOperatorTables.chain(
            SqlOperatorTables.of(PostgresBitwise.OPERATORS.values()), SqlOperatorTables.of(PostgresArray.OPERATORS.values()),
            SqlOperatorTables.of(PostgresJson.SORTED), SqlOperatorTables.of(PostgresValue.MONEY_CAST), OPERATORS, PostgresJson.CASTS);
    private static final Set<String> KNOWN_FUNCTIONS = knownFunctions();

    private static Map<String, SqlOperator> planningOperators() {
        var syntax = new java.util.HashMap<String, SqlOperator>();
        syntax.putAll(PostgresJson.OPERATORS);
        syntax.putAll(PostgresArray.OPERATORS);
        syntax.putAll(PostgresBitwise.OPERATORS);
        return Map.copyOf(syntax);
    }

    private static Set<String> knownFunctions() {
        var known = new java.util.HashSet<>(ALIASES.keySet());
        known.addAll(List.of("date", "make_interval"));
        known.addAll(PLANNING_OPERATORS.keySet());
        known.add(PostgresValue.MONEY_CAST.getName());
        PostgresJson.SORTED.forEach(op -> known.add(op.getName()));
        known.addAll(PostgresNumber.FUNCTIONS.keySet());
        OPERATORS.getOperatorList().forEach(op -> known.add(op.getName()));
        SqlStdOperatorTable.instance().getOperatorList().forEach(op -> known.add(op.getName().toLowerCase(Locale.ROOT)));
        return Set.copyOf(known);
    }

    static boolean knownFunction(String name) {
        return KNOWN_FUNCTIONS.contains(name);
    }

    private static SqlOperator nativeOperator(SqlCall call) {
        String name = call.getOperator().getName().toLowerCase(Locale.ROOT);
        if (call.getOperator() instanceof SqlUnresolvedFunction fn) {
            var path = fn.getNameAsId().names;
            if (path.size() > 2 || path.size() == 2 && !path.getFirst().equals("pg_catalog")) {
                return null;
            }
            name = path.getLast();
        }
        if (PostgresValue.FUNCTIONS.containsKey(name)) {
            return PostgresValue.FUNCTIONS.get(name);
        }
        if (PostgresTime.FUNCTIONS.containsKey(name)) {
            return PostgresTime.FUNCTIONS.get(name);
        }
        if (PostgresText.FUNCTIONS.containsKey(name)) {
            return PostgresText.FUNCTIONS.get(name);
        }
        return PostgresNumber.FUNCTIONS.get(name);
    }

    private static CalciteConnectionConfigImpl validationConfig() {
        // PlannerImpl otherwise copies LENIENT from the parser, including aliases in HAVING.
        var properties = new Properties();
        properties.setProperty(CalciteConnectionProperty.CASE_SENSITIVE.camelName(), String.valueOf(Analyzer.PARSER.caseSensitive()));
        properties.setProperty(CalciteConnectionProperty.CONFORMANCE.camelName(), SqlConformanceEnum.DEFAULT.name());
        var postgres = new SqlDelegatingConformance(SqlConformanceEnum.DEFAULT) {
            @Override
            public boolean isGroupByOrdinal() {
                return true;
            }
        };
        return new CalciteConnectionConfigImpl(properties) {
            @Override
            public SqlConformance conformance() {
                return postgres;
            }
        };
    }

    record Parsed(String sql, SqlNode query, boolean planOnly, boolean withTies, boolean parameters) {
        static Parsed adapted(DialectAnalysis.PlanInput input) throws SqlParseException {
            return new Parsed(input.sql(), SqlParser.create(input.sql(), Analyzer.PARSER).parseQuery(),
                    input.planOnly(), input.withTies(), input.parameters());
        }
    }

    static Parsed parse(String sql) throws SqlParseException {
        // Babel accepts some casts with the wrong precedence even when parsing succeeds.
        String lower = sql.toLowerCase(Locale.ROOT);
        if (sql.contains("::") || sql.contains("->") || sql.contains("#>") || sql.contains("?") || sql.contains("$")
                || sql.contains("@>") || sql.contains("<@") || sql.contains("&") || sql.contains("<<") || sql.contains(">>")
                || sql.contains("[") || sql.contains("^") || lower.contains("json") || lower.contains("money")
                || sql.contains("'") && TYPE_PREFIX.matcher(lower).find()
                || lower.contains("like") && (lower.contains("any") || lower.contains("all"))
                || ADJACENT_SIGN.matcher(sql).find() || sql.chars().anyMatch(c -> c >= 128)) {
            return Parsed.adapted(DialectAnalysis.forCalcite(sql));
        }
        try {
            return new Parsed(sql, SqlParser.create(sql, Analyzer.PARSER).parseQuery(), false, false, false);
        } catch (SqlParseException failure) {
            // Only the planning copy can omit PostgreSQL materialization directives.
            var adapted = DialectAnalysis.forCalcite(sql);
            if (adapted.sql().equals(sql)) {
                throw failure;
            }
            try {
                return Parsed.adapted(adapted);
            } catch (SqlParseException unsupported) {
                throw failure;
            }
        }
    }

    static Planner open(Parsed input, SchemaPlus schema) {
        // Calcite 1.42 can confuse base and derived column ordinals when it
        // merges a projection containing a correlated scalar subquery.
        boolean keepScopes = SqlUtil.containsCall(input.query(), call -> call instanceof SqlSelect select
                && SqlUtil.containsCall(select.getSelectList(), item -> item.isA(SqlKind.QUERY)));
        return Frameworks.getPlanner(Frameworks.newConfigBuilder()
                .parserConfig(Analyzer.PARSER)
                .sqlValidatorConfig(PostgresTypes.VALIDATOR)
                .context(Contexts.of(VALIDATION))
                .operatorTable(input.planOnly() ? PLANNING_TABLE : OPERATORS)
                .defaultSchema(schema)
                .typeSystem(PostgresTypes.INSTANCE)
                .sqlToRelConverterConfig(SqlToRelConverter.config()
                        .withRelBuilderConfigTransform(config -> config.withAggregateUnique(true).withSimplify(false)
                                .withBloat(keepScopes ? -1 : config.bloat())))
                .build());
    }

    static RelNode plan(Planner planner, SqlNode validated) throws RelConversionException, ValidationException {
        var rel = planner.rel(validated).project();
        if (SqlUtil.containsCall(validated, PostgresRoutine::catalogCall)) {
            PostgresRoutine.validate(rel);
        }
        if (PostgresJson.comparesPlainJson(rel)) {
            throw new ValidationException("В PostgreSQL для json нет обычного равенства и сортировки. "
                    + "Проверьте тип сравниваемого поля или извлеките нужное значение.");
        }
        return rel;
    }

    static SqlNode validate(Planner planner, Parsed input, SchemaPlus schema)
            throws SqlParseException, ValidationException {
        SqlNode parsed = planner.parse(input.sql());
        if (SqlUtil.containsCall(parsed, PostgresArray::invalidLiteral)) {
            throw new ValidationException("Проверьте границы и типы значений в литерале массива PostgreSQL.");
        }
        if (SqlUtil.containsCall(parsed, call -> PostgresTypes.invalidInput(call, input.planOnly()))) {
            throw new ValidationException("Проверьте запись и допустимый диапазон литерала PostgreSQL.");
        }
        if (SqlUtil.containsCall(parsed, call -> call.getOperator().getName().equalsIgnoreCase("cardinality")
                && call.operandCount() == 1 && SqlUtil.isNullLiteral(call.operand(0), false))) {
            throw new ValidationException("Для CARDINALITY укажите тип массива вместо нетипизированного NULL.");
        }
        PostgresSchema.resolveNames(parsed, schema);
        // Resolve PostgreSQL aliases on the validation tree only. Keep the user's cast spelling in SQL.
        return planner.validate(parsed.accept(new SqlShuttle() {
            @Override
            public SqlNode visit(SqlCall call) {
                var nativeFunction = nativeOperator(call);
                if (nativeFunction != null) {
                    if (call.getKind() == SqlKind.EXTRACT && call.operand(0) instanceof SqlIntervalQualifier field) {
                        var pos = call.getParserPosition();
                        return super.visit(nativeFunction.createCall(pos, SqlLiteral.createCharString(field.toString(), pos),
                                call.operand(1)));
                    }
                    return super.visit(nativeFunction.createCall(call.getFunctionQuantifier(),
                            call.getParserPosition(), call.getOperandList()));
                }
                if (call.getKind() == SqlKind.ARRAY_VALUE_CONSTRUCTOR && call.operandCount() > 0
                        && call.getOperandList().stream().allMatch(arg ->
                                arg instanceof SqlCharStringLiteral || SqlUtil.isNullLiteral(arg, false))) {
                    // An array of unknown string literals becomes text[], not
                    // an array of blank-padded, fixed-width strings.
                    var pos = call.getParserPosition();
                    var text = new SqlDataTypeSpec(new SqlBasicTypeNameSpec(SqlTypeName.VARCHAR, pos), pos);
                    for (int i = 0; i < call.operandCount(); i++) {
                        call.setOperand(i, SqlStdOperatorTable.CAST.createCall(pos, call.operand(i), text));
                    }
                }
                if (call instanceof SqlSelect select) {
                    PostgresSeries.lower(select);
                    PostgresSchema.labelOutputs(select, schema);
                }
                // PostgreSQL's AST printer spells SUBSTRING(x FROM p FOR n)
                // as pg_catalog.substring(x, p, n). Resolve only this built-in.
                if (call.getOperator() instanceof SqlUnresolvedFunction function && call.operandCount() == 3
                        && function.getNameAsId().names.equals(List.of("pg_catalog", "substring"))) {
                    return super.visit(SqlStdOperatorTable.SUBSTRING.createCall(call.getParserPosition(), call.getOperandList()));
                }
                if (call.getOperator() instanceof SqlUnresolvedFunction function
                        && function.getNameAsId().isSimple() && !function.getNameAsId().isComponentQuoted(0)) {
                    if (input.planOnly()) {
                        var op = PLANNING_OPERATORS.get(function.getName());
                        if (op != null && (!(op instanceof PostgresJson.Operator) || call.operandCount() == 2)) {
                            return super.visit(op.createCall(call.getParserPosition(), call.getOperandList()));
                        }
                    }
                    if (function.getName().equals("date") && call.operandCount() == 1) {
                        var pos = call.getParserPosition();
                        var date = new SqlDataTypeSpec(new SqlBasicTypeNameSpec(SqlTypeName.DATE, pos), pos);
                        return super.visit(SqlStdOperatorTable.CAST.createCall(pos, call.operand(0), date));
                    }
                    if (function.getName().equals("make_interval")) {
                        var interval = PostgresTime.interval(call);
                        if (interval != null) {
                            return interval;
                        }
                    }
                    var operator = ALIASES.get(function.getName());
                    if (operator != null) {
                        return super.visit(operator.createCall(call.getFunctionQuantifier(),
                                call.getParserPosition(), call.getOperandList()));
                    }
                }
                return super.visit(call);
            }

            @Override
            public SqlNode visit(SqlDataTypeSpec spec) {
                var element = spec.getTypeNameSpec() instanceof SqlCollectionTypeNameSpec collection
                        ? collection.getElementTypeName() : spec.getTypeNameSpec();
                var name = element.getTypeName();
                if (!(element instanceof SqlUserDefinedTypeNameSpec)
                        || !name.isSimple() || name.isComponentQuoted(0)) {
                    return spec;
                }
                var type = PostgresSchema.typeName(name.getSimple());
                if (type == SqlTypeName.OTHER || type == SqlTypeName.DECIMAL || type == SqlTypeName.CHAR) {
                    return spec;
                }
                var pos = spec.getParserPosition();
                var canonical = type == SqlTypeName.TIMESTAMP_WITH_LOCAL_TIME_ZONE || type == SqlTypeName.TIME_TZ
                        ? new SqlBasicTypeNameSpec(type, 6, pos) : new SqlBasicTypeNameSpec(type, pos);
                return new SqlDataTypeSpec(element == spec.getTypeNameSpec() ? canonical
                        : new SqlCollectionTypeNameSpec(canonical, SqlTypeName.ARRAY, pos), pos);
            }
        }));
    }
}
