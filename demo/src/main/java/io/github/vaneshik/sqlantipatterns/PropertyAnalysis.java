package io.github.vaneshik.sqlantipatterns;

import com.fasterxml.jackson.core.type.TypeReference;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.calcite.plan.RelOptUtil;
import org.apache.calcite.rel.RelNode;
import org.apache.calcite.rel.core.Aggregate;
import org.apache.calcite.rel.core.Filter;
import org.apache.calcite.rel.core.Join;
import org.apache.calcite.rel.core.Project;
import org.apache.calcite.rel.core.SetOp;
import org.apache.calcite.rel.core.TableScan;
import org.apache.calcite.rel.core.Values;
import org.apache.calcite.rex.RexCall;
import org.apache.calcite.rex.RexCorrelVariable;
import org.apache.calcite.rex.RexFieldAccess;
import org.apache.calcite.rex.RexInputRef;
import org.apache.calcite.rex.RexLiteral;
import org.apache.calcite.rex.RexNode;
import org.apache.calcite.rex.RexSubQuery;
import org.apache.calcite.rex.RexVisitorImpl;
import org.apache.calcite.util.ImmutableBitSet;
import org.apache.calcite.util.NlsString;

public final class PropertyAnalysis {
    public enum Status { PROVED, UNKNOWN, UNSUPPORTED, TIMEOUT }

    public record Result(String kind, int nodeId, int scopeId, Status status, String reason,
                         int obligations, String representation, double elapsedMillis) {}

    record Site(int offset, int line, int column, String context, String edited) {}

    record SourceEdit(String sql, String kind, List<String> tables, String proof) {}

    static SourceEdit simplifySources(String sql) {
        return simplifySources(sql, null);
    }

    static SourceEdit simplifySources(String sql, RelNode plan) {
        return runWorker(Map.of("action", "simplify-sources", "sql", sql,
                "nodes", plan == null ? Map.of() : nodes(plan)), new TypeReference<>() {});
    }

    record Notice(String ruleId, Analyzer.Category category, String title, String explanation,
                  String recommendation, String alternativeSql, int nodeId) {}

    record Report(List<Result> properties, String syntaxError, Site site, SourceEdit suggestion,
                  List<Notice> notices) {}

    private static final PythonWorkers WORKERS = new PythonWorkers(extractWorker());

    static Report analyze(String sql, RelNode plan, boolean rewrite) {
        return analyze(sql, plan, rewrite, false);
    }

    static List<Notice> reviewOnly(String sql, RelNode plan) {
        return analyze(sql, plan, false, true).notices();
    }

    private static Map<String, Object> nodes(RelNode plan) {
        Map<String, Object> nodes = new LinkedHashMap<>();
        export(plan, nodes);
        return nodes;
    }

    private static Report analyze(String sql, RelNode plan, boolean rewrite, boolean reviewOnly) {
        Map<String, Object> request = Map.of("sql", sql, "rewrite", rewrite, "reviewOnly", reviewOnly,
                "analysis", Map.of("root", plan.getId(), "nodes", nodes(plan)));
        return runWorker(request, new TypeReference<>() {});
    }

    static <T> T runWorker(Map<String, Object> request, TypeReference<T> type) {
        return WORKERS.call(request, type);
    }

    private static Path extractWorker() {
        try {
            Path directory = Files.createTempDirectory("sql-properties-");
            directory.toFile().deleteOnExit();
            for (String file : List.of("worker.py", "symbolic.py", "symbolic_mux.py", "bridge.py",
                    "dialects.py", "offline.py", "postgres_ast.py", "sources.py", "aggregates.py", "dependencies.py",
                    "review.py", "ranges.py", "set_ops.py", "correlated.py", "projections.py", "materialized.py",
                    "distinct_on.py", "before_join.py", "expressions.py", "join_graph.py", "predicates.py",
                    "grouped_sets.py", "shared_scans.py")) {
                Path destination = directory.resolve(file);
                try (var source = PropertyAnalysis.class.getResourceAsStream("/analysis/" + file)) {
                    if (source == null) {
                        throw new IOException("Missing analysis resource " + file);
                    }
                    Files.copy(source, destination);
                }
                destination.toFile().deleteOnExit();
            }
            return directory;
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot extract property analysis", failure);
        }
    }

    private static Map<String, Object> expression(RexNode expression) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("type", expression.getType().getFullTypeString().replace(" NOT NULL", ""));
        if (expression instanceof RexInputRef ref) {
            result.put("ref", ref.getIndex());
        } else if (expression instanceof RexFieldAccess field && field.getReferenceExpr() instanceof RexCorrelVariable row) {
            result.put("outer", field.getField().getName());
            result.put("correlation", row.id.getId());
        } else if (expression instanceof RexLiteral literal) {
            Object value = literal.isNull() ? null : literal.getValue2();
            result.put("lit", value instanceof NlsString string ? string.getValue() : value);
        } else if (expression instanceof RexCall call && !(expression instanceof RexSubQuery)
                && call.getOperator().isDeterministic()) {
            result.put("op", call.getKind().name());
            result.put("name", call.getOperator().getName());
            result.put("args", call.operands.stream().map(PropertyAnalysis::expression).toList());
        } else {
            result.put("unsupported", expression.toString());
        }
        return result;
    }

    // A join can rename the second id to id0 or id1. Follow the actual
    // correlation slots through Calcite instead of guessing a suffix.
    private static List<List<Object>> correlationKeys(Filter filter, RexSubQuery scalar) {
        var input = filter.getInput();
        var origins = new ArrayList<List<Object>>();
        for (var variable : filter.getVariablesSet()) {
            for (int slot : RelOptUtil.correlationColumns(variable, scalar.rel)) {
                var column = input.getCluster().getMetadataQuery().getColumnOrigin(input, slot);
                if (column == null || column.isDerived()) {
                    return List.of();
                }
                var table = column.getOriginTable().unwrap(PostgresSchema.KeyMetadata.class);
                if (table == null) {
                    return List.of();
                }
                origins.add(List.of(table.relationId(), table.columns().get(column.getOriginColumnOrdinal()).name()));
            }
        }
        return origins;
    }

    private static void export(RelNode rel, Map<String, Object> nodes) {
        String id = Integer.toString(rel.getId());
        if (nodes.containsKey(id)) {
            return;
        }
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("id", rel.getId());
        node.put("kind", rel.getRelTypeName());
        node.put("inputs", rel.getInputs().stream().map(RelNode::getId).toList());
        node.put("fields", rel.getRowType().getFieldList().stream().map(field -> Map.of(
                "name", field.getName(), "nullable", field.getType().isNullable(),
                "type", field.getType().getFullTypeString().replace(" NOT NULL", ""))).toList());
        if (rel instanceof TableScan scan) {
            List<String> name = scan.getTable().getQualifiedName();
            node.put("table", name);
            var semantics = scan.getTable().unwrap(PostgresSchema.TextSemantics.class);
            if (semantics != null && semantics.hasUnsupportedCollation()) {
                node.put("unsupported_collation", true);
            }
            List<ImmutableBitSet> keys = scan.getTable().getKeys();
            List<List<Integer>> strict = new ArrayList<>();
            if (keys != null) {
                keys.stream().filter(key -> key.stream().noneMatch(index ->
                        scan.getRowType().getFieldList().get(index).getType().isNullable()))
                        .map(ImmutableBitSet::asList).forEach(strict::add);
            }
            List<List<Integer>> conditional = new ArrayList<>();
            var metadata = scan.getTable().unwrap(PostgresSchema.KeyMetadata.class);
            node.put("builtin_aggregates", scan.getTable().unwrap(PostgresSchema.AggregateSource.class) != null);
            if (metadata != null) {
                node.put("relation_id", metadata.relationId());
                node.put("foreign_keys", metadata.foreignKeys());
                node.put("primary", metadata.primaryKey());
                // Calcite represents both text and unbounded varchar as VARCHAR.
                node.put("pg_types", metadata.columns().stream().collect(java.util.stream.Collectors.toMap(
                        PostgresSchema.Column::name, c -> List.of(c.postgresType(), c.modifier()))));
                node.put("nondefault_collations", metadata.columns().stream()
                        .filter(c -> c.collatable() && !c.defaultCollation()).map(PostgresSchema.Column::name).toList());
                node.put("btree", metadata.btreeHeads());
                node.put("builtin_text_equality", metadata.builtinTextEquality());
                node.put("builtin_predicates", metadata.builtinPredicates());
                node.put("builtin_division", !metadata.overloads().contains("/"));
                if (!metadata.numericChecks().isEmpty()) {
                    node.put("numeric_checks", metadata.numericChecks());
                }
                node.put("hash_pressure", metadata.hashPressure());
                if (metadata.estimatedRows() >= 0) {
                    node.put("estimated_rows", metadata.estimatedRows());
                }
                if (!metadata.estimates().isEmpty()) {
                    node.put("distinct_estimates", metadata.estimates().stream().collect(java.util.stream.Collectors.toMap(
                            PostgresCatalog.Estimate::field, PostgresCatalog.Estimate::distinctValues)));
                    node.put("sparse_tail", metadata.estimates().stream()
                            .filter(e -> e.hasSparseTail(metadata.estimatedRows()))
                            .map(PostgresCatalog.Estimate::field).toList());
                    node.put("sampled_zero", metadata.estimates().stream().filter(PostgresCatalog.Estimate::sampledZero)
                            .map(PostgresCatalog.Estimate::field).toList());
                }
                for (var key : metadata.nullableKeys()) {
                    (key.nullsNotDistinct() ? strict : conditional).add(key.columns().asList());
                }
            }
            node.put("keys", Map.of("strict", strict, "nullable_unique", conditional));
        }
        if (rel instanceof Project project) {
            node.put("projects", project.getProjects().stream().map(PropertyAnalysis::expression).toList());
        }
        if (rel instanceof Filter filter) {
            node.put("condition", expression(filter.getCondition()));
        }
        // A scalar lookup, IN or EXISTS test is a Rex edge. Keep its scans available without treating
        // them as additional inputs to the outer projection or filter.
        if (rel instanceof Filter || rel instanceof Project) {
            var scalars = new ArrayList<Integer>();
            var visitor = new RexVisitorImpl<Void>(true) {
                @Override
                public Void visitSubQuery(RexSubQuery query) {
                    if (query.getKind() == org.apache.calcite.sql.SqlKind.SCALAR_QUERY) {
                        scalars.add(query.rel.getId());
                        if (rel instanceof Filter filter && !filter.getVariablesSet().isEmpty()) {
                            node.put("correlation_keys", correlationKeys(filter, query));
                        }
                        export(query.rel, nodes);
                    } else if (query.getKind() == org.apache.calcite.sql.SqlKind.IN
                            || query.getKind() == org.apache.calcite.sql.SqlKind.EXISTS) {
                        export(query.rel, nodes);
                    }
                    return null;
                }
            };
            if (rel instanceof Project project) {
                project.getProjects().forEach(expr -> expr.accept(visitor));
            } else {
                ((Filter) rel).getCondition().accept(visitor);
            }
            if (!scalars.isEmpty()) {
                node.put("scalars", scalars);
            }
        }
        if (rel instanceof Join join) {
            node.put("condition", expression(join.getCondition()));
            node.put("join_type", join.getJoinType().name());
        }
        if (rel instanceof Aggregate aggregate) {
            node.put("group", aggregate.getGroupSet().asList());
            node.put("simple", aggregate.getGroupType() == Aggregate.Group.SIMPLE);
            node.put("aggs", aggregate.getAggCallList().stream().map(call -> call.getName()).toList());
        }
        if (rel instanceof Values values) {
            node.put("tuples", values.getTuples().stream()
                    .map(tuple -> tuple.stream().map(PropertyAnalysis::expression).toList()).toList());
        }
        if (rel instanceof SetOp set) {
            node.put("all", set.all);
        }
        nodes.put(id, node);
        rel.getInputs().forEach(input -> export(input, nodes));
    }
}
