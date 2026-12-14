package io.github.vaneshik.sqlantipatterns;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.apache.calcite.rel.RelNode;
import org.apache.calcite.rel.type.RelDataType;
import org.apache.calcite.rel.type.RelDataTypeFactory;
import org.apache.calcite.rex.RexCall;
import org.apache.calcite.rex.RexNode;
import org.apache.calcite.rex.RexShuttle;
import org.apache.calcite.rex.RexSubQuery;
import org.apache.calcite.rex.RexUtil;
import org.apache.calcite.schema.FunctionParameter;
import org.apache.calcite.schema.ScalarFunction;
import org.apache.calcite.schema.SchemaPlus;
import org.apache.calcite.schema.impl.AbstractSchema;
import org.apache.calcite.sql.SqlCall;
import org.apache.calcite.sql.SqlNode;
import org.apache.calcite.sql.SqlUnresolvedFunction;
import org.apache.calcite.sql.SqlUtil;
import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.sql.util.SqlBasicVisitor;
import org.apache.calcite.sql.validate.SqlUserDefinedFunction;
import org.apache.calcite.tools.ValidationException;

/** Fixed scalar signatures missing from the parser library. No implementation is registered for execution. */
record PostgresRoutine(String result, List<FunctionParameter> getParameters,
                       List<List<String>> alternatives) implements ScalarFunction {
    private static final String SIGNATURES = """
            SELECT p.proname, r.typname,
                   ARRAY(SELECT t.typname FROM pg_catalog.unnest(p.proargtypes) WITH ORDINALITY AS a(oid,n)
                         JOIN pg_catalog.pg_type t ON t.oid = a.oid ORDER BY a.n) AS args
            FROM pg_catalog.pg_proc p JOIN pg_catalog.pg_type r ON p.prorettype = r.oid
            WHERE p.pronamespace = 'pg_catalog'::pg_catalog.regnamespace AND p.oid < 16384
              AND p.prokind = 'f' AND NOT p.proretset AND p.provariadic = 0 AND p.provolatile <> 'v'
              AND p.proallargtypes IS NULL AND p.proname IN (%s)
              AND NOT EXISTS (SELECT 1 FROM pg_catalog.pg_proc u
                              WHERE u.proname = p.proname AND u.pronamespace <> p.pronamespace
                                AND pg_catalog.pg_function_is_visible(u.oid))
            ORDER BY p.oid
            """;

    private record Argument(int getOrdinal, String type) implements FunctionParameter {
        @Override public String getName() { return "arg" + getOrdinal; }
        @Override public boolean isOptional() { return false; }
        @Override public RelDataType getType(RelDataTypeFactory factory) { return resolve(type, factory); }
    }

    private static boolean supported(String type) {
        String base = type.startsWith("_") ? type.substring(1) : type;
        return PostgresSchema.typeName(base) != SqlTypeName.OTHER;
    }

    private static RelDataType resolve(String type, RelDataTypeFactory factory) {
        String element = type.startsWith("_") ? type.substring(1) : null;
        var column = new PostgresSchema.Column("", type, false, 0, -1, element, false, false);
        return factory.createTypeWithNullability(column.type(factory), true);
    }

    @Override
    public RelDataType getReturnType(RelDataTypeFactory factory) {
        return resolve(result, factory);
    }

    static boolean catalogCall(SqlCall call) {
        return call.getOperator() instanceof SqlUserDefinedFunction fn && fn.getFunction() instanceof PostgresRoutine;
    }

    // A widening conversion alone cannot choose between two PostgreSQL
    // overloads. For example, to_hex(smallint) could mean int4 or int8.
    private boolean distinguishes(RexCall call, List<String> other) {
        for (int i = 0; i < other.size(); i++) {
            String expected = ((Argument) getParameters.get(i)).type();
            if (other.get(i).equals(expected)) {
                continue;
            }
            RexNode arg = call.operands.get(i);
            SqlTypeName actual = arg.getType().getSqlTypeName();
            if (expected.equals("text") && SqlTypeName.CHAR_TYPES.contains(actual)
                    || !RexUtil.isNullLiteral(arg, true) && actual == PostgresSchema.typeName(expected)) {
                return true;
            }
        }
        return false;
    }

    static void validate(RelNode plan) throws ValidationException {
        var check = new RexShuttle() {
            String ambiguous;

            void visitPlan(RelNode node) {
                node.accept(this);
                node.getInputs().forEach(this::visitPlan);
            }

            @Override
            public RexNode visitSubQuery(RexSubQuery sub) {
                visitPlan(sub.rel);
                return super.visitSubQuery(sub);
            }

            @Override
            public RexNode visitCall(RexCall call) {
                if (call.getOperator() instanceof SqlUserDefinedFunction fn
                        && fn.getFunction() instanceof PostgresRoutine routine
                        && routine.alternatives.stream().anyMatch(other -> !routine.distinguishes(call, other))) {
                    ambiguous = fn.getName();
                }
                return super.visitCall(call);
            }
        };
        check.visitPlan(plan);
        if (check.ambiguous != null) {
            throw new ValidationException("Не удалось однозначно определить перегрузку " + check.ambiguous
                    + ". Уточните типы аргументов.");
        }
    }

    // PostgreSQL lowers TRIM expressions to these routines, even offline.
    static void registerTrim(SchemaPlus root) {
        var first = new Argument(0, "text");
        for (String name : List.of("btrim", "ltrim", "rtrim")) {
            add(root, name, new PostgresRoutine("text", List.of(first), List.of()));
            add(root, name, new PostgresRoutine("text", List.of(first, new Argument(1, "text")), List.of()));
        }
    }

    private static void add(SchemaPlus root, String name, PostgresRoutine routine) {
        root.add(name, routine);
        var catalog = root.getSubSchema("pg_catalog");
        if (catalog == null) {
            catalog = root.add("pg_catalog", new AbstractSchema());
        }
        catalog.add(name, routine);
    }

    static void register(Connection db, SqlNode query, SchemaPlus root) throws SQLException {
        record Call(String name, int arity) {}
        Set<String> names = new LinkedHashSet<>();
        Set<Call> untyped = new LinkedHashSet<>();
        query.accept(new SqlBasicVisitor<Void>() {
            @Override
            public Void visit(SqlCall call) {
                if (call.getOperator() instanceof SqlUnresolvedFunction fn) {
                    var path = fn.getNameAsId().names;
                    if ((path.size() == 1 || path.size() == 2 && path.getFirst().equals("pg_catalog"))
                            && !PostgresPlanner.knownFunction(path.getLast())) {
                        names.add(path.getLast());
                        if (call.getOperandList().stream().anyMatch(arg -> SqlUtil.isNullLiteral(arg, false))) {
                            untyped.add(new Call(path.getLast(), call.operandCount()));
                        }
                    }
                }
                return super.visit(call);
            }
        });
        if (names.isEmpty()) {
            return;
        }
        try (var stmt = db.prepareStatement(SIGNATURES.formatted(String.join(", ", Collections.nCopies(names.size(), "?"))))) {
            stmt.setQueryTimeout(15);
            int i = 1;
            for (String name : names) {
                stmt.setString(i++, name);
            }
            record Signature(String result, List<String> types) {}
            var signatures = new LinkedHashMap<String, List<Signature>>();
            try (var rows = stmt.executeQuery()) {
                while (rows.next()) {
                    var types = List.of((String[]) rows.getArray("args").getArray());
                    signatures.computeIfAbsent(rows.getString("proname"), key -> new ArrayList<>())
                            .add(new Signature(rows.getString("typname"), types));
                }
            }
            signatures.forEach((name, overloads) -> {
                for (var signature : overloads) {
                    if (!supported(signature.result()) || !signature.types().stream().allMatch(PostgresRoutine::supported)) {
                        continue;
                    }
                    var parameters = new ArrayList<FunctionParameter>();
                    for (String type : signature.types()) {
                        parameters.add(new Argument(parameters.size(), type));
                    }
                    var alternatives = overloads.stream().filter(other -> other != signature
                            && other.types().size() == parameters.size()).map(Signature::types).toList();
                    // Calcite cannot order competing overloads for an untyped
                    // NULL. Only accept PostgreSQL's preferred text signature.
                    if (!alternatives.isEmpty() && untyped.contains(new Call(name, parameters.size()))
                            && !signature.types().stream().allMatch("text"::equals)) {
                        continue;
                    }
                    add(root, name, new PostgresRoutine(signature.result(), List.copyOf(parameters), alternatives));
                }
            });
        }
    }
}
