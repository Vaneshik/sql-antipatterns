package io.github.vaneshik.sqlantipatterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class MainTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static HttpServer server;
    private static HttpClient client;
    private static URI base;

    @BeforeAll
    static void start() throws Exception {
        server = Main.createServer(new InetSocketAddress("127.0.0.1", 0));
        server.start();
        base = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
        client = HttpClient.newHttpClient();
    }

    @AfterAll
    static void stop() {
        client.close();
        server.stop(0);
    }

    @Test
    void servesTheExampleAndAnalyzesItThroughHttp() throws Exception {
        var example = client.send(HttpRequest.newBuilder(base.resolve("/examples/distinct-join.sql"))
                .GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, example.statusCode());
        var response = analyze(example.body());
        assertEquals(200, response.statusCode());
        var result = JSON.readTree(response.body());
        assertEquals("FOUND", result.path("rules").get(0).path("status").asText());
        assertEquals("LogicalAggregate", result.path("tree").path("type").asText());
        assertEquals(4, result.path("rules").get(0).path("matchedNodeIds").size());
        assertTrue(result.path("rules").get(0).path("explanation").asText().contains("размножать"));
        var optimized = result.path("optimized");
        assertTrue(optimized.path("changed").asBoolean());
        assertTrue(optimized.path("sql").asText().contains("EXISTS"));
        assertTrue(optimized.path("plan").asText().contains("EXISTS"));
        assertEquals(1, optimized.path("tree").path("inputs").get(0).path("subqueries").size());
        assertFalse(optimized.path("tree").path("type").asText().isBlank());
        assertTrue(response.headers().firstValue("Content-Type").orElseThrow().contains("application/json"));
    }

    @ParameterizedTest
    @CsvSource({"join-fanout,RISK", "scalar-lookup,EDIT", "overlapping-buckets,RISK",
            "shared-count-scan,COST", "calendar-range,COST", "missing-group-key,RISK"})
    void distinguishesAdviceFromApplicableSql(String id, String category) throws Exception {
        var example = client.send(HttpRequest.newBuilder(base.resolve("/examples/" + id + ".sql"))
                .GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, example.statusCode());
        var result = JSON.readTree(analyze(example.body()).body());
        var rule = result.path("rules").findValues("ruleId");
        assertTrue(rule.stream().anyMatch(value -> id.equals(value.asText())), result.toString());
        for (var item : result.path("rules")) {
            if (id.equals(item.path("ruleId").asText())) {
                assertEquals(category, item.path("category").asText());
                assertEquals(category.equals("COST"), item.path("alternativeSql").isTextual());
            }
        }
        assertEquals(category.equals("EDIT"), result.path("optimized").path("changed").asBoolean());
    }

    @ParameterizedTest
    @CsvSource({
            "without-key, distinct-join-keep-distinct",
            "redundant-distinct, redundant-distinct", "distinct-group-by, redundant-distinct",
            "group-filter, group-filter", "null-comparison, null-comparison",
            "ordered-exists, distinct-join", "mixed-having, group-filter",
            "null-filter, false-filter",
            "left-join-filter, left-join-filter", "cartesian-product, cartesian-product",
            "is-null, none", "join-in-where, none", "having-count, none", "left-join-is-null, none"
    })
    void servesNewExamplesAndFindsTheExpectedRule(String example, String expectedRule) throws Exception {
        var response = client.send(HttpRequest.newBuilder(base.resolve("/examples/" + example + ".sql"))
                .GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, response.statusCode());
        var analysis = analyze(response.body());
        assertEquals(200, analysis.statusCode());
        var matches = new java.util.ArrayList<String>();
        for (var rule : JSON.readTree(analysis.body()).path("rules")) {
            if (rule.path("status").asText().equals("FOUND")) {
                matches.add(rule.path("ruleId").asText());
            }
        }
        assertEquals(expectedRule.equals("none") ? java.util.List.of() : java.util.List.of(expectedRule), matches);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELEC id FROM customer", "SELECT id FROM unknown_table",
            "SELECT id FROM customer; SELECT id FROM orders", "DELETE FROM customer",
            "UPDATE customer SET name = 'test'", "INSERT INTO customer VALUES (1, 'test')"
    })
    void rejectsInvalidSqlWithoutReturningAPlan(String sql) throws Exception {
        var response = analyze(sql);
        assertEquals(422, response.statusCode());
        var result = JSON.readTree(response.body());
        assertFalse(result.path("error").asText().isBlank());
        assertFalse(result.has("tree"));
    }

    @Test
    void servesTheFirstVerifiedEditTogetherWithItsOwnPlan() throws Exception {
        String sql = "SELECT DISTINCT o.id, c.name FROM orders o "
                + "LEFT JOIN customer c ON o.customer_id = c.id WHERE c.id > 0;";
        var result = JSON.readTree(analyze(sql).body());
        var first = result.path("firstStep");
        assertEquals(sql.replace("DISTINCT ", ""), first.path("sql").asText());
        assertTrue(first.path("plan").asText().contains("joinType=[left]"));
        assertTrue(result.path("optimized").path("plan").asText().contains("joinType=[inner]"));
    }

    @Test
    void linksOnlyTheSourceModifierWhoseTypedPlanWasVerified() throws Exception {
        String sql = "SELECT COUNT(DISTINCT id) AS n FROM customer\n"
                + "WHERE id IN (SELECT /* 🐘 */ DISTINCT customer_id FROM orders)";
        var result = JSON.readTree(analyze(sql).body());
        var site = result.path("sourceMatch");
        assertEquals(sql.lastIndexOf("DISTINCT"), site.path("offset").asInt());
        assertEquals("membership", site.path("context").asText());
        assertEquals(2, site.path("line").asInt());
        assertTrue(result.path("optimized").path("sql").asText().contains("COUNT(DISTINCT id)"));
        var rejected = JSON.readTree(analyze("SELECT DISTINCT customer_id FROM orders").body());
        assertTrue(rejected.path("sourceMatch").isNull());
    }

    @Test
    void rejectsEmptyAndOversizedRequests() throws Exception {
        assertEquals(400, analyze(" \n\t").statusCode());
        assertEquals(413, analyze("я".repeat(8_193)).statusCode());
    }

    @Test
    void servesPackagedAssetsWithTheirContentTypes() throws Exception {
        for (String path : new String[] {"/", "/style.css", "/app.js", "/plan-tree.js", "/plan-tree.css"}) {
            var response = client.send(HttpRequest.newBuilder(base.resolve(path)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            String type = switch (path) {
                case "/" -> "text/html";
                case "/style.css", "/plan-tree.css" -> "text/css";
                default -> "text/javascript";
            };
            assertTrue(response.headers().firstValue("Content-Type").orElseThrow().startsWith(type));
            assertFalse(response.body().isBlank());
        }
    }

    @Test
    void routesOnlyExactPathsAndSupportedMethods() throws Exception {
        var wrongMethod = client.send(HttpRequest.newBuilder(base.resolve("/api/analyze")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(405, wrongMethod.statusCode());
        assertEquals("POST", wrongMethod.headers().firstValue("Allow").orElseThrow());
        for (String path : new String[] {"/api/analyze/extra", "/pom.xml", "/examples/missing.sql"}) {
            var response = client.send(HttpRequest.newBuilder(base.resolve(path)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(404, response.statusCode());
        }
    }

    @ParameterizedTest
    @CsvSource({
            "conditional-distinct, distinct, PROVED", "contradictory-filter, empty, PROVED",
            "unused-left-join, join_remove, PROVED", "context-join, join_remove, PROVED",
            "right-join-filter, outer_inner, PROVED", "disjoint-union, union, PROVED",
            "overlapping-union, union, UNKNOWN", "fanout-left-join, join_remove, UNKNOWN"
    })
    void servesPropertyExamplesAndBothVersionsOfTheAnalysis(String example, String kind, String status) throws Exception {
        var source = client.send(HttpRequest.newBuilder(base.resolve("/examples/" + example + ".sql"))
                .GET().build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, source.statusCode());
        var response = analyze(source.body());
        assertEquals(200, response.statusCode(), response.body());
        var result = JSON.readTree(response.body());
        var properties = result.path("properties");
        assertTrue(properties.isArray());
        boolean found = false;
        for (var property : properties) {
            if (property.path("kind").asText().equals(kind)) {
                assertEquals(status, property.path("status").asText(), property.toString());
                found = true;
            }
        }
        assertTrue(found, response.body());
        assertTrue(result.path("optimized").path("properties").isArray());
    }

    @Test
    void distinguishesPostgresOperatorsFromTextAndNullSafeComparison() throws Exception {
        var uri = base.resolve("/api/inspect/postgres");
        String sql = """
                SELECT DISTINCT ON (id) "select", 'HAVING', ip <<= inet '10.0.0.0/8',
                       data->>'status', now()::timestamptz FROM events
                WHERE x IS DISTINCT FROM NULL ORDER BY id -- INTERSECT
                """;
        var response = client.send(HttpRequest.newBuilder(uri).POST(HttpRequest.BodyPublishers.ofString(sql)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), response.body());
        var report = JSON.readTree(response.body());
        assertTrue(report.get("findings").isEmpty(), report.toString());
        String words = report.get("keywords").toString();
        assertTrue(words.contains("TIMESTAMPTZ") && words.contains("<<=") && words.contains("->>"), words);
        assertFalse(words.contains("HAVING") || words.contains("INTERSECT"), words);
        assertFalse(report.has("optimized"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"SELECT * FROM", "SELECT 1; SELECT 2", "SELECT * INTO target FROM source",
            "WITH removed AS (DELETE FROM foo RETURNING *) SELECT * FROM removed"})
    void reportsSyntaxErrorsAndRefusesWriteStatements(String sql) throws Exception {
        var response = client.send(HttpRequest.newBuilder(base.resolve("/api/inspect/postgres"))
                .POST(HttpRequest.BodyPublishers.ofString(sql)).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(422, response.statusCode(), response.body());
        assertFalse(JSON.readTree(response.body()).get("error").asText().isBlank());
    }

    private HttpResponse<String> analyze(String sql) throws Exception {
        return client.send(HttpRequest.newBuilder(base.resolve("/api/analyze"))
                .header("Content-Type", "text/plain; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(sql)).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}
