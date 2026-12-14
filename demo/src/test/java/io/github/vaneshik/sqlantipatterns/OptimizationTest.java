package io.github.vaneshik.sqlantipatterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;
import org.apache.calcite.DataContext;
import org.apache.calcite.jdbc.CalciteConnection;
import org.apache.calcite.linq4j.Enumerable;
import org.apache.calcite.linq4j.Linq4j;
import org.apache.calcite.rel.type.RelDataType;
import org.apache.calcite.rel.type.RelDataTypeFactory;
import org.apache.calcite.schema.ScannableTable;
import org.apache.calcite.schema.Statistic;
import org.apache.calcite.schema.Table;
import org.apache.calcite.schema.impl.AbstractSchema;
import org.apache.calcite.schema.impl.AbstractTable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;

class OptimizationTest {
    private final Analyzer analyzer = new Analyzer();

    @ParameterizedTest
    @ValueSource(strings = {
            "distinct-join", "exists", "without-key", "redundant-distinct", "distinct-group-by",
            "group-filter", "having-count", "null-comparison", "null-filter", "is-null",
            "left-join-filter", "left-join-is-null", "cartesian-product", "join-in-where",
            "ordered-exists", "mixed-having", "conditional-distinct", "contradictory-filter",
            "unused-left-join", "context-join", "right-join-filter", "disjoint-union",
            "overlapping-union", "fanout-left-join"
    })
    void generatedSqlPreservesRowsDuplicatesNullsAndColumnNames(String example) throws Exception {
        String sql = Files.readString(Path.of("examples", example + ".sql"));
        Analyzer.Optimization optimized = analyzer.analyze(sql).optimized();
        Analyzer.Result rebuilt = analyzer.analyze(optimized.sql());
        assertEquals(rebuilt.plan(), optimized.plan(), optimized.sql());
        assertFalse(rebuilt.optimized().changed(), optimized.sql());
        assertEquals(optimized.sql(), rebuilt.optimized().sql());
        try (Connection connection = database()) {
            QueryResult before = execute(connection, sql);
            QueryResult after = execute(connection, optimized.sql());
            assertEquals(before.columns(), after.columns(), optimized.sql());
            assertEquals(before.rows().stream().collect(Collectors.groupingBy(row -> row, Collectors.counting())),
                    after.rows().stream().collect(Collectors.groupingBy(row -> row, Collectors.counting())),
                    optimized.sql());
        }
    }

    @Test
    void rewritesDistinctJoinToExistsAndRebuildsTheTree() throws Exception {
        Analyzer.Result result = analyzer.analyze(Files.readString(Path.of("examples/distinct-join.sql")));
        assertEquals("LogicalAggregate", result.tree().type());
        assertTrue(result.optimized().changed());
        assertTrue(result.optimized().sql().contains("EXISTS"), result.optimized().sql());
        assertTrue(result.optimized().sql().contains("WHERE EXISTS (\n    SELECT 1\n    FROM orders AS o\n"),
                result.optimized().sql());
        assertTrue(result.optimized().sql().endsWith("\n);"), result.optimized().sql());
        assertFalse(result.optimized().sql().contains("DISTINCT"), result.optimized().sql());
        assertTrue(result.optimized().plan().contains("EXISTS"), result.optimized().plan());
        PlanNode filter = result.optimized().tree().inputs().getFirst();
        assertEquals("LogicalFilter", filter.type());
        assertEquals("EXISTS", filter.subqueries().getFirst().operator());
        assertEquals("[public, orders]", filter.subqueries().getFirst().plan().inputs().getFirst()
                .attributes().get("table"));
        assertFalse(result.optimized().plan().contains("LogicalAggregate"), result.optimized().plan());
        assertTrue(result.optimized().rules().stream().noneMatch(rule -> rule.status() == Analyzer.Status.FOUND));
    }

    @Test
    void retainsDistinctWhenNamesAreNotUnique() throws Exception {
        Analyzer.Optimization optimized = analyzer.analyze(
                Files.readString(Path.of("examples/without-key.sql"))).optimized();
        assertTrue(optimized.plan().contains("LogicalAggregate"), optimized.plan());
        assertTrue(optimized.sql().contains("SELECT DISTINCT c.name"), optimized.sql());
        assertTrue(optimized.sql().contains("EXISTS"), optimized.sql());
        assertFalse(optimized.plan().contains("joinType=[semi]"), optimized.plan());
    }

    @Test
    void movesKeyPredicateBelowAggregateButKeepsAggregatePredicateAboveIt() throws Exception {
        Analyzer.Optimization keyFilter = analyzer.analyze(
                Files.readString(Path.of("examples/group-filter.sql"))).optimized();
        assertTrue(keyFilter.changed());
        assertEquals("LogicalAggregate", keyFilter.tree().type());
        assertEquals("LogicalProject", keyFilter.tree().inputs().getFirst().type());
        assertEquals("LogicalFilter", keyFilter.tree().inputs().getFirst().inputs().getFirst().type());
        assertFalse(keyFilter.sql().contains("HAVING"), keyFilter.sql());
        Analyzer.Optimization countFilter = analyzer.analyze(
                Files.readString(Path.of("examples/having-count.sql"))).optimized();
        assertEquals("LogicalFilter", countFilter.tree().type());
        assertEquals("LogicalAggregate", countFilter.tree().inputs().getFirst().type());
    }

    @Test
    void keepsVolatileHavingAboveAggregate() throws Exception {
        Analyzer.Optimization optimized = analyzer.analyze("""
                SELECT customer_id, COUNT(*) AS n
                FROM orders
                GROUP BY customer_id
                HAVING RAND() > 0.5
                """).optimized();
        assertEquals("LogicalFilter", optimized.tree().type(), optimized.plan());
        assertEquals("LogicalAggregate", optimized.tree().inputs().getFirst().type(), optimized.plan());
        assertTrue(optimized.tree().attributes().get("condition").contains("RAND"), optimized.plan());
    }

    @Test
    void doesNotInventAJoinConditionForCartesianProduct() throws Exception {
        Analyzer.Result result = analyzer.analyze(Files.readString(Path.of("examples/cartesian-product.sql")));
        assertFalse(result.optimized().changed());
        assertEquals(result.plan(), result.optimized().plan());
        assertTrue(result.optimized().rules().stream().anyMatch(rule ->
                rule.ruleId().equals("cartesian-product") && rule.status() == Analyzer.Status.FOUND));
    }

    @ParameterizedTest
    @ValueSource(strings = {"exists", "is-null", "having-count", "left-join-is-null", "cartesian-product",
            "join-in-where", "null-comparison", "null-filter"})
    void leavesQueriesWithoutApplicableRewritesUnchanged(String example) throws Exception {
        String sql = Files.readString(Path.of("examples", example + ".sql"));
        Analyzer.Result result = analyzer.analyze(sql);
        assertEquals(sql, result.optimized().sql());
        assertFalse(result.optimized().changed());
        assertEquals(result.plan(), result.optimized().plan());
    }

    @ParameterizedTest
    @CsvSource({"distinct-join, 2", "without-key, 2", "redundant-distinct, 1", "distinct-group-by, 1",
            "group-filter, 1", "left-join-filter, 1"})
    void keepsRewritesReadableWithoutIntroducingProjectionOrSchemaChanges(String example, int selects) throws Exception {
        String sql = Files.readString(Path.of("examples", example + ".sql"));
        String rewritten = analyzer.analyze(sql).optimized().sql();
        assertEquals(selects, rewritten.split("SELECT", -1).length - 1, rewritten);
        assertFalse(rewritten.contains("SELECT *"), rewritten);
        assertFalse(rewritten.contains("public."), rewritten);
        assertFalse(rewritten.contains("\""), rewritten);
        assertFalse(rewritten.contains(" AS t"), rewritten);
    }

    @Test
    void composesLeftJoinAndExistenceRewritesWithoutLosingAliases() throws Exception {
        String sql = """
                SELECT DISTINCT buyer.id AS customer_number, buyer.name
                FROM customer buyer LEFT JOIN orders purchase ON purchase.customer_id = buyer.id
                WHERE purchase.status = 'paid'
                """;
        String rewritten = analyzer.analyze(sql).optimized().sql();
        assertTrue(rewritten.contains("buyer.id AS customer_number"), rewritten);
        assertTrue(rewritten.contains("FROM customer AS buyer"), rewritten);
        assertTrue(rewritten.contains("FROM orders AS purchase"), rewritten);
        assertTrue(rewritten.contains("EXISTS"), rewritten);
        assertFalse(rewritten.contains("DISTINCT"), rewritten);
        assertFalse(rewritten.contains("JOIN"), rewritten);
        try (Connection connection = database()) {
            QueryResult before = execute(connection, sql);
            QueryResult after = execute(connection, rewritten);
            assertEquals(before.columns(), after.columns());
            assertEquals(before.rows().stream().collect(Collectors.groupingBy(row -> row, Collectors.counting())),
                    after.rows().stream().collect(Collectors.groupingBy(row -> row, Collectors.counting())));
        }
    }

    @Test
    void offersTheVerifiedFirstStepBeforeChangingASecondOperator() throws Exception {
        String sql = "SELECT /* note */ DISTINCT o.id, c.name FROM orders o "
                + "LEFT JOIN customer c ON o.customer_id = c.id WHERE c.id > 0;";
        var result = analyzer.analyze(sql);
        assertEquals(sql.replace("DISTINCT ", ""), result.firstStep().sql());
        var next = analyzer.analyze(result.firstStep().sql());
        assertEquals(next.plan(), result.firstStep().plan());
        assertEquals(next.optimized().sql(), result.optimized().sql());
        assertFalse(result.optimized().sql().contains("LEFT JOIN"), result.optimized().sql());
        assertNull(next.firstStep());
    }

    @Test
    void preservesWhitespaceAndCommentsWhenThereIsNoRewrite() throws Exception {
        String sql = "  -- Keep this note\nSELECT id, name FROM customer WHERE name IS NULL;\n";
        assertEquals(sql, analyzer.analyze(sql).optimized().sql());
    }

    @Test
    void withholdsAnEditThatOnlyCalciteAccepts() throws Exception {
        String sql = "SELECT DISTINCT id FROM customer WHERE id = ?";
        Analyzer.Result result = analyzer.analyze(sql);
        assertFalse(result.optimized().changed(), result.optimized().sql());
        assertEquals(sql, result.optimized().sql());
        assertEquals(result.plan(), result.optimized().plan());
        assertTrue(result.rules().stream().anyMatch(rule -> rule.ruleId().equals("rewrite-validation")
                && rule.status() == Analyzer.Status.UNSUPPORTED && rule.explanation().contains("PostgreSQL")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT DISTINCT c.id, c.name FROM customer c JOIN orders o ON o.customer_id = c.id ORDER BY c.id DESC",
            "SELECT DISTINCT c.id, c.name FROM customer c JOIN orders o ON o.customer_id = c.id ORDER BY c.id LIMIT 3 OFFSET 1",
            "SELECT DISTINCT c.name FROM customer c JOIN orders o ON o.customer_id = c.id ORDER BY c.name",
            "SELECT DISTINCT c.id, c.name FROM customer c JOIN orders o ON o.customer_id = c.id WHERE o.status = 'paid' OR o.status IS NULL",
            "SELECT DISTINCT c.id, c.name FROM customer c JOIN orders o ON o.customer_id = c.id WHERE UPPER(o.status) = 'PAID'",
            "SELECT DISTINCT c.id, c.name FROM customer c JOIN orders o ON o.customer_id = c.id AND o.status = 'paid'",
            "SELECT DISTINCT c.id, UPPER(c.name) AS display_name FROM customer c JOIN orders o ON o.customer_id = c.id",
            "SELECT DISTINCT UPPER(c.name) AS display_name FROM customer c JOIN orders o ON o.customer_id = c.id",
            "SELECT DISTINCT c.id, c.name FROM customer c JOIN orders o ON o.customer_id > c.id"
    })
    void rewritesExistenceChecksWithExpressionsAndOrderingWithoutChangingResults(String sql) throws Exception {
        var optimized = analyzer.analyze(sql).optimized();
        assertTrue(optimized.changed(), optimized.sql());
        assertTrue(optimized.sql().contains("EXISTS"), optimized.sql());
        assertFalse(optimized.sql().contains("JOIN"), optimized.sql());
        var rebuilt = analyzer.analyze(optimized.sql());
        assertEquals(optimized.plan(), rebuilt.plan());
        assertFalse(rebuilt.optimized().changed(), optimized.sql());
        try (Connection connection = database()) {
            QueryResult before = execute(connection, sql);
            QueryResult after = execute(connection, optimized.sql());
            assertEquals(before.columns(), after.columns());
            assertEquals(before.rows().stream().collect(Collectors.groupingBy(row -> row, Collectors.counting())),
                    after.rows().stream().collect(Collectors.groupingBy(row -> row, Collectors.counting())));
            if (sql.contains("ORDER BY")) {
                assertEquals(before.rows(), after.rows(), optimized.sql());
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT DISTINCT c.id, RAND() AS sample FROM customer c JOIN orders o ON o.customer_id = c.id",
            "SELECT DISTINCT c.id FROM customer c JOIN orders o ON o.customer_id = c.id WHERE RAND() > 0.5",
            "SELECT DISTINCT c.id FROM customer c JOIN orders o ON o.customer_id = c.id AND RAND() > 0.5",
            "SELECT DISTINCT c.id FROM customer c JOIN orders o ON o.customer_id = c.id LIMIT 2",
            "SELECT DISTINCT c.id, c.name FROM customer c JOIN orders o ON o.customer_id = c.id ORDER BY c.name LIMIT 2",
            "SELECT DISTINCT c.id, ROW_NUMBER() OVER (ORDER BY c.id) AS n FROM customer c JOIN orders o ON o.customer_id = c.id"
    })
    void preservesEvaluationFrequencyAndAmbiguousPagination(String sql) throws Exception {
        assertEquals(sql, analyzer.analyze(sql).optimized().sql());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT customer_id, COUNT(*) AS n FROM orders GROUP BY customer_id HAVING customer_id > 2 AND COUNT(*) > 1",
            "SELECT customer_id, COUNT(*) AS n FROM orders GROUP BY customer_id HAVING customer_id IS NOT NULL AND COUNT(*) > 1",
            "SELECT customer_id, COUNT(*) AS n FROM orders GROUP BY customer_id HAVING (customer_id = 1 OR customer_id = 2) AND COUNT(*) > 1",
            "SELECT customer_id, SUM(id) AS total FROM orders o GROUP BY o.customer_id HAVING customer_id > 2 AND SUM(id) > 100",
            "SELECT UPPER(status) AS status, COUNT(*) AS n FROM orders GROUP BY UPPER(status) HAVING UPPER(status) = 'PAID' AND COUNT(*) > 1"
    })
    void movesOnlyGroupKeyConjunctsAndPreservesAggregateConditions(String sql) throws Exception {
        var optimized = analyzer.analyze(sql).optimized();
        assertTrue(optimized.changed(), optimized.sql());
        assertTrue(optimized.sql().contains("WHERE"), optimized.sql());
        assertTrue(optimized.sql().contains("HAVING"), optimized.sql());
        var rebuilt = analyzer.analyze(optimized.sql());
        assertEquals(optimized.plan(), rebuilt.plan());
        assertFalse(rebuilt.optimized().changed(), optimized.sql());
        try (Connection connection = database()) {
            QueryResult before = execute(connection, sql);
            QueryResult after = execute(connection, optimized.sql());
            assertEquals(before.columns(), after.columns());
            assertEquals(before.rows().stream().collect(Collectors.groupingBy(row -> row, Collectors.counting())),
                    after.rows().stream().collect(Collectors.groupingBy(row -> row, Collectors.counting())));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT customer_id, COUNT(*) AS n FROM orders GROUP BY customer_id HAVING customer_id > 2 OR COUNT(*) > 1",
            "SELECT customer_id, COUNT(*) AS n FROM orders GROUP BY customer_id HAVING customer_id > 2 AND RAND() > 0.5",
            "SELECT COUNT(*) AS n FROM orders HAVING FALSE",
            "SELECT customer_id, COUNT(*) AS n FROM orders GROUP BY GROUPING SETS ((customer_id), ()) HAVING customer_id > 2",
            "SELECT COALESCE(RAND(), 0) AS r, COUNT(*) AS n FROM orders GROUP BY COALESCE(RAND(), 0) HAVING COALESCE(RAND(), 0) > 0.5"
    })
    void keepsHavingWhenMovingItChangesGroupsOrEvaluation(String sql) throws Exception {
        assertEquals(sql, analyzer.analyze(sql).optimized().sql());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT name FROM customer ORDER BY id DESC FETCH NEXT 4 ROWS ONLY",
            "SELECT name AS person, id AS customer_number FROM customer ORDER BY id",
            "SELECT DISTINCT c.id, c.name FROM customer c JOIN orders o ON c.id = o.id ORDER BY c.id",
            "SELECT DISTINCT c.name FROM customer c JOIN orders o ON c.id = o.customer_id ORDER BY c.name",
            "SELECT COUNT(*) AS n FROM orders HAVING FALSE",
            "SELECT DISTINCT name FROM customer GROUP BY id, name ORDER BY name",
            "SELECT DISTINCT customer_id, COUNT(*) AS n FROM orders GROUP BY customer_id "
                    + "HAVING customer_id > 10 ORDER BY customer_id",
            "SELECT DISTINCT \"Buyer\".id AS \"select\", \"Buyer\".name AS \"Customer Name\" "
                    + "FROM customer \"Buyer\" ORDER BY \"Buyer\".id"
    })
    void preservesOutputProjectionOrderingAndEmptyAggregation(String sql) throws Exception {
        Analyzer.Optimization optimized = analyzer.analyze(sql).optimized();
        try (Connection connection = database()) {
            assertEquals(execute(connection, sql), execute(connection, optimized.sql()), optimized.sql());
        }
    }

    @ParameterizedTest
    @CsvSource({
            "conditional-distinct, DISTINCT", "unused-left-join, JOIN", "context-join, JOIN",
            "right-join-filter, RIGHT"
    })
    void appliesProvedPropertiesToSourceSql(String example, String removedKeyword) throws Exception {
        var result = analyzer.analyze(Files.readString(Path.of("examples", example + ".sql")));
        assertTrue(result.optimized().changed(), result.optimized().sql());
        assertFalse(result.optimized().sql().contains(removedKeyword), result.optimized().sql());
    }

    @Test
    void replacesUnionOnlyWhenBothUniquenessAndDisjointnessAreProved() throws Exception {
        var safe = analyzer.analyze(Files.readString(Path.of("examples/disjoint-union.sql")));
        assertTrue(safe.optimized().changed());
        assertTrue(safe.optimized().sql().contains("UNION ALL"));
        assertTrue(safe.optimized().tree().attributes().get("all").equals("true"));
        var overlap = analyzer.analyze(Files.readString(Path.of("examples/overlapping-union.sql")));
        assertFalse(overlap.optimized().changed());
    }

    @Test
    void editsOnlyTheModifierWhenTheRootProjectionIsAlreadyUnique() throws Exception {
        String sql = "select /* keep this */ distinct id from customer\n"
                + "where (name is not distinct from 'DISTINCT') is not true;";
        assertEquals(sql.replace("distinct id", "id"), analyzer.analyze(sql).optimized().sql());
    }

    @Test
    void preservesCommentsAndParenthesesAroundNestedDistinct() throws Exception {
        String sql = "SELECT id FROM customer WHERE id IN (\n"
                + "  SELECT /* DISTINCT belongs to the comment */ DISTINCT customer_id\n"
                + "  FROM orders WHERE status = 'DISTINCT'\n);";
        assertEquals(sql.replace("DISTINCT customer_id", "customer_id"), analyzer.analyze(sql).optimized().sql());
    }

    @Test
    void provesTheRootEditSeparatelyAndRecomputesPositionsForNestedMembership() throws Exception {
        String sql = "SELECT DISTINCT id, name FROM customer WHERE id IN (SELECT /* keep */ DISTINCT customer_id "
                + "FROM orders) AND id NOT IN (SELECT DISTINCT id FROM orders WHERE status IS NULL) ORDER BY id;";
        var result = analyzer.analyze(sql);
        assertEquals(sql.replace("DISTINCT id, name", "id, name"), result.firstStep().sql());
        assertEquals(sql.replace("DISTINCT ", ""), result.optimized().sql());
        var continued = analyzer.analyze(result.firstStep().sql());
        assertEquals(continued.optimized().sql(), result.optimized().sql());
        assertTrue(result.firstStep().rules().stream().anyMatch(rule -> rule.ruleId().equals("context-dedup")));
    }

    @Test
    void distinguishesAKeyConjunctFromAnAlternativeMatch() throws Exception {
        String base = "SELECT DISTINCT c.id FROM customer c JOIN orders o ON o.customer_id = c.id WHERE ";
        var constrained = analyzer.analyze(base + "o.id = c.id").optimized();
        assertTrue(constrained.changed());
        assertFalse(constrained.sql().contains("DISTINCT"), constrained.sql());
        assertFalse(constrained.sql().contains("EXISTS"), constrained.sql());
        assertTrue(constrained.sql().contains("JOIN"), constrained.sql());
        var alternative = analyzer.analyze(base + "o.id = c.id OR o.status IS NULL").optimized();
        assertTrue(alternative.sql().contains("EXISTS"), alternative.sql());
    }

    @Test
    void doesNotAskToKeepDistinctWhenTheSameJoinIsProvedUnique() throws Exception {
        String base = "SELECT DISTINCT o.customer_id FROM orders o "
                + "JOIN customer c ON c.id = COALESCE(o.customer_id, 0)";
        String constrained = base + " WHERE o.id = o.customer_id;";
        var result = analyzer.analyze(constrained);
        assertTrue(result.properties().stream().anyMatch(property -> property.kind().equals("distinct")
                && property.status() == PropertyAnalysis.Status.PROVED));
        assertFalse(result.rules().stream().anyMatch(rule -> rule.ruleId().equals("distinct-join-keep-distinct")));
        assertEquals(constrained.replace("DISTINCT ", ""), result.optimized().sql());

        var repeating = analyzer.analyze(base);
        assertEquals("distinct-join-keep-distinct", repeating.rules().getFirst().ruleId());
        assertTrue(repeating.optimized().sql().contains("SELECT DISTINCT o.customer_id"));
    }

    @Test
    void removesThreeDeduplicationsInsideMembershipAndKeepsTheConsumer() throws Exception {
        var result = analyzer.analyze(Files.readString(Path.of("examples/membership-union.sql")));
        var membership = result.tree().inputs().getFirst().subqueries().getFirst();
        assertEquals("IN", membership.operator());
        var union = membership.plan();
        var edits = result.rules().stream().filter(rule -> rule.ruleId().startsWith("context-")).toList();
        assertEquals(List.of(union.inputs().getFirst().id(), union.inputs().getLast().id(), union.id()),
                edits.stream().map(rule -> rule.matchedNodeIds().getFirst()).toList());
        String rewritten = result.optimized().sql();
        assertTrue(rewritten.contains(" IN ("), rewritten);
        assertTrue(rewritten.contains("OR status IS NULL"), rewritten);
        assertFalse(rewritten.contains("UNION"), rewritten);
        assertEquals(1, rewritten.split("FROM orders").length - 1);
        assertFalse(rewritten.contains("DISTINCT"), rewritten);
        assertFalse(analyzer.analyze(rewritten).optimized().changed());
    }

    @Test
    void mergesIdenticalConditionsWithoutChangingAnExistingUnionAll() throws Exception {
        String sql = """
                SELECT c.id FROM customer c
                WHERE c.id IN (
                  SELECT DISTINCT customer_id FROM orders WHERE id > 0
                  UNION
                  SELECT DISTINCT customer_id FROM orders WHERE id > 0
                )
                AND EXISTS (
                  SELECT 1 FROM (
                    SELECT id FROM orders WHERE id = 1
                    UNION ALL
                    SELECT id FROM orders WHERE id = 2
                  ) q
                )
                """;
        var result = analyzer.analyze(sql);
        assertTrue(result.rules().stream().anyMatch(rule -> rule.ruleId().equals("context-merge")));
        String rewritten = result.optimized().sql();
        assertFalse(rewritten.contains("DISTINCT"), rewritten);
        assertEquals(1, rewritten.split("UNION ALL").length - 1, rewritten);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT DISTINCT customer_id FROM orders UNION ALL SELECT id FROM customer",
            "SELECT id FROM customer WHERE id IN (SELECT DISTINCT customer_id FROM orders EXCEPT ALL SELECT id FROM customer)",
            "SELECT id FROM customer WHERE id IN (SELECT DISTINCT customer_id FROM orders ORDER BY customer_id LIMIT 2)",
            "SELECT id FROM customer WHERE EXISTS (SELECT DISTINCT customer_id FROM orders OFFSET 1 ROWS)",
            "SELECT id FROM customer WHERE EXISTS (SELECT DISTINCT customer_id FROM orders ORDER BY customer_id LIMIT 1 OFFSET 2)",
            "SELECT id FROM customer WHERE EXISTS (SELECT 1 FROM (SELECT DISTINCT customer_id FROM orders "
                    + "ORDER BY customer_id LIMIT 2) d WHERE d.customer_id=3)",
            "SELECT DISTINCT CASE WHEN customer_id > 0 THEN id ELSE NULL END AS k FROM orders",
            "SELECT DISTINCT CASE WHEN id < 0 THEN 0 ELSE id END AS nonnegative_id FROM customer",
            "SELECT DISTINCT c.id FROM customer c FULL JOIN orders o ON o.customer_id=c.id",
            "SELECT DISTINCT ROW_NUMBER() OVER (PARTITION BY status ORDER BY id) AS pos FROM orders",
            "SELECT DISTINCT customer_id, status FROM orders GROUP BY ROLLUP(customer_id, status)",
            "SELECT DISTINCT GROUPING(status) AS g, status FROM orders GROUP BY GROUPING SETS ((status), (status))",
            "SELECT (SELECT DISTINCT customer_id FROM orders) AS scalar_value FROM customer",
            "SELECT MIN(x.customer_id), COUNT(*) FROM (SELECT DISTINCT customer_id FROM orders) x",
            "SELECT id FROM customer WHERE id IN (SELECT DISTINCT customer_id FROM orders WHERE RAND() > 0.1)",
            "SELECT id FROM customer WHERE id IN (SELECT rn FROM (SELECT ROW_NUMBER() OVER (ORDER BY customer_id) AS rn "
                    + "FROM (SELECT DISTINCT customer_id FROM orders) x) y)",
            "SELECT name FROM customer WHERE name IN (SELECT DISTINCT status FROM orders)",
            "SELECT COUNT(*) FROM (SELECT DISTINCT name FROM customer EXCEPT ALL SELECT name FROM customer) d",
            "SELECT COUNT(*) FROM (SELECT DISTINCT status FROM orders INTERSECT SELECT name FROM customer) d"
    })
    void keepsObservableMultiplicitiesAndUnsupportedExpressions(String sql) throws Exception {
        var result = analyzer.analyze(sql);
        assertEquals(sql, result.optimized().sql());
        assertTrue(result.rules().stream().noneMatch(rule -> rule.ruleId().equals("context-dedup")));
    }

    @Test
    void keepsHiddenGroupingKeysWhenConsideringJoinRemoval() throws Exception {
        String sql = "SELECT x.id FROM (SELECT c.id, o.id AS order_id FROM customer c "
                + "LEFT JOIN orders o ON o.customer_id=c.id GROUP BY c.id, o.id) x";
        var result = analyzer.analyze(sql);
        assertTrue(result.properties().stream().filter(item -> item.kind().equals("join_remove"))
                .noneMatch(item -> item.status() == PropertyAnalysis.Status.PROVED), result.properties().toString());
        assertEquals(sql, result.optimized().sql());
    }

    @Test
    void preservesAliasesAndBagsWhenRemovingTheLeftSideOfRightJoin() throws Exception {
        String sql = "SELECT purchase.id AS order_number, purchase.status FROM customer buyer "
                + "RIGHT JOIN orders purchase ON buyer.id = purchase.customer_id";
        var optimized = analyzer.analyze(sql).optimized();
        assertTrue(optimized.changed());
        assertFalse(optimized.sql().contains("JOIN"));
        assertTrue(optimized.sql().contains("purchase.id AS order_number"));
        try (Connection connection = database()) {
            var before = execute(connection, sql);
            var after = execute(connection, optimized.sql());
            assertEquals(before.columns(), after.columns());
            assertEquals(before.rows().stream().collect(Collectors.groupingBy(row -> row, Collectors.counting())),
                    after.rows().stream().collect(Collectors.groupingBy(row -> row, Collectors.counting())));
        }
    }

    private static Connection database() throws Exception {
        Properties properties = new Properties();
        properties.setProperty("unquotedCasing", "TO_LOWER");
        properties.setProperty("quotedCasing", "UNCHANGED");
        Connection connection = DriverManager.getConnection("jdbc:calcite:", properties);
        var schema = connection.unwrap(CalciteConnection.class).getRootSchema().add("public", new AbstractSchema());
        var definitions = DemoSchema.create();
        schema.add("customer", new TestTable(definitions.getTable("customer"), new Object[][] {
                {1, "Ada"}, {2, "Ada"}, {3, null}, {4, "No orders"}, {11, "Large"}, {12, null}
        }));
        schema.add("orders", new TestTable(definitions.getTable("orders"), new Object[][] {
                {1, 2, "paid"}, {101, 1, "paid"}, {102, 1, "paid"}, {103, 2, "paid"},
                {104, 2, null}, {105, 3, "paid"}, {106, null, "paid"},
                {107, 11, "paid"}, {108, 11, "new"}, {109, 12, "paid"}
        }));
        connection.setSchema("public");
        return connection;
    }

    private static QueryResult execute(Connection connection, String sql) throws Exception {
        String statement = sql.strip();
        if (statement.endsWith(";")) {
            statement = statement.substring(0, statement.length() - 1);
        }
        try (var query = connection.createStatement(); var result = query.executeQuery(statement)) {
            List<String> columns = new ArrayList<>();
            for (int column = 1; column <= result.getMetaData().getColumnCount(); column++) {
                columns.add(result.getMetaData().getColumnLabel(column));
            }
            List<List<Object>> rows = new ArrayList<>();
            while (result.next()) {
                List<Object> row = new ArrayList<>();
                for (int column = 1; column <= columns.size(); column++) {
                    row.add(result.getObject(column));
                }
                rows.add(row);
            }
            return new QueryResult(columns, rows);
        }
    }

    private record QueryResult(List<String> columns, List<List<Object>> rows) {}

    private static final class TestTable extends AbstractTable implements ScannableTable {
        private final Table definition;
        private final Object[][] rows;

        private TestTable(Table definition, Object[][] rows) {
            this.definition = definition;
            this.rows = rows;
        }

        @Override
        public RelDataType getRowType(RelDataTypeFactory factory) {
            return definition.getRowType(factory);
        }

        @Override
        public Statistic getStatistic() {
            return definition.getStatistic();
        }

        @Override
        public Enumerable<Object[]> scan(DataContext context) {
            return Linq4j.asEnumerable(rows);
        }
    }
}
