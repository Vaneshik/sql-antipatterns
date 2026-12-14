package io.github.vaneshik.sqlantipatterns;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

class LocalCheckTest {
    private static final String SCHEMA = """
            CREATE TABLE ledger_private (
                private_key bigint PRIMARY KEY,
                tenant int NOT NULL,
                token varchar(100),
                UNIQUE (tenant, token)
            );
            """;

    private JsonNode check(String ddl, boolean details, String... files) throws Exception {
        return new ObjectMapper().valueToTree(LocalCheck.check(List.of(files), ddl, details));
    }

    @Test
    void syntaxOnlyKeepsStatementBoundariesAndNeverBorrowsDemoKeys() throws Exception {
        var answer = check(null, false, "SELECT DISTINCT id FROM customer;\nSELECT ';', $$x;y$$ WHERE 1 = NULL;",
                "DELETE FROM customer; SELECT id FROM ; SELECT 1");
        assertEquals("partial", answer.path("status").asText());
        var results = answer.path("results");
        assertEquals(5, results.size());
        assertEquals("syntax", results.get(0).path("status").asText());
        assertFalse(results.get(0).path("rewrite").asBoolean(true));
        assertEquals(2, results.get(1).path("line").asInt());
        assertTrue(results.get(1).path("syntax").toString().contains("NULL"));
        assertEquals("not-read", results.get(2).path("status").asText());
        assertEquals("parse-error", results.get(3).path("status").asText());
        assertFalse(results.get(3).has("reason"));
        assertFalse(check(null, true, "SELECT id FROM ;").path("results").get(0).path("reason").asText().isBlank());
        assertEquals("syntax", results.get(4).path("status").asText());
        assertEquals(2, results.get(4).path("file").asInt());
        assertEquals("too-many-statements", check(null, false, "SELECT 1;".repeat(256), " -- empty file")
                .path("status").asText());
    }

    @Test
    void aUnicodeSuffixIsPartOfAnUnquotedPostgresName() throws Exception {
        String schema = "CREATE TABLE a(x int PRIMARY KEY); CREATE TABLE \"a\u2003\" (x int);";
        var records = check(schema, false, "SELECT DISTINCT x FROM a\u2003; SELECT DISTINCT x FROM a;")
                .path("results");
        assertEquals("planned", records.get(0).path("status").asText());
        assertFalse(records.get(0).path("rewrite").asBoolean(true));
        assertTrue(records.get(1).path("rewrite").asBoolean());
    }

    @Test
    void summaryOmitsUserTextEvenWhenAStatementFails() throws Exception {
        String sql = "SELECT DISTINCT private_key FROM ledger_private WHERE token = 'private_value'";
        var safe = check(SCHEMA, false, sql, "SELECT private_unknown FROM ledger_private", "SELECT 2 AS 'private_error'");
        assertFalse(safe.toString().contains("private"));
        assertTrue(safe.path("results").get(0).path("rewrite").asBoolean());
        assertEquals("plan-unavailable", safe.path("results").get(1).path("status").asText());
        var detailed = check(SCHEMA, true, sql).path("results").get(0);
        assertTrue(detailed.path("sql").asText().contains("private_value"));
        assertFalse(detailed.path("sql").asText().contains("DISTINCT"));
    }

    @Test
    void declaredKeysPreserveNullSemanticsAndRejectUntrustedFacts() throws Exception {
        String sql = "SELECT DISTINCT token FROM ledger_private WHERE tenant = 2";
        var pair = check(SCHEMA, false, sql, sql + " AND token IS NOT NULL").path("results");
        assertFalse(pair.get(0).path("rewrite").asBoolean(true));
        assertTrue(pair.get(1).path("rewrite").asBoolean());
        for (String invalid : List.of("", "CREATE TABLE ledger_private (token text); DROP TABLE ledger_private",
                "CREATE TABLE ledger_private (token text, UNIQUE (absent))", "CREATE TABLE ledger_private (v private_domain)")) {
            assertEquals("invalid-schema", check(invalid, false, sql).path("status").asText());
            assertFalse(check(invalid, true, sql).path("reason").asText().isBlank());
        }
    }

    @Test
    void showsTheReasonForASecondStepAndRedactsStructuralNoticesWithoutSchema() throws Exception {
        var plain = check(null, false, "SELECT COUNT(CASE WHEN secret = 2 THEN 1 ELSE 0 END) FROM private_data",
                "SELECT 12/(2-2)", "SELECT x.secret FROM a x JOIN (SELECT k, max(secret) AS val "
                        + "FROM a GROUP BY k) y ON x.secret=y.val");
        assertFalse(plain.toString().contains("secret"));
        assertFalse(plain.toString().contains("private_data"));
        assertTrue(plain.toString().contains("count-case-both"));
        assertTrue(plain.toString().contains("constant-zero-divisor"));
        assertTrue(plain.toString().contains("missing-group-key"));
        String expression = "SELECT CAST(COUNT(CASE WHEN tenant=1 THEN 1 ELSE 0 END) AS real) / 10 FROM ";
        var partial = check(SCHEMA, false, expression + "missing_private_table",
                expression + "ledger_private WHERE private_key=:id");
        var missing = partial.path("results").get(0);
        assertEquals("plan-unavailable", missing.path("status").asText());
        assertTrue(missing.path("findings").toString().contains("count-case-both"));
        assertFalse(missing.path("rewrite").asBoolean(true));
        var bound = partial.path("results").get(1);
        assertTrue(bound.path("parameters").asBoolean());
        assertTrue(bound.path("findings").toString().contains("count-case-both"));
        assertFalse(bound.path("rewrite").asBoolean(true));
        assertFalse(partial.toString().contains("private"));
        String query = "WITH spare AS (SELECT token FROM ledger_private) SELECT * FROM "
                + "(SELECT count(*)::int AS a FROM ledger_private WHERE tenant = 1) x, "
                + "(SELECT count(*)::int AS b FROM ledger_private WHERE tenant = 2) y";
        var indexed = check(SCHEMA, true, query).path("results").get(0);
        assertFalse(indexed.path("firstStep").asBoolean(true));
        assertFalse(indexed.path("sql").asText().contains("FILTER"));
        var result = check(SCHEMA, false, query.replace("tenant = 1", "token = 'one'")
                .replace("tenant = 2", "token = 'two'")).path("results").get(0);
        assertTrue(result.path("firstStep").asBoolean());
        assertTrue(result.path("findings").toString().contains("unused-cte"));
        assertTrue(result.path("afterFirstStep").toString().contains("shared-aggregate-scan"));
        assertFalse(result.toString().contains("ledger_private"));
    }

    @Test
    void respectsTheDeclaredSearchPathAndDoesNotGuessCatalogSignatures() throws Exception {
        String schema = """
                SET search_path = live, public;
                CREATE TABLE live.records (id bigint PRIMARY KEY, label text);
                CREATE TABLE public.records (id bigint, label text);
                """;
        var records = check(schema, true, "SELECT DISTINCT id FROM records",
                "SELECT DISTINCT id FROM public.records", "SELECT DISTINCT id FROM live.records",
                "SELECT trim(label, '$'), ltrim(label), rtrim(label, 'x') FROM live.records",
                "SELECT trim(label, id) FROM live.records").path("results");
        assertTrue(records.get(0).path("rewrite").asBoolean());
        assertFalse(records.get(1).path("rewrite").asBoolean(true));
        assertTrue(records.get(2).path("rewrite").asBoolean());
        assertEquals("planned", records.get(3).path("status").asText());
        assertTrue(records.get(3).path("unsupported").toString().contains("catalog-function"));
        assertEquals("plan-unavailable", records.get(4).path("status").asText());
        assertEquals("invalid-schema", check("SET work_mem = '1GB'; " + SCHEMA, false, "SELECT 1")
                .path("status").asText());
    }

    @Test
    void usesOnlyCompleteDeclaredForeignKeyPairs() throws Exception {
        String schema = """
                SET search_path = shop;
                CREATE TABLE clients (tenant int, id int, PRIMARY KEY (tenant,id));
                CREATE TABLE payments (tenant int, owner int, value int,
                    FOREIGN KEY(tenant,owner) REFERENCES shop.clients(tenant,id));
                """;
        String sql = "SELECT d.value FROM payments d JOIN clients c ON c.tenant=d.tenant AND c.id=d.owner";
        var result = check(schema, true, sql).path("results").get(0);
        assertTrue(result.path("findings").toString().contains("foreign-key-join"), result.toString());
        assertEquals(2, result.path("sql").asText().split("IS NOT NULL").length - 1);
        assertFalse(check(schema, false, sql.replace("d.tenant AND c.id=d.owner", "d.owner AND c.id=d.tenant"))
                .toString().contains("foreign-key-join"));
        String single = "CREATE TABLE a(id int PRIMARY KEY); CREATE TABLE b(x int REFERENCES a);";
        String query = "SELECT b.x FROM b JOIN a ON a.id=b.x";
        assertTrue(check(single, false, query).toString().contains("foreign-key-join"));
        assertEquals("invalid-schema", check(single.replace("REFERENCES a", "REFERENCES a DEFERRABLE"),
                false, query).path("status").asText());
        assertEquals("invalid-schema", check(single.replace(" PRIMARY KEY", ""), false, query).path("status").asText());
    }

    @Test
    void showsThePlanWithoutReorderingOrExposingBindings() throws Exception {
        for (String marker : List.of("$1", "?", ":customer_key", "%s", "%(customer_key)s")) {
            var statement = check(SCHEMA, true,
                    "SELECT DISTINCT private_key FROM ledger_private WHERE private_key=" + marker)
                    .path("results").get(0);
            assertEquals("planned", statement.path("status").asText(), marker + " " + statement);
            assertTrue(statement.path("parameters").asBoolean(), marker);
            assertFalse(statement.path("rewrite").asBoolean(true));
            assertFalse(statement.has("sql"));
            assertTrue(statement.path("unsupported").toString().contains("bind-parameters"));
        }
        var plain = check(SCHEMA, true,
                "SELECT DISTINCT private_key FROM ledger_private WHERE token = $x$:a %s ? $1$x$ /* %(k)s */")
                .path("results").get(0);
        assertTrue(plain.path("rewrite").asBoolean());
        assertFalse(plain.path("parameters").asBoolean());
    }

    @Test
    void aRiskAndACostAlternativeAreSeparateFromAnEdit() throws Exception {
        var result = check("CREATE TABLE product (id int PRIMARY KEY, ref int);", true,
                "SELECT (SELECT ref FROM product WHERE ref > 0) AS v",
                "SELECT * FROM (SELECT count(*) AS a FROM product WHERE id = 1) x, "
                        + "(SELECT count(*) AS b FROM product WHERE id = 2) y").path("results");
        assertTrue(result.get(0).path("findings").toString().contains("RISK"));
        assertTrue(result.get(1).path("findings").toString().contains("COST"));
        assertFalse(result.get(0).path("rewrite").asBoolean(true));
        assertFalse(result.get(1).path("rewrite").asBoolean(true));
    }
}
