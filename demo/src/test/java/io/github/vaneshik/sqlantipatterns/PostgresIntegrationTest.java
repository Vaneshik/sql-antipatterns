package io.github.vaneshik.sqlantipatterns;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.Connection;
import java.sql.DriverManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@EnabledIfEnvironmentVariable(named = "VKR_TEST_JDBC_URL", matches = ".+")
class PostgresIntegrationTest {
    private Connection connection;

    @BeforeEach
    void createSchema() throws Exception {
        connection = DriverManager.getConnection(System.getenv("VKR_TEST_JDBC_URL"));
        connection.setAutoCommit(false);
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE SCHEMA advice_test;
                    SET LOCAL search_path = advice_test;
                    CREATE TABLE customer (id integer PRIMARY KEY, name varchar(100));
                    CREATE TABLE orders (id integer PRIMARY KEY, customer_id integer, status varchar(20));
                    INSERT INTO customer VALUES (1,'Alice'), (2,'Alice'), (3,NULL), (4,'Bob');
                    INSERT INTO orders VALUES (1,1,'paid'), (2,1,'paid'), (3,2,'new'), (4,NULL,'paid'), (5,3,NULL);
                    """);
        }
    }

    @AfterEach
    void rollback() throws Exception {
        if (connection != null) {
            connection.rollback();
            connection.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT DISTINCT id FROM customer WHERE name ILIKE '%ли%' OR name ~ '^A'",
            "SELECT DISTINCT id FROM customer WHERE (name IS NOT DISTINCT FROM 'Alice') IS NOT TRUE",
            "SELECT DISTINCT c.id FROM customer c JOIN orders o ON c.id=o.customer_id "
                    + "WHERE (o.status IS DISTINCT FROM 'held') IS NOT FALSE",
            "SELECT DISTINCT c.id FROM customer c JOIN orders o ON c.id=o.customer_id "
                    + "WHERE (o.status IS NOT DISTINCT FROM NULL) IS DISTINCT FROM TRUE",
            "SELECT DISTINCT c.id FROM customer c JOIN orders o ON c.id=o.customer_id "
                    + "WHERE FALSE IS NOT DISTINCT FROM (o.status IS DISTINCT FROM 'paid')",
            "SELECT DISTINCT id FROM customer WHERE id::text != '3' AND id % 2 = 1",
            "SELECT DISTINCT id + 1 AS x FROM customer WHERE id BETWEEN 0 AND 12",
            "SELECT DISTINCT 3 - id AS x FROM orders WHERE id BETWEEN -10 AND 5",
            "SELECT DISTINCT 2 * id AS x FROM orders WHERE id BETWEEN -10 AND 5",
            "SELECT id FROM customer WHERE id IN (SELECT DISTINCT customer_id FROM orders WHERE id > 2 "
                    + "UNION SELECT DISTINCT customer_id FROM orders WHERE status IS NULL)",
            "SELECT id FROM customer WHERE id IN (SELECT DISTINCT customer_id FROM orders "
                    + "UNION SELECT DISTINCT customer_id FROM orders WHERE status IS NULL)",
            "SELECT id, id NOT IN (SELECT DISTINCT customer_id FROM orders) AS absent FROM customer",
            "SELECT id FROM customer WHERE EXISTS (SELECT DISTINCT customer_id FROM orders WHERE customer_id=customer.id)",
            "SELECT id FROM customer WHERE EXISTS (SELECT DISTINCT 1 FROM orders WHERE customer_id=customer.id)",
            "SELECT id FROM customer c WHERE NOT EXISTS (SELECT DISTINCT status FROM orders WHERE customer_id=c.id)",
            "SELECT COUNT(DISTINCT customer_id) FILTER (WHERE status IS NOT NULL) AS n "
                    + "FROM (SELECT DISTINCT customer_id, status FROM orders) d",
            "SELECT DISTINCT name FROM customer INTERSECT SELECT status FROM orders",
            "SELECT DISTINCT c.id, o.id AS order_id FROM customer c FULL JOIN orders o ON o.customer_id=c.id",
            "SELECT DISTINCT status, ROW_NUMBER() OVER (PARTITION BY status ORDER BY id) AS pos FROM orders",
            "SELECT DISTINCT GROUPING(customer_id, status) AS g, customer_id, status FROM orders "
                    + "GROUP BY ROLLUP(customer_id, status)",
            "SELECT GROUPING(customer_id, status) AS g, customer_id, status "
                    + "FROM (SELECT DISTINCT customer_id, status FROM orders) d GROUP BY ROLLUP(customer_id, status)",
            "SELECT bool_and(status = 'paid') AS ok, bool_or(customer_id IS NULL) AS missing "
                    + "FROM (SELECT DISTINCT customer_id, status FROM orders) d",
            "SELECT c.id, 'paid'::varchar <> ALL (SELECT DISTINCT status FROM orders o "
                    + "WHERE o.customer_id=c.id) AS flag FROM customer c",
            "SELECT c.id, c.id > ANY (SELECT DISTINCT customer_id FROM orders) AS flag FROM customer c",
            "SELECT c.id, c.id <= ALL (SELECT DISTINCT customer_id FROM orders) AS flag FROM customer c",
            "SELECT id FROM customer c WHERE EXISTS (SELECT DISTINCT customer_id FROM orders o "
                    + "WHERE o.status = c.name ORDER BY customer_id LIMIT 2)",
            "SELECT DISTINCT CASE WHEN id < 0 THEN 0 ELSE id END AS nonnegative_id FROM customer WHERE id >= 0",
            "SELECT DISTINCT CASE WHEN name IS NULL THEN id WHEN id < 0 THEN NULL ELSE id END AS k "
                    + "FROM customer WHERE id > 0",
            "SELECT COUNT(*) AS n FROM (SELECT DISTINCT id FROM orders) d",
            "SELECT id, (SELECT DISTINCT MIN(o.id) FROM orders o WHERE o.customer_id=c.id) AS first_id FROM customer c",
            "SELECT COUNT(*) AS n FROM (SELECT DISTINCT status FROM orders WHERE id < 4 "
                    + "INTERSECT SELECT DISTINCT status FROM orders WHERE id > 1) d",
            "SELECT COUNT(*) AS n FROM (SELECT DISTINCT status FROM orders "
                    + "EXCEPT SELECT DISTINCT status FROM orders WHERE id > 2) d",
            "SELECT count(*) AS n FROM (SELECT DISTINCT customer_id FROM orders WHERE id BETWEEN 1 AND 1 + 2 "
                    + "INTERSECT SELECT DISTINCT id FROM customer) d LIMIT 1",
            "SELECT DISTINCT d.k FROM (SELECT id AS k FROM orders) d",
            "WITH buyers AS (SELECT id FROM customer WHERE name IS NOT NULL) SELECT DISTINCT id FROM buyers",
            "WITH base AS MATERIALIZED (SELECT customer_id FROM orders), "
                    + "pass AS (SELECT * FROM (SELECT * FROM base) q) SELECT * FROM pass",
            "WITH n AS (SELECT count(*) AS total FROM orders) SELECT c.* FROM customer c CROSS JOIN n",
            "WITH spare AS (SELECT id FROM customer), active AS (SELECT id::integer FROM orders) "
                    + "SELECT id FROM active WHERE id::integer > 1 AND id::integer < 5 ORDER BY id",
            "WITH spare AS (SELECT name FROM customer) SELECT concat(name, 'x') FROM customer ORDER BY id",
            "SELECT c.id, o.id FROM (SELECT * FROM customer) c JOIN (SELECT * FROM orders) o ON c.id=o.customer_id",
            "SELECT id FROM customer WHERE id IN (SELECT DISTINCT customer_id FROM orders INTERSECT ALL SELECT id FROM customer)",
            "SELECT c.id FROM customer c WHERE c.id NOT IN "
                    + "(SELECT DISTINCT o.customer_id FROM orders o GROUP BY o.customer_id)",
            "SELECT c.id, t.n FROM customer c JOIN (SELECT DISTINCT customer_id, COUNT(*) AS n FROM orders "
                    + "GROUP BY customer_id) t ON c.id=t.customer_id",
            "SELECT DISTINCT customer_id FROM orders EXCEPT SELECT id FROM customer",
            "SELECT COUNT(DISTINCT x.customer_id) AS n FROM (SELECT DISTINCT customer_id FROM orders) x",
            "SELECT MIN(x.customer_id), MAX(x.customer_id) FROM (SELECT DISTINCT customer_id FROM orders) x",
            "SELECT DISTINCT c.id, c.name FROM customer c JOIN orders o ON c.id=o.customer_id WHERE o.status='paid'",
            "SELECT DISTINCT c.id FROM customer c JOIN orders o ON c.id=o.customer_id WHERE name='Alice'",
            "SELECT DISTINCT c.name FROM customer c JOIN orders o ON c.id=o.customer_id",
            "SELECT DISTINCT id, name FROM customer",
            "SELECT DISTINCT customer_id AS buyer, count(*) AS n FROM orders GROUP BY 1",
            "SELECT DISTINCT customer_id, sum(CASE WHEN status = 'paid' THEN 1 ELSE 0 END) AS n FROM orders GROUP BY 1",
            "SELECT DISTINCT c.id FROM customer c LEFT JOIN orders o ON o.customer_id=c.id GROUP BY c.id "
                    + "HAVING SUM(CASE WHEN c.name=o.status THEN 1 ELSE 0 END)=0",
            "SELECT c.id, o.status FROM customer c LEFT JOIN orders o ON c.id=o.customer_id WHERE o.status='paid'",
            "SELECT (c.id + o.id)::text AS key_text FROM customer c LEFT JOIN orders o ON c.id=o.customer_id "
                    + "WHERE o.status IS NOT NULL",
            "SELECT customer_id, count(*) AS total FROM orders GROUP BY customer_id HAVING customer_id > 1",
            "SELECT customer_id, count(*) AS total FROM orders GROUP BY customer_id HAVING customer_id > 1 AND count(*) > 0",
            "SELECT DISTINCT c.id, c.name FROM customer c JOIN orders o ON c.id=o.customer_id ORDER BY c.id LIMIT 2 OFFSET 1",
            "SELECT DISTINCT \"Buyer\".id AS \"Number\" FROM customer \"Buyer\" JOIN orders \"Order\" ON \"Buyer\".id=\"Order\".customer_id",
            "SELECT c.id FROM customer c LEFT JOIN orders o ON c.id=o.customer_id WHERE o.status='paid12345678901234567890'"
    })
    void preservesBagsAndOutputNamesOnPostgres(String sql) throws Exception {
        var advice = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertTrue(advice.optimized().changed(), advice.rules().toString());
        assertSameResult(sql, advice.optimized().sql());
    }

    private void assertSameResult(String sql, String alternative) throws Exception {
        String rewritten = alternative.strip().replaceFirst(";$", "");
        try (var statement = connection.createStatement(); var rows = statement.executeQuery("""
                SELECT count(*) FROM (
                    ((%s) EXCEPT ALL (%s)) UNION ALL ((%s) EXCEPT ALL (%s))
                ) difference
                """.formatted(sql, rewritten, rewritten, sql))) {
            assertTrue(rows.next());
            assertEquals(0, rows.getInt(1), alternative);
        }
        try (var first = connection.prepareStatement(sql); var second = connection.prepareStatement(rewritten)) {
            var before = first.getMetaData();
            var after = second.getMetaData();
            assertEquals(before.getColumnCount(), after.getColumnCount());
            for (int i = 1; i <= before.getColumnCount(); i++) {
                assertEquals(before.getColumnLabel(i), after.getColumnLabel(i));
            }
        }
    }

    @Test
    void dependenciesFollowKeysThroughJoinsButRejectFanout() throws Exception {
        String from = " FROM orders o JOIN customer c ON o.customer_id=c.id";
        assertAggregate("SELECT COUNT(o.customer_id)" + from, "count-rows", "SELECT COUNT(*)" + from);
        assertAggregate("SELECT COUNT(DISTINCT o.id)" + from, "count-key", "SELECT COUNT(*)" + from);
        String optional = from.replace("JOIN", "LEFT JOIN");
        assertAggregate("SELECT COUNT(DISTINCT o.id)" + optional, "count-key", "SELECT COUNT(*)" + optional);
        keepsObservableSources("SELECT COUNT(o.customer_id)" + optional);
        keepsObservableSources("SELECT COUNT(DISTINCT c.id)" + from);
        keepsObservableSources("SELECT COUNT(DISTINCT o.id)" + from + " JOIN orders pairs ON pairs.customer_id=c.id");
        keepsObservableSources("SELECT COUNT(o.customer_id)" + from + " OR o.customer_id IS NULL");
        keepsObservableSources("SELECT COUNT(o.customer_id)" + from.replace("=", " IS NOT DISTINCT FROM "));
    }

    @Test
    void dependenciesUseCompositeKeysAndConstantsInTheCorrectScope() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE region (id int PRIMARY KEY);
                    CREATE TEMP TABLE ledger (tenant int, num int, area int, label text, PRIMARY KEY (tenant,num));
                    CREATE TEMP TABLE entry (id int PRIMARY KEY, tenant int, num int);
                    INSERT INTO region VALUES (1),(2);
                    INSERT INTO ledger VALUES (1,1,1,'a'),(2,1,2,'b'),(2,2,2,'c');
                    INSERT INTO entry VALUES (1,1,1),(2,2,1),(3,2,2),(4,1,NULL),(5,5,5);
                    """);
        }
        String pairs = " FROM entry e JOIN ledger l ON l.tenant=e.tenant AND e.num=l.num";
        String chain = pairs + " JOIN region r ON r.id=l.area";
        assertAggregate("SELECT COUNT(DISTINCT e.id)" + chain, "count-key", "SELECT COUNT(*)" + chain);
        assertAggregate("SELECT COUNT(DISTINCT e.id)" + pairs.replace("JOIN", "LEFT JOIN"), "count-key",
                "SELECT COUNT(*)" + pairs.replace("JOIN", "LEFT JOIN"));
        keepsObservableSources("SELECT COUNT(DISTINCT e.id) FROM entry e JOIN ledger l ON e.num=l.num");
        keepsObservableSources("SELECT COUNT(DISTINCT e.id) FROM entry e LEFT JOIN ledger l ON e.num=l.num");
        assertAggregate("SELECT COUNT(DISTINCT num) FROM ledger WHERE tenant=2", "count-key",
                "SELECT COUNT(*) FROM ledger WHERE tenant=2");
        String filter = " FILTER (WHERE tenant=2), COUNT(DISTINCT num) FROM ledger";
        assertAggregate("SELECT COUNT(DISTINCT num)" + filter, "count-key", "SELECT COUNT(*)" + filter);
        keepsObservableSources("SELECT COUNT(DISTINCT num) FROM ledger WHERE tenant=1 OR tenant=2");
        String lookup = "SELECT e.id, (SELECT l.label FROM ledger l WHERE l.tenant=e.tenant AND l.num=e.num) AS tag, "
                + "(SELECT l.area FROM ledger l WHERE l.tenant=e.tenant AND l.num=e.num) AS area_id FROM entry e";
        reviewRule(lookup, "scalar-lookup", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(lookup);
        reviewRule(lookup.replace("l.tenant=e.tenant AND ", ""), "lookup-many", Analyzer.Category.RISK);
        String exists = "SELECT e.id FROM entry e WHERE (SELECT COUNT(*) FROM ledger l "
                + "WHERE l.tenant=e.tenant AND l.num=e.num) > 0";
        reviewRule(exists, "count-exists", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(exists);
    }

    @Test
    void dependenciesKeepNullsOutOfNullableUniqueCounts() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE directory (tenant int, code int, UNIQUE (tenant,code));
                    INSERT INTO directory VALUES (1,NULL),(1,NULL),(1,3),(2,3),(NULL,4),(NULL,4);
                    """);
        }
        assertAggregate("SELECT COUNT(DISTINCT code) FROM directory WHERE tenant=1",
                "count-nullable-key", "SELECT COUNT(code) FROM directory WHERE tenant=1");
        keepsObservableSources("SELECT tenant, COUNT(DISTINCT code) FROM directory GROUP BY tenant");
        assertAggregate("SELECT COUNT(DISTINCT code) FROM directory WHERE tenant=1 AND code IS NOT NULL",
                "count-key", "SELECT COUNT(*) FROM directory WHERE tenant=1 AND code IS NOT NULL");
        assertAggregate("SELECT COUNT(code) FILTER (WHERE code IS NOT NULL), COUNT(code) FROM directory",
                "count-rows", "SELECT COUNT(*) FILTER (WHERE code IS NOT NULL), COUNT(code) FROM directory");
    }

    @Test
    void dependenciesRespectTextEqualityResolution() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE clients(code varchar(20) PRIMARY KEY);
                    CREATE TEMP TABLE bills(id int PRIMARY KEY, client_code varchar(20));
                    INSERT INTO clients VALUES ('X'),('Y');
                    INSERT INTO bills VALUES (1,'X'),(2,'X'),(3,NULL);
                    """);
            String from = " FROM bills b JOIN clients c ON c.code=b.client_code";
            assertAggregate("SELECT COUNT(b.client_code)" + from, "count-rows", "SELECT COUNT(*)" + from);
            assertAggregate("SELECT COUNT(DISTINCT b.id)" + from, "count-key", "SELECT COUNT(*)" + from);
            keepsObservableSources("SELECT COUNT(DISTINCT c.code)" + from);
            s.execute("""
                    CREATE FUNCTION same_code(varchar,varchar) RETURNS boolean LANGUAGE sql AS 'SELECT true';
                    CREATE OPERATOR = (LEFTARG = varchar, RIGHTARG = varchar, FUNCTION = same_code);
                    """);
            keepsObservableSources("SELECT COUNT(b.client_code)" + from);
            keepsObservableSources("SELECT COUNT(DISTINCT b.id)" + from);
        }
    }

    @Test
    void dependenciesDoNotPropagateInnerFactsAcrossNullExtension() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("CREATE TEMP TABLE payments(id integer PRIMARY KEY, order_id integer)");
        }
        String from = " FROM customer c LEFT JOIN (orders o JOIN payments p ON p.order_id=o.id) "
                + "ON c.id=o.customer_id";
        keepsObservableSources("SELECT COUNT(p.order_id)" + from);
        keepsObservableSources("SELECT COUNT(DISTINCT c.id)" + from);
    }

    @Test
    void reviewDetectsFanoutOnlyForIndependentNonUniqueDetails() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE notes(customer_id integer, seq integer, PRIMARY KEY(customer_id,seq));
                    INSERT INTO notes VALUES (1,1),(1,2),(1,3);
                    """);
        }
        String sql = "SELECT c.id, COUNT(o.id), COUNT(n.seq) FROM customer c "
                + "LEFT JOIN orders o ON o.customer_id=c.id LEFT JOIN notes n ON n.customer_id=c.id "
                + "WHERE c.id=1 GROUP BY c.id";
        var warning = reviewRule(sql, "join-fanout", Analyzer.Category.RISK);
        assertTrue(warning.explanation().contains("2 × 3 = 6"));
        try (var s = connection.createStatement(); var rows = s.executeQuery(sql)) {
            assertTrue(rows.next());
            assertEquals(6, rows.getInt(2));
            assertEquals(6, rows.getInt(3));
        }
        noReviewRule(sql.replace("COUNT(", "COUNT(DISTINCT "), "join-fanout");
        noReviewRule(sql.replace("n.customer_id=c.id", "n.customer_id=o.id"), "join-fanout");
        noReviewRule(sql.replace("o.customer_id=c.id", "o.id=c.id"), "join-fanout");
    }

    @Test
    void reviewPreservesUnmatchedRowsAndAliasesWhenFactoringLookups() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("INSERT INTO orders VALUES (6,99,'unknown')");
        }
        String sql = "SELECT o.*, (SELECT name FROM customer c WHERE c.id=o.customer_id) AS buyer, "
                + "(SELECT id FROM customer c WHERE c.id=o.customer_id) AS buyer_id FROM orders o";
        var rule = reviewRule(sql, "scalar-lookup", Analyzer.Category.EDIT);
        assertTrue(rule.explanation().contains("LEFT JOIN"));
        preservesBagsAndOutputNamesOnPostgres(sql);
        keepsObservableSources(sql.replace("c.id=o.customer_id) AS buyer_id", "c.id=o.id) AS buyer_id"));
        keepsObservableSources(sql.replace("SELECT name", "SELECT UPPER(name)"));
        keepsObservableSources(sql.replace("SELECT o.*", "SELECT *"));
        keepsObservableSources(sql.replace("SELECT name", "SELECT o.status"));
        keepsObservableSources(sql.replace("WHERE c.id=o.customer_id", "WHERE c.id=o.customer_id LIMIT 1"));
    }

    @Test
    void reviewKeepsTheScalarCardinalityErrorWhenTheKeyIsMissing() throws Exception {
        String sql = "SELECT c.id, (SELECT id FROM orders o WHERE o.customer_id=c.id) AS first_id, "
                + "(SELECT status FROM orders o WHERE o.customer_id=c.id) AS latest FROM customer c";
        reviewRule(sql, "lookup-many", Analyzer.Category.RISK);
        try (var s = connection.createStatement()) {
            assertEquals("21000", assertThrows(java.sql.SQLException.class, () -> s.executeQuery(sql)).getSQLState());
        }
    }

    @Test
    void reviewDoesNotLoseGroupIdentityOnJoinBack() throws Exception {
        String sql = "SELECT o.id, m.customer_id FROM orders o JOIN "
                + "(SELECT customer_id, MAX(status) AS value_max FROM orders GROUP BY customer_id) m "
                + "ON o.status=m.value_max";
        reviewRule(sql, "missing-group-key", Analyzer.Category.RISK);
        noReviewRule(sql + " AND o.customer_id=m.customer_id", "missing-group-key");
    }

    @Test
    void reviewSelectsCalendarAdviceUsingRealIndexMetadata() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE events(id integer, ts timestamp, local_ts timestamptz);
                    INSERT INTO events(ts) VALUES (NULL), ('2024-02-29 00:00:00'),
                        ('2024-02-29 23:59:59.999999'), ('2024-03-01 00:00:00');
                    CREATE INDEX ON events (ts);
                    """);
            String sql = "SELECT id,ts FROM events WHERE date_trunc('day', ts) = '2024-02-29'";
            var rule = reviewRule(sql, "calendar-range", Analyzer.Category.COST);
            assertTrue(rule.explanation().contains("Найден B-tree"));
            assertTrue(rule.alternativeSql().contains("< TIMESTAMP '2024-03-01'"));
            String candidate = "SELECT id,ts FROM events WHERE " + rule.alternativeSql();
            try (var rows = s.executeQuery("(" + sql + " EXCEPT ALL " + candidate + ") UNION ALL ("
                    + candidate + " EXCEPT ALL " + sql + ")")) {
                assertFalse(rows.next());
            }
            noReviewRule(sql.replace("day", "month"), "calendar-range");
            noReviewRule(sql.replace(", ts)", ", local_ts)"), "calendar-range");
            noReviewRule(sql.replace("02-29'", "02-29 12:00'"), "calendar-range");
            String joined = "SELECT c.id, COUNT(*) FROM customer c JOIN events e ON c.id=e.id "
                    + "WHERE c.id>0 AND EXTRACT(YEAR FROM e.ts)=2024 GROUP BY c.id";
            var year = reviewRule(joined, "calendar-range", Analyzer.Category.COST);
            assertTrue(year.alternativeSql().contains("2025-01-01"));
            String cte = "WITH days AS (SELECT id FROM events WHERE ts::date='2024-02-29' AND id>0) "
                    + "SELECT id FROM days";
            reviewRule(cte, "calendar-range", Analyzer.Category.COST);
            reviewRule(cte.replace("AS (", "AS MATERIALIZED (") + " LIMIT 1", "calendar-range", Analyzer.Category.COST);
            s.execute("CREATE INDEX ON events (date_trunc('day',ts))");
            noReviewRule(sql, "calendar-range");
        }
    }

    @Test
    void promotesOnlyAlignedCalendarBucketsOnLargePlainSources() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE activity(id int PRIMARY KEY, ts timestamp, local_day date, z timestamptz);
                    INSERT INTO activity SELECT i, CASE WHEN i%7<>0 THEN TIMESTAMP '2023-12-30' + i*INTERVAL '1 hour' END,
                        DATE '2024-01-01'+(i%1000), TIMESTAMPTZ '2024-01-01 05:00+00'
                    FROM generate_series(1,12000) g(i);
                    ANALYZE activity;
                    """);
        }
        String base = "SELECT COUNT(*) AS n FROM activity WHERE ";
        for (String expr : new String[] {
                "date_trunc('day', ts) = '2024-02-29'", "date_trunc('month', ts) = '2024-02-01'",
                "date_trunc('quarter', ts) = TIMESTAMP '2024-10-01'", "date_trunc('week', ts) = '2024-12-30'",
                "date_trunc('year', ts) = '2024-01-01'", "EXTRACT(YEAR FROM local_day) = 2024",
                "id>10 AND ts::date = DATE '2024-03-01'", "date(ts) = '2024-03-01'"
        }) {
            String sql = base + expr;
            reviewRule(sql, "calendar-range", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        String valid = "date_trunc('month', ts) = '2024-02-01'";
        try (var s = connection.createStatement()) {
            var beforeBoundary = connection.setSavepoint();
            s.execute("INSERT INTO activity(id,ts) VALUES (-1, TIMESTAMP '4714-11-24 BC')");
            for (String unit : new String[] {"month", "quarter", "year"}) {
                String sql = base + "date_trunc('" + unit + "', ts) = '2024-01-01'";
                var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
                assertTrue(result.optimized().changed(), result.rules().toString());
                for (String query : new String[] {sql, result.optimized().sql()}) {
                    var point = connection.setSavepoint();
                    var exception = assertThrows(java.sql.SQLException.class, () -> s.executeQuery(query));
                    assertEquals("22008", exception.getSQLState());
                    connection.rollback(point);
                }
            }
            connection.rollback(beforeBoundary);
        }
        for (String cond : new String[] {valid.replace("02-01", "02-02"), valid.replace("ts)", "z)"),
                "date_trunc('week',ts)='2024-12-31'", "ts::date=DATE '9999-12-31'",
                valid + " OR id=1", valid + " AND 1/id=2"}) {
            keepsObservableSources(base + cond);
        }
        try (var s = connection.createStatement()) {
            s.execute("CREATE INDEX ON activity (date_trunc('month',ts))");
        }
        noReviewRule(base + valid, "calendar-range");
    }

    @Test
    void reviewShowsARealBoundaryAndKeepsOverlappingCountsInTheAlternative() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("CREATE TEMP TABLE events(ts timestamp); INSERT INTO events VALUES ('2024-02-01'),(NULL)");
            String a = "ts BETWEEN '2024-01-01' AND '2024-02-01'";
            String b = "ts BETWEEN '2024-02-01' AND '2024-03-01'";
            String sql = "SELECT (SELECT COUNT(*) FROM events WHERE " + a + ") AS jan, "
                    + "(SELECT COUNT(*) FROM events WHERE " + b + ") AS feb";
            var warning = reviewRule(sql, "overlapping-buckets", Analyzer.Category.RISK);
            assertTrue(warning.explanation().contains("2024-02-01"));
            var alternative = reviewRule(sql, "shared-count-scan", Analyzer.Category.COST);
            assertTrue(alternative.alternativeSql().contains("FILTER"));
            for (String text : new String[]{sql, alternative.alternativeSql()}) {
                try (var rows = s.executeQuery(text)) {
                    assertTrue(rows.next());
                    assertEquals(1, rows.getInt("jan"));
                    assertEquals(1, rows.getInt("feb"));
                }
            }
            reviewRule(alternative.alternativeSql(), "overlapping-buckets", Analyzer.Category.RISK);
            String clean = sql.replace(a, "ts >= '2024-01-01' AND ts < '2024-02-01'");
            noReviewRule(clean, "overlapping-buckets");
            reviewRule(clean, "shared-count-scan", Analyzer.Category.COST);
            noReviewRule(sql.replace("COUNT(*)", "COUNT(ts)"), "shared-count-scan");
            noReviewRule(sql.replace("WHERE " + b, "WHERE " + b + " LIMIT 0"), "shared-count-scan");
        }
    }

    private Analyzer.RuleResult reviewRule(String sql, String id, Analyzer.Category expected) throws Exception {
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        var rule = result.rules().stream().filter(r -> r.ruleId().equals(id)).findFirst()
                .orElseThrow(() -> new AssertionError(sql + " " + result.rules()));
        assertEquals(expected, rule.category());
        assertEquals(expected == Analyzer.Category.EDIT, result.optimized().changed());
        if (expected != Analyzer.Category.EDIT) assertEquals(sql, result.optimized().sql());
        return rule;
    }

    private void noReviewRule(String sql, String id) throws Exception {
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertTrue(result.rules().stream().noneMatch(r -> r.ruleId().equals(id)), result.rules().toString());
    }

    @Test
    void recognizesAnAlreadyAppliedFilterAtItsOwnDerivedSource() throws Exception {
        String scope = " FROM (SELECT * FROM orders WHERE customer_id BETWEEN 1 AND 3 AND status='paid') q";
        String sql = "SELECT q.id" + scope + " WHERE q.customer_id BETWEEN 1 AND 3 AND q.id>0 AND q.status='paid'";
        reviewRule(sql, "duplicate-source-filter", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(sql);
        String shifted = "SELECT q.id FROM (SELECT * FROM orders WHERE customer_id IN (1,2,3)) q "
                + "WHERE q.customer_id IN (1,1+1,1+2)";
        reviewRule(shifted, "duplicate-source-filter", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(shifted);
        String join = "SELECT q.id, c.name" + scope + ", customer c WHERE q.customer_id=c.id AND q.status='paid'";
        var alternative = reviewRule(join, "duplicate-source-filter", Analyzer.Category.COST);
        assertSameResult(join, alternative.alternativeSql());
        String check = "SELECT c.id FROM customer c WHERE EXISTS (SELECT 1" + scope
                + " WHERE q.customer_id=c.id AND q.status='paid')";
        var exists = reviewRule(check, "duplicate-source-filter", Analyzer.Category.COST);
        assertSameResult(check, exists.alternativeSql());
        assertFalse(exists.alternativeSql().contains("q.status"));
        noReviewRule(check.replace("AND q.status", "OR q.status"), "duplicate-source-filter");
        noReviewRule(check.replace("q.customer_id=c.id", "1/q.customer_id=c.id"), "duplicate-source-filter");
        noReviewRule(check.replace("EXISTS (SELECT 1", "c.id IN (SELECT q.id"), "duplicate-source-filter");
        for (String skipped : new String[] {
                "SELECT q.id" + scope + " WHERE q.status='paid' OR q.id>3",
                "SELECT q.id" + scope + " WHERE q.status='new'",
                "SELECT q.id" + scope + " WHERE q.status='paid' LIMIT 1",
                "SELECT c.id FROM customer c LEFT JOIN (SELECT * FROM orders WHERE status='paid') q "
                        + "ON c.id=q.customer_id WHERE q.status='paid'",
                "SELECT q.id FROM (SELECT * FROM orders WHERE random()>0.5) q WHERE random()>0.5",
                shifted.replace("1+2", "1+3"), shifted.replace("1+2", "2147483647+1")
        }) {
            noReviewRule(skipped, "duplicate-source-filter");
        }
    }

    @Test
    void sharesSetInputsWithoutConflatingDifferentWitnessRows() throws Exception {
        String intersect = "SELECT name FROM customer WHERE id=1 INTERSECT SELECT name FROM customer WHERE id=2";
        String except = "SELECT customer_id FROM orders WHERE status IS NULL "
                + "EXCEPT SELECT customer_id FROM orders WHERE status='paid'";
        String join = "SELECT c.name AS buyer FROM customer c JOIN orders o ON o.customer_id=c.id WHERE ";
        for (String sql : new String[] {
                intersect, except, join + "o.status='new' INTERSECT " + join + "o.status='paid'",
                "SELECT customer_id FROM orders EXCEPT SELECT customer_id FROM orders WHERE status='new'",
                "SELECT customer_id, status FROM orders WHERE id<5 INTERSECT "
                        + "SELECT customer_id, status FROM orders WHERE id>1"
        }) {
            reviewRule(sql, "set-group", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        try (var s = connection.createStatement()) {
            try (var rows = s.executeQuery(intersect)) {
                assertTrue(rows.next());
                assertEquals("Alice", rows.getString(1));
            }
            s.execute("INSERT INTO orders VALUES (6,NULL,NULL),(7,3,NULL),(8,3,NULL)");
        }
        preservesBagsAndOutputNamesOnPostgres(except);
        String unique = "SELECT id FROM orders WHERE customer_id IS NOT NULL EXCEPT "
                + "SELECT id FROM orders WHERE status='paid'";
        reviewRule(unique, "set-filter", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(unique);
        String union = "SELECT customer_id FROM orders WHERE id<=3 UNION SELECT customer_id FROM orders WHERE id>=2";
        reviewRule(union, "set-union", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(union);
    }

    @Test
    void foldsUnionAllOnlyForDisjointInputRowsWithoutDeduplicatingValues() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("INSERT INTO orders VALUES (6,1,'new')");
        }
        String base = "SELECT customer_id AS buyer FROM orders WHERE ";
        String query = base + "status='paid' UNION ALL " + base + "status='new' ORDER BY buyer NULLS FIRST";
        for (String sql : new String[] {
                query, query.replace("ORDER BY buyer", "ORDER BY 1 DESC"),
                base + "id=1 UNION ALL " + base + "id=2",
                base + "status IS NULL UNION ALL " + base + "status IS NOT NULL",
                base + "id>0 AND status='paid' UNION ALL " + base + "status='new' AND id<8"
        }) {
            reviewRule(sql, "set-disjoint", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
            String edited = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql)).optimized().sql();
            assertFalse(edited.contains("DISTINCT"), edited);
        }
        preservesBagsAndOutputNamesOnPostgres(query.replace("UNION ALL", "UNION"));
        keepsObservableSources(query.replace("status='new'", "id>0"));
        keepsObservableSources(query.replace("status='new'", "status='paid'"));
        keepsObservableSources(query.replace("status='new'", "status='new' OR id=1"));
    }

    @Test
    void preservesValueBasedSetDifferenceWhenOnlyOneNamesakeHasOrders() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("INSERT INTO customer VALUES (5,'Alice'), (6,NULL)");
        }
        String right = "SELECT c.name FROM customer c JOIN orders o ON o.customer_id=c.id";
        String difference = "SELECT name FROM customer EXCEPT " + right;
        reviewRule(difference, "set-group-join", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(difference);
        String union = "SELECT id FROM customer WHERE id>=4 UNION SELECT c.id FROM customer c "
                + "JOIN orders o ON o.customer_id=c.id WHERE o.status='paid'";
        var merged = new Analyzer().analyze(union, PostgresSchema.load(connection, union)).optimized();
        assertTrue(merged.sql().contains(" IN ("), merged.sql());
        assertFalse(merged.sql().contains("EXISTS"), merged.sql());
        preservesBagsAndOutputNamesOnPostgres(union);
        keepsObservableSources(union.replace("id>=4", "id=4"));
        try (var s = connection.createStatement(); var rows = s.executeQuery("""
                SELECT (SELECT count(*) FROM (%s) q),
                       (SELECT count(DISTINCT name) FROM customer c
                        WHERE NOT EXISTS (SELECT 1 FROM orders o WHERE o.customer_id=c.id))
                """.formatted(difference))) {
            assertTrue(rows.next());
            assertEquals(1, rows.getInt(1));
            assertEquals(2, rows.getInt(2));
        }
        for (String sql : new String[] {
                difference + " WHERE o.status='paid'",
                "SELECT name FROM customer WHERE id>4 INTERSECT " + right,
                "SELECT name FROM customer UNION " + right,
                "SELECT name FROM customer WHERE id>=4 UNION " + right + " WHERE o.status='new'",
                "SELECT id AS buyer FROM customer EXCEPT SELECT c.id FROM orders o JOIN customer c ON o.customer_id=c.id",
                "SELECT id FROM customer INTERSECT ALL SELECT c.id FROM customer c JOIN orders o ON o.customer_id=c.id",
                "SELECT name, id FROM customer EXCEPT ALL SELECT c.name, c.id FROM customer c JOIN orders o ON o.customer_id=c.id"
        }) {
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        keepsObservableSources(difference.replace(" EXCEPT ", " EXCEPT ALL "));
        keepsObservableSources("SELECT name FROM customer WHERE id=4 UNION " + right + " WHERE o.status='new'");
        keepsObservableSources(difference.replace(" JOIN ", " LEFT JOIN "));
        keepsObservableSources(difference + " WHERE 1/o.id>0");
    }

    @Test
    void turnsSetMembershipIntoASemijoinOnlyWithCompatibleTypesAndNullSemantics() throws Exception {
        String customer = "SELECT id FROM customer ";
        String order = "SELECT customer_id FROM orders";
        for (String sql : new String[] {
                customer + "EXCEPT " + order,
                customer + "INTERSECT ALL " + order,
                customer + "EXCEPT ALL " + order + " WHERE status='paid'",
                order + " EXCEPT " + customer.stripTrailing(),
                order + " INTERSECT " + customer + "WHERE name='Alice' ORDER BY 1"
        }) {
            reviewRule(sql, "set-semijoin", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE refunds(account_id integer, reason text NOT NULL);
                    INSERT INTO refunds VALUES (NULL,'paid'), (3,'new'), (3,'new'), (1,'paid');
                    CREATE TEMP TABLE wide(id bigint PRIMARY KEY);
                    """);
        }
        String refunds = "SELECT account_id FROM refunds";
        String details = "SELECT o.customer_id FROM orders o JOIN refunds r ON r.account_id=o.customer_id "
                + "WHERE r.reason='paid'";
        for (String op : new String[] {" EXCEPT ", " INTERSECT ", " EXCEPT ALL ", " INTERSECT ALL "}) {
            String sql = customer + op + details;
            reviewRule(sql, "set-semijoin", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        String overlap = "SELECT o.id FROM customer o WHERE o.id < 4 EXCEPT "
                + details.replace("refunds r", "refunds set_match_0").replace("r.", "set_match_0.");
        reviewRule(overlap, "set-semijoin", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(overlap);
        preservesBagsAndOutputNamesOnPostgres("SELECT o.id FROM customer o INTERSECT "
                + details.replace("r.reason", "reason"));
        String rows = "SELECT o.customer_id FROM orders o JOIN customer c ON o.customer_id=c.id";
        preservesBagsAndOutputNamesOnPostgres(rows + " INTERSECT " + refunds);
        keepsObservableSources(rows + " EXCEPT ALL " + refunds);
        keepsObservableSources(customer + " EXCEPT " + details.replace("JOIN", "LEFT JOIN"));
        keepsObservableSources(order + " EXCEPT " + refunds);
        keepsObservableSources(order + " INTERSECT " + refunds);
        keepsObservableSources(order + " EXCEPT ALL " + customer.stripTrailing());
        keepsObservableSources("SELECT reason FROM refunds EXCEPT SELECT status FROM orders");
        keepsObservableSources("SELECT id FROM customer EXCEPT SELECT id FROM wide");
        preservesBagsAndOutputNamesOnPostgres(order + " EXCEPT " + refunds + " WHERE account_id IS NOT NULL");
    }

    @Test
    void countsSetDifferenceClassesWithOneSourceMarker() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("INSERT INTO orders VALUES (6,NULL,'new'),(7,1,'new'),(8,3,'other'),(9,3,'other')");
        }
        String x = "SELECT DISTINCT customer_id FROM orders WHERE ";
        String count = "SELECT COUNT(*) AS n FROM ((" + x + "id>0) EXCEPT ("
                + x + "status='paid') EXCEPT (" + x + "status='new')) d";
        reviewRule(count, "count-difference", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(count);
        preservesBagsAndOutputNamesOnPostgres(count.replace("DISTINCT ", ""));
        try (var s = connection.createStatement(); var rows = s.executeQuery(count)) {
            assertTrue(rows.next());
            assertEquals(1, rows.getLong(1));
        }
        noReviewRule(count.replace(" EXCEPT ", " EXCEPT ALL "), "count-difference");
        noReviewRule(count.replace("id>0", "id>0 LIMIT 1"), "count-difference");
        noReviewRule(count.replace("id>0", "1/id>0"), "count-difference");
        noReviewRule(count.replace("COUNT(*)", "COUNT(customer_id)"), "count-difference");
    }

    @Test
    void preservesSetMultiplicityVolatilityAndScopeBoundaries() throws Exception {
        String first = "SELECT customer_id FROM orders WHERE id>1 ";
        String second = "SELECT customer_id FROM orders WHERE status='paid'";
        for (String sql : new String[] {
                first + "EXCEPT ALL " + second, first + "INTERSECT ALL " + second, first + "UNION ALL " + second,
                first + "EXCEPT SELECT id FROM orders WHERE status='paid'",
                first + "INTERSECT SELECT customer_id FROM orders WHERE 10/id>0",
                first + "INTERSECT (" + second + " LIMIT 1)",
                first + "EXCEPT SELECT customer_id FROM orders WHERE random()>0.5",
                first + "EXCEPT SELECT customer_id FROM orders WHERE EXISTS (SELECT id FROM customer)"
        }) {
            keepsObservableSources(sql);
        }
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE SEQUENCE vals;
                    CREATE VIEW unstable AS SELECT nextval('vals')::int AS id, customer_id FROM orders;
                    CREATE FUNCTION same_int(int,int) RETURNS boolean LANGUAGE sql AS 'SELECT true';
                    CREATE OPERATOR = (LEFTARG = int, RIGHTARG = int, FUNCTION = same_int);
                    SET LOCAL search_path = advice_test, pg_catalog;
                    """);
        }
        keepsObservableSources("SELECT customer_id FROM orders WHERE id=1 INTERSECT SELECT customer_id FROM orders WHERE id=2");
        keepsObservableSources("SELECT customer_id FROM unstable WHERE id<2 INTERSECT SELECT customer_id FROM unstable WHERE id>2");
    }

    @Test
    void preaggregatesCorrelatedKeysAndPreservesEmptyGroupsAndTies() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE amounts(id int PRIMARY KEY, customer_id int, bucket int, price numeric(12,2));
                    INSERT INTO amounts VALUES (1,1,1,3),(2,1,1,3),(3,1,1,1),(4,1,2,7),
                        (5,2,1,NULL),(6,2,1,NULL),(7,NULL,1,8),(8,NULL,NULL,12);
                    """);
        }
        String counts = "SELECT c.id, (SELECT COUNT(*) FROM amounts a WHERE a.customer_id=c.id) AS n "
                + "FROM customer c ORDER BY c.id";
        String maximum = "SELECT x.id FROM amounts x WHERE x.price=(SELECT max(a.price) FROM amounts a "
                + "WHERE a.customer_id=x.customer_id AND a.bucket=x.bucket) ORDER BY x.id";
        String mean = "SELECT sum(x.price) AS total FROM amounts x WHERE x.price > "
                + "(SELECT 1.3 * avg(a.price) FROM amounts a WHERE x.customer_id=a.customer_id AND a.bucket>0)";
        for (String sql : new String[] {
                counts, counts.replace("COUNT(*)", "COUNT(a.price)"), counts.replace("COUNT(*)", "MAX(a.price)"),
                maximum, mean,
                "WITH paid AS (SELECT * FROM amounts WHERE price IS NOT NULL) "
                        + mean.replace("FROM amounts x", "FROM (SELECT * FROM paid) x") + " LIMIT 100",
                "SELECT detail.id, (SELECT COUNT(*) FROM amounts s WHERE s.customer_id=detail.customer_id "
                        + "AND s.bucket=detail.bucket) AS n FROM amounts detail"
        }) {
            reviewRule(sql, "correlated-aggregate", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        var result = new Analyzer().analyze(counts, PostgresSchema.load(connection, counts));
        assertTrue(result.optimized().sql().contains("COALESCE"), result.optimized().sql());
        assertFalse(result.optimized().plan().contains("$cor"), result.optimized().plan());
        try (var s = connection.createStatement(); var rows = s.executeQuery(result.optimized().sql())) {
            for (int expected : new int[]{4, 2, 0, 0}) {
                assertTrue(rows.next());
                assertEquals(expected, rows.getLong(2));
                assertFalse(rows.wasNull());
            }
        }
        keepsObservableSources(maximum.replace("a.bucket=x.bucket", "a.bucket IS NOT DISTINCT FROM x.bucket"));
        keepsObservableSources(maximum.replace(" AND ", " OR "));
        keepsObservableSources(maximum.replace("max(a.price)", "max(1/a.id)"));
        keepsObservableSources(counts.replace("c.id) AS n", "c.id HAVING count(*)>1) AS n"));
        keepsObservableSources(counts.replace("c.id) AS n", "c.id AND random()>0.1) AS n"));
        keepsObservableSources(counts.replace("SELECT c.id,", "SELECT *,"));
        keepsObservableSources(counts + " LIMIT 1");
        try (var s = connection.createStatement()) {
            s.execute("CREATE INDEX price_by_owner ON amounts(customer_id, bucket) INCLUDE (price)");
        }
        keepsObservableSources(counts);
        keepsObservableSources(maximum);
        keepsObservableSources(mean);
    }

    @Test
    void groupsSeveralCorrelatedAggregatesByAllOfTheirSharedKeys() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE viewers(id int PRIMARY KEY, region int, account int, key_1 text);
                    CREATE TEMP TABLE actions(region int, account int, amount numeric(12,2), paid int);
                    INSERT INTO viewers VALUES (1,1,7,'a'),(2,1,7,'b'),(3,2,7,'c'),(4,NULL,7,'d'),(5,2,8,NULL);
                    INSERT INTO actions VALUES (1,7,5,1),(1,7,NULL,0),(2,7,NULL,1),(NULL,7,20,1),(8,7,10,1);
                    """);
        }
        String query = "SELECT by_key.id, by_key.key_1, "
                + "(SELECT COUNT(*) FROM actions a WHERE a.region=by_key.region AND a.account=by_key.account) AS n, "
                + "(SELECT COUNT(b.amount) FROM actions b WHERE by_key.account=b.account AND by_key.region=b.region "
                + "AND b.paid=1) AS paid_n, "
                + "(SELECT SUM(x.amount) FROM actions x WHERE x.region=by_key.region AND x.account=by_key.account) AS amt "
                + "FROM viewers by_key ORDER BY by_key.id";
        reviewRule(query, "correlated-aggregate", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(query);
        var result = new Analyzer().analyze(query, PostgresSchema.load(connection, query)).optimized();
        assertEquals(1, result.sql().toLowerCase().split("from actions").length - 1, result.sql());
        assertTrue(result.sql().contains("LEFT JOIN") && result.sql().contains("FILTER"), result.sql());
        for (String invalid : new String[] {
                query.replace("by_key.region=b.region", "by_key.region=b.account"),
                query.replace("by_key.region=b.region", "by_key.region IS NOT DISTINCT FROM b.region"),
                query.replace("b.paid=1", "1/b.paid=1"), query.replace("SUM(x.amount)", "SUM(1/x.amount)"),
                query.replace("ORDER BY by_key.id", "ORDER BY by_key.region LIMIT 2")
        }) {
            noReviewRule(invalid, "correlated-aggregate");
        }
        try (var s = connection.createStatement()) {
            s.execute("CREATE INDEX actions_by_account ON actions(account,region)");
        }
        var indexed = reviewRule(query, "correlated-aggregate", Analyzer.Category.COST);
        assertSameResult(query, indexed.alternativeSql());
        for (String where : new String[] {"by_key.id=1", "by_key.id=4", "by_key.id=5", "by_key.region=2"}) {
            String restricted = query.replace("ORDER BY", "WHERE " + where + " ORDER BY");
            reviewRule(restricted, "correlated-aggregate", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(restricted);
            var active = new Analyzer().analyze(restricted, PostgresSchema.load(connection, restricted)).optimized();
            assertTrue(active.sql().contains("LATERAL"), active.sql());
            assertEquals(1, active.sql().toLowerCase().split("from actions").length - 1, active.sql());
        }
    }

    @Test
    void sharesTheCorrelatedAggregateOnlyAcrossIdenticalPartitions() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE products(pid int PRIMARY KEY, category char(5));
                    CREATE TEMP TABLE offers(pid int, category char(5));
                    CREATE TEMP TABLE deals(sku int, day_id int, qty numeric(12,2), price numeric(12,2));
                    CREATE TEMP TABLE periods(k int, open_day date);
                    INSERT INTO products VALUES (1,'A'),(2,'A'),(3,'B');
                    INSERT INTO offers VALUES (1,'A'),(1,'A'),(2,'A'),(3,'B');
                    INSERT INTO deals VALUES (1,1,1,10),(1,2,10,20),(1,2,10,20),(1,1,NULL,30),
                            (2,1,NULL,25),(3,3,7,9),(NULL,1,1,14),(7,1,20,7);
                    INSERT INTO periods VALUES (1,'2024-01-03'),(2,'2024-01-15'),(2,'2024-01-15'),(3,NULL);
                    """);
        }
        String basic = "SELECT SUM(price)/7.0 AS total FROM deals, products WHERE sku=pid AND category='A' "
                + "AND qty<(SELECT 0.2 * AVG(qty) FROM deals WHERE sku=pid)";
        String window = "SELECT SUM(d.price) AS total FROM deals d JOIN products p ON p.pid=d.sku "
                + "JOIN periods t ON d.day_id=t.k WHERE p.category='A' "
                + "AND t.open_day BETWEEN '2024-01-01' AND '2024-01-31' AND d.qty>"
                + "(SELECT AVG(x.qty) FROM deals x, periods y WHERE p.pid=x.sku AND x.day_id=y.k "
                + "AND y.open_day BETWEEN '2024-01-01' AND '2024-01-31') ORDER BY SUM(d.price) LIMIT 100";
        String nested = "WITH report AS MATERIALIZED (SELECT q.* FROM (WITH totals AS MATERIALIZED ("
                + window + ") SELECT * FROM totals) q) SELECT * FROM report";
        for (String sql : new String[] {basic, basic.replace("SUM(price)/7.0 AS total", "price"), window, nested}) {
            reviewRule(sql, "partition-aggregate", Analyzer.Category.EDIT);
            var actual = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql)).optimized();
            assertTrue(actual.sql().contains("OVER (PARTITION BY"), actual.sql());
            assertFalse(actual.plan().contains("$cor"), actual.plan());
            if (sql.equals(nested)) {
                assertEquals(2, actual.sql().split("AS MATERIALIZED").length - 1);
            }
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        for (String sql : new String[] {
                basic.replace(", products", ", offers"),
                basic.replace("sku=pid AND", "day_id=pid AND"),
                basic.replace("category='A'", "price>10"),
                basic.replace("FROM deals WHERE", "FROM deals WHERE qty>5 AND"),
                basic.replace("sku=pid)", "sku IS NOT DISTINCT FROM pid)"),
                basic.replace("AND qty<", "OR qty<"),
                window.replace("JOIN periods", "LEFT JOIN periods"),
                nested.replace("y.open_day BETWEEN '2024-01-01'", "y.open_day BETWEEN '2024-01-05'"),
                nested.replace("SELECT * FROM report", "SELECT * FROM report LIMIT 0"),
                window.replace("y.open_day BETWEEN '2024-01-01'", "y.open_day BETWEEN '2024-01-05'"),
                window.replace("x.day_id=y.k", "x.sku=y.k"),
                window.replace("AVG(x.qty)", "AVG(x.qty / x.price)")
        }) {
            noReviewRule(sql, "partition-aggregate");
        }
        try (var s = connection.createStatement()) {
            s.execute("CREATE INDEX deals_by_item ON deals(sku)");
            keepsObservableSources(basic);
        }
    }

    @Test
    void bindsRepeatedColumnNamesToTheirOwningTableInAScalarComparison() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE invoices(id int PRIMARY KEY, customer_id int, amount numeric(8,2), id0 int);
                    INSERT INTO invoices VALUES (1,1,1,2), (2,1,10,2), (3,1,NULL,4), (4,2,7,1), (5,NULL,9,NULL);
                    """);
        }
        String query = "SELECT SUM(t.amount) AS total FROM invoices t JOIN customer c ON t.customer_id=c.id "
                + "WHERE t.amount > (SELECT avg(i.amount) FROM invoices i WHERE i.customer_id=c.id)";
        for (String sql : new String[]{query, "WITH t AS MATERIALIZED (" + query + ") SELECT t.* FROM t"}) {
            var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
            assertTrue(result.optimized().sql().contains("OVER (PARTITION BY"), result.rules().toString());
            assertSameResult(sql, result.optimized().sql());
        }
        noReviewRule(query.replace("i.customer_id=c.id", "i.customer_id=t.id0"), "partition-aggregate");
        noReviewRule(query.replace("i.customer_id=c.id", "i.customer_id=t.id"), "partition-aggregate");
        noReviewRule(query.replace("i.customer_id=c.id", "i.customer_id=c.id AND i.amount > 1"), "partition-aggregate");
    }

    @Test
    void followsACompleteStarThroughAReadOnlyCteForWindowAggregation() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE agents(k int PRIMARY KEY, area int);
                    CREATE TEMP TABLE deals(agent_id int, amount numeric(12,2), day_id int);
                    CREATE TEMP TABLE calendar(day_key int, trade_date date);
                    INSERT INTO agents VALUES (1,5),(2,5),(3,7);
                    INSERT INTO calendar VALUES (1,'2024-01-03'),(2,'2024-01-13'),(2,'2024-01-13');
                    INSERT INTO deals VALUES (1,4,1),(1,9,2),(1,9,2),(2,NULL,1),(2,10,1),(3,42,1),(NULL,80,2);
                    """);
        }
        String dates = "trade_date BETWEEN '2024-01-01' AND '2024-01-31'";
        String query = "WITH base AS (SELECT d.*, a.*, t.* FROM deals d JOIN agents a ON a.k=d.agent_id "
                + "JOIN calendar t ON t.day_key=d.day_id WHERE a.area=5 AND " + dates + " AND " + dates + ") "
                + "SELECT sum(s.amount) AS total FROM (SELECT * FROM base) s WHERE s.amount>"
                + "(SELECT 1.1 * AVG(r.amount) FROM deals r JOIN calendar c ON c.day_key=r.day_id "
                + "WHERE r.agent_id=s.agent_id AND c." + dates + ") LIMIT 100";
        for (String sql : new String[] {query, query.replace("(SELECT * FROM base) s", "base s")}) {
            reviewRule(sql, "partition-aggregate", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        for (String sql : new String[] {
                query.replace("d.*, a.*, t.*", "d.agent_id, d.amount*2 AS amount"),
                query.replace("a.area=5", "d.amount>3"),
                query.replace("s.agent_id AND", "s.day_id AND"),
                query.replace("AS (SELECT d.*", "AS MATERIALIZED (SELECT d.*"),
                query.replace("JOIN agents", "LEFT JOIN agents")
        }) {
            noReviewRule(sql, "partition-aggregate");
        }
    }

    @Test
    void turnsJoinedBranchesIntoSeparateExistenceTestsOnlyWhenIndependent() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE notes(id int PRIMARY KEY, author int, order_id int, tag text);
                    INSERT INTO notes VALUES (1,1,1,'X'),(2,1,1,'X'),(3,2,3,'Y'),(4,4,NULL,'X'),(5,NULL,5,'Z');
                    """);
        }
        String from = " FROM customer c JOIN orders o ON c.id=o.customer_id JOIN notes n ON ";
        String chain = from + "n.order_id=o.id";
        String branches = from + "n.author=c.id";
        String select = "SELECT DISTINCT c.id";
        for (String sql : new String[] {
                select + chain,
                "SELECT DISTINCT c.name" + chain + " WHERE n.tag='X' OR o.status='new'",
                "SELECT DISTINCT c.name" + branches + " WHERE n.tag IS NOT NULL AND o.status IS NOT NULL",
                "SELECT DISTINCT c.name FROM orders o JOIN customer c ON c.id=o.customer_id JOIN notes n ON n.author=c.id",
                "SELECT DISTINCT c.id FROM orders o JOIN customer c ON c.id=o.customer_id"
        }) {
            reviewRule(sql, "join-existence", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        String sql = select + branches + " WHERE c.id>0 AND o.status='paid' AND n.tag='X'";
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertEquals(2, result.optimized().sql().split("EXISTS").length - 1);
        assertFalse(result.optimized().sql().contains("DISTINCT"));
        preservesBagsAndOutputNamesOnPostgres(sql);
        keepsObservableSources(select + branches + " WHERE n.tag='X' OR o.status='new'");
        keepsObservableSources(select + branches + " WHERE 1/n.id>0");
        keepsObservableSources("SELECT DISTINCT o.status FROM orders o JOIN customer c ON c.id=o.customer_id "
                + "JOIN notes n ON n.id=o.id");
        keepsObservableSources("SELECT DISTINCT c.id,n.author" + chain);
    }

    @Test
    void groupedExistencePreservesHiddenKeysAndNamesakes() throws Exception {
        String from = " FROM customer c JOIN orders o ON c.id=o.customer_id";
        String grouped = "SELECT c.name" + from + " GROUP BY c.name";
        String hidden = "SELECT c.name" + from + " GROUP BY c.id";
        for (String sql : new String[]{grouped, hidden, "SELECT c.name AS label" + from + " GROUP BY 1"}) {
            reviewRule(sql, "join-existence", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        var sameName = new Analyzer().analyze(grouped, PostgresSchema.load(connection, grouped)).optimized();
        assertTrue(sameName.sql().contains("GROUP BY") && sameName.sql().contains("EXISTS"), sameName.sql());
        var byId = new Analyzer().analyze(hidden, PostgresSchema.load(connection, hidden)).optimized();
        assertFalse(byId.sql().contains("GROUP BY"), byId.sql());
        noReviewRule(grouped + ", o.status", "join-existence");
        noReviewRule(grouped + " HAVING COUNT(*) > 1", "join-existence");
        noReviewRule(grouped.replace("c.name FROM", "c.name, COUNT(*) FROM"), "join-existence");
        noReviewRule(grouped.replace("JOIN orders", "LEFT JOIN orders"), "join-existence");
    }

    @Test
    void movesOnlyTotalLiteralFiltersInsideTheExistenceCheck() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("ALTER TABLE orders ADD COLUMN day_paid date DEFAULT '2024-02-29'");
        }
        String from = "SELECT c.name FROM customer c JOIN orders o ON c.id=o.customer_id WHERE ";
        for (String p : java.util.List.of("o.status IN ('paid', 'new')", "o.id BETWEEN 1 AND 3", "o.customer_id = '01'",
                "o.day_paid BETWEEN '2024-02-28' AND '2024-02-29'", "o.day_paid > '2023-02-28'")) {
            String sql = from + p + " GROUP BY c.name";
            reviewRule(sql, "join-existence", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        noReviewRule(from + "o.day_paid = '2023-02-29' GROUP BY c.name", "join-existence");
        noReviewRule(from + "o.id IN (1, 100 / o.customer_id) GROUP BY c.name", "join-existence");
    }

    @Test
    void warnsBeforeAnUnindexedSemijoinCanScanAnEntireFilteredBranch() throws Exception {
        String query = "SELECT DISTINCT c.name FROM customer c JOIN orders o ON o.customer_id=c.id "
                + "JOIN items i ON i.order_id=o.id";
        String filtered = query + " WHERE c.name='Alice'";
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE items(order_id int);
                    INSERT INTO items SELECT i%5 FROM generate_series(1,12000) g(i);
                    ANALYZE items;
                    """);
            var cost = reviewRule(filtered, "join-existence", Analyzer.Category.COST);
            assertSameResult(filtered, cost.alternativeSql());
            assertFalse(new Analyzer().analyze(filtered, PostgresSchema.load(connection, filtered)).optimized().changed());
            reviewRule(query, "join-existence", Analyzer.Category.EDIT);
            s.execute("CREATE INDEX item_link ON items(order_id)");
            reviewRule(filtered, "join-existence", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(filtered);
        }
    }

    @Test
    void countsDistinctValuesAfterCheckingExistenceOnTheMultiplyingSide() throws Exception {
        String from = " FROM customer c JOIN orders o ON c.id=o.customer_id";
        String keys = "SELECT COUNT(DISTINCT c.id)" + from;
        var noStats = reviewRule(keys, "count-existence", Analyzer.Category.COST);
        assertSameResult(keys, noStats.alternativeSql());
        try (var s = connection.createStatement()) {
            s.execute("ANALYZE customer; ANALYZE orders");
        }
        for (String sql : new String[] {
                keys, keys.replace("c.id)", "o.customer_id)"),
                "SELECT COUNT(DISTINCT c.name) AS names" + from + " WHERE o.status='paid'",
                "SELECT c.name, COUNT(DISTINCT c.id) AS n" + from + " GROUP BY c.name ORDER BY c.name",
                "SELECT count(DISTINCT c.id)" + from + " WHERE o.status='absent'"
        }) {
            reviewRule(sql, "count-existence", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        var optimized = new Analyzer().analyze(keys, PostgresSchema.load(connection, keys)).optimized().sql();
        assertTrue(optimized.contains("EXISTS") && !optimized.contains("DISTINCT"), optimized);
        String filtered = keys + " WHERE c.name='Alice'";
        var point = reviewRule(filtered, "count-existence", Analyzer.Category.COST);
        assertSameResult(filtered, point.alternativeSql());
        try (var s = connection.createStatement()) {
            s.execute("CREATE INDEX ON orders(customer_id)");
        }
        reviewRule(filtered, "count-existence", Analyzer.Category.EDIT);
        for (String sql : new String[] {
                keys.replace("DISTINCT ", ""), keys.replace(" JOIN", " LEFT JOIN"),
                keys.replace(") FROM", "), COUNT(*) FROM"), keys + " WHERE 1/o.id>0",
                keys.replace(") FROM", ") FILTER (WHERE o.id>1) FROM"),
                "SELECT COUNT(DISTINCT c.name)" + from + " GROUP BY o.status"
        }) {
            noReviewRule(sql, "count-existence");
        }
    }

    @Test
    void removesOnlyEqualitiesProvedBySurvivingMandatoryEdges() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE link(parent bigint, other integer, label text);
                    INSERT INTO link VALUES (1,1,'X'),(1,1,'X'),(2,1,'Y'),(3,NULL,'X'),(NULL,NULL,'Z')
                    """);
        }
        String from = " FROM customer c, orders o, link f WHERE ";
        String chain = "c.id=o.customer_id AND o.customer_id=f.parent";
        String query = "SELECT c.id, o.id AS oid, f.label" + from + chain;
        String triangle = query + " AND f.parent=c.id";
        var edit = reviewRule(triangle, "transitive-equality", Analyzer.Category.EDIT);
        assertTrue(edit.explanation().contains("o.customer_id"), edit.explanation());
        preservesBagsAndOutputNamesOnPostgres(triangle);
        var simplified = new Analyzer().analyze(triangle, PostgresSchema.load(connection, triangle)).optimized().sql();
        noReviewRule(simplified, "transitive-equality");
        assertFalse(simplified.contains("f.parent = c.id"), simplified);
        preservesBagsAndOutputNamesOnPostgres("SELECT min(c.name),max(f.label)" + from + chain + " AND c.id=f.parent");
        preservesBagsAndOutputNamesOnPostgres("SELECT c.id, o.status FROM customer c JOIN orders o ON c.id=o.customer_id "
                + "JOIN link f ON o.customer_id=f.parent WHERE c.id=f.parent AND f.label='X'");
        keepsObservableSources(query);
        keepsObservableSources(query + " AND f.other=f.other");
        keepsObservableSources(query + " AND (c.id=f.parent OR f.label='X')");
        keepsObservableSources(query.replace(" AND ", " OR ") + " AND c.id=f.parent");
        keepsObservableSources(query + " AND c.id IS NOT DISTINCT FROM f.other");
        keepsObservableSources(triangle + " AND 1/f.other>0");
        keepsObservableSources(triangle + " LIMIT 1");
        keepsObservableSources(triangle + " /* retain */");
        noReviewRule("SELECT c.id FROM customer c LEFT JOIN orders o ON c.id=o.customer_id "
                + "LEFT JOIN link f ON o.customer_id=f.parent WHERE c.id=f.parent", "transitive-equality");
    }

    @Test
    void tracksRawTextThroughAnOuterJoinAndKeepsComputedTextOpaque() throws Exception {
        String link = " FROM orders o LEFT JOIN customer c ON c.id=o.customer_id";
        String test = "SELECT name FROM customer WHERE name NOT IN (SELECT DISTINCT c.name" + link + ")";
        preservesBagsAndOutputNamesOnPostgres(test);
        preservesBagsAndOutputNamesOnPostgres(test.replace("NOT IN", "IN"));
        keepsObservableSources(test.replace("DISTINCT c.name", "DISTINCT lower(c.name)"));
    }

    @Test
    void rechecksGroupedCountsAfterPruningAnUnusedKeyProjection() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE edges(parent text, child text, PRIMARY KEY(parent,child));
                    INSERT INTO edges VALUES ('A','B'),('A','C'),('B','A'),('B','C'),('C','C');
                    CREATE TEMP TABLE loose_edges(parent text, child text NOT NULL);
                    INSERT INTO loose_edges VALUES ('A','B'),('A','B'),('B','A');
                    """);
        }
        String pairs = "SELECT parent, count(child) AS n FROM (SELECT DISTINCT parent, child FROM edges "
                + "WHERE parent<>child AND parent IN (SELECT child FROM edges)) d GROUP BY parent ORDER BY parent";
        preservesBagsAndOutputNamesOnPostgres(pairs);
        preservesBagsAndOutputNamesOnPostgres(pairs.replace("SELECT parent,", "SELECT parent AS child,"));
        keepsObservableSources(pairs.replace("FROM edges", "FROM loose_edges"));
        preservesBagsAndOutputNamesOnPostgres("SELECT id, name FROM customer c LEFT JOIN orders o USING(id) "
                + "WHERE id NOT IN (SELECT DISTINCT id FROM orders WHERE status='new') GROUP BY id");
    }

    @Test
    void retainsAnIndependentGroupEditWhenTheOuterDistinctIsRequired() throws Exception {
        String sql = "SELECT DISTINCT c.name FROM customer c RIGHT JOIN orders o ON o.customer_id=c.id "
                + "GROUP BY c.id, c.name";
        assertAggregate(sql, "group-primary-key", sql.replace("GROUP BY c.id, c.name", "GROUP BY c.id"));
        preservesBagsAndOutputNamesOnPostgres(sql);
    }

    @Test
    void propagatesIntegerBoundsToBothSidesOfAnExistenceJoin() throws Exception {
        String from = "SELECT DISTINCT c.id FROM customer c JOIN orders o ON o.customer_id=c.id WHERE ";
        for (String predicate : new String[] {
                "c.id BETWEEN 1 AND 3", "o.customer_id BETWEEN 1 AND 3", "c.id>1 AND o.status='paid'",
                "o.customer_id<=2 AND o.status IS NOT NULL", "c.id>=1 AND c.id<4"
        }) {
            String sql = from + predicate;
            var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
            String edited = result.optimized().sql();
            int split = edited.indexOf("EXISTS");
            assertTrue(split > 0, edited);
            assertTrue(edited.substring(0, split).contains("WHERE c.id"), edited);
            assertTrue(edited.substring(split).contains("AND o.customer_id "), edited);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        for (String pred : new String[] {"c.id>1 OR o.status='paid'", "o.id BETWEEN 1 AND 3"}) {
            String sql = from + pred;
            String edited = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql)).optimized().sql();
            assertTrue(edited.contains("WHERE EXISTS"), edited);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
    }

    @Test
    void movesConditionalAggregatesToFilterWithoutLosingNullsOrEmptyGroups() throws Exception {
        String from = " FROM orders o GROUP BY o.customer_id ORDER BY o.customer_id";
        String grouped = "SELECT o.customer_id, SUM(CASE WHEN o.status='paid' THEN 1 ELSE 0 END) AS n" + from;
        reviewRule(grouped, "conditional-count", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(grouped);
        for (String sql : new String[] {
                "SELECT o.customer_id, COUNT(CASE WHEN o.status='paid' THEN 1 END)" + from,
                "SELECT CAST(COUNT(CASE WHEN status='paid' THEN 1 END) AS REAL) "
                        + "/ NULLIF(COUNT(CASE WHEN status='held' THEN 1 END),0) FROM orders",
                "SELECT CAST(COUNT(DISTINCT CASE WHEN customer_id>1 THEN status END) AS int) FROM orders",
                "SELECT COUNT(CASE WHEN status='paid' THEN customer_id ELSE NULL END) FROM orders",
                "SELECT COUNT(DISTINCT CASE WHEN status='paid' THEN customer_id END) FROM orders",
                "SELECT AVG(CASE WHEN status='held' THEN id END) FROM orders WHERE id<0",
                "SELECT MIN(CASE WHEN customer_id IS NULL THEN id END), "
                        + "MAX(CASE WHEN status='new' THEN id END) FROM orders",
                "SELECT SUM(CASE WHEN status='held' THEN id END) FROM orders"
        }) {
            reviewRule(sql, "conditional-filter", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        String global = "SELECT SUM(CASE WHEN status='paid' THEN 1 ELSE 0 END) FROM orders WHERE id<0";
        keepsObservableSources(global);
        keepsObservableSources(grouped.replace("ELSE 0", "ELSE 2"));
        keepsObservableSources(grouped.replace("SUM(CASE", "SUM(DISTINCT CASE"));
        keepsObservableSources(grouped.replace("o.status='paid'", "1/o.id>0"));
        String both = "SELECT COUNT(CASE WHEN status='paid' THEN 1 ELSE 0 END) FROM orders";
        reviewRule(both, "count-case-both", Analyzer.Category.FINDING);
        String division = "SELECT CAST(COUNT(CASE WHEN status='paid' THEN 1 ELSE 0 END) AS real) / "
                + "NULLIF(COUNT(CASE WHEN status='new' THEN 1 ELSE 0 END), 0) FROM orders";
        reviewRule(division, "count-case-both", Analyzer.Category.FINDING);
        noReviewRule(division.replace("ELSE 0", "ELSE NULL"), "count-case-both");
        noReviewRule(both.replace("ELSE 0", "ELSE NULL"), "count-case-both");
        noReviewRule(both.replace("COUNT(", "COUNT(DISTINCT "), "count-case-both");
    }

    @Test
    void sharesClosedScalarAggregatesDespiteDifferentFiltersAndKeepsEmptyInputs() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE fees (client integer, units int, amount numeric(12,2));
                    INSERT INTO fees VALUES (1,1,1.00),(1,3,3.00),(1,NULL,NULL),(2,11,11.00),(2,NULL,NULL);
                    ANALYZE fees;
                    """);
        }
        String low = "SELECT COUNT(*) FROM fees WHERE units BETWEEN 1 AND 3";
        String high = "SELECT AVG(amount) FROM fees WHERE units>3";
        String choose = "SELECT CASE WHEN (" + low + ")>=2 THEN (" + high + ") ELSE "
                + "(SELECT AVG(amount) FROM fees WHERE units<=3) END AS average";
        String pair = "SELECT (" + low + ") AS n, (" + high + ") AS v";
        String product = "SELECT * FROM (SELECT COUNT(*) AS n FROM fees WHERE units<=3) a, "
                + "(SELECT AVG(amount) AS v, COUNT(DISTINCT amount) AS k FROM fees WHERE units>3) b LIMIT 1";
        String ratio = product.replace("SELECT *", "SELECT CASE WHEN b.k=0 THEN NULL "
                + "ELSE CAST(a.n AS numeric(12,2))/b.k END AS ratio").replace("LIMIT 1", "ORDER BY ratio LIMIT 1");
        for (String sql : new String[] {pair, choose, choose + " FROM customer c WHERE c.id=1",
                choose + " FROM customer c WHERE c.id<0", product, ratio}) {
            reviewRule(sql, "shared-aggregate-scan", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
            var edit = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql)).optimized();
            assertEquals(1, edit.sql().toLowerCase().split("from fees").length-1, edit.sql());
        }
        for (String sql : new String[] {
                pair.replace("units>3", "1/units>3"), pair.replace("AVG(amount)", "AVG(amount/units)"),
                choose.replace("units>3", "client=c.id") + " FROM customer c",
                pair.replace("units>3", "units>3 GROUP BY client"), product.replace("LIMIT 1", "LIMIT 0"),
                product.replace("SELECT *", "SELECT a.n / b.k AS ratio"),
                ratio.replace("ORDER BY ratio", "WHERE a.n=1 ORDER BY ratio"),
                ratio.replace("a.n AS", "a.n + (SELECT COUNT(*) FROM orders) AS"),
                pair.replace("AVG(amount)", "random()"), pair.replace("AVG(amount)", "SUM(DISTINCT amount)")
        }) {
            noReviewRule(sql, "shared-aggregate-scan");
        }
        try (var s = connection.createStatement()) {
            s.execute("DELETE FROM fees");
        }
        for (String sql : new String[] {pair, choose, product, ratio}) {
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
    }

    @Test
    void sharesCountsWithoutChangingOutputCastsOrHidingOverflow() throws Exception {
        String low = "SELECT COUNT(*)::smallint AS first_n FROM bins a WHERE a.qty <= 3";
        String high = "SELECT CAST(COUNT(*) AS integer) AS second_n FROM bins b WHERE b.qty >= 3";
        String pair = "SELECT * FROM (" + low + ") x, (" + high + ") y";
        try (var s = connection.createStatement()) {
            s.execute("CREATE TEMP TABLE bins (qty integer)");
            var edit = new Analyzer().analyze(pair, PostgresSchema.load(connection, pair)).optimized();
            assertTrue(edit.changed(), edit.sql());
            assertEquals(1, edit.tree().tableReads());
            assertSameResult(pair, edit.sql());
            s.execute("INSERT INTO bins VALUES (NULL), (4); INSERT INTO bins SELECT 3 FROM generate_series(1,32767)");
            assertSameResult(pair, edit.sql());
            try (var q = connection.prepareStatement(edit.sql())) {
                assertEquals(java.sql.Types.SMALLINT, q.getMetaData().getColumnType(1));
                assertEquals(java.sql.Types.INTEGER, q.getMetaData().getColumnType(2));
            }
            s.execute("INSERT INTO bins VALUES (2)");
            for (String sql : new String[]{pair, edit.sql()}) {
                var sp = connection.setSavepoint();
                assertEquals("22003", assertThrows(java.sql.SQLException.class, () -> s.executeQuery(sql)).getSQLState());
                connection.rollback(sp);
            }
        }
        noReviewRule(pair.replace("SELECT *", "SELECT y.second_n"), "shared-aggregate-scan");
        noReviewRule(pair.replace("::smallint", "::numeric(2)"), "shared-aggregate-scan");
        noReviewRule(pair + " LIMIT 0", "shared-aggregate-scan");
    }

    @Test
    void sharesAnAggregateInsideAChainOfWholeRowReaders() throws Exception {
        String measures = "SELECT * FROM (SELECT count(*) AS first_n FROM orders WHERE customer_id = 1) a, "
                + "(SELECT count(*) AS second_n FROM orders WHERE customer_id = 2) b";
        String wrapper = "WITH metrics AS MATERIALIZED (SELECT q.* FROM (" + measures + ") q) "
                + "SELECT * FROM metrics";
        String scalar = "SELECT (SELECT count(*) FROM orders WHERE customer_id = 1) AS one, "
                + "(SELECT count(*) FROM orders WHERE customer_id = 3) AS three";
        for (String query : new String[]{wrapper, "SELECT page.* FROM (" + measures + ") page",
                "WITH outer_q AS NOT MATERIALIZED (" + wrapper + ") SELECT o.* FROM outer_q o",
                "WITH counts AS (" + scalar + ") SELECT * FROM counts"}) {
            var edit = new Analyzer().analyze(query, PostgresSchema.load(connection, query)).optimized();
            assertTrue(edit.changed(), query);
            assertEquals(1, edit.tree().tableReads(), edit.sql());
            if (query.contains("AS MATERIALIZED")) {
                assertTrue(edit.sql().contains("AS MATERIALIZED"), edit.sql());
            }
            assertSameResult(query, edit.sql());
        }
        noReviewRule(wrapper.replace("SELECT * FROM metrics", "SELECT first_n FROM metrics"), "shared-aggregate-scan");
        noReviewRule(wrapper.replace("SELECT * FROM metrics", "SELECT * FROM metrics LIMIT 0"), "shared-aggregate-scan");
        noReviewRule(wrapper.replace("WITH metrics", "WITH extra AS (SELECT 1), metrics"), "shared-aggregate-scan");
    }

    @Test
    void sharesAliasRenamedScansWhileExcludingRowsOutsideAllBuckets() throws Exception {
        String low = "SELECT count(*) FROM orders a WHERE a.id BETWEEN 1 AND 2";
        String high = "SELECT count(*) FROM orders b WHERE b.id BETWEEN 4 AND 8";
        String expression = "SELECT (" + low + ") - (" + high + ") AS delta";
        var indexed = reviewRule(expression, "shared-aggregate-scan", Analyzer.Category.COST);
        assertSameResult(expression, indexed.alternativeSql());
        assertTrue(indexed.alternativeSql().contains(" OR "), indexed.alternativeSql());
        String broad = expression.replace("a.id", "a.customer_id").replace("b.id", "b.customer_id")
                .replace("4 AND 8", "3 AND 8");
        var result = new Analyzer().analyze(broad, PostgresSchema.load(connection, broad));
        assertTrue(result.optimized().sql().contains("BETWEEN 1 AND 8"), result.optimized().sql());
        preservesBagsAndOutputNamesOnPostgres(broad);
        String different = expression.replace("orders b", "customer b");
        noReviewRule(different, "shared-aggregate-scan");
        String correlated = "SELECT (SELECT COUNT(*) FROM orders a WHERE a.customer_id=c.id) AS n, "
                + "(SELECT COUNT(*) FROM orders b WHERE b.customer_id=3) AS m FROM customer c";
        noReviewRule(correlated, "shared-aggregate-scan");
    }

    @Test
    void sharesExpensiveFiltersOnlyAcrossDisjointAggregateDomains() throws Exception {
        String low = "SELECT count(*) AS n1, count(DISTINCT id) AS d1 FROM orders "
                + "WHERE customer_id BETWEEN 1 AND 2 AND (status='paid' OR status='pending')";
        String high = "SELECT count(*) AS n2, count(DISTINCT id) AS d2 FROM orders "
                + "WHERE customer_id BETWEEN 3 AND 5 AND (status='new' OR status IS NULL)";
        String sql = "SELECT * FROM (" + low + ") lo, (" + high + ") hi";
        String overlap = sql.replace("BETWEEN 3 AND 5", "BETWEEN 2 AND 5");
        for (String query : new String[] { sql, overlap }) {
            preservesBagsAndOutputNamesOnPostgres(query);
            var edit = new Analyzer().analyze(query, PostgresSchema.load(connection, query)).optimized();
            assertEquals(query.equals(sql), edit.sql().contains("CASE"), edit.sql());
        }
        String indexed = sql.replace("status='pending'", "id=1");
        var preview = reviewRule(indexed, "shared-aggregate-scan", Analyzer.Category.COST);
        assertSameResult(indexed, preview.alternativeSql());
        try (var s = connection.createStatement()) {
            s.execute("INSERT INTO orders SELECT i, i%6, 'paid' FROM generate_series(10,12000) g(i)");
            s.execute("ANALYZE orders");
        }
        reviewRule(sql, "shared-aggregate-scan", Analyzer.Category.EDIT);
        var expensive = reviewRule(overlap, "shared-aggregate-scan", Analyzer.Category.COST);
        assertSameResult(overlap, expensive.alternativeSql());
    }

    @Test
    void sharesClosedCutoffsInWhereWhileKeepingTheOuterScan() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE activity(id int PRIMARY KEY, category int, amount double precision);
                    INSERT INTO activity VALUES (1,NULL,0),(2,3,'-0'),(3,3,'NaN'),(4,4,NULL),(5,5,11);
                    """);
        }
        String scope = " FROM activity a WHERE a.category=(SELECT max(category) FROM activity) "
                + "OR a.category=(SELECT min(x.category) FROM activity x)";
        for (String sql : new String[] {"SELECT a.id" + scope, "SELECT COUNT(*) AS n" + scope,
                "SELECT a.id" + scope.replace("category", "amount")}) {
            reviewRule(sql, "shared-aggregate-scan", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        noReviewRule("SELECT a.id" + scope + " LIMIT 1", "shared-aggregate-scan");
        noReviewRule("SELECT a.id" + scope.replace("FROM activity x", "FROM activity x WHERE x.id=a.id"),
                "shared-aggregate-scan");
        noReviewRule("SELECT a.id" + scope.replace("max(category)", "max(1/category)"), "shared-aggregate-scan");
        noReviewRule("SELECT *" + scope, "shared-aggregate-scan");
        String indexedCutoff = "SELECT a.id FROM activity a WHERE a.id=(SELECT max(id) FROM activity WHERE category>1) "
                + "OR a.id=(SELECT min(x.id) FROM activity x WHERE x.category>2)";
        var preview = reviewRule(indexedCutoff, "shared-aggregate-scan", Analyzer.Category.COST);
        assertSameResult(indexedCutoff, preview.alternativeSql());
        try (var s = connection.createStatement()) {
            s.execute("DELETE FROM activity");
        }
        preservesBagsAndOutputNamesOnPostgres("SELECT COUNT(*) AS n" + scope);
    }

    @Test
    void checksTopLevelCountWithoutBorrowingFactsFromASublink() throws Exception {
        String filter = " FROM orders o WHERE o.id IN (SELECT o.id FROM orders o "
                + "WHERE o.customer_id IS NOT NULL GROUP BY o.id HAVING count(o.customer_id)>0)";
        for (String expr : new String[]{"COUNT(o.id)", "COUNT(DISTINCT o.id)"}) {
            String sql = "SELECT " + expr + filter;
            var edit = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql)).optimized();
            assertTrue(edit.changed(), sql);
            assertTrue(edit.sql().endsWith(filter + ";"), edit.sql());
            assertSameResult(sql, edit.sql());
        }
        noReviewRule("SELECT COUNT(o.customer_id)" + filter, "count-rows");
        noReviewRule("SELECT COUNT(o.customer_id) FROM orders o WHERE EXISTS "
                + "(SELECT 1 FROM customer c WHERE c.name IS NOT NULL)", "count-rows");
    }

    @Test
    void preservesAnEmptyDenominatorWhenCountingConditionalShares() throws Exception {
        String expression = "SUM(CASE WHEN status='paid' THEN 1 ELSE 0 END)";
        for (String value : new String[] {expression, "CAST(" + expression + " AS REAL) * 100",
                "100.0 * " + expression, "CAST(" + expression + " AS numeric)"}) {
            String sql = "SELECT " + value + " / COUNT(*) FROM orders";
            reviewRule(sql, "conditional-share", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
            preservesBagsAndOutputNamesOnPostgres(sql + " WHERE id<0");
            preservesBagsAndOutputNamesOnPostgres(sql + " WHERE status='new'");
        }
        String base = "SELECT " + expression + " / ";
        noReviewRule(base + "COUNT(customer_id) FROM orders", "conditional-share");
        noReviewRule(base + "COUNT(*) FILTER (WHERE id<0) FROM orders", "conditional-share");
        noReviewRule(base.replace("ELSE 0", "ELSE NULL") + "COUNT(*) FROM orders", "conditional-share");
        noReviewRule(base.replace("status='paid'", "1/id>0") + "COUNT(*) FROM orders", "conditional-share");
    }

    @Test
    void preservesAnEmptyOrZeroConditionalDenominator() throws Exception {
        String low = "SUM(CASE WHEN status='paid' THEN 1 ELSE 0 END)";
        String high = "SUM(CASE WHEN status='new' THEN 1 ELSE 0 END)";
        String ratio = "SELECT CAST(" + low + " AS REAL) * 100 / " + high + " FROM orders";
        reviewRule(ratio, "conditional-ratio", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(ratio + " WHERE id<0");
        preservesBagsAndOutputNamesOnPostgres(ratio.replace("status='new'", "status IS NOT NULL"));
        var edit = new Analyzer().analyze(ratio, PostgresSchema.load(connection, ratio)).optimized();
        assertTrue(edit.sql().contains("FILTER") && !edit.sql().contains("NULLIF"), edit.sql());
        for (String text : new String[] {ratio, edit.sql()}) {
            var before = connection.setSavepoint();
            try (var s = connection.createStatement()) {
                var failure = assertThrows(java.sql.SQLException.class,
                        () -> s.execute(text.replace("'new'", "'missing'")));
                assertEquals("22012", failure.getSQLState());
            } finally {
                connection.rollback(before);
            }
        }
        noReviewRule(ratio.replace(high, "COALESCE(" + high + ",0)"), "conditional-ratio");
        noReviewRule(ratio.replace("status='paid'", "1/id>0"), "conditional-ratio");
        noReviewRule(ratio.replace(high, "COUNT(customer_id)"), "conditional-ratio");
    }

    @Test
    void distinguishesStatisticsFromProofForCountsWithRepeatedValues() throws Exception {
        String text = "SELECT COUNT(DISTINCT n.label) AS labels FROM notes n";
        String number = "SELECT COUNT(DISTINCT bucket) FROM notes";
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE notes (id int, bucket int, label text);
                    INSERT INTO notes SELECT i, CASE WHEN i%7<>0 THEN i%11 END,
                          CASE WHEN i%5<>0 THEN 'tag-' || (i%43)::text END FROM generate_series(1,20000) t(i);
                    SET LOCAL work_mem='16MB';
                    """);
            keepsObservableSources(text);
            s.execute("ANALYZE notes");
            reviewRule(text, "count-distinct-values", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(text);
            keepsObservableSources(text + " WHERE n.id=1");
            keepsObservableSources(number);
            keepsObservableSources("SELECT count(DISTINCT id) FROM notes");
            s.execute("SET LOCAL work_mem='64kB'");
            reviewRule(number, "count-distinct-values", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(number);
            s.execute("UPDATE notes SET label=NULL");
            preservesBagsAndOutputNamesOnPostgres(text); // Same query and stale estimate, now all NULL.
            s.execute("CREATE INDEX ON notes (label)");
            keepsObservableSources(text);
        }
    }

    @Test
    void conditionalFiltersKeepBoundNamesInsideRatiosAndCharComparisons() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE activity(id int, mode char(7), registered timestamp, amount int);
                    INSERT INTO activity VALUES (1,'mail','2024-06-01',1),(2,'mail ','2024-06-03',1),
                            (3,'store','2024-06-02',NULL),(4,NULL,NULL,3);
                    """);
        }
        String flags = "SELECT mode, SUM(CASE WHEN mode='mail' OR mode='web' THEN 1 ELSE 0 END) AS n "
                + "FROM activity GROUP BY mode ORDER BY mode";
        String ratio = "SELECT CAST(COUNT(CASE WHEN amount>1 THEN 1 END) AS FLOAT) / "
                + "NULLIF(COUNT(CASE WHEN amount<2 THEN 1 END),0) AS ratio FROM activity";
        String days = "SELECT date_trunc('week',registered) AS bucket, "
                + "COUNT(CASE WHEN extract(dow FROM registered) IN (0,6) THEN 1 END) AS n "
                + "FROM activity GROUP BY 1";
        for (String sql : new String[] {flags, ratio, days}) {
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        keepsObservableSources(flags.replace("GROUP BY mode ORDER BY mode", "GROUP BY ROLLUP(mode)"));
    }

    @Test
    void carriesOnlyMandatoryRangesThroughAnUnmodifiedCteColumn() throws Exception {
        String base = "WITH picked AS (SELECT o.id, o.customer_id::integer AS buyer, o.status AS label "
                + "FROM orders o WHERE o.customer_id >= 1 AND o.customer_id < 4) ";
        for (String sql : new String[] {
                base + "SELECT id FROM picked WHERE buyer>0",
                base + "SELECT id FROM picked WHERE buyer::integer BETWEEN 1 AND 3 ORDER BY id",
                base + "SELECT p.id,c.name FROM picked p JOIN customer c ON p.buyer=c.id "
                        + "WHERE p.buyer<=7 AND c.name='Alice'",
                base + "SELECT label::text, COUNT(*) AS n FROM picked WHERE buyer<=3 "
                        + "GROUP BY label::text ORDER BY label::text"
        }) {
            var edit = reviewRule(sql, "cte-implied-filter", Analyzer.Category.EDIT);
            assertTrue(edit.explanation().contains("[1, 3]"));
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        for (String sql : new String[] {
                base + "SELECT id FROM picked WHERE buyer>1",
                base + "SELECT id FROM picked WHERE buyer<3",
                base + "SELECT id FROM picked WHERE buyer>1 OR label IS NULL",
                base + "SELECT c.id FROM customer c LEFT JOIN picked p ON p.buyer=c.id WHERE p.buyer>=1",
                base.replace(" AND ", " OR ") + "SELECT id FROM picked WHERE buyer>0",
                base.replace("o.customer_id::integer", "o.customer_id+1") + "SELECT id FROM picked WHERE buyer<=3",
                base + "SELECT id FROM picked WHERE buyer<=3 ORDER BY label",
                base + "SELECT id FROM picked WHERE buyer<=3 LIMIT 1"
        }) {
            noReviewRule(sql, "cte-implied-filter");
        }
    }

    @Test
    void keepsIndependentProjectionProofWhenTheRangeEditWouldChangeATiedPlan() throws Exception {
        String sql = "WITH names AS (WITH src AS (SELECT id,name FROM customer) SELECT id,name FROM src), "
                + "sales AS (SELECT id,customer_id FROM orders WHERE id>0) "
                + "SELECT n.id FROM names n JOIN sales s ON s.customer_id=n.id WHERE s.id>=1 ORDER BY n.name";
        reviewRule(sql, "projection-cte", Analyzer.Category.EDIT);
        noReviewRule(sql, "cte-implied-filter");
        preservesBagsAndOutputNamesOnPostgres(sql);
        keepsObservableSources("WITH sales AS (SELECT id FROM orders WHERE id>0) "
                + "SELECT id,random() AS r FROM sales WHERE id>=1");
    }

    @Test
    void pageProofChecksLiteralArithmeticAndSubstringBounds() throws Exception {
        String base = "SELECT DISTINCT id FROM orders WHERE %s ORDER BY id LIMIT 2";
        for (String p : new String[] {"id<2+3", "id BETWEEN 1 AND 4-2", "id>2*1",
                "substring(status,1,2)='pa'", "substr(status,1,0)=''"}) {
            preservesBagsAndOutputNamesOnPostgres(base.formatted(p));
        }
        for (String p : new String[] {"id<2147483647+1", "id<65536*65536", "id<id+1",
                "substring(status,1,-1)='p'", "substring(status,1,id)='p'"}) {
            keepsObservableSources(base.formatted(p));
        }
        keepsObservableSources("SELECT DISTINCT id, name FROM customer WHERE id<2+2 ORDER BY name LIMIT 1");
    }

    @Test
    void intersectionUsesARealRowFromEachGroupAndKeepsPrefixCollisions() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    INSERT INTO customer VALUES (5,'Alma'),(6,'Alan'),(7,'Alba');
                    INSERT INTO orders VALUES (6,5,'paid'),(7,5,'new'),(8,6,NULL),(9,7,'new');
                    """);
        }
        String keys = "SELECT substr(name,1,1) AS initial FROM customer WHERE substr(name,1,1) IN ('A','Q') "
                + "INTERSECT SELECT key FROM (SELECT substr(c.name,1,1) AS key, count(*) AS n "
                + "FROM customer c, orders o WHERE c.id=o.customer_id GROUP BY c.name HAVING count(*)>1) g";
        String outer = "SELECT initial FROM (" + keys + ") hits ORDER BY initial LIMIT 3";
        for (String sql : new String[] {keys, outer, outer.replace("substr(", "substring("),
                outer.replace("substr(c.name,1,1)", "substring(c.name FROM 1 FOR 1)"),
                "WITH active AS (" + keys + ") SELECT initial FROM active"}) {
            reviewRule(sql, "intersect-subset", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        noReviewRule(keys.replace("INTERSECT", "INTERSECT ALL"), "intersect-subset");
        noReviewRule(keys.replace("substr(c.name,1,1)", "substr(c.name,1,2)"), "intersect-subset");
        noReviewRule(keys.replace("IN ('A','Q')", "IN ('A','Q') AND id=4"), "intersect-subset");
        noReviewRule(keys.replace("GROUP BY c.name", "GROUP BY ROLLUP(c.name)"), "intersect-subset");
        noReviewRule(keys.replace("substr(c.name,1,1)", "substr(o.status,1,1)")
                .replace("GROUP BY c.name", "GROUP BY o.status"), "intersect-subset");
    }

    @Test
    void retainsMandatorySubtractionIncludingItsOverflow() throws Exception {
        String sql = "SELECT substr(status,1,1) AS bucket, "
                + "SUM(CASE WHEN id-customer_id>0::int AND id-customer_id<=3::int THEN 1 ELSE 0 END) AS n "
                + "FROM orders GROUP BY substr(status,1,1) ORDER BY bucket LIMIT ALL";
        reviewRule(sql, "conditional-count", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(sql);
        keepsObservableSources(sql.replace("LIMIT ALL", "LIMIT 2"));
        keepsObservableSources(sql.replace("id-customer_id<=3", "customer_id-id<=3"));
        try (var s = connection.createStatement()) {
            s.execute("INSERT INTO orders VALUES (2147483647,-1,'overflow')");
            var rewritten = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql)).optimized().sql();
            for (String q : new String[] {sql, rewritten}) {
                var savepoint = connection.setSavepoint();
                try {
                    var failure = assertThrows(java.sql.SQLException.class, () -> s.executeQuery(q));
                    assertEquals("22003", failure.getSQLState());
                } finally {
                    connection.rollback(savepoint);
                }
            }
        }
    }

    @Test
    void recomputesProofsAfterEachRemovedParentOnTheSameCatalog() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE region(k int PRIMARY KEY);
                    CREATE TEMP TABLE area(k int PRIMARY KEY);
                    CREATE TEMP TABLE sale(k int, r int REFERENCES region, a int REFERENCES area);
                    INSERT INTO region VALUES (1),(2);
                    INSERT INTO area VALUES (1);
                    INSERT INTO sale VALUES (1,1,1),(1,1,1),(2,2,NULL),(3,NULL,1),(4,NULL,NULL);
                    """);
        }
        String query = "SELECT s.k FROM sale s JOIN region r ON s.r=r.k JOIN area a ON a.k=s.a";
        var analyzer = new Analyzer();
        var schema = PostgresSchema.load(connection, query);
        var result = analyzer.analyze(query, schema);
        assertNotNull(result.firstStep());
        assertEquals(3, result.tree().tableReads());
        assertEquals(2, result.firstStep().tree().tableReads());
        assertEquals(1, result.optimized().tree().tableReads());
        assertSameResult(query, result.firstStep().sql());
        assertSameResult(query, result.optimized().sql());
        var continued = analyzer.analyze(result.firstStep().sql(), schema);
        assertEquals(result.firstStep().plan(), continued.plan());
        assertEquals(result.optimized().sql(), continued.optimized().sql());
        assertFalse(analyzer.analyze(result.optimized().sql(), schema).optimized().changed());
    }

    @Test
    void flattensSingleUseJoinProjectionsOnlyWithTheSameBindings() throws Exception {
        String base = "WITH buyers AS (SELECT id,name FROM customer), "
                + "sales AS (SELECT customer_id,status FROM orders) "
                + "SELECT buyers.id, s.status FROM buyers JOIN sales s ON buyers.id=s.customer_id";
        for (String sql : new String[] {base, base + " ORDER BY buyers.id, s.status LIMIT 2",
                base.replace("SELECT buyers.id, s.status", "SELECT buyers.id, 12/buyers.id AS ratio, s.status")
                        + " ORDER BY buyers.id, s.status LIMIT 3"}) {
            reviewRule(sql, "projection-join", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        noReviewRule(base.replace("buyers.id, s.status", "id, s.status"), "projection-join");
        noReviewRule(base.replace("buyers.id, s.status", "*"), "projection-join");
        noReviewRule(base.replace("buyers AS (", "buyers AS MATERIALIZED (")
                .replace("sales AS (", "sales AS NOT MATERIALIZED ("), "projection-join");
        noReviewRule("WITH a AS (SELECT id,name FROM customer) "
                + "SELECT x.id FROM a x JOIN a y ON x.id=y.id", "projection-join");
        noReviewRule("WITH a AS (SELECT customer_id AS ref FROM orders) "
                + "SELECT c.id FROM a JOIN customer c ON a.ref=c.id", "projection-join");
    }

    @Test
    void doesNotRemoveABarrierBeforeAPartialJoinFilterEvenWithoutLimit() throws Exception {
        String base = "WITH x AS (SELECT DISTINCT id, name FROM customer), "
                + "y AS (SELECT customer_id, status FROM orders WHERE id<0) "
                + "SELECT x.id, y.status FROM x JOIN y ON x.id=y.customer_id WHERE ";
        try (var s = connection.createStatement()) {
            s.execute("INSERT INTO customer VALUES (0,'Zero')");
        }
        for (String term : new String[] {"1/x.id>2", "x.id+1>0", "x.id::smallint<2"}) {
            keepsObservableSources(base + term);
            var report = new Analyzer().analyze(base + term, PostgresSchema.load(connection, base + term));
            assertTrue(report.rules().stream().anyMatch(r -> r.ruleId().equals("partial-predicate")
                    && r.status() == Analyzer.Status.UNSUPPORTED));
            assertFalse(report.rules().stream().anyMatch(r -> r.ruleId().equals("redundant-distinct")
                    && r.status() == Analyzer.Status.FOUND));
        }
        preservesBagsAndOutputNamesOnPostgres(base + "x.id>2");
    }

    @Test
    void nestedMembershipKeepsItsOwnProofWhenAnOuterFilterRejectsNulls() throws Exception {
        String query = "SELECT c.id,c.name FROM customer c LEFT JOIN orders o ON c.id=o.customer_id "
                + "WHERE o.id IS NOT NULL AND c.id NOT IN (SELECT DISTINCT customer_id FROM orders WHERE status='lost') "
                + "GROUP BY c.id,c.name";
        var result = new Analyzer().analyze(query, PostgresSchema.load(connection, query));
        assertNotNull(result.sourceMatch());
        assertEquals(query.replace("DISTINCT ", "") + ";", result.optimized().sql());
        assertSameResult(query, result.optimized().sql());
        String inner = "SELECT x.id FROM (SELECT DISTINCT id FROM customer) x WHERE ";
        keepsObservableSources(inner + "x.id=(SELECT customer_id FROM orders)");
        keepsObservableSources(inner + "x.id IN (SELECT 1/customer_id FROM orders)");
        preservesBagsAndOutputNamesOnPostgres(inner + "x.id=(SELECT COUNT(*) FROM orders)");
        preservesBagsAndOutputNamesOnPostgres(inner + "(1,x.id) IN (SELECT id,customer_id FROM orders)");
        preservesBagsAndOutputNamesOnPostgres(inner + "x.id IN (SELECT customer_id FROM orders WHERE id='1')");
        keepsObservableSources(inner + "x.id IN (SELECT customer_id FROM orders WHERE id='2147483648'::integer)");
        keepsObservableSources(inner + "x.id IN (SELECT customer_id FROM orders WHERE id='1'::integer/0)");
    }

    @Test
    void sharesOnlyIndependentIdenticallyFilteredMembershipInputs() throws Exception {
        String keys = "SELECT customer_id FROM orders WHERE status='paid'";
        String query = "WITH lookup_keys AS (SELECT id FROM customer WHERE id IN (" + keys + ")), "
                + "other AS (SELECT customer_id AS id FROM orders WHERE customer_id IN (" + keys + ")) "
                + "SELECT id FROM lookup_keys UNION ALL SELECT id FROM other ORDER BY id LIMIT 2";
        var result = new Analyzer().analyze(query, PostgresSchema.load(connection, query));
        reviewRule(query, "shared-membership", Analyzer.Category.EDIT);
        assertTrue(result.optimized().sql().contains("lookup_keys_1"));
        preservesBagsAndOutputNamesOnPostgres(query);
        noReviewRule(query.replaceFirst("paid", "new"), "shared-membership");
        String linked = query.replace("SELECT customer_id AS id FROM orders WHERE customer_id IN",
                "SELECT id FROM customer WHERE id IN");
        noReviewRule(linked.replace(keys, "SELECT customer_id FROM orders WHERE id=customer.id"), "shared-membership");
    }

    @Test
    void narrowsSharedCteOnlyAfterAccountingForAllReadersAndWholeRows() throws Exception {
        String query = "WITH q AS MATERIALIZED (SELECT id, customer_id, status FROM orders) "
                + "SELECT a.id,b.customer_id FROM q a JOIN q b ON b.id=a.id";
        for (String sql : new String[] {query, query.replace("MATERIALIZED ", "") + " ORDER BY a.id LIMIT 2"}) {
            reviewRule(sql, "narrow-shared-cte", Analyzer.Category.EDIT);
            var edit = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql)).optimized().sql();
            assertFalse(edit.contains("status"));
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        noReviewRule(query + " WHERE b.status='paid'", "narrow-shared-cte");
        noReviewRule(query.replace("a.id,b.customer_id", "a.*,b.customer_id"), "narrow-shared-cte");
        noReviewRule(query.replace("q b ON b.id", "q b(k,buyer,label) ON b.k").replace("b.customer_id", "b.buyer"),
                "narrow-shared-cte");
        noReviewRule(query.replace("SELECT id,", "SELECT DISTINCT id,"), "narrow-shared-cte");
        noReviewRule(query.replace("status FROM", "1/id AS cost FROM"), "narrow-shared-cte");
    }

    @Test
    void distinguishesScalarCardinalityFromAUniqueKeyAndMembership() throws Exception {
        String byGroup = "SELECT (SELECT count(*) FROM orders GROUP BY customer_id) AS n";
        String byJoin = "SELECT (SELECT c.name FROM customer c JOIN orders o ON o.customer_id=c.id WHERE c.id=1) AS n";
        String pattern = "SELECT id FROM customer WHERE id=(SELECT id FROM customer WHERE name LIKE 'A%')";
        String repeatedKey = "SELECT (SELECT o.customer_id FROM orders o JOIN customer c ON o.customer_id=c.id "
                + "WHERE c.name='Alice') AS v";
        String range = "SELECT (SELECT customer_id FROM orders WHERE customer_id > 0) AS v";
        for (String query : new String[] {byGroup, byJoin, pattern, repeatedKey, range}) {
            var rule = reviewRule(query, "scalar-cardinality", Analyzer.Category.RISK);
            assertTrue(rule.explanation().contains("21000"));
            assertNull(rule.alternativeSql());
            var point = connection.setSavepoint();
            try (var s = connection.createStatement()) {
                var failure = assertThrows(java.sql.SQLException.class, () -> s.executeQuery(query));
                assertEquals("21000", failure.getSQLState());
            } finally {
                connection.rollback(point);
            }
        }
        for (String query : new String[] {
                byGroup.replace("GROUP BY", "WHERE customer_id=2 GROUP BY"),
                byGroup.replace("GROUP BY customer_id", ""),
                byGroup.replace("GROUP BY customer_id", "GROUP BY customer_id ORDER BY customer_id LIMIT 1"),
                byJoin.replace("WHERE c.id=1", "WHERE o.id=1"), pattern.replace("id=(", "id IN ("),
                repeatedKey.replace("c.name='Alice'", "o.id=1"),
                repeatedKey.replace("SELECT o.customer_id", "SELECT DISTINCT o.customer_id").replace("c.name='Alice'", "c.id=1"),
                range.replace(" > 0", " > 0 AND id=1"),
                range.replace(" > 0", " > 0 ORDER BY id LIMIT 1"),
                pattern.replace("name LIKE", "id=1 AND name LIKE"),
                "SELECT c.id,(SELECT count(*) FROM orders o WHERE o.customer_id=c.id GROUP BY o.customer_id) AS n FROM customer c"
        }) {
            noReviewRule(query, "scalar-cardinality");
        }
    }

    @Test
    void showsTheCutoffRiskOnlyWhenCountCanSplitVisibleGroups() throws Exception {
        String groups = " FROM orders GROUP BY customer_id";
        String ranking = "SELECT customer_id, COUNT(*) AS n" + groups;
        for (String query : new String[]{ranking + " ORDER BY n LIMIT 1", ranking + " ORDER BY 2 DESC LIMIT 2",
                "SELECT customer_id, COUNT(*) * 100 / (SELECT count(*) FROM orders) AS share"
                        + groups + " ORDER BY COUNT(*) LIMIT 1",
                "SELECT customer_id" + groups + " ORDER BY COUNT(*) LIMIT 1"}) {
            var finding = reviewRule(query, "count-page-ties", Analyzer.Category.FINDING);
            assertNull(finding.alternativeSql());
            assertFalse(new Analyzer().analyze(query, PostgresSchema.load(connection, query)).optimized().changed());
        }
        try (var s = connection.createStatement();
             var rows = s.executeQuery(ranking + " ORDER BY n FETCH FIRST 1 ROW WITH TIES")) {
            int seen = 0;
            while (rows.next()) {
                assertEquals(1, rows.getLong(2));
                seen++;
            }
            assertEquals(3, seen);
        }
        for (String query : new String[]{ranking + " ORDER BY n, customer_id LIMIT 1",
                ranking + " ORDER BY n", ranking + " ORDER BY n LIMIT 0",
                "SELECT COUNT(*) AS n" + groups + " ORDER BY n LIMIT 1",
                "SELECT customer_id, COUNT(*) AS n FROM orders WHERE customer_id=1 GROUP BY customer_id ORDER BY n LIMIT 1",
                "SELECT customer_id" + groups + " ORDER BY max(id) LIMIT 1"}) {
            noReviewRule(query, "count-page-ties");
        }
    }

    @Test
    void preservesPostgresIdentifierCharactersAtTheStatementBoundary() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("CREATE TEMP TABLE \"customer\u2003\" (id int); "
                    + "INSERT INTO \"customer\u2003\" VALUES (1), (1); "
                    + "CREATE TEMP TABLE \"Клиенты\" (id int PRIMARY KEY); "
                    + "CREATE TEMP TABLE \"клиенты\" (id int); INSERT INTO \"клиенты\" VALUES (2),(2)");
        }
        for (String sql : new String[]{"SELECT DISTINCT id FROM customer\u2003",
                "SELECT DISTINCT id FROM customer\u2003;\n", "SELECT DISTINCT id FROM клиенты"}) {
            var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
            assertFalse(result.optimized().changed(), result.optimized().sql());
        }
        preservesBagsAndOutputNamesOnPostgres("SELECT DISTINCT id FROM Клиенты");
    }

    @Test
    void keepsDollarQuotedLiteralsInSourceEdits() throws Exception {
        String query = "SELECT DISTINCT id FROM customer WHERE name <> $Text$O'Neil; -- $1 $Text$ AND name <> $$Иван$$";
        var advice = new Analyzer().analyze(query, PostgresSchema.load(connection, query));
        assertEquals(query.replace("DISTINCT ", "") + ";", advice.optimized().sql());
        assertSameResult(query, advice.optimized().sql());
    }

    @Test
    void seesNumberedParametersAsBindsButNeverEditsTheirSql() throws Exception {
        String sql = "SELECT DISTINCT id FROM customer WHERE id = $1 AND name <> '$2' /* $3 */";
        var advice = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertEquals(sql, advice.optimized().sql());
        assertFalse(advice.optimized().changed());
        assertTrue(advice.rules().stream().anyMatch(r -> r.ruleId().equals("bind-parameters")
                && r.status() == Analyzer.Status.UNSUPPORTED));
        assertTrue(advice.plan().contains("?0"));
    }

    @Test
    void keepsJdbcMarkersForPlanningAndRejectsAnUnverifiedReplacement() throws Exception {
        String query = "SELECT DISTINCT id FROM customer WHERE id = ?";
        var result = new Analyzer().analyze(query, PostgresSchema.load(connection, query));
        assertEquals(query, result.optimized().sql());
        assertTrue(result.rules().stream().anyMatch(rule -> rule.ruleId().equals("rewrite-validation")
                && rule.explanation().contains("Правка отклонена при проверке PostgreSQL")));
        String tagged = "SELECT id FROM customer WHERE name<>'?' AND id=?\n AND name=? /* ? */";
        assertEquals(tagged, new Analyzer().analyze(tagged, PostgresSchema.load(connection, tagged)).optimized().sql());
        assertThrows(org.apache.calcite.sql.parser.SqlParseException.class,
                () -> PostgresSchema.load(connection, query + " LIMIT 2,1"));
    }

    @Test
    void keepsDivisionDetailsWithTheExistingPageBarrier() throws Exception {
        String sql = "SELECT DISTINCT id FROM orders WHERE 12 / customer_id > 0 LIMIT 1";
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertFalse(result.optimized().changed());
        assertTrue(result.rules().stream().noneMatch(r -> r.status() == Analyzer.Status.FOUND));
        assertTrue(result.rules().stream().anyMatch(r -> r.status() == Analyzer.Status.UNSUPPORTED
                && r.explanation().contains("22012")));
    }

    @Test
    void checksThePostgresReadStatementBeforeLoadingItsRelations() throws Exception {
        String syntax = "SELECT id FROM customer ORDER BY id LIMIT 2, 1";
        var error = assertThrows(org.apache.calcite.sql.parser.SqlParseException.class,
                () -> PostgresSchema.load(connection, syntax));
        assertTrue(error.getMessage().contains("LIMIT") && error.getMessage().contains("OFFSET"), error.getMessage());
        assertThrows(org.apache.calcite.sql.parser.SqlParseException.class, () -> PostgresSchema.load(connection,
                "SELECT id FROM table_that_does_not_exist ORDER BY id LIMIT 1, 2"));
        assertThrows(org.apache.calcite.sql.parser.SqlParseException.class,
                () -> PostgresSchema.load(connection, "SELECT id INTO sample_copy FROM customer"));
        keepsObservableSources("SELECT id FROM customer WHERE name<>'LIMIT 1, 2' ORDER BY id LIMIT 2 OFFSET 1");
    }

    @Test
    void planningKeepsTheWholePeerGroupAtAFetchBoundary() throws Exception {
        String base = "SELECT DISTINCT id, name FROM customer ORDER BY name ASC NULLS LAST "
                + "FETCH FIRST 1 ROW WITH TIES";
        try (var s = connection.createStatement(); var rows = s.executeQuery(base)) {
            assertTrue(rows.next());
            assertTrue(rows.next());
            assertFalse(rows.next());
        }
        for (String query : new String[] {base, base.replace("name ASC", "2 ASC"),
                base.replace("FETCH FIRST 1 ROW", "OFFSET 1 ROW FETCH NEXT 2 ROWS"),
                base.replace("FETCH FIRST 1 ROW", "OFFSET 1 ROW FETCH NEXT 0 ROWS"),
                "SELECT * FROM customer ORDER BY name FETCH FIRST 1 ROW WITH TIES",
                "SELECT c.* FROM customer c ORDER BY c.name FETCH FIRST 2 ROWS WITH TIES",
                "SELECT c.id AS n FROM customer c ORDER BY c.id DESC FETCH FIRST ROW WITH TIES"}) {
            var result = new Analyzer().analyze(query, PostgresSchema.load(connection, query));
            assertTrue(result.rules().stream().anyMatch(r -> r.ruleId().equals("fetch-with-ties")));
            assertTrue(result.plan().contains("RANK"), result.plan());
            assertFalse(result.optimized().changed());
            assertEquals(query, result.optimized().sql());
        }
        var empty = DialectAnalysis.forCalcite(base.replace("FETCH FIRST 1 ROW", "OFFSET 1 ROW FETCH NEXT 0 ROWS"));
        assertTrue(empty.sql().contains("<= 0"), empty.sql());
        String hidden = "SELECT c.id AS rank_key_1 FROM customer c ORDER BY c.name FETCH FIRST 1 ROW WITH TIES";
        var result = new Analyzer().analyze(hidden, PostgresSchema.load(connection, hidden));
        assertTrue(result.plan().contains("RANK"), result.plan());
        assertEquals(java.util.List.of("rank_key_1: INTEGER NOT NULL"), result.tree().fields());
        assertEquals(hidden, result.optimized().sql());
        try (var s = connection.createStatement(); var rows = s.executeQuery(hidden)) {
            assertTrue(rows.next());
            assertTrue(rows.next());
            assertFalse(rows.next());
        }
    }

    @Test
    void distinguishesRuntimeFailuresFromAValidParse() throws Exception {
        String base = "SELECT id FROM orders WHERE id<";
        String early = "WITH spare AS (SELECT id FROM customer) " + base + "1/(2-2)";
        reviewRule(early, "constant-zero-divisor", Analyzer.Category.RISK);
        keepsObservableSources(early);
        for (String expr : new String[] {"2147483647+1", "46341*46341", "((2147483647+1)-1)"}) {
            reviewRule(base + expr, "constant-overflow", Analyzer.Category.RISK);
        }
        reviewRule(base + "1/(2-2)", "constant-zero-divisor", Analyzer.Category.RISK);
        noReviewRule(base + "(-3/2)+2147483647", "constant-overflow");
        noReviewRule(base + "2147483647::bigint+1", "constant-overflow");
        noReviewRule(base + "1/customer_id", "constant-zero-divisor");
        String join = "SELECT c.id FROM customer c FULL JOIN orders o ON ";
        reviewRule(join + "c.id IS NOT DISTINCT FROM o.customer_id", "full-join-condition", Analyzer.Category.RISK);
        reviewRule(join + "c.id=o.customer_id OR o.customer_id IS NULL", "full-join-condition", Analyzer.Category.RISK);
        noReviewRule(join + "c.id=o.customer_id AND o.status IS NOT NULL", "full-join-condition");
    }

    @Test
    void distinguishesAnUnguardedFilterDivisorFromAnIntentionalNull() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("INSERT INTO orders VALUES (0,0,'zero')");
        }
        String base = "SELECT count(id) FROM orders WHERE ";
        for (String expr : new String[] {"20/customer_id>0", "id*1.0/(customer_id*customer_id)<1",
                "status='zero' AND CAST(10 AS REAL)/customer_id>2"}) {
            var risk = reviewRule(base + expr, "zero-divisor", Analyzer.Category.RISK);
            assertTrue(risk.explanation().contains("customer_id"));
            assertNull(risk.alternativeSql());
            try (var s = connection.createStatement()) {
                var point = connection.setSavepoint();
                var error = assertThrows(java.sql.SQLException.class, () -> s.executeQuery(base + expr));
                assertEquals("22012", error.getSQLState());
                connection.rollback(point);
            }
        }
        for (String expr : new String[] {"20/NULLIF(customer_id,0)>1",
                "CASE WHEN customer_id<>0 THEN 20/customer_id>2 ELSE FALSE END",
                "customer_id>0 AND 20/customer_id>1", "20/2>1", "customer_id IS NULL",
                "0<customer_id AND 20/customer_id>1", "customer_id<>0.0 AND 20/customer_id>1",
                "customer_id BETWEEN 2 AND 4 AND 20/customer_id>1"}) {
            noReviewRule(base + expr, "zero-divisor");
        }
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE safe_ratio (id int PRIMARY KEY, parts int CHECK(parts > 0));
                    CREATE TEMP TABLE unsafe_ratio (id int PRIMARY KEY, parts int CHECK(parts >= 0));
                    ALTER TABLE unsafe_ratio ADD CONSTRAINT pending CHECK(parts <> 0) NOT VALID;
                    """);
        }
        noReviewRule("SELECT x.id FROM safe_ratio x WHERE 1/x.parts>0", "zero-divisor");
        reviewRule("SELECT x.id FROM unsafe_ratio x WHERE 1/x.parts>0", "zero-divisor", Analyzer.Category.RISK);
    }

    @Test
    void relatesZeroSamplesOnlyToTheResolvedDivisorAndReportsUncertainty() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE fractions(id integer PRIMARY KEY, part numeric(9,3), units int, label text);
                    CREATE TEMP TABLE points(id integer PRIMARY KEY, part int, units int);
                    INSERT INTO fractions VALUES (1,0.000,2,'0'), (2,1.000,2,'1'), (3,NULL,4,'0');
                    INSERT INTO points VALUES (1,2,0), (2,3,1), (3,7,0);
                    ANALYZE fractions;
                    ANALYZE points;
                    """);
        }
        String expression = "SELECT 10/f.part FROM fractions f";
        var risk = reviewRule(expression, "sampled-zero-divisor", Analyzer.Category.RISK);
        assertTrue(risk.explanation().contains("f.part"));
        assertNull(risk.alternativeSql());
        var note = reviewRule("SELECT id FROM fractions WHERE id>1 ORDER BY 10/part",
                "sampled-zero-divisor", Analyzer.Category.FINDING);
        assertTrue(note.explanation().contains("статистик"));
        noReviewRule("SELECT 1/f.units, 1/p.part FROM fractions f JOIN points p ON f.id=p.id", "sampled-zero-divisor");
        noReviewRule(expression + " WHERE f.part<>0", "sampled-zero-divisor");
        noReviewRule("SELECT 1/NULLIF(part,0) FROM fractions", "sampled-zero-divisor");
        noReviewRule("SELECT CASE WHEN part>0 THEN 1/part END FROM fractions", "sampled-zero-divisor");
        noReviewRule("SELECT sum(1/part) FILTER (WHERE part<>0) FROM fractions", "sampled-zero-divisor");
    }

    @Test
    void preservesTheLocatedEditWhenASecondPassWouldOnlyReprintTheQuery() throws Exception {
        String sql = "SELECT DISTINCT c.id,c.name FROM customer c JOIN orders o ON o.customer_id=c.id "
                + "GROUP BY c.id,c.name HAVING COUNT(*)>0";
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertNotNull(result.sourceMatch());
        assertEquals(sql.replace("DISTINCT ", "") + ";", result.optimized().sql());
        assertSameResult(sql, result.optimized().sql());
    }

    @Test
    void distributesOnlyGroupsSeparatedByConstantBranchLabels() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE fees (buyer int, fee numeric(9,2));
                    CREATE TEMP TABLE taxes (customer int, tax numeric(9,2));
                    CREATE TEMP TABLE receipts (buyer int, fee numeric(9,2));
                    INSERT INTO fees VALUES (1,5),(1,5),(2,NULL),(NULL,3);
                    INSERT INTO taxes VALUES (1,8),(2,NULL),(NULL,3);
                    """);
        }
        String from = " FROM (SELECT 'fee' AS src, buyer, fee AS amount FROM fees "
                + "UNION ALL SELECT 'tax',customer,tax FROM taxes "
                + "UNION ALL SELECT 'cash',buyer,fee FROM receipts) u";
        String sql = "SELECT src, buyer, COUNT(*) AS n, SUM(amount) AS total" + from + " GROUP BY src,buyer";
        for (String q : new String[] {sql, sql + " ORDER BY src,buyer LIMIT 4",
                sql.replace("SUM(amount)", "COUNT(DISTINCT amount)"),
                sql.replace("SELECT src, buyer,", "SELECT u.src AS tag, u.buyer AS account,") + " ORDER BY 1,2"}) {
            reviewRule(q, "branch-aggregate", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(q);
        }
        noReviewRule(sql.replace("'tax'", "'fee'"), "branch-aggregate");
        noReviewRule(sql.replace("UNION ALL", "UNION"), "branch-aggregate");
        noReviewRule("SELECT buyer, COUNT(*)" + from + " GROUP BY buyer", "branch-aggregate");
        noReviewRule("SELECT src, COUNT(*)" + from + " GROUP BY src", "branch-aggregate");
        noReviewRule(sql + " HAVING COUNT(*)>1", "branch-aggregate");
        noReviewRule(sql.replace("customer,tax", "customer,tax::numeric(8,1)"), "branch-aggregate");
    }

    @Test
    void replacesOnlyLiteralLikeOnOrdinaryText() throws Exception {
        String base = "SELECT id, status FROM orders WHERE ";
        try (var s = connection.createStatement()) {
            s.execute("INSERT INTO orders VALUES (19,NULL,'new '),(20,1,'O''Neil'),(21,3,''), (22,2,'оплата')");
            s.execute("CREATE TEMP TABLE padded(label char(5)); INSERT INTO padded VALUES ('new')");
        }
        for (String condition : new String[]{"status LIKE 'new'", "status NOT LIKE 'paid'",
                "status LIKE ''", "status LIKE 'O''Neil'", "NOT (status LIKE 'оплата' AND id>10)"}) {
            String sql = base + condition;
            reviewRule(sql, "literal-like", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        for (String condition : new String[]{"status LIKE 'p_id'", "status LIKE 'new%'", "status ILIKE 'NEW'",
                "status LIKE 'new' ESCAPE 'x'", "status LIKE 'new' LIMIT 1"}) {
            noReviewRule(base + condition, "literal-like");
        }
        noReviewRule("SELECT label FROM padded WHERE label LIKE 'new'", "literal-like");
    }

    @Test
    void factorsOnlyTotalPredicatesAndPreservesUnknownUnderNegation() throws Exception {
        String base = "SELECT id, customer_id FROM orders WHERE ";
        for (String p : new String[] {
                "(customer_id=1 AND status='new') OR (status='paid' AND customer_id=1)",
                "status='paid' OR (status='paid' AND customer_id=1)",
                "NOT ((customer_id>0 AND id=2) OR (customer_id>0 AND id=3))",
                "(id=1 AND (status IS NULL OR customer_id=1)) OR (id=2 AND (status IS NULL OR customer_id=1))"
        }) {
            reviewRule(base + p, "common-filter", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(base + p);
        }
        for (String p : new String[] {"customer_id=1 OR customer_id=2 OR customer_id=3",
                "NOT (status='paid' OR status='new')", "status='paid' OR orders.status='lost'"}) {
            reviewRule(base + p, "literal-list", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(base + p);
        }
        keepsObservableSources(base + "id=1 OR customer_id=1");
        keepsObservableSources(base + "id<0 OR (id<0 AND 1/customer_id>0)");
        keepsObservableSources(base + "id<0 OR (id<0 AND random()>0.5)");
        keepsObservableSources(base + "status='paid' OR status='new' /* retain */");
        keepsObservableSources(base + "status='paid' OR status='new' LIMIT 1");
    }

    @Test
    void sharesAnAggregateOnlyForMandatoryEqualitiesAndMatchingTypes() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("CREATE TEMP TABLE archive(k int, wide bigint, tag char(5))");
            s.execute("INSERT INTO archive VALUES (1,1,'A'),(2,2,'A'),(1,1,'Z'),(NULL,1,NULL)");
        }
        String from = " FROM customer c JOIN orders o ON o.customer_id=c.id JOIN archive a ON a.k=o.customer_id";
        String sql = "SELECT MIN(c.id) AS buyer, MIN(a.k) AS archived" + from;
        var edit = reviewRule(sql, "shared-key-aggregate", Analyzer.Category.EDIT);
        assertTrue(edit.explanation().contains("o.customer_id"));
        preservesBagsAndOutputNamesOnPostgres(sql);
        preservesBagsAndOutputNamesOnPostgres(sql.replace("MIN(", "MAX("));
        noReviewRule(sql.replace("JOIN archive", "LEFT JOIN archive"), "shared-key-aggregate");
        noReviewRule(sql.replace("a.k", "a.wide"), "shared-key-aggregate");
        noReviewRule(sql.replace("MIN(a.k)", "MAX(a.k)"), "shared-key-aggregate");
        noReviewRule(sql + " OR a.k IS NULL", "shared-key-aggregate");
        noReviewRule(sql.replace("MIN(a.k)", "MIN(a.k) FILTER (WHERE a.k>1)"), "shared-key-aggregate");
    }

    @Test
    void keepsLargeUnindexedLookupsAsCostAlternatives() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE dept(k int PRIMARY KEY, label integer, city text);
                    CREATE TEMP TABLE shifts(id int PRIMARY KEY, fk int REFERENCES dept, score int);
                    INSERT INTO dept SELECT i,i%17,CASE WHEN i<=4700 THEN 'c'||(i%100)::text
                        ELSE 'rare'||i::text END FROM generate_series(1,5000) g(i);
                    INSERT INTO shifts SELECT i,1+i%5000,i%20 FROM generate_series(1,20000) g(i);
                    ANALYZE dept;
                    ANALYZE shifts;
                    """);
        }
        String from = " FROM shifts s JOIN dept d ON d.k=s.fk WHERE ";
        String point = "SELECT s.score" + from + "d.k=9000";
        String semi = "SELECT DISTINCT d.label" + from + "d.city='rare4800' AND s.score=1";
        for (String sql : new String[] { point, point.replace("d.k=9000", "s.fk=12"), semi }) {
            String id = sql.equals(semi) ? "join-existence" : "foreign-key-join";
            var preview = reviewRule(sql, id, Analyzer.Category.COST);
            assertSameResult(sql, preview.alternativeSql());
        }
        reviewRule(point.replace("d.k=9000", "d.k>1"), "foreign-key-join", Analyzer.Category.EDIT);
        reviewRule(semi.replace("d.city='rare4800'", "d.label=5"), "join-existence", Analyzer.Category.EDIT);
        try (var s = connection.createStatement()) {
            s.execute("CREATE INDEX shifts_by_fk ON shifts(fk)");
        }
        reviewRule(point, "foreign-key-join", Analyzer.Category.EDIT);
        reviewRule(semi, "join-existence", Analyzer.Category.EDIT);
    }

    @Test
    void removesOnlyTheExactReferencedKeyAndPreservesPartialNulls() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TABLE document (tenant integer, num integer, title text, PRIMARY KEY (tenant,num));
                    CREATE TABLE line (shop integer, ref integer, tag text,
                        FOREIGN KEY (shop,ref) REFERENCES document(tenant,num));
                    INSERT INTO document VALUES (1,2,'a'),(1,3,'b');
                    INSERT INTO line VALUES (1,2,'x'),(1,2,'x'),(1,3,'y'),(NULL,2,'x'),(1,NULL,'z'),(NULL,NULL,'z');
                    """);
        }
        String from = " FROM line l JOIN document d ON d.num=l.ref AND l.shop=d.tenant";
        for (String sql : new String[] {
                "SELECT l.tag" + from,
                "SELECT d.tenant,d.num,l.tag" + from,
                "SELECT d.num AS ref_number, d.tenant" + from + " WHERE l.tag='x'",
                "SELECT COUNT(*)" + from,
                "SELECT COUNT(DISTINCT d.num)" + from,
                "SELECT l.tag, count(*)" + from + " GROUP BY l.tag HAVING count(*)>1",
                "SELECT l.tag FROM document d JOIN line l ON l.shop=d.tenant AND d.num=l.ref WHERE d.num>1",
                "SELECT l.tag,o.status" + from + " JOIN orders o ON o.customer_id=d.num"
        }) {
            reviewRule(sql, "foreign-key-join", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        for (String sql : new String[] {
                "SELECT d.title" + from,
                "SELECT l.tag" + from + " AND d.num>2",
                "SELECT l.tag" + from + " WHERE d.title='b'",
                "SELECT l.tag" + from.replace("l.ref", "l.shop").replace("l.shop=d.tenant", "l.ref=d.tenant"),
                "SELECT l.tag" + from.replace("AND", "OR"),
                "SELECT l.tag" + from.replace(" JOIN", " LEFT JOIN"),
                "SELECT l.tag" + from + " WHERE 1/l.ref>0"
        }) {
            noReviewRule(sql, "foreign-key-join");
        }
    }

    @Test
    void refusesDeferredUnvalidatedAndSameNamedForeignTargets() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TABLE child (k int NOT NULL REFERENCES customer);
                    CREATE TABLE pending (k int REFERENCES customer DEFERRABLE INITIALLY DEFERRED);
                    CREATE TABLE imported (k int);
                    CREATE SCHEMA other;
                    CREATE TABLE other.customer (id int PRIMARY KEY);
                    INSERT INTO child VALUES (1),(1),(2);
                    INSERT INTO pending VALUES (99);
                    INSERT INTO imported VALUES (99);
                    ALTER TABLE imported ADD FOREIGN KEY (k) REFERENCES customer NOT VALID;
                    """);
        }
        String sql = "SELECT c.id FROM child t JOIN customer c ON t.k=c.id";
        reviewRule(sql, "foreign-key-join", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(sql);
        keepsObservableSources(sql.replace("customer c", "other.customer c"));
        keepsObservableSources(sql.replace("child t", "pending t"));
        keepsObservableSources(sql.replace("child t", "imported t"));
        try (var s = connection.createStatement()) {
            s.execute("ALTER TABLE customer ENABLE ROW LEVEL SECURITY");
            keepsObservableSources(sql);
        }
    }

    @Test
    void absenceRequiresANonNullMarkerOnActualMatches() throws Exception {
        String from = " FROM customer c LEFT JOIN orders o ON o.customer_id=c.id";
        for (String sql : new String[] {
                "SELECT c.id, c.name" + from + " WHERE o.id IS NULL ORDER BY c.id",
                "SELECT c.name" + from + " AND o.status='lost' WHERE o.customer_id IS NULL ORDER BY 1",
                "SELECT c.id AS status" + from + " AND o.status='new' WHERE o.status IS NULL ORDER BY status",
                "SELECT COUNT(*) FROM orders o RIGHT JOIN customer c ON o.customer_id=c.id "
                        + "WHERE c.name IS NOT NULL AND o.id IS NULL",
                "SELECT o.* FROM orders o LEFT JOIN customer c ON c.id=o.customer_id WHERE c.id IS NULL"
        }) {
            reviewRule(sql, "anti-join", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        String nullable = "SELECT c.id" + from + " WHERE o.status IS NULL";
        reviewRule(nullable, "nullable-join-marker", Analyzer.Category.FINDING);
        keepsObservableSources(nullable);
        try (var s = connection.createStatement(); var rows = s.executeQuery(nullable + " ORDER BY c.id")) {
            assertTrue(rows.next());
            assertEquals(3, rows.getInt(1)); // A matching order has a NULL status.
        }
        String test = "SELECT c.id" + from + " WHERE o.id IS NULL";
        keepsObservableSources(test.replace("c.id FROM", "c.id, o.status FROM"));
        keepsObservableSources(test.replace("o.customer_id=c.id", "o.customer_id IS NOT DISTINCT FROM c.id"));
        keepsObservableSources(test.replace(" WHERE", " AND 1/o.id>0 WHERE"));
        keepsObservableSources(test + " OR c.id=1");
        keepsObservableSources(test + " ORDER BY o.id");
        keepsObservableSources(test + " LIMIT 1");
    }

    @Test
    void requiresBothSidesOfNotInToBeNonNull() throws Exception {
        String base = "SELECT c.id FROM customer c WHERE c.id NOT IN (SELECT o.customer_id FROM orders o";
        String nullable = base + ")";
        var warning = reviewRule(nullable, "nullable-not-in", Analyzer.Category.FINDING);
        assertTrue(warning.explanation().contains("customer_id"));
        assertNull(warning.alternativeSql());
        reviewRule("SELECT o.id FROM orders o WHERE o.customer_id NOT IN (SELECT c.id FROM customer c)",
                "nullable-not-in", Analyzer.Category.FINDING);
        try (var s = connection.createStatement(); var rows = s.executeQuery("""
                SELECT (SELECT count(*) FROM (%s) q),
                       (SELECT count(*) FROM customer c WHERE NOT EXISTS (SELECT 1 FROM orders o WHERE o.customer_id=c.id)),
                       NULL NOT IN (SELECT id FROM customer WHERE FALSE)
                """.formatted(nullable))) {
            assertTrue(rows.next());
            assertEquals(0, rows.getInt(1));
            assertEquals(1, rows.getInt(2));
            assertTrue(rows.getBoolean(3));
        }
        for (String sql : new String[] {
                base + " WHERE o.customer_id IS NOT NULL)",
                base + " WHERE o.customer_id > 0)",
                base + " WHERE o.customer_id IS NOT NULL) ORDER BY c.id DESC",
                "SELECT COUNT(*) FROM customer WHERE id NOT IN (SELECT id FROM orders)",
                "SELECT o.id FROM orders o WHERE o.customer_id IS NOT NULL AND "
                        + "o.customer_id NOT IN (SELECT id FROM customer)"
        }) {
            reviewRule(sql, "anti-membership", Analyzer.Category.EDIT);
            noReviewRule(sql, "nullable-not-in");
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        keepsObservableSources(base + " WHERE o.customer_id IS NOT NULL OR o.status='paid')");
        keepsObservableSources("SELECT id FROM customer c WHERE c.id NOT IN (SELECT c.id FROM orders c)");
        keepsObservableSources("SELECT id FROM customer WHERE id NOT IN (SELECT id FROM orders LIMIT 1)");
        keepsObservableSources("SELECT id FROM customer WHERE id NOT IN (SELECT id FROM orders WHERE 1/id=1)");
        keepsObservableSources("SELECT id FROM customer WHERE id NOT IN (SELECT id FROM orders) IS NOT FALSE");
    }

    @Test
    void antiMembershipPreservesTheOuterGroupsAndInnerFilter() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE excluded (sale_id integer NOT NULL, note char(10));
                    INSERT INTO excluded VALUES (1,'returned'),(1,'returned'),(2,'other'),(3,NULL);
                    ALTER TABLE orders ADD COLUMN country char(2);
                    """);
        }
        String sql = "SELECT c.name, COUNT(DISTINCT o.id) AS n FROM customer c, orders o "
                + "WHERE c.id=o.customer_id AND c.id IN (1,2,3) AND o.id NOT IN "
                + "(SELECT sale_id FROM excluded WHERE note LIKE 'return%') GROUP BY c.name ORDER BY n, name";
        reviewRule(sql, "anti-membership", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(sql);
        keepsObservableSources(sql.replace("note LIKE 'return%'", "1/sale_id>0"));
        keepsObservableSources(sql.replace("1,2,3) AND", "1,2,3) OR"));
        try (var s = connection.createStatement()) {
            s.execute("ALTER TABLE excluded ALTER COLUMN sale_id DROP NOT NULL");
            s.execute("INSERT INTO excluded VALUES (NULL,'returned')");
            noReviewRule(sql, "anti-membership");
            keepsObservableSources(sql);
        }
    }

    @Test
    void notInGuardsBothNullsAndTheEmptyRelation() throws Exception {
        String base = "SELECT o.id, o.customer_id FROM orders o WHERE o.customer_id NOT IN "
                + "(SELECT r.key_id FROM restricted r";
        try (var s = connection.createStatement()) {
            s.execute("CREATE TABLE restricted(key_id int, enabled int)");
            for (String step : new String[] {
                    "INSERT INTO orders VALUES (6,NULL,'new')",
                    "INSERT INTO restricted VALUES (1,1),(1,1),(2,0)",
                    "INSERT INTO restricted VALUES (NULL,0)",
                    "INSERT INTO restricted VALUES (NULL,1)"
            }) {
                s.execute(step);
                for (String sql : new String[] {
                        base + ") ORDER BY o.id",
                        base + " WHERE r.enabled=1)",
                        base + " WHERE r.key_id IS NOT NULL)",
                        base.replace("o.customer_id NOT IN", "o.id NOT IN") + ")",
                        base.replace("WHERE o.customer_id", "WHERE o.id>1 AND o.customer_id") + ")"
                }) {
                    var preview = reviewRule(sql, "guarded-anti-membership", Analyzer.Category.COST);
                    assertSameResult(sql, preview.alternativeSql());
                }
            }
            s.execute("SET LOCAL work_mem='64kB'");
            s.execute("INSERT INTO restricted SELECT i,1 FROM generate_series(1,20000) t(i)");
            s.execute("ANALYZE restricted");
            reviewRule(base + ")", "guarded-anti-membership", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(base + ")");
            s.execute("SET LOCAL work_mem='16MB'");
            reviewRule(base + ")", "guarded-anti-membership", Analyzer.Category.COST);
        }
        keepsObservableSources(base + ") IS NOT TRUE");
        keepsObservableSources(base + ") OR o.status='paid'");
        keepsObservableSources(base + " WHERE r.enabled=o.id)");
        keepsObservableSources(base + " WHERE 1/r.enabled>0)");
    }

    @Test
    void warnsWhenMembershipProjectsTheTestedOuterValue() throws Exception {
        String base = "SELECT o.id FROM orders o WHERE o.customer_id ";
        String test = base + "IN (SELECT customer_id FROM customer c)";
        for (String sql : new String[] {
                test, base + "NOT IN (SELECT o.customer_id FROM customer c)",
                base + "IN (SELECT DISTINCT o.customer_id FROM customer c)",
                base + "IN (SELECT o.customer_id FROM customer c GROUP BY c.id ORDER BY count(*) DESC LIMIT 1)"
        }) {
            var risk = reviewRule(sql, "self-membership", Analyzer.Category.RISK);
            assertTrue(risk.explanation().contains("customer_id"));
            assertTrue(risk.explanation().contains("NULL"));
            assertNull(risk.alternativeSql());
        }
        noReviewRule(base + "IN (SELECT c.id FROM customer c)", "self-membership");
        noReviewRule(base + "IN (SELECT o.id FROM customer c)", "self-membership");
        noReviewRule(base + "IN (SELECT o.customer_id FROM orders o)", "self-membership");
        noReviewRule(base + "IN (SELECT c.id FROM customer c WHERE c.id=o.customer_id)", "self-membership");
        try (var s = connection.createStatement()) {
            s.execute("INSERT INTO orders VALUES (6,99,'orphan')");
            try (var r = s.executeQuery("SELECT count(*) FROM (" + test + ") q WHERE id=6")) {
                assertTrue(r.next());
                assertEquals(1, r.getInt(1));
            }
        }
        assertPostgresRejects("SELECT c.id FROM customer c WHERE c.id IN "
                + "(SELECT q.id FROM orders o GROUP BY o.id)", "42P01");
    }

    @Test
    void recognizesCountThresholdsInsideTotalOrderedFilters() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE goods(k int PRIMARY KEY, label char(10), vendor char(8), price int);
                    INSERT INTO goods VALUES (1,'A','x',25),(2,'B','x',29),(3,'A','y',10),(4,'D',NULL,22);
                    """);
        }
        String scope = "SELECT DISTINCT label FROM goods g WHERE price BETWEEN 2 AND 20+10 AND ";
        String count = "(SELECT COUNT(*) AS n FROM goods WHERE (vendor=g.vendor AND label='A') "
                + "OR (vendor=g.vendor AND (price=25 OR price=30)))";
        String page = " ORDER BY label LIMIT 2";
        for (String check : new String[]{count + ">0", count + "<1", count + "<=0", "0<" + count,
                "0=" + count, "1<=" + count}) {
            String sql = scope + check + page;
            reviewRule(sql, "count-exists", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        keepsObservableSources(scope + count + ">1" + page);
        keepsObservableSources(scope + count + ">0 LIMIT 1");
        keepsObservableSources(scope + count.replace("price=25", "1/price=25") + ">0" + page);
        keepsObservableSources(scope + count.replace("price=30", "random()>0.5") + ">0" + page);
        keepsObservableSources(scope + count.replace("COUNT(*)", "COUNT(vendor)") + ">0" + page);
    }

    @Test
    void replacesOnlyExistenceTestsOnPlainIntegerCorrelations() throws Exception {
        String base = "SELECT c.id FROM customer c WHERE ";
        String filter = " FROM orders o WHERE o.customer_id=c.id)";
        String count = base + "(SELECT COUNT(*)" + filter;
        assertAggregate(count + " > 0", "count-exists", base + "EXISTS (SELECT 1" + filter);
        assertAggregate(count + " = 0", "count-exists", base + "NOT EXISTS (SELECT 1" + filter);
        keepsObservableSources(count + " > 1");
        keepsObservableSources(count.replace("COUNT(*)", "COUNT(status)") + " > 0");
        keepsObservableSources(count.replace("o.customer_id=c.id", "o.customer_id=c.id AND 12/o.id > 0") + " > 0");
        keepsObservableSources(count.replace("c.id)", "c.id HAVING COUNT(*) > 1)") + " > 0");
    }

    @Test
    void simplifiesOnlyAggregatesWhoseInputsAreProven() throws Exception {
        String sql = "SELECT COUNT(DISTINCT id) AS unique_buyers, COUNT(name) AS named FROM customer";
        assertAggregate(sql, "count-key", "SELECT COUNT(*) AS unique_buyers, COUNT(name) AS named FROM customer");
        assertAggregate("SELECT COUNT(customer_id) FROM orders WHERE customer_id IS NOT NULL", "count-rows",
                "SELECT COUNT(*) FROM orders WHERE customer_id IS NOT NULL");
        assertAggregate("SELECT MIN(DISTINCT customer_id), MAX(DISTINCT customer_id) FROM orders",
                "extremum-distinct", "SELECT MIN(customer_id), MAX(customer_id) FROM orders");
        assertAggregate("SELECT COUNT(1) AS n FROM customer WHERE id < 0", "count-rows",
                "SELECT COUNT(*) AS n FROM customer WHERE id < 0");
        String join = " FROM customer c LEFT JOIN orders o ON c.id=o.customer_id";
        assertAggregate("SELECT COUNT(c.id), COUNT(o.id)" + join, "count-rows",
                "SELECT COUNT(*), COUNT(o.id)" + join);
    }

    @Test
    void groupsTheManySideBeforeAKeyJoinAndPreservesEmptyGroups() throws Exception {
        String source = " FROM customer c JOIN orders o ON o.customer_id=c.id";
        for (String sql : new String[] {
                "SELECT c.id,c.name,count(*)" + source + " GROUP BY c.id",
                "SELECT c.name,count(*) AS n FROM orders o JOIN customer c ON o.customer_id=c.id GROUP BY c.id",
                "SELECT c.name" + source + " GROUP BY c.id HAVING count(*) >= 2",
                "SELECT c.name, min(o.id) AS first_id, max(o.id) AS last_id" + source + " WHERE o.id>1 GROUP BY c.id",
                "SELECT c.name, count(*) AS rows_seen, count(o.status) AS named"
                        + source.replace(" JOIN", " LEFT JOIN") + " GROUP BY c.id"
        }) {
            reviewRule(sql, "aggregate-before-join", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        for (String sql : new String[] {
                "SELECT c.name,count(*)" + source + " GROUP BY c.name",
                "SELECT c.name,count(*)" + source + " GROUP BY c.id, o.status",
                "SELECT c.name,count(*)" + source + " WHERE 1/o.id>0 GROUP BY c.id",
                "SELECT c.name,count(*)" + source.replace(" JOIN", " LEFT JOIN") + " WHERE o.id IS NULL GROUP BY c.id",
                "SELECT c.name,count(*)" + source.replace("o.customer_id=c.id", "o.id=c.id") + " GROUP BY c.id"
        }) {
            noReviewRule(sql, "aggregate-before-join");
        }
    }

    @Test
    void mergesPartialCountsOnlyAfterGroupingParentsWithTheSameName() throws Exception {
        String from = " FROM customer c LEFT JOIN orders o ON c.id=o.customer_id GROUP BY c.name";
        for (String sql : new String[] {
                "SELECT c.name, COUNT(*) AS n" + from,
                "SELECT c.name, COUNT(o.id) AS sales, COUNT(*) AS n, COUNT(o.status) AS labelled" + from,
                "SELECT c.name, COUNT(*) AS n" + from + " HAVING COUNT(*)>=3 ORDER BY c.name",
                "SELECT c.name" + from + " HAVING COUNT(o.id)=0",
                "SELECT c.name, MIN(o.id), MAX(o.id)" + from.replace("LEFT JOIN", "JOIN"),
                "SELECT c.name, COALESCE(COUNT(o.id),0) AS n" + from.replace("c.name", "1")
        }) {
            reviewRule(sql, "partial-aggregate", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        String sql = "SELECT c.name, COUNT(*) AS n" + from + " HAVING COUNT(*)>=3";
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        try (var s = connection.createStatement(); var rows = s.executeQuery(result.optimized().sql())) {
            assertEquals("int8", rows.getMetaData().getColumnTypeName(2));
            assertTrue(rows.next());
            assertEquals("Alice", rows.getString(1));
            assertEquals(3L, rows.getLong(2));
            assertFalse(rows.next());
        }
        noReviewRule("SELECT c.name, COUNT(DISTINCT o.status)" + from, "partial-aggregate");
        noReviewRule("SELECT c.name, COUNT(*)" + from + " HAVING COUNT(DISTINCT o.status)>0", "partial-aggregate");
    }

    @Test
    void weightsParentGroupsByNonNullDetailRowsAndKeepsDecimalScale() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE fees (id int PRIMARY KEY, client int, units int, amount numeric(12,2));
                    INSERT INTO fees VALUES (1,1,1,1.00),(2,1,3,3.00),(3,1,NULL,NULL),(4,2,11,11.00),
                            (5,3,NULL,NULL),(6,3,NULL,NULL),(7,NULL,99,99.00);
                    CREATE TEMP TABLE unbounded (client int, units int);
                    """);
        }
        String from = " FROM customer c LEFT JOIN fees f ON c.id=f.client GROUP BY c.name";
        String query = "SELECT c.name, AVG(f.units) AS items, AVG(f.amount) AS mean, "
                + "SUM(f.units) AS units, SUM(f.amount) AS paid, COUNT(f.units) AS present" + from;
        reviewRule(query, "partial-aggregate", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(query);
        preservesBagsAndOutputNamesOnPostgres(query + " HAVING AVG(f.units)>4");
        String rewritten = new Analyzer().analyze(query, PostgresSchema.load(connection, query)).optimized().sql();
        try (var s = connection.createStatement(); var rows = s.executeQuery(rewritten)) {
            int seen = 0;
            while (rows.next()) {
                if ("Alice".equals(rows.getString(1))) {
                    assertEquals("5.0000000000000000", rows.getString(2));
                    assertEquals("5.0000000000000000", rows.getString(3));
                    assertEquals(3L, rows.getLong(6));
                } else {
                    assertNull(rows.getBigDecimal(2));
                    assertNull(rows.getBigDecimal(3));
                }
                seen++;
            }
            assertEquals(3, seen);
        }
        keepsObservableSources("SELECT c.name,AVG(f.units)" + from.replace("fees", "unbounded"));
    }

    @Test
    void estimatesRankAGuardedAlternativeButNeverProveACardinality() throws Exception {
        String base = "SELECT c.name, count(*) AS n FROM customer c JOIN orders o ON c.id=o.customer_id ";
        try (var s = connection.createStatement()) {
            s.execute("ANALYZE customer");
            s.execute("ANALYZE orders");
            String sql = base + "GROUP BY c.name";
            var alternative = reviewRule(sql, "partial-aggregate", Analyzer.Category.COST);
            assertSameResult(sql, alternative.alternativeSql());
            String selective = base + "WHERE c.id<=2 GROUP BY c.name";
            reviewRule(selective, "partial-aggregate", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(selective);
            s.execute("INSERT INTO orders SELECT i,1,'new' FROM generate_series(10,100) t(i)");
            s.execute("ANALYZE orders");
            reviewRule(sql, "partial-aggregate", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
            reviewRule(base + "WHERE c.name='Alice' GROUP BY c.name", "partial-aggregate", Analyzer.Category.COST);
            noReviewRule(base.replace("count(*)", "COUNT(DISTINCT o.status)") + "GROUP BY c.name", "partial-aggregate");
        }
    }

    @Test
    void pushesOnlyBoundsOnTheMatchingParentKey() throws Exception {
        String base = "SELECT c.name, COUNT(*) AS n FROM customer c LEFT JOIN orders o ON o.customer_id=c.id "
                + "WHERE c.id<=2 GROUP BY c.name";
        var result = new Analyzer().analyze(base, PostgresSchema.load(connection, base));
        String edited = result.optimized().sql();
        assertTrue(edited.contains("o.customer_id <= 2"), edited);
        assertTrue(edited.contains("c.id <= 2"), edited);
        preservesBagsAndOutputNamesOnPostgres(base);
        var other = base.replace("c.id<=2", "c.name='Bob'");
        String filtered = new Analyzer().analyze(other, PostgresSchema.load(connection, other)).optimized().sql();
        assertFalse(filtered.contains("o.customer_id = 'Bob'"));
        preservesBagsAndOutputNamesOnPostgres(other);
    }

    @Test
    void preaggregationSeparatesOnConditionsFromFiltersOnTheOuterResult() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("CREATE TEMP TABLE purchases (sale int PRIMARY KEY,buyer int,note text,src char(2))");
            s.execute("INSERT INTO purchases SELECT id,customer_id,status,'Z' FROM orders");
        }
        String base = "SELECT c.id, COUNT(o.id) AS sales, COUNT(*) AS all_rows "
                + "FROM customer c LEFT JOIN orders o ON c.id=o.customer_id AND o.status NOT LIKE 'new%' "
                + "WHERE c.id>0 GROUP BY c.id";
        for (String sql : new String[] {
                base, base + " HAVING COUNT(*)=1 ORDER BY c.id",
                base.replace("LEFT JOIN", "JOIN").replace("c.id>0", "c.id>0 AND o.id>1"),
                "SELECT n, COUNT(*) AS people FROM (" + base + ") d(buyer,n,total) GROUP BY n ORDER BY n",
                "SELECT n, COUNT(*) AS people FROM (SELECT id, COUNT(sale) "
                        + "FROM customer LEFT JOIN purchases ON id=buyer AND note NOT LIKE '%new%' GROUP BY id) q(b,n) "
                        + "GROUP BY n ORDER BY n"
        }) {
            reviewRule(sql, "aggregate-before-join", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        noReviewRule(base.replace("c.id>0", "o.status IS NULL"), "aggregate-before-join");
        noReviewRule(base.replace("c.id>0", "o.id>0 OR c.id>0"), "aggregate-before-join");
        noReviewRule(base.replace("o.status NOT LIKE 'new%'", "c.name='Bob'"), "aggregate-before-join");
        noReviewRule(base.replace("o.status NOT LIKE 'new%'", "1/o.id>0"), "aggregate-before-join");
    }

    @Test
    void preaggregationKeepsKeyOrderAndTheOuterNullRow() throws Exception {
        String base = "SELECT c.id AS buyer, count(o.id) AS sales, count(*) AS rows_seen "
                + "FROM customer c LEFT JOIN orders o ON o.customer_id=c.id GROUP BY c.id ORDER BY ";
        for (String order : new String[] {"c.id DESC", "buyer", "1", "sales NULLS FIRST, buyer",
                "count(o.id) DESC, c.id"}) {
            String sql = base + order;
            reviewRule(sql, "aggregate-before-join", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        String boundary = base + "sales";
        keepsObservableSources(boundary);
        keepsObservableSources(boundary + " LIMIT 1");
        keepsObservableSources(base + "buyer LIMIT 1");
        noReviewRule(base.replace("c.id AS buyer", "c.name AS buyer").replace("GROUP BY c.id", "GROUP BY c.name")
                + "buyer", "aggregate-before-join");
    }

    @Test
    void implicitAggregateLabelWinsOverAnInputColumnInOrderBy() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE buyers(id integer PRIMARY KEY, count integer);
                    INSERT INTO buyers VALUES (1, 0), (2, 20), (3, 30)
                    """);
        }
        String sql = "SELECT b.id, count(o.id) FROM buyers b LEFT JOIN orders o ON b.id=o.customer_id "
                + "GROUP BY b.id ORDER BY count, b.id";
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertTrue(result.optimized().changed(), result.rules().toString());
        for (String text : new String[] {sql, result.optimized().sql()}) {
            try (var statement = connection.createStatement(); var rows = statement.executeQuery(text)) {
                assertTrue(rows.next());
                assertEquals(2, rows.getInt(1), text);
            }
        }
    }

    @Test
    void boundsDetailSumsAndPreservesAbsentAndAllNullGroups() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE ledger(id integer PRIMARY KEY, parent int, amount int,
                        price numeric(12,2), rebate numeric(10,2), weight real);
                    CREATE TEMP TABLE unbounded(id bigint PRIMARY KEY, parent int, amount int, price numeric);
                    CREATE TEMP TABLE slots(parent int, slot int, amount int,
                        UNIQUE NULLS NOT DISTINCT (parent,slot));
                    INSERT INTO ledger VALUES
                      (1,1,-2,3.00,1.00,1.25),(2,1,-2,3.00,1.00,1.25),
                      (3,2,NULL,NULL,NULL,NULL),(4,3,7,5.50,NULL,2.50),(5,NULL,2147483647,3.00,0.50,3);
                    """);
        }
        String base = " FROM customer c LEFT JOIN ledger d ON d.parent=c.id GROUP BY c.id";
        for (String expression : new String[] {
                "sum(d.amount) AS total, avg(d.amount) AS average",
                "coalesce(sum(d.price),0) AS total, min(d.price), max(d.price)",
                "sum(d.amount*d.price-d.rebate) AS total", "count(DISTINCT d.amount) AS n"
        }) {
            String sql = "SELECT c.id," + expression + base + " ORDER BY c.id";
            reviewRule(sql, "aggregate-before-join", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        String onlyZero = "SELECT c.id" + base + " HAVING coalesce(sum(d.amount),0)=0 ORDER BY c.id";
        reviewRule(onlyZero, "aggregate-before-join", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(onlyZero);
        preservesBagsAndOutputNamesOnPostgres("SELECT c.id" + base + " HAVING count(d.amount)=0 ORDER BY c.id");
        String total = "SELECT c.id,sum(d.amount)" + base;
        keepsObservableSources(total.replace("ledger", "unbounded"));
        keepsObservableSources(total.replace("ledger", "slots"));
        keepsObservableSources(total.replace("ledger", "unbounded").replace("d.amount", "d.price"));
        keepsObservableSources(total.replace("d.amount", "d.weight"));
        keepsObservableSources(total.replace("d.amount", "d.amount*d.amount"));
        keepsObservableSources(total.replace("d.amount", "d.price / d.rebate"));
        keepsObservableSources(total.replace("d.amount", "coalesce(d.amount,1)"));
    }

    @Test
    void usesTheEntireGroupedPrimaryKey() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE invoices (shop int, num int, currency text, PRIMARY KEY (shop, num));
                    INSERT INTO invoices VALUES (1,1,'USD'),(2,1,'EUR'),(2,2,NULL);
                    """);
        }
        assertAggregate("SELECT shop, COUNT(DISTINCT num) FROM invoices GROUP BY shop", "count-key",
                "SELECT shop, COUNT(*) FROM invoices GROUP BY shop");
        assertAggregate("SELECT shop, num, currency, COUNT(*) FROM invoices GROUP BY shop, currency, num",
                "group-primary-key", "SELECT shop, num, currency, COUNT(*) FROM invoices GROUP BY shop, num");
        assertAggregate("SELECT shop AS k, COUNT(DISTINCT num) FROM invoices GROUP BY k", "count-key",
                "SELECT shop AS k, COUNT(*) FROM invoices GROUP BY k");
        assertAggregate("SELECT shop AS k, COUNT(DISTINCT num) FROM invoices GROUP BY 1", "count-key",
                "SELECT shop AS k, COUNT(*) FROM invoices GROUP BY 1");
        String orders = "SELECT c.id AS buyer, c.name, o.status, count(*) FROM orders o "
                + "LEFT JOIN customer c ON o.customer_id=c.id GROUP BY ";
        for (String id : new String[] {"1", "buyer", "c.id"}) {
            assertAggregate(orders + id + ", c.name, o.status", "group-primary-key", orders + id + ", o.status");
        }
        String composite = "SELECT i.shop, i.num, i.currency, o.status, count(*) FROM invoices i "
                + "JOIN orders o ON i.num=o.id GROUP BY ";
        assertAggregate(composite + "1, 3, 2, 4", "group-primary-key", composite + "1, 2, 4");
        keepsObservableSources(composite.replace("i.shop, ", "") + "i.num, i.currency, o.status");
        keepsObservableSources("SELECT c.id, o.status, count(*) FROM customer c JOIN orders o "
                + "ON o.customer_id=c.id GROUP BY c.id, o.status");
        keepsObservableSources("SELECT id, name, grouping(name) FROM customer GROUP BY id, name");
        keepsObservableSources("SELECT COUNT(DISTINCT num) FROM invoices");
        keepsObservableSources("SELECT num, currency, COUNT(*) FROM invoices GROUP BY num, currency");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT COUNT(customer_id) FROM orders",
            "SELECT COUNT(customer_id) FROM orders WHERE customer_id IS NOT NULL OR id > 3",
            "SELECT COUNT(DISTINCT c.id) FROM customer c JOIN orders o ON c.id=o.customer_id",
            "SELECT COUNT(o.id) FROM customer c LEFT JOIN orders o ON c.id=o.customer_id",
            "SELECT COUNT(c.id) FROM customer c RIGHT JOIN orders o ON c.id=o.customer_id",
            "SELECT COUNT(1/id) FROM orders",
            "SELECT COUNT(DISTINCT 1) FROM customer",
            "SELECT COUNT(DISTINCT name) FROM customer",
            "SELECT MAX(DISTINCT name) FROM customer",
            "SELECT COUNT(*) FROM customer GROUP BY ROLLUP(id, name)"
    })
    void keepsNullsAndMultiplicityObservableInAggregates(String sql) throws Exception {
        keepsObservableSources(sql);
    }

    @Test
    void refusesToReplaceUserDefinedAggregateOverloads() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("CREATE FUNCTION advice_test.count(integer) RETURNS integer LANGUAGE sql AS 'SELECT $1'");
            keepsObservableSources("SELECT count(id) FROM customer");
        }
    }

    private void assertAggregate(String sql, String rule, String expected) throws Exception {
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertEquals(expected + ";", result.optimized().sql());
        assertTrue(result.rules().stream().anyMatch(r -> r.ruleId().equals(rule)
                && r.status() == Analyzer.Status.FOUND && !r.matchedNodeIds().isEmpty()));
        preservesBagsAndOutputNamesOnPostgres(sql);
    }

    @Test
    void keepsUsedCtesAcrossNestedQueriesAndDiscardsOnlyUnusedReads() throws Exception {
        String sql = "WITH used AS MATERIALIZED (SELECT id FROM orders), "
                + "spare AS (SELECT name FROM customer), "
                + "buyers AS (SELECT id FROM customer WHERE id IN (SELECT id FROM used)) "
                + "SELECT id FROM buyers ORDER BY id";
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertTrue(result.rules().stream().anyMatch(r -> r.ruleId().equals("unused-cte")));
        assertTrue(result.optimized().sql().contains("used AS MATERIALIZED"));
        assertFalse(result.optimized().sql().contains("spare"));
        preservesBagsAndOutputNamesOnPostgres(sql);
        assertNull(PropertyAnalysis.simplifySources(
                "WITH removed AS (DELETE FROM orders RETURNING id) SELECT id FROM customer"));
        assertNull(PropertyAnalysis.simplifySources("SELECT row_to_json(c.*) FROM (SELECT * FROM customer) c"));
    }

    @Test
    void removesOnlyUnobservedCountsEvenWhenTheirInputIsEmpty() throws Exception {
        String sql = """
                WITH totals AS MATERIALIZED (SELECT count(*) AS n FROM orders WHERE id IS NULL),
                     result_rows AS NOT MATERIALIZED (
                         SELECT p.* FROM (SELECT name FROM customer) p
                         CROSS JOIN totals t WHERE t.n >= 0
                     )
                SELECT * FROM result_rows""";
        preservesBagsAndOutputNamesOnPostgres(sql);
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertTrue(result.rules().stream().anyMatch(r -> r.ruleId().equals("scalar-count-join")));
        assertFalse(result.optimized().sql().contains("totals"));
        assertTrue(result.optimized().sql().contains("result_rows AS NOT MATERIALIZED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "WITH n AS MATERIALIZED (SELECT count(*) AS v FROM orders) SELECT c.* FROM customer c CROSS JOIN n WHERE n.v > 0",
            "WITH n AS MATERIALIZED (SELECT count(*) AS v FROM orders) SELECT c.id,n.v FROM customer c CROSS JOIN n",
            "WITH n AS MATERIALIZED (SELECT count(*) AS v FROM orders GROUP BY status) SELECT c.* FROM customer c CROSS JOIN n",
            "WITH n AS MATERIALIZED (SELECT count(*) AS v FROM orders HAVING count(*)=0) SELECT c.* FROM customer c CROSS JOIN n",
            "WITH n AS MATERIALIZED (SELECT count(*) AS v FROM orders WHERE 1/id=1) SELECT c.* FROM customer c CROSS JOIN n",
            "WITH n AS MATERIALIZED (SELECT count(*) AS v FROM orders) SELECT c.* FROM (SELECT v FROM n) c CROSS JOIN n",
            "WITH a AS (SELECT name FROM customer), b(k) AS (SELECT * FROM a) SELECT * FROM b",
            "WITH a AS (SELECT name FROM customer), b AS MATERIALIZED (SELECT * FROM a) SELECT * FROM b",
            "SELECT c.id FROM (SELECT * FROM customer LIMIT 1) c",
            "SELECT c.k FROM (SELECT * FROM customer) c(k,v)"
    })
    void keepsObservableSources(String sql) throws Exception {
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertEquals(sql, result.optimized().sql());
    }

    @Test
    void keepsCountsOverViewsAndShadowedOperators() throws Exception {
        String sql = "WITH n AS MATERIALIZED (SELECT count(*) AS v FROM orders) "
                + "SELECT c.* FROM customer c CROSS JOIN n WHERE n.v >= 0";
        try (var statement = connection.createStatement()) {
            statement.execute("CREATE VIEW generated AS SELECT id FROM orders");
            keepsObservableSources(sql.replace("FROM orders", "FROM generated"));
            statement.execute("""
                    CREATE FUNCTION never(bigint, integer) RETURNS boolean LANGUAGE sql AS 'SELECT false';
                    CREATE OPERATOR >= (LEFTARG = bigint, RIGHTARG = integer, FUNCTION = never);
                    SET LOCAL search_path = advice_test, pg_catalog;
                    """);
            keepsObservableSources(sql);
        }
    }

    @Test
    void modelsSeriesAsRowsAndKeepsSetReturningQueriesReadOnly() throws Exception {
        for (String sql : new String[] {
                "SELECT generate_series(1,3) AS n",
                "SELECT generate_series(1,5,2) AS n",
                "SELECT generate_series(TIMESTAMP '2024-01-01', TIMESTAMP '2024-01-03', INTERVAL '1 day') AS ts",
                "SELECT generated.d FROM (SELECT generate_series(TIMESTAMP '2024-01-01', "
                        + "'2024-01-03', '1 day')::date AS d) generated",
                "WITH cal AS (SELECT generate_series(DATE '2024-01-01', DATE '2024-03-01', "
                        + "'1 month'::interval) AS dt) SELECT dt FROM cal",
                "SELECT generate_series(min(id), max(id)) AS n FROM customer WHERE id < 4"
        }) {
            var report = assertDoesNotThrow(() -> new Analyzer().analyze(sql, PostgresSchema.load(connection, sql)), sql);
            assertTrue(report.plan().contains("TableFunctionScan"), report.plan());
            assertEquals(sql, report.optimized().sql());
            assertTrue(report.rules().stream().noneMatch(r -> r.status() == Analyzer.Status.FOUND));
            try (var s = connection.createStatement(); var rows = s.executeQuery("SELECT count(*) FROM (" + sql + ") q")) {
                assertTrue(rows.next());
                assertEquals(3, rows.getInt(1));
            }
        }
        assertPostgresRejects("SELECT generate_series(1,2.0,interval '1 day')", "42883");
        assertPostgresRejects("SELECT generate_series('2024-01-01','2024-01-02','1 day')", "42725");
        String parallel = "SELECT DISTINCT id, generate_series(1,2) AS n FROM customer";
        assertThrows(org.apache.calcite.tools.ValidationException.class,
                () -> new Analyzer().analyze(parallel, PostgresSchema.load(connection, parallel)));
    }

    @Test
    void distinguishesPostgresDatesFromDurations() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE activity(id int PRIMARY KEY, logged date, started timestamp, finished timestamp);
                    INSERT INTO activity VALUES (1,'2024-02-29','2024-02-28 23:00:00','2024-02-29 01:00:00'),
                            (2,NULL,'2024-03-01 10:00:00',NULL);
                    """);
        }
        String sql = "SELECT logged - DATE '2024-01-01' AS days, finished - started AS duration, "
                + "logged + id AS next_day, logged - id AS prev_day, "
                + "logged + interval '1 month' AS next_month FROM activity";
        var fields = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql)).tree().fields();
        assertTrue(fields.get(0).startsWith("days: INTEGER"), fields.toString());
        assertTrue(fields.get(1).startsWith("duration: INTERVAL DAY"), fields.toString());
        assertTrue(fields.get(2).startsWith("next_day: DATE"), fields.toString());
        assertTrue(fields.get(3).startsWith("prev_day: DATE"), fields.toString());
        assertTrue(fields.get(4).startsWith("next_month: TIMESTAMP"), fields.toString());
        String parts = "SELECT EXTRACT(epoch FROM finished) AS seconds_value, "
                + "EXTRACT(year FROM logged) AS y, date_part('year', finished) AS dp FROM activity";
        var result = new Analyzer().analyze(parts, PostgresSchema.load(connection, parts)).tree().fields();
        assertTrue(result.get(0).startsWith("seconds_value: DECIMAL"), result.toString());
        assertTrue(result.get(1).startsWith("y: DECIMAL"), result.toString());
        assertEquals("dp: DOUBLE", result.get(2));
        try (var stmt = connection.createStatement(); var rows = stmt.executeQuery(parts)) {
            assertEquals("numeric", rows.getMetaData().getColumnTypeName(1));
            assertEquals("numeric", rows.getMetaData().getColumnTypeName(2));
            assertEquals("float8", rows.getMetaData().getColumnTypeName(3));
        }
        assertPostgresRejects("SELECT EXTRACT(epoch FROM id) FROM activity", "42883");
        for (String valid : new String[] {
                sql, "SELECT avg(finished - started) FROM activity",
                "SELECT EXTRACT(epoch FROM (finished - '2024-01-01 00:00:00')) FROM activity",
                "SELECT avg(logged - DATE '2024-01-01') FROM activity",
                "SELECT EXTRACT(year FROM age(CURRENT_DATE, logged)) FROM activity",
                "SELECT date_part('day', CURRENT_DATE - finished) FROM activity",
                "SELECT started + '1 month'::interval FROM activity",
                "SELECT id FROM activity WHERE started - logged > INTERVAL '1 hour'"
        }) {
            try (var s = connection.createStatement()) {
                s.executeQuery(valid).close();
            }
            assertDoesNotThrow(() -> new Analyzer().analyze(valid, PostgresSchema.load(connection, valid)), valid);
        }
        assertPostgresRejects("SELECT logged + finished FROM activity", "42883");
        assertPostgresRejects("SELECT logged - CAST(id AS bigint) FROM activity", "42883");
    }

    @Test
    void preservesCalendarUnitsAndNativeIntervalText() throws Exception {
        for (String value : new String[] {"1 week", "3 weeks", "1 month", "2 months", "-1 year",
                "150 days", "30 minutes", "6 hours", "2 seconds", "1 millisecond", "00:25:00"}) {
            String sql = "SELECT TIMESTAMP '2024-02-29 12:34:56' + interval '" + value + "' AS deadline";
            var input = DialectAnalysis.forCalcite(sql);
            assertTrue(input.planOnly(), value);
            try (var s = connection.createStatement(); var r = s.executeQuery(
                    "SELECT (" + sql + ") IS NOT DISTINCT FROM (" + input.sql() + ")")) {
                assertTrue(r.next());
                assertTrue(r.getBoolean(1), value);
            }
            assertEquals(sql, new Analyzer().analyze(sql, PostgresSchema.load(connection, sql)).optimized().sql());
        }
    }

    @Test
    void recognizesPostgresFormattingAndNullIgnoringExtrema() throws Exception {
        String sql = "SELECT to_char(id, '999'), to_char(now(), 'YYYY'), to_timestamp(id), "
                + "to_date('2024-02-29', 'YYYY-MM-DD'), date(now()), length(status), lpad(status, 3, '0'), "
                + "least(id, customer_id), greatest(id, customer_id), "
                + "TIMESTAMP '2024-01-31' + make_interval(months => 1) FROM orders";
        try (var statement = connection.createStatement(); var rows = statement.executeQuery(sql)) {
            assertTrue(rows.next());
        }
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertTrue(result.tree().fields().get(2).contains("TIMESTAMP_WITH_LOCAL_TIME_ZONE(6)"));
        assertEquals(sql, result.optimized().sql());
    }

    @Test
    void plansPostgresTrimWithCharacterSetsAndPreservesOriginalSpelling() throws Exception {
        String sql = "SELECT trim(name, 'Aei'), trim(leading 'Al' FROM name), btrim(name, NULL), "
                + "rtrim(ltrim(name, 'A'), 'e'), trim(replace(name, ',', ''), name), "
                + "trim('абв' FROM 'абв42в') FROM customer";
        try (var s = connection.createStatement(); var rows = s.executeQuery(sql)) {
            assertTrue(rows.next());
            assertNull(rows.getString(3));
            assertEquals("42", rows.getString(6));
        }
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertEquals(sql, result.optimized().sql());
        assertTrue(result.tree().fields().getFirst().contains("VARCHAR"));
        keepsObservableSources("SELECT btrim FROM (SELECT trim(name,'xy') FROM customer) t");
        keepsObservableSources("SELECT ltrim FROM (SELECT pg_catalog.ltrim(name) FROM customer) t");
        String invalid = "SELECT trim(name,id) FROM customer";
        assertThrows(org.apache.calcite.tools.ValidationException.class,
                () -> new Analyzer().analyze(invalid, PostgresSchema.load(connection, invalid)));
        try (var s = connection.createStatement()) {
            s.execute("CREATE TEMP TABLE bytes (val bytea)");
        }
        String binary = "SELECT btrim(val, val) AS trimmed, length(val), octet_length('abc'::text) FROM bytes";
        assertTrue(new Analyzer().analyze(binary, PostgresSchema.load(connection, binary))
                .tree().fields().getFirst().contains("VARBINARY"));
        String oneArgument = "SELECT btrim(val) FROM bytes";
        assertThrows(org.apache.calcite.tools.ValidationException.class,
                () -> new Analyzer().analyze(oneArgument, PostgresSchema.load(connection, oneArgument)));
    }

    @Test
    void postgresqlRoundingNeedsAnExactOperandForTheScaleArgument() throws Exception {
        String sql = "SELECT round(id,2) AS precise, round(id) AS approximate, sign(id) AS sign_id, "
                + "sqrt(CAST(id AS numeric)) AS root, ln(CAST(id AS numeric)) AS logarithm FROM orders";
        var fields = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql)).tree().fields();
        assertTrue(fields.get(0).contains("DECIMAL"), fields.toString());
        assertTrue(fields.get(1).contains("DOUBLE"), fields.toString());
        assertTrue(fields.get(2).contains("DOUBLE"), fields.toString());
        assertTrue(fields.get(3).contains("DECIMAL"), fields.toString());
        assertTrue(fields.get(4).contains("DECIMAL"), fields.toString());
        assertPostgresRejects("SELECT round(CAST(id AS REAL), 2) FROM orders", "42883");
        assertPostgresRejects("SELECT round(CAST(count(id) AS REAL) / count(*), 4) FROM orders", "42883");
        assertPostgresRejects("SELECT round(id,CAST(1 AS bigint)) FROM orders", "42883");
        assertPostgresRejects("SELECT sqrt('not a number')", "22P02");
    }

    @Test
    void recognizesPrefixLiteralsWithoutApplyingThemToIdentifiers() throws Exception {
        String sql = "SELECT bool 'yes' AS true, float8 '1.5' AS d, float4 '3' AS r, "
                + "int4 '4' AS n, sqrt(float8 '16') AS root, power(float8 '2', float8 '3') AS two_cubed";
        var report = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertEquals(sql, report.optimized().sql());
        var fields = report.tree().fields();
        assertEquals(6, fields.size());
        String[] types = {"BOOLEAN", "DOUBLE", "REAL", "INTEGER", "DOUBLE", "DOUBLE"};
        try (var stmt = connection.createStatement(); var rows = stmt.executeQuery(sql)) {
            assertTrue(rows.next());
            assertEquals(8, rows.getDouble(6));
            for (int i = 0; i < fields.size(); i++) {
                assertTrue(fields.get(i).contains(": " + types[i]), fields.toString());
            }
        }
        assertPostgresRejects("SELECT '2e500'::float8", "22003");
        assertPostgresRejects("SELECT float4 '1e-200'", "22003");
        assertPostgresRejects("SELECT bool 'other'", "22P02");
        assertPostgresRejects("SELECT int2 '0x8000'", "22003");
        assertPostgresRejects("SELECT int4 '1__0'", "22P02");
        assertPostgresRejects("SELECT int8 '0b'", "22P02");
    }

    @Test
    void preservesNativeNumericOverloads() throws Exception {
        String sql = "SELECT power(2, 3) AS a, pow(2::numeric, '3') AS b, "
                + "power(2::numeric, 3::real) AS c, log(2,8e2) AS d, log(2) AS e, log(2::numeric) AS f";
        var fields = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql)).tree().fields();
        try (var stmt = connection.createStatement(); var rows = stmt.executeQuery(sql)) {
            for (int i = 1; i <= fields.size(); i++) {
                boolean exact = i % 2 == 0;
                assertEquals(exact ? "numeric" : "float8", rows.getMetaData().getColumnTypeName(i));
                assertTrue(fields.get(i - 1).contains(exact ? "DECIMAL" : "DOUBLE"), fields.toString());
            }
        }
        assertPostgresRejects("SELECT log(2::float8, 8)", "42883");
        assertPostgresRejects("SELECT power(3)", "42883");
        assertPostgresRejects("SELECT pow('x', 2)", "22P02");
        String exponents = "SELECT 2 ^ 3 ^ 2 AS x, id ^ 2 AS y, id::numeric ^ 2 AS z FROM orders";
        var result = new Analyzer().analyze(exponents, PostgresSchema.load(connection, exponents));
        assertEquals(exponents, result.optimized().sql());
        var names = result.tree().fields();
        assertTrue(names.get(0).contains("DOUBLE") && names.get(1).contains("DOUBLE"), names.toString());
        assertTrue(names.get(2).contains("DECIMAL"), names.toString());
        try (var s = connection.createStatement(); var rows = s.executeQuery(exponents)) {
            assertTrue(rows.next());
            assertEquals(64, rows.getDouble(1));
            assertEquals("numeric", rows.getMetaData().getColumnTypeName(3));
        }
    }

    @Test
    void distinguishesLocalAndZonedTimestampsInPostgresFunctions() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("CREATE TEMP TABLE clocks (plain timestamp(3), zoned timestamptz, day_no date, zone_name text)");
        }
        String query = "SELECT plain AT TIME ZONE 'UTC' AS attached, zoned AT TIME ZONE zone_name AS local_time, "
                + "date_trunc('hour',day_no) AS calendar, date_trunc('day',zoned,'UTC') AS utc_day, "
                + "date_bin('1 day',plain,plain) AS plain_bin, date_bin(INTERVAL '1 hour',zoned,zoned) AS zoned_bin FROM clocks";
        try (var s = connection.createStatement(); var rows = s.executeQuery(query)) {
            assertEquals("timestamptz", rows.getMetaData().getColumnTypeName(1));
            assertEquals("timestamp", rows.getMetaData().getColumnTypeName(2));
        }
        var result = new Analyzer().analyze(query, PostgresSchema.load(connection, query));
        var fields = result.tree().fields();
        assertEquals(query, result.optimized().sql());
        for (int i : new int[]{0,2,3,5}) assertTrue(fields.get(i).contains("TIMESTAMP_WITH_LOCAL_TIME_ZONE"), fields.toString());
        for (int i : new int[]{1,4}) assertTrue(fields.get(i).contains("TIMESTAMP("), fields.toString());
        keepsObservableSources("SELECT date_trunc('day',now() AT TIME ZONE 'Europe/Moscow')");
        keepsObservableSources("SELECT date_bin('15 minutes',zoned,zoned), clock_timestamp() FROM clocks");
        String clocks = "SELECT CURRENT_TIMESTAMP AS moment, CURRENT_TIMESTAMP(3) AS ms, "
                + "CURRENT_TIME(4) AS wall, LOCALTIMESTAMP AS local_stamp, LOCALTIME AS local_clock, "
                + "CURRENT_TIMESTAMP AT TIME ZONE 'UTC' AS shifted";
        var clockFields = new Analyzer().analyze(clocks, PostgresSchema.load(connection, clocks)).tree().fields();
        assertEquals(java.util.List.of("moment: TIMESTAMP_WITH_LOCAL_TIME_ZONE(6) NOT NULL",
                "ms: TIMESTAMP_WITH_LOCAL_TIME_ZONE(3) NOT NULL", "wall: TIME_TZ(4) NOT NULL",
                "local_stamp: TIMESTAMP(6) NOT NULL", "local_clock: TIME(6) NOT NULL",
                "shifted: TIMESTAMP(6) NOT NULL"), clockFields);
        keepsObservableSources("SELECT interval '1 hour 30 min', make_interval(hours=>1,mins=>7)");
        assertPostgresRejects("SELECT date_trunc('year','2020-01-01')", "42725");
        assertPostgresRejects("SELECT date_trunc('month',NULL)", "42725");
        assertPostgresRejects("SELECT date_bin('1 day',zone_name,zoned) FROM clocks", "42883");
    }

    @Test
    void distinguishesTextAndBinaryFunctionsFromImplicitStringification() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("CREATE TEMP TABLE labels (caption text, data bytea, token uuid, n int)");
        }
        String query = "SELECT concat_ws(',', caption, n) AS joined, format('id = %s',token) AS description, "
                + "initcap('day') AS title, length(data) AS bytes, octet_length(caption) AS size, "
                + "convert_to(caption,'UTF8') AS encoded, convert_from(data,'UTF8') AS decoded, "
                + "concat(NULL, n, data, token) AS mixed, length(data,'UTF8') AS characters, "
                + "convert_from('abc', 'UTF8') AS literal_text, char_length(caption) AS nchars FROM labels";
        try (var statement = connection.createStatement()) {
            statement.executeQuery(query).close();
        }
        var result = new Analyzer().analyze(query, PostgresSchema.load(connection, query));
        assertEquals(query, result.optimized().sql());
        var fields = result.tree().fields();
        assertTrue(fields.get(2).contains("VARCHAR"), fields.toString());
        assertTrue(fields.get(3).contains("INTEGER"));
        assertTrue(fields.get(5).contains("VARBINARY"));
        assertEquals("mixed: VARCHAR NOT NULL", fields.get(7));
        assertEquals("characters: INTEGER", fields.get(8));
        assertPostgresRejects("SELECT length(token) FROM labels", "42883");
        assertPostgresRejects("SELECT length(caption,'UTF8') FROM labels", "42883");
        assertPostgresRejects("SELECT char_length(data) FROM labels", "42883");
        assertPostgresRejects("SELECT character_length(token) FROM labels", "42883");
        assertPostgresRejects("SELECT convert_from(caption,'UTF8') FROM labels", "42883");
        assertPostgresRejects("SELECT ascii(data) FROM labels", "42883");
        assertPostgresRejects("SELECT initcap(token) FROM labels", "42883");
        assertPostgresRejects("SELECT cardinality(NULL)", "42804");
    }

    @Test
    void obtainsFixedPostgresSignaturesWithoutTrustingTheCallForEdits() throws Exception {
        String sql = "SELECT DISTINCT id, reverse(name), md5(name), left(name,2), "
                + "split_part(name,'l',1), regexp_match(name,'A'), make_date(2025,2,id) FROM customer";
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertEquals(sql, result.optimized().sql());
        assertTrue(result.tree().fields().get(5).contains("VARCHAR ARRAY"));
        assertTrue(result.tree().fields().get(6).contains("DATE"));
        assertTrue(result.rules().stream().anyMatch(r -> r.ruleId().equals("catalog-function")));
        String invalid = "SELECT reverse(id) FROM customer";
        assertThrows(org.apache.calcite.tools.ValidationException.class,
                () -> new Analyzer().analyze(invalid, PostgresSchema.load(connection, invalid)));
        keepsObservableSources("SELECT pg_catalog.reverse('text')");
        keepsObservableSources("SELECT reverse FROM (SELECT reverse(name) FROM customer) t");
        for (String expr : new String[] {"to_hex(CAST(id AS smallint))", "gcd(NULL,NULL)", "bit_count(NULL)"}) {
            String ambiguous = "SELECT " + expr + " FROM customer";
            assertThrows(org.apache.calcite.tools.ValidationException.class,
                    () -> new Analyzer().analyze(ambiguous, PostgresSchema.load(connection, ambiguous)), expr);
        }
        keepsObservableSources("SELECT gcd(id, CAST(id AS smallint)), to_hex(id), md5(NULL) FROM customer");
        try (var s = connection.createStatement()) {
            s.execute("CREATE FUNCTION reverse(varchar) RETURNS integer LANGUAGE sql AS 'SELECT 1'");
        }
        String shadowed = "SELECT reverse(name) FROM customer";
        assertThrows(org.apache.calcite.tools.ValidationException.class,
                () -> new Analyzer().analyze(shadowed, PostgresSchema.load(connection, shadowed)));
    }

    @Test
    void plansPostgresDayIntervalsWithoutChangingTheSourceText() throws Exception {
        String sql = "WITH x AS MATERIALIZED (SELECT substr(name,1,2) AS prefix, "
                + "DATE '2025-01-01' + interval '30 days' AS deadline FROM customer), "
                + "y AS (SELECT * FROM x) SELECT * FROM y";
        preservesBagsAndOutputNamesOnPostgres(sql);
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertTrue(result.optimized().sql().contains("interval '30 days'"));
        assertTrue(result.optimized().sql().contains("AS MATERIALIZED"));
        preservesBagsAndOutputNamesOnPostgres(sql.replace("interval '30 days'", "make_interval(days => 30)"));
    }

    @Test
    void doesNotBorrowKeysFromAnotherSchema() throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE SCHEMA other_advice;
                    CREATE TABLE other_advice.customer (id integer NOT NULL);
                    INSERT INTO other_advice.customer VALUES (1), (1);
                    """);
        }
        assertKeepsDistinct("SELECT DISTINCT a.id FROM other_advice.customer a JOIN advice_test.customer b ON a.id=b.id");
    }

    @Test
    void derivesAKeyFromAnUncorrelatedGroupedMembershipTest() throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TEMP TABLE readings(series integer, day_read date, value_read integer, slot integer,
                                               PRIMARY KEY(series, day_read));
                    INSERT INTO readings VALUES
                      (1,'2024-01-01',11,1), (1,'2024-01-02',11,2), (1,'2024-01-03',11,3), (2,'2024-01-02',11,1);
                    """);
        }
        String base = "SELECT DISTINCT r.series, r.value_read FROM readings r WHERE (r.series, r.day_read) IN "
                + "(SELECT s.series, MIN(s.day_read) FROM readings s GROUP BY s.series)";
        preservesBagsAndOutputNamesOnPostgres(base);
        assertKeepsDistinct(base.replace("r.series, r.value_read", "r.value_read"));
        assertKeepsDistinct(base.replace(" IN ", " NOT IN "));
        assertKeepsDistinct(base + " OR r.slot = 3", 2, 3);
        assertKeepsDistinct(base.replace(" GROUP BY", " WHERE s.slot = r.slot GROUP BY"), 2, 4);
        assertKeepsDistinct(base.replace("GROUP BY s.series", "GROUP BY s.series, s.slot"), 2, 4);
    }

    @Test
    void bindsAnUnprojectedInnerKeyToTheExactSourceModifier() throws Exception {
        String sql = "  /* 🐘 DISTINCT */ SELECT q.customer_id FROM (\n"
                + "  SELECT /* источник */ DISTINCT customer_id, id FROM orders) q "
                + "GROUP BY q.customer_id HAVING COUNT(*) > 1;";
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertEquals(sql.replace("DISTINCT customer_id", "customer_id"), result.optimized().sql());
        var match = result.sourceMatch();
        assertEquals(sql.indexOf("DISTINCT customer_id"), match.offset());
        assertEquals(2, match.line());
        assertTrue(result.rules().stream().anyMatch(rule -> rule.ruleId().equals("redundant-distinct")
                && rule.matchedNodeIds().contains(match.nodeId())));
        preservesBagsAndOutputNamesOnPostgres(sql.replaceFirst(";$", ""));
        assertKeepsDistinct("SELECT q.customer_id FROM (SELECT DISTINCT customer_id, status FROM orders) q "
                + "GROUP BY q.customer_id HAVING COUNT(*) > 1", 0, 1);
    }

    @Test
    void bindsPostgresKeywordsUsedAsColumnsWithoutChangingCastsOrComments() throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("CREATE TEMP TABLE sessions(actor integer, timestamp integer)");
            statement.execute("INSERT INTO sessions VALUES (1, 2), (1, 3), (2, NULL)");
        }
        String sql = "SELECT DISTINCT actor FROM sessions GROUP BY 1 HAVING COUNT(timestamp) >= 2 /* timestamp */;";
        var report = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertEquals(sql.replace("DISTINCT ", ""), report.optimized().sql());
        assertEquals("group", report.sourceMatch().context());
        preservesBagsAndOutputNamesOnPostgres(sql.replaceFirst(";$", ""));
        assertTrue(DialectAnalysis.forCalcite("SELECT TIMESTAMP '2024-01-01'").sql().contains("TIMESTAMP '2024"));
    }

    @Test
    void resolvesAMergedUsingColumnWithoutCapturingItsInnerNamesake() throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TEMP TABLE header(k integer PRIMARY KEY, label integer);
                    CREATE TEMP TABLE detail(k integer, item integer PRIMARY KEY);
                    INSERT INTO header VALUES (1, 4), (2, 5);
                    INSERT INTO detail VALUES (1, 5), (1, 6), (3, 7);
                    """);
        }
        String filter = " WHERE k IN (SELECT k FROM detail WHERE item=5)";
        for (String from : new String[] {
                "header h LEFT JOIN detail d USING (k)",
                "header h JOIN (SELECT k FROM detail) d USING (k)",
                "detail d RIGHT JOIN header h USING (k)"
        }) {
            String sql = "SELECT DISTINCT k, label FROM " + from + filter;
            assertKeepsDistinct(sql);
        }
    }

    @Test
    void doesNotUseAMembershipProofAcrossAnOrderedPage() throws Exception {
        String sql = "SELECT c.id FROM customer c WHERE c.id > ALL "
                + "(SELECT DISTINCT customer_id FROM orders ORDER BY customer_id LIMIT 2)";
        var report = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertEquals(sql, report.optimized().sql());
        assertNull(report.sourceMatch());
        try (var statement = connection.createStatement(); var rows = statement.executeQuery("""
                SELECT (SELECT count(*) FROM (%s) before_edit),
                       (SELECT count(*) FROM (%s) after_edit)
                """.formatted(sql, sql.replace("DISTINCT ", "")))) {
            assertTrue(rows.next());
            assertEquals(2, rows.getInt(1));
            assertEquals(3, rows.getInt(2));
        }
    }

    @Test
    void treatsRecursiveReadsAsPlanOnlyWithoutCatalogLookupOfTheCte() throws Exception {
        String sql = "WITH RECURSIVE d(k, depth) AS (SELECT DISTINCT customer_id, 0 FROM orders "
                + "UNION ALL SELECT k, depth + 1 FROM d WHERE depth < 2) SELECT k, depth FROM d";
        var schema = PostgresSchema.load(connection, sql);
        assertEquals(java.util.Set.of("orders"), schema.getTableNames());
        var report = new Analyzer().analyze(sql, schema);
        assertTrue(report.tree().containsOperator("RepeatUnion"));
        assertEquals(sql, report.optimized().sql());
        assertNull(report.firstStep());
    }

    @Test
    void resolvesPostgresGroupingPerTableAndScope() throws Exception {
        String from = " FROM customer c JOIN orders o ON o.customer_id=c.id";
        String join = "SELECT c.id, c.name, count(*) AS n" + from + " GROUP BY c.id";
        for (String sql : new String[] {
                join, join.replace("c.name", "name").replace("JOIN", "LEFT JOIN"),
                join.replace("GROUP BY c.id", "GROUP BY 1"),
                join.replace("c.id,", "c.id AS buyer,").replace("GROUP BY c.id", "GROUP BY buyer"),
                "SELECT c.name, o.status" + from + " GROUP BY c.id, o.id",
                "SELECT c.id, count(*)" + from + " GROUP BY c.id ORDER BY c.name DESC NULLS LAST",
                "SELECT customer_id % 3 AS bucket, count(*) FROM orders GROUP BY ROLLUP(bucket)",
                "SELECT status AS label, count(*) FROM orders GROUP BY CUBE(label)",
                "SELECT customer_id AS buyer, count(*) FROM orders GROUP BY GROUPING SETS ((buyer), ())",
                "SELECT c.name, count(*) FROM customer c JOIN customer b ON c.id=b.id GROUP BY c.id",
                "SELECT c.name FROM advice_test.customer c JOIN orders o ON o.customer_id=c.id GROUP BY c.id",
                "SELECT c.name FROM customer c JOIN orders o USING(id) GROUP BY c.id",
                "SELECT id, c.name FROM customer c LEFT JOIN orders o USING(id) GROUP BY id",
                "SELECT id, c.name FROM orders o RIGHT JOIN customer c USING(id) GROUP BY id",
                "SELECT c.id, upper(c.name) FROM customer c JOIN orders o USING(id) GROUP BY id",
                "SELECT upper(c.name), count(*)" + from + " GROUP BY c.id",
                "SELECT c.name FROM customer c JOIN (SELECT customer_id FROM orders) b ON c.id=b.customer_id GROUP BY c.id",
                "SELECT c.k, c.label FROM customer c(k,label) GROUP BY k",
                "SELECT c.label, c.k FROM customer c(label,k) GROUP BY label",
                "SELECT id, name FROM customer NATURAL JOIN orders WHERE id > 0 GROUP BY id",
                "WITH customer AS (" + join + ") SELECT name FROM customer",
                "SELECT id FROM customer WHERE id IN (SELECT id FROM (" + join + ") AS q)",
                "SELECT customer_id % 3 AS bucket, count(*) FROM orders GROUP BY bucket",
                "SELECT name AS id, count(*) FROM customer GROUP BY id"
        }) {
            try (var statement = connection.createStatement()) {
                statement.executeQuery(sql).close();
            }
            var report = assertDoesNotThrow(() -> new Analyzer().analyze(sql, PostgresSchema.load(connection, sql)), sql);
            if (report.optimized().changed()) {
                preservesBagsAndOutputNamesOnPostgres(sql);
            }
        }
        for (String invalid : new String[] {
                "SELECT c.name" + from + " GROUP BY o.id",
                "SELECT c.name" + from + " GROUP BY o.customer_id",
                "SELECT c.id" + from + " GROUP BY c.id ORDER BY o.status",
                "SELECT c.name FROM customer c JOIN customer b ON c.id=b.id GROUP BY b.id",
                "SELECT c.name FROM customer c JOIN orders o USING(id) GROUP BY o.id",
                "SELECT c.name FROM customer c FULL JOIN orders o USING(id) GROUP BY id",
                "SELECT c.name FROM customer c RIGHT JOIN orders o USING(id) GROUP BY id",
                "SELECT o.status FROM customer c JOIN orders o USING(id) GROUP BY id",
                "SELECT c.name FROM customer c(name,id) GROUP BY id",
                "SELECT upper(c.name)" + from + " GROUP BY o.id",
                "SELECT c.name FROM (SELECT * FROM customer) c JOIN orders o ON c.id=o.customer_id GROUP BY c.id",
                "SELECT status AS customer_id, count(*) FROM orders GROUP BY customer_id",
                "SELECT c.name" + from + " GROUP BY ROLLUP(c.id)",
                "WITH customer AS (SELECT * FROM advice_test.customer) SELECT c.name" + from + " GROUP BY c.id",
                "SELECT c.name FROM (SELECT * FROM customer) c GROUP BY c.id"
        }) {
            assertPostgresRejects(invalid, "42803");
        }
        assertPostgresRejects("SELECT customer_id AS buyer, count(*) FROM orders GROUP BY buyer + 1", "42703");
        try (var statement = connection.createStatement()) {
            statement.execute("CREATE TEMP TABLE wide(id bigint PRIMARY KEY)");
        }
        assertPostgresRejects("SELECT c.name FROM customer c JOIN wide w USING(id) GROUP BY id", "42803");
    }

    @Test
    void recognizesThePostgresGroupingDependencyOnlyForTheEntireImmediatePrimaryKey() throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TEMP TABLE daily(region integer, stamp integer, total integer, PRIMARY KEY(region, stamp));
                    INSERT INTO daily VALUES (1, 1, 5), (1, 2, 6), (2, 2, 6);
                    CREATE TEMP TABLE alternate(k integer NOT NULL UNIQUE, v integer);
                    CREATE TEMP TABLE pending(k integer PRIMARY KEY DEFERRABLE, v integer);
                    """);
        }
        String query = "SELECT d.region, d.stamp, d.total AS n FROM daily d GROUP BY d.stamp, d.region HAVING count(*)=1";
        var report = new Analyzer().analyze(query, PostgresSchema.load(connection, query));
        assertEquals(query, report.optimized().sql());
        String nested = "SELECT t.n FROM (" + query + ") AS t";
        assertEquals(nested, new Analyzer().analyze(nested, PostgresSchema.load(connection, nested)).optimized().sql());
        preservesBagsAndOutputNamesOnPostgres(query
                + " UNION SELECT DISTINCT region, stamp, total FROM daily WHERE region = 1");
        for (String invalid : new String[] {
                "SELECT region, total FROM daily GROUP BY region",
                "SELECT k, v FROM alternate GROUP BY k",
                "SELECT k, v FROM pending GROUP BY k",
                "WITH daily AS (SELECT region, stamp, total FROM daily) SELECT region, stamp, total FROM daily GROUP BY region, stamp"
        }) {
            assertPostgresRejects(invalid, "42803");
        }
    }

    private void assertPostgresRejects(String invalid, String sqlState) throws Exception {
        var schema = PostgresSchema.load(connection, invalid);
        assertThrows(org.apache.calcite.tools.ValidationException.class, () -> new Analyzer().analyze(invalid, schema), invalid);
        var savepoint = connection.setSavepoint();
        try (var statement = connection.createStatement()) {
            var failure = assertThrows(java.sql.SQLException.class, () -> statement.executeQuery(invalid));
            assertEquals(sqlState, failure.getSQLState(), invalid);
        } finally {
            connection.rollback(savepoint);
        }
    }

    @Test
    void refusesToHideAnOverflowBehindPagination() throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TEMP TABLE numbers(id integer PRIMARY KEY, payload integer);
                    INSERT INTO numbers VALUES (-1, -1), (-2147483648, -2147483648);
                    """);
        }
        String sql = "SELECT * FROM (SELECT DISTINCT CASE WHEN payload > 0 THEN id ELSE ABS(id) END AS k "
                + "FROM numbers WHERE id < 0) d LIMIT 1";
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertFalse(result.optimized().changed(), result.optimized().sql());
        try (var statement = connection.createStatement()) {
            var failure = assertThrows(java.sql.SQLException.class, () -> statement.executeQuery(result.optimized().sql()));
            assertEquals("22003", failure.getSQLState());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT DISTINCT id FROM sliced WHERE 12 / payload > 0 LIMIT 1",
            "SELECT id FROM sliced WHERE 12 / payload > 0 GROUP BY id LIMIT 1",
            "SELECT * FROM (SELECT DISTINCT id FROM sliced WHERE 12 / payload > 0) d LIMIT 1",
            "SELECT * FROM (SELECT DISTINCT id, payload FROM sliced) d WHERE 12 / payload > 0 LIMIT 1",
            "SELECT DISTINCT d.id FROM (SELECT id, 12 / payload > 0 AS ok FROM sliced) d WHERE d.ok LIMIT 1",
            "SELECT * FROM (SELECT DISTINCT s.id, c.name FROM sliced s JOIN customer c "
                    + "ON s.id = c.id AND 12 / s.payload > 0) d LIMIT 1"
    })
    void keepsErrorsInPredicatesObservableUnderLimit(String sql) throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TEMP TABLE sliced(id integer PRIMARY KEY, payload integer);
                    INSERT INTO sliced VALUES (1, 1), (2, 0);
                    SET LOCAL enable_indexscan = off;
                    SET LOCAL enable_indexonlyscan = off;
                    """);
        }
        var report = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertEquals(sql, report.optimized().sql());
        assertNull(report.firstStep());
        assertTrue(report.rules().stream().noneMatch(r -> r.status() == Analyzer.Status.FOUND
                && r.ruleId().equals("redundant-distinct")));
        assertTrue(report.rules().stream().anyMatch(r -> r.status() == Analyzer.Status.UNSUPPORTED
                && r.explanation().contains("LIMIT")));
        try (var statement = connection.createStatement()) {
            var failure = assertThrows(java.sql.SQLException.class, () -> statement.executeQuery(report.optimized().sql()));
            assertEquals("22012", failure.getSQLState());
        }
    }

    @Test
    void stillRemovesDistinctUnderLimitForTotalPredicates() throws Exception {
        String sql = "SELECT DISTINCT id FROM orders WHERE status LIKE 'p%' AND customer_id > 0 ORDER BY id LIMIT 1";
        preservesBagsAndOutputNamesOnPostgres(sql);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT DISTINCT id FROM customer LIMIT 1",
            "SELECT DISTINCT id, name FROM customer ORDER BY name LIMIT 1",
            "SELECT id, name FROM customer GROUP BY id, name ORDER BY name OFFSET 1",
            "SELECT * FROM (SELECT DISTINCT id, name FROM customer) d ORDER BY name FETCH FIRST 1 ROW ONLY",
            "SELECT * FROM (SELECT DISTINCT id FROM customer LIMIT 1) d",
            "SELECT name, count(id) AS n FROM customer GROUP BY name ORDER BY n LIMIT 1"
    })
    void requiresAnUnambiguousPageBeforeChangingTheInput(String sql) throws Exception {
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertEquals(sql, result.optimized().sql());
        assertNull(result.firstStep());
        assertTrue(result.rules().stream().anyMatch(rule -> rule.ruleId().equals("page-order")
                && rule.explanation().contains("ORDER BY")));
    }

    @Test
    void recognizesTheKeyThroughAnOrderedProjection() throws Exception {
        preservesBagsAndOutputNamesOnPostgres("SELECT DISTINCT id, name FROM customer ORDER BY id OFFSET 1 LIMIT 2");
        preservesBagsAndOutputNamesOnPostgres("SELECT name, count(id) AS n FROM customer GROUP BY name ORDER BY name LIMIT 1");
    }

    @Test
    void preservesTiesInTheObservableOrderEvenWithoutLimit() throws Exception {
        String sql = "SELECT DISTINCT id, name FROM customer ORDER BY name";
        keepsObservableSources(sql);
        preservesBagsAndOutputNamesOnPostgres(sql + ", id");
    }

    @Test
    void followsOrderedKeysThroughGroupedJoinsButNotAcrossANullExtension() throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TEMP TABLE payment(customer_id integer, amount integer);
                    INSERT INTO payment VALUES (1, 5), (1, 3), (2, 1);
                    """);
        }
        String query = "SELECT o.id, c.name, count(o.id) AS n FROM orders o "
                + "JOIN customer c ON o.customer_id=c.id LEFT JOIN payment p ON p.customer_id=c.id "
                + "GROUP BY o.id,c.name ORDER BY o.id";
        preservesBagsAndOutputNamesOnPostgres(query);
        preservesBagsAndOutputNamesOnPostgres(query.replace("JOIN customer", "LEFT JOIN customer"));
        String repeated = "SELECT o.id, c.name, count(o.id) AS n FROM orders o "
                + "LEFT JOIN payment p ON p.customer_id=o.customer_id "
                + "LEFT JOIN customer c ON o.customer_id=c.id GROUP BY o.id,c.name ORDER BY o.id";
        preservesBagsAndOutputNamesOnPostgres(repeated);
        keepsObservableSources(repeated.replace("=c.id GROUP", "=c.id AND p.amount>3 GROUP"));
        keepsObservableSources(query.replace("ORDER BY o.id", "ORDER BY c.name"));
        String outer = "SELECT DISTINCT o.id, c.id AS cid FROM orders o LEFT JOIN customer c "
                + "ON c.id=o.customer_id ORDER BY c.id";
        keepsObservableSources(outer);
        keepsObservableSources(outer + " LIMIT 1");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT DISTINCT c.id FROM customer c JOIN orders o ON o.customer_id=c.id AND 12 / (o.id-c.id-1) <> 0",
            "SELECT DISTINCT c.id FROM customer c JOIN orders o ON o.customer_id=c.id WHERE 12 / (o.id-c.id-1) <> 0",
            "SELECT DISTINCT c.id FROM customer c LEFT JOIN orders o ON o.customer_id=c.id WHERE 12 / (o.id-c.id-1) <> 0"
    })
    void doesNotHideAnErrorInALaterMatchByUsingExists(String sql) throws Exception {
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertEquals(sql, result.optimized().sql());
        assertTrue(result.rules().stream().noneMatch(r -> r.status() == Analyzer.Status.FOUND));
        try (var statement = connection.createStatement()) {
            var failure = assertThrows(java.sql.SQLException.class, () -> statement.executeQuery(result.optimized().sql()));
            assertEquals("22012", failure.getSQLState());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"id + 1", "id - 1", "id * 2", "1 / id", "id::smallint"})
    void doesNotUseAProjectedKeyToIgnoreAnErrorInAnotherColumn(String expression) throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("INSERT INTO orders(id) VALUES (0), (-2147483648), (2147483647)");
        }
        String sql = "SELECT * FROM (SELECT DISTINCT id, " + expression + " AS k FROM orders) d LIMIT 1";
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertEquals(sql, result.optimized().sql());
        try (var statement = connection.createStatement()) {
            var failure = assertThrows(java.sql.SQLException.class, () -> statement.executeQuery(result.optimized().sql()));
            assertEquals(expression.contains("/") ? "22012" : "22003", failure.getSQLState());
        }
    }

    @Test
    void followsThreeValuedCaseBranchesInNullableKeyFilters() throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TEMP TABLE edges(a integer, b integer, UNIQUE (a,b));
                    INSERT INTO edges VALUES (NULL,-1), (NULL,-1), (0,-2), (0,-3), (0,NULL), (0,NULL);
                    """);
        }
        preservesBagsAndOutputNamesOnPostgres(
                "SELECT DISTINCT b FROM edges WHERE COALESCE(a,b)=0 AND b<0");
        preservesBagsAndOutputNamesOnPostgres(
                "SELECT DISTINCT b FROM edges WHERE (CASE WHEN a=0 THEN b<0 ELSE FALSE END)");
        assertKeepsDistinct("SELECT DISTINCT b FROM edges WHERE COALESCE(a,0)=0 AND b=-1");
    }

    @Test
    void appliesANullableCompositeIndexOnlyOnItsNonNullDomain() throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TEMP TABLE lookup(tenant integer NOT NULL, code integer, label text);
                    CREATE UNIQUE INDEX lookup_key ON lookup(tenant, code) INCLUDE (label);
                    INSERT INTO lookup VALUES (1,NULL,'a'), (1,NULL,'b'), (1,7,'one'), (2,7,'two');
                    """);
        }
        String drop = "SELECT DISTINCT code FROM lookup WHERE tenant=1 AND code IS NOT NULL";
        preservesBagsAndOutputNamesOnPostgres(drop);
        var advice = new Analyzer().analyze(drop, PostgresSchema.load(connection, drop));
        var proof = advice.properties().stream().filter(p -> p.kind().equals("distinct")).findFirst().orElseThrow();
        assertTrue(proof.reason().contains("UNIQUE (\"tenant\", \"code\")"), proof.reason());
        String empty = drop + " AND tenant=2";
        assertTrue(new Analyzer().analyze(empty, PostgresSchema.load(connection, empty)).properties().stream()
                .noneMatch(p -> p.reason().contains("UNIQUE")));
        assertKeepsDistinct("SELECT DISTINCT tenant, code FROM lookup WHERE code IS NULL");
        assertKeepsDistinct("SELECT DISTINCT code FROM lookup WHERE code = 7");
        preservesBagsAndOutputNamesOnPostgres("SELECT DISTINCT c.id, l.label FROM customer c "
                + "LEFT JOIN lookup l ON l.tenant=1 AND l.code=c.id");
    }

    @Test
    void treatsNullsNotDistinctAsAKeyWithoutInferringNotNull() throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TEMP TABLE registry(k integer UNIQUE NULLS NOT DISTINCT);
                    INSERT INTO registry VALUES (NULL),(1),(2);
                    """);
        }
        preservesBagsAndOutputNamesOnPostgres("SELECT DISTINCT k FROM registry");
        var unique = "SELECT DISTINCT k FROM registry";
        assertTrue(new Analyzer().analyze(unique, PostgresSchema.load(connection, unique)).properties().stream()
                .anyMatch(p -> p.reason().contains("NULLS NOT DISTINCT")));
        var sql = "SELECT k FROM registry WHERE k IS NULL";
        var analysis = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertTrue(analysis.properties().stream().noneMatch(r -> r.status() == PropertyAnalysis.Status.PROVED));
    }

    @Test
    void appliesTheSameConditionalKeyInTheGuardedDag() throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TEMP TABLE bucket(k integer UNIQUE);
                    INSERT INTO bucket VALUES (NULL), (NULL), (1), (2), (3), (4), (5);
                    """);
        }
        String sql = "SELECT k FROM bucket WHERE k=1 UNION SELECT k FROM bucket WHERE k=2 "
                + "UNION SELECT k FROM bucket WHERE k=3 UNION SELECT k FROM bucket WHERE k=4 "
                + "UNION SELECT k FROM bucket WHERE k=5";
        var analysis = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        var union = analysis.properties().stream().filter(p -> p.kind().equals("union")).findFirst().orElseThrow();
        assertEquals("guarded DAG", union.representation());
        assertEquals(PropertyAnalysis.Status.PROVED, union.status());
        var withNulls = sql.replace("k=5", "k IS NULL");
        var repeated = new Analyzer().analyze(withNulls, PostgresSchema.load(connection, withNulls));
        assertTrue(repeated.properties().stream().filter(p -> p.kind().equals("union")).findFirst().orElseThrow()
                .status() != PropertyAnalysis.Status.PROVED);
    }

    @Test
    void preservesDistinctWithNondeterministicCollation() throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE COLLATION probe_ci (provider = icu, locale = 'und-u-ks-level2', deterministic = false);
                    CREATE TEMP TABLE uncertain (id int PRIMARY KEY, payload int, k varchar(12) COLLATE probe_ci);
                    INSERT INTO uncertain VALUES (42, 1, 'a'), (43, 1, 'A'), (44, 2, 'b');
                    CREATE TEMP TABLE collated_keys (k varchar(12) COLLATE probe_ci NOT NULL);
                    CREATE UNIQUE INDEX ON collated_keys (k COLLATE "C");
                    INSERT INTO collated_keys VALUES ('a'), ('A');
                    CREATE TEMP TABLE binary_keys (k varchar(12) PRIMARY KEY);
                    INSERT INTO binary_keys VALUES ('a'), ('A');
                    """);
        }
        assertKeepsDistinct("SELECT DISTINCT payload FROM uncertain WHERE k = 'a' AND k = 'A'");
        assertKeepsDistinct("SELECT DISTINCT k FROM collated_keys");
        String join = "SELECT DISTINCT a.id FROM uncertain a JOIN binary_keys b ON a.k = b.k";
        var result = new Analyzer().analyze(join, PostgresSchema.load(connection, join));
        try (var statement = connection.createStatement(); var rows = statement.executeQuery(result.optimized().sql())) {
            var ids = new java.util.ArrayList<Integer>();
            while (rows.next()) {
                ids.add(rows.getInt(1));
            }
            assertEquals(java.util.List.of(42, 43), ids.stream().sorted().toList());
        }
        preservesBagsAndOutputNamesOnPostgres("""
                SELECT COUNT(*) AS n FROM (
                  SELECT DISTINCT k FROM uncertain
                  UNION
                  SELECT k FROM uncertain WHERE payload = 2
                ) d
                """.strip());
    }

    @Test
    void preservesDistinctWhenUpperDependsOnColumnCollation() throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE COLLATION probe_tr (provider = icu, locale = 'tr', deterministic = true);
                    CREATE COLLATION probe_en (provider = icu, locale = 'en', deterministic = true);
                    CREATE TEMP TABLE uncertain (
                      id int PRIMARY KEY, payload int, k varchar(12) COLLATE probe_tr, z varchar(12) COLLATE probe_en
                    );
                    INSERT INTO uncertain VALUES (1, 1, 'i', 'i'), (2, 1, 'i', 'i');
                    """);
        }
        assertKeepsDistinct("""
                SELECT DISTINCT payload FROM uncertain
                WHERE k = 'i' AND z = 'i' AND UPPER(k) = 'İ' AND UPPER(z) = 'I'
                """.strip());
    }

    private void assertKeepsDistinct(String sql) throws Exception {
        assertKeepsDistinct(sql, 1, 2);
    }

    private void assertKeepsDistinct(String sql, int withDistinct, int withoutDistinct) throws Exception {
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertEquals(sql, result.optimized().sql());
        assertTrue(result.properties().stream().noneMatch(p -> p.status() == PropertyAnalysis.Status.PROVED));
        try (var statement = connection.createStatement(); var rows = statement.executeQuery("""
                SELECT (SELECT count(*) FROM (%s) before_edit),
                       (SELECT count(*) FROM (%s) after_edit)
                """.formatted(sql, sql.replace("SELECT DISTINCT", "SELECT")))) {
            assertTrue(rows.next());
            assertEquals(withDistinct, rows.getInt(1));
            assertEquals(withoutDistinct, rows.getInt(2));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "CREATE TABLE uncertain (id integer UNIQUE); INSERT INTO uncertain VALUES (NULL),(NULL)",
            "CREATE TABLE uncertain (id integer NOT NULL); CREATE UNIQUE INDEX subset ON uncertain(id) WHERE id>0; INSERT INTO uncertain VALUES (-1),(-1)",
            "CREATE TABLE uncertain (id integer NOT NULL UNIQUE DEFERRABLE INITIALLY DEFERRED); INSERT INTO uncertain VALUES (1),(1)",
            "CREATE TABLE uncertain (id integer PRIMARY KEY); CREATE TABLE child () INHERITS (uncertain); INSERT INTO uncertain VALUES(1); INSERT INTO child VALUES(1)"
    })
    void doesNotTreatConditionalOrDeferredUniquenessAsBagKey(String ddl) throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute(ddl);
        }
        String sql = "SELECT DISTINCT id FROM uncertain";
        var advice = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertFalse(advice.optimized().changed());
        assertTrue(advice.rules().stream().noneMatch(rule -> rule.status() == Analyzer.Status.FOUND));
    }

    @Test
    void resolvesQuotedSchemaAndDroppedColumnPositions() throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE advice_test."Mixed Case" (obsolete text, "Key" integer PRIMARY KEY, value text);
                    ALTER TABLE advice_test."Mixed Case" DROP COLUMN obsolete;
                    INSERT INTO advice_test."Mixed Case" VALUES (1,'a'),(2,'a');
                    """);
        }
        String sql = "SELECT DISTINCT \"Key\" FROM advice_test.\"Mixed Case\"";
        var advice = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertTrue(advice.optimized().changed());
        try (var statement = connection.createStatement(); var rows = statement.executeQuery(advice.optimized().sql())) {
            assertTrue(rows.next());
            assertEquals(1, rows.getInt(1));
            assertTrue(rows.next());
            assertEquals(2, rows.getInt(1));
            assertFalse(rows.next());
        }
    }

    @Test
    void bindsAllRequestedRelationsInOneCatalogSnapshotWithoutReusingOldKeys() throws Exception {
        String table = "\"Сводка, \"\"май\"\"\"";
        try (var s = connection.createStatement()) {
            s.execute("CREATE TABLE " + table + " (obsolete int, code integer NOT NULL, \"Заказ\" integer, ref text[]);"
                    + "ALTER TABLE " + table + " DROP COLUMN obsolete;"
                    + "INSERT INTO " + table + "(code) VALUES (10), (11);");
        }
        String query = "SELECT DISTINCT code FROM " + table;
        keepsObservableSources(query);
        try (var s = connection.createStatement()) {
            s.execute("ALTER TABLE " + table + " ADD CONSTRAINT code_key UNIQUE(code)");
        }
        preservesBagsAndOutputNamesOnPostgres(query);
        String joined = "SELECT t.code, c.name, o.status FROM " + table
                + " t JOIN advice_test.orders o ON o.id=t.\"Заказ\" JOIN customer c ON o.customer_id=c.id";
        var schema = PostgresSchema.load(connection, joined);
        assertEquals(java.util.Set.of("Сводка, \"май\"", "customer"), schema.getTableNames());
        assertNotNull(schema.getSubSchema("advice_test").getTable("orders"));
        assertEquals(3, new Analyzer().analyze(joined, schema).tree().fields().size());
        try (var s = connection.createStatement()) {
            s.execute("ALTER TABLE " + table + " DROP CONSTRAINT code_key");
        }
        keepsObservableSources(query);
        var error = assertThrows(IllegalArgumentException.class, () -> PostgresSchema.load(connection,
                "SELECT c.id FROM customer c JOIN absent a ON c.id=a.id"));
        assertTrue(error.getMessage().contains("absent"));
    }

    @Test
    void loadsOnlyReferencedTablesUsingConnectionSearchPath() throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE unrelated (payload jsonb); CREATE TABLE customer_shadow (id integer)");
        }
        String sql = "SELECT DISTINCT id FROM customer";
        var schema = PostgresSchema.load(connection, sql);
        assertEquals(java.util.Set.of("customer"), schema.getTableNames());
        assertTrue(new Analyzer().analyze(sql, schema).optimized().changed());
    }

    @Test
    void doesNotUseNestedJoinFindingToRewriteOuterJoin() throws Exception {
        String sql = "SELECT c.id FROM customer c LEFT JOIN (SELECT b.customer_id FROM orders b "
                + "LEFT JOIN customer x ON b.customer_id=x.id WHERE x.name='Alice') o ON c.id=o.customer_id";
        var advice = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertTrue(advice.rules().stream().anyMatch(rule -> rule.ruleId().equals("left-join-filter")));
        assertFalse(advice.optimized().changed());
    }

    @Test
    void bindsPostgresCastsBeforeComparisonsAndConjunctions() throws Exception {
        for (String predicate : new String[] {
                "id = 1::integer", "id > 1.5::numeric(8,2)", "id = 1::int::numeric",
                "id = (1 + 1)::int8", "id > 1::double precision", "id > 0 AND id::text = '1'",
                "id >= 1 AND id = customer_id::bigint"
        }) {
            String sql = "SELECT DISTINCT id FROM orders WHERE " + predicate;
            preservesBagsAndOutputNamesOnPostgres(sql);
            assertEquals(sql.replace("DISTINCT ", "") + ";",
                    new Analyzer().analyze(sql, PostgresSchema.load(connection, sql)).optimized().sql());
        }
    }

    @Test
    void quotesOnlyIdentifiersThatCollideWithThePlanningGrammar() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE daily(date date, id integer PRIMARY KEY);
                    INSERT INTO daily VALUES ('2024-02-29', 1), ('2024-03-01', 2);
                    """);
        }
        String sql = "SELECT DISTINCT d.id, d.date FROM daily d WHERE date > DATE '2024-02-28' /* date */";
        preservesBagsAndOutputNamesOnPostgres(sql);
        assertEquals(sql.replace("DISTINCT ", "") + ";",
                new Analyzer().analyze(sql, PostgresSchema.load(connection, sql)).optimized().sql());
        String nested = "SELECT new.date FROM (SELECT date FROM daily) AS new";
        assertEquals("SELECT new.date\nFROM daily AS new;",
                new Analyzer().analyze(nested, PostgresSchema.load(connection, nested)).optimized().sql());
        preservesBagsAndOutputNamesOnPostgres(nested);
        keepsObservableSources(nested.replace("FROM daily", "FROM daily WHERE date IS NOT NULL"));
    }

    @Test
    void distinguishesStringLiteralsFromIncompatibleTypedColumns() throws Exception {
        for (String invalid : new String[] {
                "SELECT DISTINCT id FROM orders WHERE status >= 1",
                "SELECT DISTINCT id FROM orders WHERE customer_id = status",
                "SELECT o.id FROM orders o JOIN customer c ON o.status=c.id",
                "SELECT DISTINCT id FROM customer WHERE id IN (SELECT status FROM orders)",
                "SELECT id FROM customer WHERE id = TRUE",
                "SELECT id FROM customer WHERE id = CAST('1' AS text)",
                "SELECT id FROM orders WHERE status + id > 0",
                "SELECT SUM(status) FROM orders"
        }) {
            assertPostgresRejects(invalid, "42883");
        }
        assertPostgresRejects("SELECT DISTINCT id FROM customer UNION SELECT DISTINCT status FROM orders", "42804");
        assertPostgresRejects("SELECT max(id > 0) FROM customer", "42883");
        assertPostgresRejects("SELECT min(id > 0) FROM customer", "42883");
        assertPostgresRejects("SELECT id FROM customer WHERE id = 'null'", "22P02");
        assertPostgresRejects("SELECT id FROM customer WHERE '' <> id", "22P02");
        assertPostgresRejects("SELECT id FROM customer WHERE id IN ('1', 'x')", "22P02");
        assertPostgresRejects("SELECT id FROM customer WHERE id BETWEEN '0' AND '2147483648'", "22003");
        assertPostgresRejects("SELECT id FROM customer WHERE id IS DISTINCT FROM '2.0'", "22P02");
        for (String sql : new String[] {
                "SELECT DISTINCT id FROM orders WHERE customer_id = '1'",
                "SELECT DISTINCT id FROM orders WHERE status = CAST(1 AS text)",
                "SELECT DISTINCT id FROM customer WHERE id IN ('1', '3')",
                "SELECT DISTINCT id FROM customer WHERE id IN ('0x_01', '0b1_0', '0o3')",
                "SELECT DISTINCT id FROM customer WHERE id = CAST('1' AS integer)"
        }) {
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
    }

    @Test
    void acceptsPostgresNumericDomainsWithoutProvingCastsInjective() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE pricing(id numeric PRIMARY KEY, n numeric(50,20), units int, cents bigint);
                    INSERT INTO pricing VALUES (1.11, 0.05, 2, 100), (1.12, NULL, 1, 200),
                      (1.13, 123456789012345678901234.56789123456789123456, 1, 500);
                    """);
        }
        String sql = "SELECT avg(id) AS a, sum(units) AS b, sum(cents) AS c, sum(n) AS d "
                + "FROM pricing WHERE id>1 AND units*n>0";
        var report = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        var fields = report.tree().fields();
        assertTrue(fields.get(0).startsWith("a: DECIMAL"), fields.toString());
        assertTrue(fields.get(1).startsWith("b: BIGINT"), fields.toString());
        assertTrue(fields.get(2).startsWith("c: DECIMAL"), fields.toString());
        assertTrue(fields.get(3).startsWith("d: DECIMAL"), fields.toString());
        String raw = "SELECT id, n FROM pricing";
        var typed = new Analyzer().analyze(raw, PostgresSchema.load(connection, raw)).tree().fields();
        assertEquals("id: DECIMAL NOT NULL", typed.get(0));
        assertEquals("n: DECIMAL(50, 20)", typed.get(1));
        preservesBagsAndOutputNamesOnPostgres("SELECT DISTINCT id, n FROM pricing WHERE id > 1");
        assertKeepsDistinct("SELECT DISTINCT CAST(id AS numeric(19,0)) FROM pricing", 1, 3);
    }

    @Test
    void carriesPostgresLabelsAcrossDerivedSetsAndNestedCtes() throws Exception {
        String repeated = "WITH q AS (SELECT max(id),max(customer_id) FROM orders) SELECT * FROM q";
        assertDoesNotThrow(() -> new Analyzer().analyze(repeated, PostgresSchema.load(connection, repeated)));
        for (String sql : new String[] {
                "SELECT d.count FROM (SELECT count(*) FROM orders) d",
                "WITH q AS (SELECT min(id)::bigint FROM customer) SELECT q.min FROM q",
                "SELECT d.count FROM (SELECT count(*) FILTER (WHERE id>0) FROM orders) d",
                "SELECT d.max FROM (SELECT max(id) OVER () FROM customer) d",
                "SELECT x.name FROM (SELECT name::text FROM customer) x",
                "SELECT x.name FROM (SELECT name::text FROM customer UNION ALL SELECT status::text FROM orders) x",
                "WITH q AS (SELECT id::bigint FROM customer UNION ALL SELECT id::bigint FROM orders) "
                        + "SELECT id FROM q",
                "SELECT d.id FROM (SELECT id::int8::text FROM customer) d"
        }) {
            var report = assertDoesNotThrow(() -> new Analyzer().analyze(sql, PostgresSchema.load(connection, sql)), sql);
            try (var s = connection.prepareStatement(sql)) {
                assertTrue(report.tree().fields().getFirst().startsWith(s.getMetaData().getColumnLabel(1) + ": "), sql);
            }
        }
    }

    @Test
    void groupsSubstringsWithPostgresTextCoercion() throws Exception {
        String sql = "WITH q AS (SELECT id,name FROM customer) "
                + "SELECT substring(name, 1, 2), count(*) FROM q GROUP BY substring(name, 1, 2) "
                + "ORDER BY substring(name::text, 1, 2)::text";
        try (var s = connection.createStatement()) {
            s.executeQuery(sql).close();
        }
        keepsObservableSources(sql);
        assertPostgresRejects(sql.replace("name::text, 1, 2", "name::text, 1, 3"), "42803");
        assertPostgresRejects(sql.replace("name::text", "CAST(name AS varchar(1))"), "42803");
        assertPostgresRejects("WITH q AS (SELECT id,name FROM customer) SELECT id,name FROM q GROUP BY id", "42803");
    }

    @Test
    void modelsPostgresDistinctOnWithoutExposingQualifyOrChoosingATie() throws Exception {
        String selection = "SELECT DISTINCT ON (customer_id) customer_id, status FROM orders";
        for (String sql : new String[] {
                selection, selection + " ORDER BY customer_id",
                "SELECT DISTINCT ON (o.customer_id) o.* FROM orders o ORDER BY o.customer_id, o.status",
                "SELECT DISTINCT ON (buyer) customer_id AS buyer, id FROM orders ORDER BY buyer"
        }) {
            var risk = reviewRule(sql, "distinct-on-order", Analyzer.Category.RISK);
            assertNull(risk.alternativeSql());
        }
        String ordered = selection + " ORDER BY customer_id NULLS FIRST, id DESC";
        var parsed = new Analyzer().analyze(ordered, PostgresSchema.load(connection, ordered));
        assertTrue(parsed.plan().contains("ROW_NUMBER"), parsed.plan());
        assertEquals(ordered, parsed.optimized().sql());
        noReviewRule(ordered, "distinct-on-order");
        noReviewRule(selection + " ORDER BY customer_id, status", "distinct-on-order");
        noReviewRule("SELECT DISTINCT ON (customer_id) customer_id FROM orders", "distinct-on-order");
        preservesBagsAndOutputNamesOnPostgres("SELECT DISTINCT ON (id) status FROM orders");
        preservesBagsAndOutputNamesOnPostgres("SELECT DISTINCT ON (1) id, status FROM orders ORDER BY 1 DESC LIMIT 3");
        keepsObservableSources("SELECT DISTINCT ON (id) status FROM orders LIMIT 2");
        assertThrows(org.apache.calcite.sql.parser.SqlParseException.class,
                () -> PostgresSchema.load(connection, selection + " ORDER BY id, customer_id"));
    }

    @Test
    void doesNotTreatNullsAsCoveredByAnOrdinaryUniqueDistinctOnKey() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE TEMP TABLE directory(k integer UNIQUE, val text);
                    INSERT INTO directory VALUES (NULL,'A'),(NULL,'B'),(1,'A'),(2,'A');
                    """);
        }
        String sql = "SELECT DISTINCT ON (k) val FROM directory";
        reviewRule(sql, "distinct-on-order", Analyzer.Category.RISK);
        preservesBagsAndOutputNamesOnPostgres(sql + " WHERE k IS NOT NULL");
        preservesBagsAndOutputNamesOnPostgres(sql + " WHERE k>0 ORDER BY k, val");
    }

    @Test
    void preservesDeclaredDecimalPrecisionAndTimestampFraction() throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE typed (id integer PRIMARY KEY, amount numeric(12,4), created timestamp(6))");
        }
        String sql = "SELECT DISTINCT id, amount, created FROM typed";
        var advice = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertTrue(advice.tree().fields().get(1).contains("DECIMAL(12, 4)"));
        assertTrue(advice.tree().fields().get(2).contains("TIMESTAMP(6)"));
    }

    @Test
    void modelsPostgresJsonExtractionAndPresenceOnlyForTypedOperands() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("CREATE TABLE documents(id int PRIMARY KEY, payload jsonb NOT NULL, raw_data json, label text)");
        }
        for (String sql : new String[] {
                "SELECT payload->'list'->0->>'name' AS title FROM documents",
                "SELECT raw_data->'key'->>-1 AS value_text FROM documents",
                "SELECT DISTINCT id FROM documents WHERE payload ? 'flag'",
                "SELECT id FROM documents WHERE payload @> '{\"flag\":true}'::jsonb",
                "SELECT id FROM documents WHERE (payload->>'score')::int >= 1",
                "SELECT payload #>> '{items,0,title}' AS item FROM documents WHERE payload ?| ARRAY['a','b']",
                "SELECT DISTINCT ON (payload->>'tenant') id FROM documents ORDER BY payload->>'tenant', id",
                "SELECT DISTINCT ON (raw_data->>'k') id FROM documents",
                "SELECT x.\"?column?\" FROM (SELECT raw_data #> ARRAY['a','b'] FROM documents) x",
                "SELECT jsonb_typeof(payload->'data') AS kind FROM documents",
                "SELECT jsonb_typeof('{\"k\":2}'), json_array_length('[null, 1]')",
                "SELECT jsonb_extract_path_text('{\"k\":\"x\"}', 'k'), json_strip_nulls(NULL)",
                "SELECT '\"\\u0000\"'::json, '\"\\uD834\\uDD1E\"'::jsonb",
                "SELECT id FROM documents WHERE payload @> jsonb_build_object('id',id)",
                "SELECT CAST('{}' AS jsonb) AS data",
                "WITH q AS (SELECT payload->'child' AS v FROM documents) SELECT v->>'name' AS name FROM q"
        }) {
            var report = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
            assertEquals(sql, report.optimized().sql());
            assertTrue(report.rules().stream().anyMatch(r -> r.ruleId().equals("json-operator")));
            try (var statement = connection.createStatement()) {
                statement.executeQuery(sql).close();
            }
        }
        String path = "SELECT payload->'k' AS data, payload->>'k' AS name FROM documents";
        var fields = new Analyzer().analyze(path, PostgresSchema.load(connection, path)).tree().fields();
        assertEquals("data: JSONB", fields.get(0));
        assertEquals("name: VARCHAR", fields.get(1));
        assertPostgresRejects("SELECT label->>'key' FROM documents", "42883");
        assertPostgresRejects("SELECT raw_data ? 'key' FROM documents", "42883");
        assertPostgresRejects("SELECT payload #>> ARRAY[1,2] FROM documents", "42883");
        assertPostgresRejects("SELECT jsonb_array_length(raw_data) FROM documents", "42883");
        assertPostgresRejects("SELECT jsonb_typeof(label) FROM documents", "42883");
        assertPostgresRejects("SELECT '{}'::text::jsonb, jsonb_typeof('bad')", "22P02");
        assertPostgresRejects("SELECT '[] true'::json", "22P02");
        assertPostgresRejects("SELECT '\"\\u0000\"'::jsonb", "22P05");
        assertPostgresRejects("SELECT '1e150000'::jsonb", "22003");
        assertPostgresRejects("SELECT id->0 FROM documents", "42883");
        preservesBagsAndOutputNamesOnPostgres("SELECT DISTINCT id FROM documents WHERE label='a->b'");
    }

    @Test
    void plansTypedJsonSubscriptsAndDocumentOperations() throws Exception {
        try (var stmt = connection.createStatement()) {
            stmt.execute("CREATE TEMP TABLE documents(id int PRIMARY KEY, payload jsonb NOT NULL, "
                    + "plain_doc json, tag text, items int[])");
            stmt.execute("INSERT INTO documents VALUES (1, '{\"list\":[1]}', '{}', 'list', ARRAY[2,3])");
        }
        for (String expr : new String[] {"payload['list'][0]", "payload[tag]", "payload[id]", "payload['missing']",
                "payload - tag", "payload['list'] - 0", "payload - ARRAY['a','b']", "payload || payload",
                "payload || '{\"flag\":true}'", "'{}'::jsonb || payload"}) {
            String sql = "SELECT DISTINCT id, " + expr + " AS data FROM documents";
            var report = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
            assertEquals(sql, report.optimized().sql());
            assertTrue(report.rules().stream().anyMatch(r -> r.ruleId().equals("json-operator")), expr);
            assertTrue(report.tree().fields().get(1).startsWith("data: JSONB"), report.tree().fields().toString());
            try (var stmt = connection.createStatement(); var rows = stmt.executeQuery(sql)) {
                assertEquals("jsonb", rows.getMetaData().getColumnTypeName(2));
            }
        }
        String expression = "SELECT payload['missing'] AS missing FROM documents";
        assertEquals("missing: JSONB", new Analyzer().analyze(expression, PostgresSchema.load(connection, expression))
                .tree().fields().getFirst());
        assertPostgresRejects("SELECT plain_doc['a'] FROM documents", "42804");
        assertPostgresRejects("SELECT payload[true] FROM documents", "42804");
        assertPostgresRejects("SELECT payload[1::bigint] FROM documents", "42804");
        assertPostgresRejects("SELECT payload - 2::bigint FROM documents", "42883");
        assertPostgresRejects("SELECT payload || 'not json' FROM documents", "22P02");
        // A valid operator can still fail when an actual document is an object.
        keepsObservableSources("SELECT DISTINCT id FROM documents WHERE (payload - 1) IS NOT NULL");
        preservesBagsAndOutputNamesOnPostgres("SELECT DISTINCT id FROM documents WHERE items[1]=2");
    }

    @Test
    void distinguishesPostgresArrayDimensionsElementsAndContainment() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("CREATE TEMP TABLE lists (id int PRIMARY KEY, ids int[] NOT NULL, tags text[], code text, wide bigint)");
            s.execute("INSERT INTO lists VALUES (1, ARRAY[1,NULL,3], ARRAY['abc'], 'abc', 4294967296)");
        }
        String sql = "SELECT array_length(ids,1) AS n, array_position(ids,NULL) AS first_null, "
                + "array_positions(ids,id) AS all_ids, array_append(ids,wide) AS extended, "
                + "array_remove(tags,code) AS filtered, array_cat(ids,ids) AS combined, "
                + "array_to_string(tags,',') AS joined FROM lists "
                + "WHERE ids && ARRAY[1] AND tags @> ARRAY['abc'] AND ARRAY[1] <@ ids";
        try (var s = connection.createStatement(); var rows = s.executeQuery(sql)) {
            assertTrue(rows.next());
            assertEquals(2, rows.getInt(2));
            assertEquals("int8", rows.getArray(4).getBaseTypeName());
        }
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertEquals(sql, result.optimized().sql());
        assertEquals("n: INTEGER", result.tree().fields().getFirst());
        assertEquals("all_ids: INTEGER NOT NULL ARRAY", result.tree().fields().get(2));
        assertEquals("extended: BIGINT ARRAY", result.tree().fields().get(3));
        assertEquals("filtered: VARCHAR ARRAY", result.tree().fields().get(4));
        keepsObservableSources("SELECT DISTINCT id FROM lists WHERE ids @> ARRAY[1]");
        assertPostgresRejects("SELECT array_length(id,1) FROM lists", "42883");
        assertPostgresRejects("SELECT array_length(ids,wide) FROM lists", "42883");
        assertPostgresRejects("SELECT array_position(ids,code) FROM lists", "42883");
        assertPostgresRejects("SELECT tags && ids FROM lists", "42883");
    }

    @Test
    void typesPostgresBitMasksSlicesAndQuantifiedPatternsOnThePlanningCopy() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("CREATE TEMP TABLE masks(s smallint, i int, n bigint, flag boolean, ids int[], patterns text[], label text)");
        }
        String bits = "SELECT s & '2' AS small_mask, n | i AS wide_mask, i # s AS folded, "
                + "s << i AS shifted, n >> 2 AS upper_bits, ~i AS inverted FROM masks";
        keepsObservableSources("SELECT label ILIKE ALL (patterns) FROM masks");
        String slices = "SELECT ids[1:3] AS middle_ids, ids[:i] AS head_ids, ids[2:] AS tail_ids, "
                + "label LIKE ANY (patterns) AS ok, label NOT ILIKE ALL (ARRAY['a%', 'b%']) AS other FROM masks";
        try (var statement = connection.createStatement()) {
            statement.executeQuery(bits).close();
            statement.executeQuery(slices).close();
        }
        var a = new Analyzer().analyze(bits, PostgresSchema.load(connection, bits));
        var b = new Analyzer().analyze(slices, PostgresSchema.load(connection, slices));
        assertEquals(bits, a.optimized().sql());
        assertEquals(slices, b.optimized().sql());
        assertEquals(java.util.List.of("small_mask: SMALLINT", "wide_mask: BIGINT", "folded: INTEGER",
                "shifted: SMALLINT", "upper_bits: BIGINT", "inverted: INTEGER"), a.tree().fields());
        assertEquals(java.util.List.of("middle_ids: INTEGER ARRAY", "head_ids: INTEGER ARRAY",
                "tail_ids: INTEGER ARRAY", "ok: BOOLEAN", "other: BOOLEAN"), b.tree().fields());
        assertPostgresRejects("SELECT i << n FROM masks", "42883");
        assertPostgresRejects("SELECT flag | i FROM masks", "42883");
        assertPostgresRejects("SELECT label ILIKE ANY(ids) FROM masks", "42883");
        assertPostgresRejects("SELECT ids[label:2] FROM masks", "42804");
        keepsObservableSources("SELECT label ~ '^a' FROM masks");
    }

    @Test
    void preservesArrayCastBoundariesAndInfersTextArraysForStringLiterals() throws Exception {
        String sql = "SELECT ARRAY[]::integer[] AS a, '{}'::text[] AS b, '{1,2,-3}'::int[] AS c, "
                + "array_append(ARRAY['a','b'],'longer') AS extended, ARRAY[1,2]::bigint[] AS wide";
        try (var s = connection.createStatement(); var rows = s.executeQuery(sql)) {
            assertTrue(rows.next());
            assertEquals("text", rows.getArray(4).getBaseTypeName());
            assertEquals("int8", rows.getArray(5).getBaseTypeName());
        }
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertEquals(sql, result.optimized().sql());
        assertEquals(java.util.List.of("a: INTEGER ARRAY NOT NULL", "b: VARCHAR ARRAY NOT NULL",
                "c: INTEGER ARRAY NOT NULL", "extended: VARCHAR ARRAY", "wide: BIGINT NOT NULL ARRAY NOT NULL"),
                result.tree().fields());
        assertPostgresRejects("SELECT CAST('foo' AS integer ARRAY)", "22P02");
        assertPostgresRejects("SELECT '{1,bad}'::int[]", "22P02");
        for (String invalid : new String[] {"{a,}", "{,x}", "{a,,b}", "{\"bad\"word}", "{{a,b},{c}}", "{a,{b}}"}) {
            assertPostgresRejects("WITH spare AS (SELECT '" + invalid + "'::text[] AS v) SELECT id FROM orders", "22P02");
        }
        String nested = "SELECT '{{\"a,b\",NULL},{\"\",x}}'::text[] AS words, '[0:1]={1,2}'::int[] AS numbers";
        try (var s = connection.createStatement()) {
            s.executeQuery(nested).close();
        }
        keepsObservableSources(nested);
    }

    @Test
    void doesNotHideInvalidLiteralConversionsWhenRemovingAnUnusedCte() throws Exception {
        String query = "WITH spare AS (SELECT %s AS value FROM customer) SELECT id FROM orders";
        for (String expr : new String[] {"'abc'::integer", "CAST('apple' AS NUMERIC)", "'not-a-uuid'::uuid",
                "CAST('2021-02-29' AS date)", "'bad clock'::timestamp", "CAST('x' AS interval)", "'abc'::boolean",
                "'\u20031'::int", "'true\u3000'::boolean", "'\u2000-2.25'::numeric", "'2024-01-03\u2000'::date",
                "' fb48aa37-a424-4079-907a-feadb3840219'::uuid"}) {
            String sql = query.formatted(expr);
            keepsObservableSources(sql);
            var savepoint = connection.setSavepoint();
            try (var s = connection.createStatement()) {
                var failure = assertThrows(java.sql.SQLException.class, () -> s.executeQuery(sql));
                assertTrue(failure.getSQLState().startsWith("22"));
            } finally {
                connection.rollback(savepoint);
            }
        }
        assertThrows(org.apache.calcite.sql.parser.SqlParseException.class,
                () -> PostgresSchema.load(connection, query.formatted("'x'::interval")));
        preservesBagsAndOutputNamesOnPostgres(query.formatted("'2024-02-29'::date"));
        preservesBagsAndOutputNamesOnPostgres(query.formatted("'2024-2-9'::date"));
        preservesBagsAndOutputNamesOnPostgres(query.formatted("'0002'::int"));
        preservesBagsAndOutputNamesOnPostgres(query.formatted("'\t2 '::int"));
        preservesBagsAndOutputNamesOnPostgres(query.formatted("'fb48aa37-a424-4079-907a-feadb3840219'::uuid"));
        assertPostgresRejects(query.formatted("'{1,\u20032}'::integer[]"), "22P02");
        assertPostgresRejects(query.formatted("'{1,NULL\u2000}'::integer[]"), "22P02");
        preservesBagsAndOutputNamesOnPostgres(query.formatted("'{a,b}'::text[]"));
    }

    @Test
    void typesPostgresDocumentBuildersPathsAndAggregates() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("CREATE TEMP TABLE payloads (id int PRIMARY KEY, payload jsonb NOT NULL, plain json, keys text[])");
            s.execute("INSERT INTO payloads VALUES (1,'{\"k\":[3,null]}','{\"k\":0}',ARRAY['k','0'])");
        }
        String sql = "SELECT payload #- '{k,0}' AS removed, jsonb_extract_path_text(payload,'k','0') AS val, "
                + "json_extract_path(plain,'k') AS sub, jsonb_build_array(id,payload) AS items, "
                + "to_jsonb(id) AS item, jsonb_strip_nulls(payload) AS cleaned FROM payloads";
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        assertEquals(sql, result.optimized().sql());
        assertTrue(result.tree().fields().get(0).contains("JSONB"));
        assertTrue(result.tree().fields().get(1).contains("VARCHAR"));
        assertTrue(result.tree().fields().get(2).contains("JSON"));
        try (var s = connection.createStatement(); var rows = s.executeQuery(sql)) {
            assertTrue(rows.next());
            assertEquals("3", rows.getString(2));
        }
        String aggregate = "SELECT jsonb_agg(payload) AS all_docs, json_agg(id) AS ids FROM payloads";
        var fields = new Analyzer().analyze(aggregate, PostgresSchema.load(connection, aggregate)).tree().fields();
        assertEquals("all_docs: JSONB", fields.get(0));
        assertEquals("ids: JSON", fields.get(1));
        String byId = "SELECT jsonb_agg(payload ORDER BY id DESC) AS sorted, "
                + "json_agg(id ORDER BY id) FILTER (WHERE id>0) AS visible FROM payloads";
        String path = "SELECT jsonb_path_exists(payload,'$.k[0]') AS present, "
                + "jsonb_path_query_first(payload,'$.k[0]') AS first_value, "
                + "jsonb_path_query_array(payload,'$.k[*]') AS elements FROM payloads";
        try (var s = connection.createStatement()) {
            s.executeQuery(byId).close();
            s.executeQuery(path).close();
        }
        var sorted = new Analyzer().analyze(byId, PostgresSchema.load(connection, byId));
        assertEquals(java.util.List.of("sorted: JSONB", "visible: JSON"), sorted.tree().fields());
        assertEquals(byId, sorted.optimized().sql());
        assertTrue(sorted.plan().contains("DESC"), sorted.plan());
        var paths = new Analyzer().analyze(path, PostgresSchema.load(connection, path));
        assertEquals(java.util.List.of("present: BOOLEAN", "first_value: JSONB", "elements: JSONB"), paths.tree().fields());
        assertEquals(path, paths.optimized().sql());
        assertPostgresRejects("SELECT jsonb_path_exists(plain,'$.k') FROM payloads", "42883");
        assertPostgresRejects("SELECT jsonb_path_exists(payload,'$.k'::text) FROM payloads", "42883");
        assertPostgresRejects("SELECT jsonb_agg(payload ORDER BY plain) FROM payloads", "42883");
        assertPostgresRejects("SELECT plain #- keys FROM payloads", "42883");
        assertPostgresRejects("SELECT jsonb_extract_path_text(plain,'x') FROM payloads", "42883");
        assertPostgresRejects("SELECT jsonb_strip_nulls(plain) FROM payloads", "42883");
        assertPostgresRejects("SELECT to_jsonb('untyped') FROM payloads", "42804");
        assertPostgresRejects("SELECT jsonb_agg('untyped') FROM payloads", "42804");
        assertPostgresRejects("SELECT json_agg(NULL) FROM payloads", "42804");
        keepsObservableSources("SELECT jsonb_agg(NULL::int), json_agg('typed'::text) FROM payloads");
    }

    @Test
    void doesNotUseAnUnsupportedJsonEqualityToAuthorizeARepair() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("CREATE TABLE documents(id int PRIMARY KEY, payload jsonb, secondary jsonb NOT NULL, raw_data json)");
        }
        for (String invalid : new String[] {
                "SELECT DISTINCT id, raw_data FROM documents",
                "SELECT DISTINCT id FROM documents WHERE raw_data=raw_data",
                "SELECT count(DISTINCT raw_data) FROM documents",
                "SELECT raw_data FROM documents UNION SELECT raw_data FROM documents",
                "SELECT DISTINCT raw_data->'key' FROM documents",
                "SELECT min(payload) FROM documents"
        }) {
            assertPostgresRejects(invalid, "42883");
        }
        assertPostgresRejects("SELECT id FROM documents ORDER BY raw_data", "42883");
        preservesBagsAndOutputNamesOnPostgres("SELECT DISTINCT id,payload FROM documents");
        keepsObservableSources("SELECT id FROM documents WHERE payload IN (SELECT payload FROM documents)");
        keepsObservableSources("SELECT id FROM documents WHERE payload NOT IN (SELECT secondary FROM documents)");
        keepsObservableSources("SELECT id FROM documents WHERE secondary IN (SELECT secondary FROM documents)");
        keepsObservableSources("SELECT raw_data FROM documents UNION ALL SELECT raw_data FROM documents");
    }

    @Test
    void preservesNativeResultDomainsOutsideCalciteArithmetic() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("CREATE TEMP TABLE payments(total numeric(9,2), paid money, elapsed interval, clock_time timestamp)");
        }
        String query = "SELECT total::money AS price, pg_typeof(total) AS kind, justify_interval(elapsed) AS normalized, "
                + "justify_days(interval '35 days') AS span, age(clock_time) AS age_value, paid FROM payments";
        try (var s = connection.createStatement()) {
            s.executeQuery(query).close();
        }
        var result = new Analyzer().analyze(query, PostgresSchema.load(connection, query));
        assertEquals(query, result.optimized().sql());
        assertEquals(java.util.List.of("price: MONEY", "kind: REGTYPE NOT NULL", "normalized: INTERVAL",
                "span: INTERVAL NOT NULL", "age_value: INTERVAL", "paid: MONEY"), result.tree().fields());
        assertPostgresRejects("SELECT justify_hours(paid) FROM payments", "42883");
        assertPostgresRejects("SELECT clock_time::money FROM payments", "42846");
        assertPostgresRejects("SELECT pg_typeof(total, paid) FROM payments", "42883");
    }

    @Test
    void loadsPostgresTypesAndPreservesOrdinalsWithOpaqueColumns() throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TYPE stage AS ENUM ('ready');
                    CREATE TABLE events(payload jsonb, id integer PRIMARY KEY, uid uuid, data bytea, tags text[],
                        occurred timestamptz(4), local_time time(6), zone_time timetz(2), total numeric, state stage);
                    INSERT INTO events(id) VALUES (7);
                    """);
        }
        String sql = "SELECT uid, data, tags, occurred, local_time, zone_time, payload, total, state FROM events";
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        String fields = result.tree().fields().toString();
        for (String type : new String[]{"UUID", "VARBINARY", "VARCHAR ARRAY", "TIMESTAMP_WITH_LOCAL_TIME_ZONE(4)",
                "TIME(6)", "TIME_TZ(2)", "OTHER"}) {
            assertTrue(fields.contains(type), fields);
        }
        String key = "SELECT DISTINCT id FROM events";
        var edit = new Analyzer().analyze(key, PostgresSchema.load(connection, key)).optimized();
        assertTrue(edit.changed(), edit.sql());
        try (var statement = connection.createStatement(); var rows = statement.executeQuery(edit.sql())) {
            assertTrue(rows.next());
            assertEquals(7, rows.getInt(1));
            assertFalse(rows.next());
        }
    }

    @Test
    void resolvesEarlierCtesWithoutLookingThemUpAsTables() throws Exception {
        String sql = "WITH orders AS (SELECT id AS value FROM advice_test.orders), "
                + "x AS (SELECT value AS result, date_trunc('day', now()) AS day_start FROM orders) "
                + "SELECT result::int8, day_start FROM x";
        var schema = PostgresSchema.load(connection, sql);
        assertTrue(schema.getTableNames().isEmpty());
        var result = new Analyzer().analyze(sql, schema);
        assertTrue(result.tree().fields().getFirst().contains("BIGINT"));
        assertTrue(result.tree().fields().getLast().contains("TIMESTAMP_WITH_LOCAL_TIME_ZONE"));
        try (var statement = connection.createStatement(); var rows = statement.executeQuery(result.optimized().sql())) {
            assertTrue(rows.next());
        }
    }

    @Test
    void doesNotInferAConstantKeyFromAShadowedEquality() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE FUNCTION all_equal(integer,integer) RETURNS boolean LANGUAGE sql IMMUTABLE AS 'SELECT TRUE';
                    CREATE OPERATOR = (LEFTARG = integer, RIGHTARG = integer, FUNCTION = all_equal);
                    SET LOCAL search_path = advice_test, pg_catalog;
                    """);
        }
        assertKeepsDistinct("SELECT DISTINCT customer_id FROM orders WHERE id=1", 4, 5);
        keepsObservableSources("SELECT id FROM customer WHERE id IN (SELECT DISTINCT customer_id FROM orders)");
        preservesBagsAndOutputNamesOnPostgres("SELECT DISTINCT id FROM orders");
    }

    @Test
    void doesNotAssumeThatAShadowedFunctionIsPure() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE SEQUENCE changes;
                    CREATE FUNCTION upper(varchar) RETURNS text LANGUAGE sql VOLATILE
                        AS 'SELECT nextval(''changes'')::text';
                    SET LOCAL search_path = advice_test, pg_catalog;
                    """);
        }
        String query = "SELECT DISTINCT c.id FROM customer c JOIN orders o ON c.id=o.customer_id "
                + "WHERE upper(o.status)='1'";
        var result = new Analyzer().analyze(query, PostgresSchema.load(connection, query));
        assertEquals(query, result.optimized().sql());
        assertTrue(result.rules().stream().anyMatch(r -> r.ruleId().equals("catalog-semantics")));
        preservesBagsAndOutputNamesOnPostgres("SELECT DISTINCT id FROM orders WHERE customer_id=1");
    }

    @Test
    void keepsViewEvaluationWhenReplacingAJoinCouldShortCircuit() throws Exception {
        try (var s = connection.createStatement()) {
            s.execute("""
                    CREATE SEQUENCE ticks;
                    CREATE VIEW readings AS SELECT customer_id,nextval('ticks') AS tick FROM orders;
                    """);
        }
        String sql = "SELECT DISTINCT c.id FROM customer c JOIN readings r ON r.customer_id=c.id AND r.tick>=1";
        keepsObservableSources(sql);
        keepsObservableSources("SELECT id FROM customer c WHERE EXISTS (SELECT DISTINCT tick FROM readings r "
                + "WHERE r.customer_id=c.id)");
    }

    @Test
    void movesFiltersThroughSingleUseMaterializedProjections() throws Exception {
        String sql = "WITH buyers AS MATERIALIZED (SELECT c.id, c.name FROM customer c), "
                + "sales AS MATERIALIZED (SELECT o.id, o.customer_id, o.status AS state FROM orders o), "
                + "joined AS MATERIALIZED (SELECT s.id, b.name AS buyer, s.state FROM buyers b "
                + "JOIN sales s ON s.customer_id=b.id) SELECT id, buyer FROM joined "
                + "WHERE buyer='Alice' AND state IN ('paid','new') ORDER BY id";
        reviewRule(sql, "materialized-filter", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(sql);
        String changed = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql)).optimized().sql();
        assertEquals(3, changed.split("MATERIALIZED").length - 1);
        assertTrue(changed.indexOf("c.name = 'Alice'") < changed.indexOf("sales AS MATERIALIZED"), changed);
        assertTrue(changed.contains("o.status IN"), changed);
        preservesBagsAndOutputNamesOnPostgres(sql.replace("buyer='Alice'", "buyer IS NOT NULL"));
        keepsObservableSources(sql.replace("JOIN sales", "LEFT JOIN sales"));
        keepsObservableSources(sql.replace("ORDER BY id", "LIMIT 1"));
        keepsObservableSources(sql.replace("SELECT c.id, c.name", "SELECT DISTINCT c.id, c.name"));
        keepsObservableSources(sql.replace("customer c)", "customer c LIMIT 1)"));
        keepsObservableSources(sql.replace("c.name FROM", "upper(c.name) AS name FROM"));
        keepsObservableSources(sql.replace("WHERE buyer='Alice'", "WHERE 3/id>0"));
        String shared = "WITH t AS MATERIALIZED (SELECT id,status FROM orders) "
                + "SELECT a.id FROM t a JOIN t b ON a.id=b.id WHERE a.status='paid'";
        keepsObservableSources(shared);
        String limited = "WITH t AS MATERIALIZED (SELECT id,status FROM orders) "
                + "SELECT status, count(*) FROM t WHERE id>0 GROUP BY status ORDER BY status LIMIT 2";
        String filtered = limited.replace("id>0", "id=1");
        var preview = reviewRule(filtered, "materialized-filter", Analyzer.Category.COST);
        assertTrue(preview.alternativeSql().contains("WHERE orders.id = 1"), preview.alternativeSql());
        try (var s = connection.createStatement(); var rows = s.executeQuery(preview.alternativeSql())) {
            assertTrue(rows.next());
            assertEquals("paid", rows.getString(1));
            assertEquals(1, rows.getLong(2));
            assertFalse(rows.next());
        }
    }

    @Test
    void replacesSelfMembershipOnlyWhenTheFilterDependsOnTheSameValue() throws Exception {
        String base = "SELECT o.id FROM orders o WHERE o.customer_id IN "
                + "(SELECT s.customer_id FROM orders s WHERE s.customer_id BETWEEN 1 AND 1+2)";
        for (String sql : new String[] {
                base, "SELECT id FROM orders WHERE customer_id IN (SELECT customer_id FROM orders)",
                "SELECT id FROM orders WHERE status IN (SELECT status FROM orders WHERE status='paid')",
                "WITH active AS (WITH keys AS (SELECT customer_id::integer AS k FROM orders "
                        + "WHERE customer_id::integer BETWEEN 1 AND 2+1) SELECT id,customer_id "
                        + "FROM orders WHERE customer_id::integer IN (SELECT k FROM keys)) SELECT id FROM active"
        }) {
            reviewRule(sql, "self-filter", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        keepsObservableSources(base.replace("s.customer_id BETWEEN", "s.id BETWEEN"));
        keepsObservableSources(base.replace("IN (", "NOT IN ("));
        keepsObservableSources(base.replace("1+2)", "1+2 LIMIT 1)"));
        keepsObservableSources("SELECT id FROM orders WHERE customer_id IN "
                + "(SELECT customer_id FROM orders WHERE customer_id IS NULL)");
    }

    @Test
    void collapsesACompleteProjectionInsideAnotherWithItem() throws Exception {
        String sql = "WITH active AS (WITH selected AS (SELECT id::int8, name::text FROM customer WHERE id>0) "
                + "SELECT id,name FROM selected) SELECT name,count(*) FROM active GROUP BY name";
        reviewRule(sql, "projection-cte", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(sql);
        String paged = sql.replace("SELECT name,count(*) FROM active GROUP BY name",
                "SELECT id,name FROM active ORDER BY name LIMIT 1");
        reviewRule(paged, "projection-cte", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(paged);
        keepsObservableSources(sql.replace("selected AS (", "selected AS MATERIALIZED ("));
        keepsObservableSources(sql.replace("SELECT id,name FROM selected", "SELECT name,id FROM selected"));
    }

    @Test
    void foldsNamedCteProjectionsOnlyInTheirOwnScope() throws Exception {
        String filter = "WITH raw_data AS (SELECT o.*, c.name FROM orders o JOIN customer c ON o.customer_id=c.id), "
                + "filtered AS (SELECT name, status FROM raw_data) SELECT * FROM filtered ORDER BY name, status";
        String summary = "WITH totals AS (SELECT customer_id, COUNT(*) AS n FROM orders GROUP BY customer_id), "
                + "counts AS (SELECT customer_id, n FROM totals) SELECT * FROM counts";
        for (String sql : new String[] {
                filter, summary,
                "WITH wide AS (SELECT c.id AS buyer, c.name, o.status FROM orders o JOIN customer c ON c.id=o.customer_id), "
                        + "narrow AS (SELECT w.status,w.buyer FROM wide w) SELECT buyer,status FROM narrow",
                "WITH a AS (SELECT id, name FROM customer), b AS (SELECT name FROM a) "
                        + "SELECT name FROM b UNION ALL SELECT name FROM b"
        }) {
            reviewRule(sql, "projection-cte", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        keepsObservableSources(filter.replace("raw_data AS (", "raw_data AS MATERIALIZED ("));
        keepsObservableSources(filter.replace("filtered AS (", "filtered AS MATERIALIZED ("));
        String distinct = filter.replace("SELECT o.*", "SELECT DISTINCT o.*");
        noReviewRule(distinct, "projection-cte");
        preservesBagsAndOutputNamesOnPostgres(distinct);
        keepsObservableSources(filter.replace("SELECT o.*", "SELECT DISTINCT o.customer_id, o.status"));
        keepsObservableSources(filter.replace("SELECT o.*", "SELECT 12/o.id AS r, o.*"));
        keepsObservableSources(summary.replace("FROM totals)", "FROM totals WHERE n>1)"));
        keepsObservableSources(summary.replace("SELECT * FROM counts", "SELECT t.n FROM totals t JOIN counts c ON t.n=c.n"));
    }

    @Test
    void removesOnlyAnIdentityLayerOverTheWholeSetExpression() throws Exception {
        String expression = "SELECT id,name FROM customer UNION ALL SELECT id,status FROM orders";
        String wrapped = "SELECT * FROM (" + expression + ") AS q";
        for (String sql : new String[] {wrapped, wrapped + " ORDER BY 1,2 LIMIT 3",
                wrapped.replace("UNION ALL", "INTERSECT") + " ORDER BY name,id",
                "WITH a AS (SELECT id,name FROM customer) "
                        + wrapped.replace("FROM customer", "FROM a") + " ORDER BY 2,1 LIMIT 2 OFFSET 1"}) {
            reviewRule(sql, "set-projection", Analyzer.Category.EDIT);
            preservesBagsAndOutputNamesOnPostgres(sql);
        }
        noReviewRule(wrapped + "(k,label)", "set-projection");
        noReviewRule(wrapped + " WHERE id>1", "set-projection");
        noReviewRule(wrapped + " ORDER BY q.id", "set-projection");
        noReviewRule(wrapped.replace(") AS q", " LIMIT 2) AS q"), "set-projection");
        noReviewRule(wrapped + " LIMIT 1", "set-projection");
        noReviewRule(wrapped.replace("SELECT *", "SELECT DISTINCT *"), "set-projection");
    }

    @Test
    void flattensExplicitDerivedColumnsWithoutExposingNewNames() throws Exception {
        String query = "SELECT c.name, o.status FROM (SELECT id,name FROM customer) c "
                + "JOIN (SELECT customer_id,status FROM orders) o ON c.id=o.customer_id ORDER BY c.name,o.status";
        reviewRule(query, "projection-source", Analyzer.Category.EDIT);
        preservesBagsAndOutputNamesOnPostgres(query);
        String single = "SELECT name FROM (SELECT id,name FROM customer) c WHERE id=1";
        preservesBagsAndOutputNamesOnPostgres(single);
        keepsObservableSources("SELECT * FROM (SELECT name FROM customer) c");
        keepsObservableSources("SELECT c.* FROM (SELECT name FROM customer) c");
        keepsObservableSources("SELECT id FROM customer c JOIN (SELECT customer_id FROM orders) o ON c.id=o.customer_id");
        keepsObservableSources("SELECT c.name FROM (SELECT name FROM customer) c NATURAL JOIN orders o");
        keepsObservableSources("SELECT c.name FROM (SELECT name FROM customer WHERE id>1) c");
        keepsObservableSources("SELECT c.k FROM (SELECT name AS k FROM customer) c");
        keepsObservableSources("SELECT x.status, (SELECT count(*) FROM customer c "
                + "WHERE c.id=x.id) AS n FROM (SELECT id,status FROM orders) x");
        preservesBagsAndOutputNamesOnPostgres("SELECT x.status, (SELECT count(*) FROM orders o "
                + "WHERE o.customer_id=x.id) AS n FROM (SELECT id,status FROM orders) x");
        String catalog = "SELECT c.name, count(customer_id) AS n "
                + "FROM (SELECT id,name FROM customer) c, (SELECT customer_id FROM orders) o "
                + "WHERE c.id=o.customer_id GROUP BY c.name";
        preservesBagsAndOutputNamesOnPostgres(catalog);
    }

    @Test
    void preservesBothReadsOfAVolatileView() throws Exception {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE SEQUENCE ids;
                    CREATE VIEW generated_rows AS SELECT 42 AS marker, nextval('ids')::integer AS customer_id;
                    """);
        }
        String sql = "SELECT id FROM customer WHERE id IN (SELECT DISTINCT customer_id FROM generated_rows "
                + "WHERE marker > 0 UNION SELECT DISTINCT customer_id FROM generated_rows WHERE marker < 100) ORDER BY id";
        var result = new Analyzer().analyze(sql, PostgresSchema.load(connection, sql));
        try (var statement = connection.createStatement(); var rows = statement.executeQuery(result.optimized().sql())) {
            assertTrue(rows.next());
            assertEquals(1, rows.getInt(1));
            assertTrue(rows.next());
            assertEquals(2, rows.getInt(1));
            assertFalse(rows.next());
        }
    }
}
