package io.github.vaneshik.sqlantipatterns;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.calcite.schema.SchemaPlus;
import org.apache.calcite.sql.parser.SqlParseException;
import org.apache.calcite.tools.RelConversionException;
import org.apache.calcite.tools.ValidationException;

/** Single stdin/stdout request. Neither a database connection nor the web server is needed. */
public final class LocalCheck {
    private record Request(List<String> files, String schema, boolean details) {}
    private record Statement(int file, int statement, int line, String sql, boolean parameters,
                             String status, String reason, List<String> syntax, List<Analyzer.RuleResult> hints) {}
    private record Input(List<PostgresCatalog.Relation> relations, List<Statement> queries, String error, String reason) {}

    public static void main(String[] args) throws IOException {
        var json = new ObjectMapper();
        try {
            var input = json.readValue(System.in, Request.class);
            json.writeValue(System.out, check(input.files(), input.schema(), input.details()));
        } catch (Exception | AssertionError | StackOverflowError e) {
            // Diagnostics may contain literals, schema names or the complete input.
            json.writeValue(System.out, Map.of("status", "analysis-error"));
        }
    }

    static Map<String, Object> check(List<String> files, String ddl, boolean details) throws SQLException {
        var request = new LinkedHashMap<String, Object>();
        request.put("action", "local-input");
        request.put("schema", ddl);
        request.put("files", files);
        Input input = PropertyAnalysis.runWorker(request, new TypeReference<>() {});
        if (input.error() != null) {
            return details && input.reason() != null ? Map.of("status", input.error(), "reason", input.reason())
                    : Map.of("status", input.error());
        }
        SchemaPlus schema = ddl == null ? null : PostgresSchema.create(input.relations());
        if (schema != null) {
            PostgresRoutine.registerTrim(schema);
        }
        var results = new ArrayList<Map<String, Object>>();
        boolean partial = false;
        for (var item : input.queries()) {
            var row = new LinkedHashMap<String, Object>();
            row.put("file", item.file());
            row.put("statement", item.statement());
            row.put("line", item.line());
            row.put("status", item.status());
            row.put("syntax", item.syntax());
            row.put("parameters", item.parameters());
            row.put("rewrite", false);
            if (details && item.reason() != null) {
                row.put("reason", item.reason());
            }
            if (schema != null && item.status().equals("syntax")) {
                analyze(item.sql(), schema, details, row);
            }
            if (item.hints() != null && (schema == null || row.get("status").equals("plan-unavailable"))) {
                row.put("findings", findings(item.hints(), details));
            }
            partial |= !row.get("status").equals(schema == null ? "syntax" : "planned");
            results.add(row);
        }
        return Map.of("status", partial ? "partial" : "ok", "mode", schema == null ? "syntax" : "declared",
                "results", results);
    }

    private static List<?> findings(List<Analyzer.RuleResult> rules, boolean details) {
        var found = rules.stream().filter(r -> r.status() == Analyzer.Status.FOUND);
        return details ? found.toList() : found.map(r -> Map.of("ruleId", r.ruleId(), "category", r.category())).toList();
    }

    private static void analyze(String sql, SchemaPlus schema, boolean details, Map<String, Object> row) {
        try {
            var result = new Analyzer().analyze(sql, schema);
            row.put("status", "planned");
            row.put("findings", findings(result.rules(), details));
            row.put("unsupported", result.rules().stream().filter(r -> r.status() == Analyzer.Status.UNSUPPORTED)
                    .map(Analyzer.RuleResult::ruleId).distinct().toList());
            row.put("rewrite", result.optimized().changed());
            row.put("firstStep", result.firstStep() != null);
            if (result.firstStep() != null) {
                row.put("afterFirstStep", findings(result.firstStep().rules(), details));
            }
            if (result.optimized().changed()) {
                row.put("tableReads", List.of(result.tree().tableReads(), result.optimized().tree().tableReads()));
                if (details) {
                    row.put("sql", result.optimized().sql());
                    if (result.firstStep() != null) {
                        row.put("firstStepSql", result.firstStep().sql());
                    }
                }
            }
        } catch (SqlParseException | ValidationException | RelConversionException e) {
            row.put("status", "plan-unavailable");
            if (details) {
                row.put("reason", e.getMessage());
            }
        } catch (RuntimeException | AssertionError | StackOverflowError failure) {
            row.put("status", "analysis-error");
        }
    }
}
