package io.github.vaneshik.sqlantipatterns;

import static io.github.vaneshik.sqlantipatterns.Analyzer.Status.FOUND;
import static io.github.vaneshik.sqlantipatterns.Analyzer.Status.NOT_FOUND;
import static io.github.vaneshik.sqlantipatterns.Analyzer.Status.UNSUPPORTED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.apache.calcite.sql.parser.SqlParseException;
import org.apache.calcite.tools.ValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class AnalyzerTest {
    private final Analyzer analyzer = new Analyzer();

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT DISTINCT c.id, c.name FROM customer c "
                    + "JOIN orders o ON o.customer_id = c.id WHERE o.status = 'paid'",
            "SELECT DISTINCT buyer.name, buyer.id FROM customer buyer "
                    + "INNER JOIN orders purchase ON buyer.id = purchase.customer_id",
            "SELECT DISTINCT c.id AS customer_number FROM customer c "
                    + "JOIN orders o ON c.id = o.customer_id WHERE c.id > 1 AND o.status = 'paid'",
            "SELECT DISTINCT c.id, c.name FROM customer c "
                    + "JOIN orders o ON c.id = o.customer_id WHERE c.name IS NULL",
            "SELECT DISTINCT c.id, c.name FROM customer c "
                    + "JOIN orders o ON c.id = o.customer_id WHERE o.status IS NOT NULL",
            "SELECT DISTINCT \"c\".\"id\", \"c\".\"name\" FROM \"customer\" \"c\" "
                    + "JOIN \"orders\" \"o\" ON \"o\".\"customer_id\" = \"c\".\"id\";",
            "select distinct c.id, c.name from customer c "
                    + "join orders o on o.customer_id = c.id;\n"
    })
    void findsExistenceCheckDespiteSurfaceDifferences(String sql) throws Exception {
        Analyzer.Result analysis = analyzer.analyze(sql);
        Analyzer.RuleResult result = analysis.rules().getFirst();
        assertEquals(FOUND, result.status(), result.explanation() + "\n" + analysis.plan());
        assertTrue(analysis.plan().contains("LogicalAggregate"));
        assertTrue(analysis.plan().contains("LogicalJoin"));
        assertTrue(result.recommendation().contains("EXISTS"));
        PlanNode aggregate = analysis.tree();
        assertEquals("LogicalAggregate", aggregate.type());
        PlanNode project = aggregate.inputs().getFirst();
        assertEquals("LogicalProject", project.type());
        PlanNode input = project.inputs().getFirst();
        PlanNode join = input.type().equals("LogicalFilter") ? input.inputs().getFirst() : input;
        assertEquals("LogicalJoin", join.type());
        assertEquals(input == join
                        ? List.of(aggregate.id(), project.id(), join.id())
                        : List.of(aggregate.id(), project.id(), input.id(), join.id()),
                result.matchedNodeIds());
        assertEquals(2, join.inputs().size());
        assertEquals("[public, customer]", join.inputs().get(0).attributes().get("table"));
        assertEquals("[public, orders]", join.inputs().get(1).attributes().get("table"));
        assertTrue(List.of("=($0, $3)", "=($3, $0)").contains(join.attributes().get("condition")));
        assertTrue(join.inputs().getFirst().fields().getFirst().startsWith("id: INTEGER"));
    }

    @Test
    void keepsDistinctWhenProjectedNamesCanRepeatAcrossCustomers() throws Exception {
        Analyzer.RuleResult result = analyzer.analyze("""
                SELECT DISTINCT c.name
                FROM customer c JOIN orders o ON c.id = o.customer_id
                """).rules().getFirst();
        assertEquals(FOUND, result.status());
        assertEquals("distinct-join-keep-distinct", result.ruleId());
        assertTrue(result.explanation().contains("нет ключа"));
        assertTrue(result.recommendation().contains("Сохраните DISTINCT"));
        assertFalse(result.matchedNodeIds().isEmpty());
    }

    @Test
    void doesNotReportFanOutWhenTheRightJoinColumnIsUnique() throws Exception {
        Analyzer.RuleResult result = analyzer.analyze("""
                SELECT DISTINCT c.id, c.name
                FROM customer c JOIN orders o ON c.id = o.id
                """).rules().getFirst();
        assertEquals(NOT_FOUND, result.status(), result.explanation());
        assertTrue(result.recommendation().isEmpty());
        assertTrue(result.matchedNodeIds().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT c.id, c.name FROM customer c "
                    + "JOIN orders o ON c.id = o.customer_id",
            "SELECT c.id, c.name FROM customer c WHERE EXISTS "
                    + "(SELECT 1 FROM orders o WHERE o.customer_id = c.id AND o.status = 'paid')"
    })
    void doesNotWarnWithoutDistinct(String sql) throws Exception {
        Analyzer.RuleResult result = analyzer.analyze(sql).rules().getFirst();
        assertEquals(NOT_FOUND, result.status(), result.explanation());
        assertTrue(result.recommendation().isEmpty());
        assertTrue(result.matchedNodeIds().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT DISTINCT c.id, o.status FROM customer c JOIN orders o ON c.id = o.customer_id",
            "SELECT DISTINCT c.id, o.status FROM customer c JOIN orders o ON c.id = o.id",
            "SELECT DISTINCT c.id, RAND() FROM customer c JOIN orders o ON c.id = o.customer_id",
            "SELECT DISTINCT c.id FROM customer c LEFT JOIN orders o ON c.id = o.customer_id",
            "SELECT DISTINCT c.id FROM customer c RIGHT JOIN orders o ON c.id = o.customer_id",
            "SELECT DISTINCT c.id FROM customer c FULL JOIN orders o ON c.id = o.customer_id",
            "SELECT DISTINCT c.id FROM customer c CROSS JOIN orders o",
            "SELECT DISTINCT c.id FROM customer c JOIN orders o ON c.id = c.id",
            "SELECT DISTINCT c.id FROM customer c JOIN orders o ON TRUE",
            "SELECT DISTINCT c.id FROM customer c JOIN customer b ON c.id = b.id",
            "SELECT DISTINCT c.id FROM (SELECT * FROM customer) c "
                    + "JOIN orders o ON c.id = o.customer_id",
            "SELECT DISTINCT c.id FROM customer c "
                    + "JOIN (SELECT * FROM orders) o ON c.id = o.customer_id",
            "SELECT DISTINCT c.id FROM customer c JOIN orders o ON c.id = o.customer_id LIMIT 1",
            "SELECT DISTINCT c.id FROM customer c JOIN orders o ON c.id = o.customer_id OFFSET 1",
            "SELECT DISTINCT c.id, c.name FROM customer c JOIN orders o ON c.id = o.customer_id ORDER BY c.name LIMIT 2",
            "SELECT DISTINCT c.id FROM customer c JOIN orders o ON c.id = o.customer_id GROUP BY c.id",
            "SELECT c.id FROM customer c JOIN orders o ON c.id = o.customer_id GROUP BY c.id",
            "SELECT DISTINCT c.id FROM customer c JOIN orders o ON c.id = o.customer_id "
                    + "WHERE RAND() > 0.5",
            "SELECT DISTINCT c.id FROM customer c JOIN orders o ON c.id = o.customer_id "
                    + "WHERE o.id IN (SELECT id FROM orders)",
            "SELECT DISTINCT c.id, ROW_NUMBER() OVER (ORDER BY c.id) FROM customer c "
                    + "JOIN orders o ON c.id = o.customer_id",
            "SELECT DISTINCT c.id FROM customer c JOIN orders o ON c.id = o.customer_id "
                    + "JOIN orders other ON c.id = other.customer_id",
            "WITH c AS (SELECT id FROM customer) SELECT DISTINCT c.id "
                    + "FROM c JOIN orders o ON c.id = o.customer_id",
            "SELECT DISTINCT c.id FROM customer c JOIN orders o ON c.id = o.customer_id "
                    + "UNION SELECT id FROM customer"
    })
    void distinguishesUnsupportedQueriesFromCheckedNonMatches(String sql) throws Exception {
        Analyzer.Result analysis = analyzer.analyze(sql);
        Analyzer.RuleResult result = analysis.rules().getFirst();
        assertEquals(UNSUPPORTED, result.status(), result.explanation() + "\n" + analysis.plan());
        assertFalse(result.explanation().isBlank());
        assertTrue(result.recommendation().isEmpty());
        assertTrue(result.matchedNodeIds().isEmpty());
        assertFalse(analysis.tree().type().isBlank());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELEC id FROM customer",
            "SELECT FROM",
            "SELECT id FROM customer; SELECT id FROM orders"
    })
    void doesNotHideInvalidSqlAsAnEmptyFinding(String sql) {
        assertThrows(SqlParseException.class, () -> analyzer.analyze(sql));
    }

    @Test
    void doesNotSplitAPostgresOperatorIntoAnOperatorAndASign() throws Exception {
        String from = "SELECT DISTINCT id FROM customer WHERE ";
        for (String op : List.of("%-", "%+", "!=-")) {
            var failure = assertThrows(SqlParseException.class, () -> analyzer.analyze(from + "id" + op + "2 = 0"));
            assertTrue(failure.getMessage().contains(op));
        }
        assertFalse(analyzer.analyze(from + "id % -2 = 0").plan().isBlank());
        assertFalse(analyzer.analyze(from + "id*-2 < 0 AND name <> '%-'").plan().isBlank());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT missing FROM customer",
            "SELECT id FROM unknown_table"
    })
    void requiresKnownTablesAndColumns(String sql) {
        assertThrows(ValidationException.class, () -> analyzer.analyze(sql));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT customer_id, status, count(*) FROM orders GROUP BY 1",
            "SELECT customer_id, count(*) FROM orders GROUP BY 2",
            "SELECT customer_id, count(*) FROM orders GROUP BY 3",
            "SELECT customer_id, count(*) AS n FROM orders GROUP BY 1 HAVING n > 1"
    })
    void keepsGroupingStrictWhenResolvingPostgresOrdinals(String sql) {
        assertThrows(ValidationException.class, () -> analyzer.analyze(sql));
    }

    @Test
    void meetingExamplesDistinguishRemovingAndKeepingDistinct() throws Exception {
        assertEquals(FOUND, analyzer.analyze(Files.readString(Path.of("examples/distinct-join.sql"))).rules().getFirst().status());
        assertEquals(NOT_FOUND, analyzer.analyze(Files.readString(Path.of("examples/exists.sql"))).rules().getFirst().status());
        Analyzer.RuleResult counterexample = analyzer.analyze(Files.readString(Path.of("examples/without-key.sql")))
                .rules().getFirst();
        assertEquals(FOUND, counterexample.status());
        assertEquals("distinct-join-keep-distinct", counterexample.ruleId());
        assertTrue(counterexample.explanation().contains("нет ключа"));
    }

    @ParameterizedTest
    @CsvSource({
            "without-key, distinct-join-keep-distinct",
            "redundant-distinct, redundant-distinct",
            "distinct-group-by, redundant-distinct",
            "group-filter, group-filter",
            "null-comparison, null-comparison",
            "null-filter, false-filter",
            "left-join-filter, left-join-filter",
            "cartesian-product, cartesian-product"
    })
    void detectsResearchExamplesAndPointsToRealNodes(String example, String ruleId) throws Exception {
        Analyzer.Result result = analyzer.analyze(Files.readString(Path.of("examples", example + ".sql")));
        var matches = result.rules().stream().filter(rule -> rule.status() == FOUND).toList();
        assertEquals(List.of(ruleId), matches.stream().map(Analyzer.RuleResult::ruleId).toList(), result.plan());
        List<Integer> ids = nodes(result.tree()).map(PlanNode::id).toList();
        assertFalse(matches.getFirst().matchedNodeIds().isEmpty());
        assertTrue(ids.containsAll(matches.getFirst().matchedNodeIds()), result.plan());
        assertFalse(matches.getFirst().explanation().isBlank());
        assertFalse(matches.getFirst().recommendation().isBlank());
    }

    @ParameterizedTest
    @ValueSource(strings = {"exists", "is-null", "join-in-where", "having-count", "left-join-is-null"})
    void doesNotHighlightCounterexamples(String example) throws Exception {
        Analyzer.Result result = analyzer.analyze(Files.readString(Path.of("examples", example + ".sql")));
        assertTrue(result.rules().stream().noneMatch(rule -> rule.status() == FOUND), result.plan());
    }

    @ParameterizedTest
    @MethodSource("ruleCounterexamples")
    void respectsEachRulesSemanticBoundary(String ruleId, String sql) throws Exception {
        Analyzer.Result result = analyzer.analyze(sql);
        assertTrue(result.rules().stream().noneMatch(rule -> rule.ruleId().equals(ruleId) && rule.status() == FOUND),
                result.plan());
    }

    @Test
    void followsAllInnerJoinLinksThroughProjectionGroupingAndFilters() throws Exception {
        String from = " FROM customer c JOIN orders o ON o.customer_id=c.id JOIN payment p ON o.id=o.id";
        for (String select : new String[] {"SELECT DISTINCT c.name", "SELECT count(*)", "SELECT c.id, p.id"}) {
            var result = analyzer.analyze(select + from);
            assertTrue(result.rules().stream().anyMatch(r -> r.ruleId().equals("cartesian-product") && r.status() == FOUND));
            respectsEachRulesSemanticBoundary("cartesian-product", select + from + " WHERE p.customer_id=c.id");
            respectsEachRulesSemanticBoundary("cartesian-product", select + from.replace("o.id=o.id", "p.customer_id=o.id"));
        }
        respectsEachRulesSemanticBoundary("cartesian-product",
                "SELECT c.id FROM customer c CROSS JOIN orders o JOIN payment p ON p.customer_id=o.id AND p.customer_id=c.id");
        respectsEachRulesSemanticBoundary("cartesian-product",
                "SELECT c.id FROM customer c CROSS JOIN orders o WHERE EXISTS "
                        + "(SELECT 1 FROM payment p WHERE p.id=c.id AND p.customer_id=o.customer_id)");
    }

    @Test
    void flagsOneSidedJoinConditionsUnlessWhereConnectsTheInputs() throws Exception {
        String sql = "SELECT c.name FROM customer c JOIN orders o ON o.customer_id = o.id WHERE c.id > 60";
        var result = analyzer.analyze(sql);
        assertTrue(result.rules().stream().anyMatch(r -> r.ruleId().equals("cartesian-product") && r.status() == FOUND));
        respectsEachRulesSemanticBoundary("cartesian-product", sql + " AND c.id = o.customer_id");
        respectsEachRulesSemanticBoundary("cartesian-product", sql.replace("o.customer_id = o.id", "c.id < o.id"));
    }

    static Stream<Arguments> ruleCounterexamples() {
        return Stream.of(
                Arguments.of("redundant-distinct", "SELECT DISTINCT name FROM customer"),
                Arguments.of("redundant-distinct",
                        "SELECT DISTINCT COUNT(*) FROM orders GROUP BY customer_id"),
                Arguments.of("group-filter",
                        "SELECT customer_id, COUNT(*) FROM orders GROUP BY customer_id "
                                + "HAVING customer_id > 10 OR COUNT(*) > 1"),
                Arguments.of("group-filter", "SELECT COUNT(*) FROM orders HAVING COUNT(*) > 1"),
                Arguments.of("group-filter",
                        "SELECT customer_id, COUNT(*) FROM orders GROUP BY GROUPING SETS ((customer_id), ()) "
                                + "HAVING customer_id > 10"),
                Arguments.of("left-join-filter",
                        "SELECT c.id FROM customer c LEFT JOIN orders o ON c.id = o.customer_id "
                                + "WHERE o.status = 'paid' OR o.id IS NULL"),
                Arguments.of("left-join-filter",
                        "SELECT c.id FROM customer c LEFT JOIN orders o ON c.id = o.customer_id WHERE c.id > 10"),
                Arguments.of("null-comparison", "SELECT id FROM customer WHERE name = 'NULL'"),
                Arguments.of("null-comparison", "SELECT id FROM customer WHERE name IS NOT DISTINCT FROM NULL"),
                Arguments.of("cartesian-product",
                        "SELECT c.id FROM customer c, orders o WHERE o.customer_id = c.id AND o.status = 'paid'"),
                Arguments.of("cartesian-product",
                        "SELECT x.id FROM (SELECT c.id, o.customer_id FROM customer c, orders o) x "
                                + "WHERE x.id = x.customer_id"));
    }

    @Test
    void retainsNullComparisonDiagnosticsAfterCalciteFoldsThePredicate() throws Exception {
        for (String sql : new String[] {
                "SELECT id FROM orders WHERE customer_id=NULL",
                "SELECT id FROM orders WHERE NULL<>customer_id",
                "SELECT id FROM orders WHERE id=CAST(NULL AS integer)"
        }) {
            var report = analyzer.analyze(sql);
            var matches = report.rules().stream().filter(r -> r.status() == FOUND).toList();
            assertEquals(List.of("false-filter"), matches.stream().map(Analyzer.RuleResult::ruleId).toList(), sql);
            assertTrue(matches.getFirst().explanation().contains("NULL"));
            assertTrue(matches.getFirst().explanation().contains("UNKNOWN"));
            assertEquals(sql, report.optimized().sql());
        }
        for (String sql : new String[] {
                "SELECT c.id FROM customer c JOIN orders o ON c.id=o.customer_id AND o.id<>NULL",
                "SELECT id FROM orders WHERE customer_id=1 OR customer_id=NULL"
        }) {
            var report = analyzer.analyze(sql);
            assertEquals(1, report.rules().stream().filter(r -> r.ruleId().equals("null-comparison")
                    && r.status() == FOUND).count(), sql);
            assertEquals(sql, report.optimized().sql());
        }
        respectsEachRulesSemanticBoundary("null-comparison", "SELECT id FROM orders WHERE customer_id IS DISTINCT FROM NULL");
    }

    @Test
    void preservesNullComparisonAndReportsMoreThanOneMatch() throws Exception {
        Analyzer.Result result = analyzer.analyze("SELECT DISTINCT id, name <> NULL AS missing_name FROM customer");
        var matches = result.rules().stream().filter(rule -> rule.status() == FOUND).toList();
        assertEquals(List.of("redundant-distinct", "null-comparison"),
                matches.stream().map(Analyzer.RuleResult::ruleId).toList(), result.plan());
        PlanNode project = nodes(result.tree()).filter(node -> node.type().equals("LogicalProject")).findFirst().orElseThrow();
        assertTrue(project.attributes().get("missing_name").contains("<>"), result.plan());
        assertTrue(matches.getLast().matchedNodeIds().contains(project.id()));
    }

    @ParameterizedTest
    @CsvSource({
            "conditional-distinct, distinct, PROVED",
            "contradictory-filter, empty, PROVED",
            "unused-left-join, join_remove, PROVED",
            "context-join, join_remove, PROVED",
            "right-join-filter, outer_inner, PROVED",
            "disjoint-union, union, PROVED",
            "overlapping-union, union, UNKNOWN",
            "fanout-left-join, join_remove, UNKNOWN"
    })
    void provesPropertiesAtTheActualOperator(String example, String kind, String status) throws Exception {
        var result = analyzer.analyze(Files.readString(Path.of("examples", example + ".sql")));
        var property = result.properties().stream().filter(item -> item.kind().equals(kind)).findFirst().orElseThrow();
        assertEquals(status, property.status().name(), property.toString());
        var ids = nodes(result.tree()).map(PlanNode::id).toList();
        assertTrue(ids.contains(property.nodeId()));
        assertTrue(ids.contains(property.scopeId()));
        assertFalse(property.representation().isBlank());
    }

    @Test
    void findsNestedTargetsWithoutApplyingTheirProofToTheOuterQuery() throws Exception {
        String sql = "SELECT DISTINCT name FROM (SELECT DISTINCT id, name FROM customer) c";
        var result = analyzer.analyze(sql);
        var distinct = result.properties().stream().filter(item -> item.kind().equals("distinct")).toList();
        assertEquals(2, distinct.size());
        assertEquals(PropertyAnalysis.Status.UNKNOWN, distinct.get(0).status());
        assertEquals(PropertyAnalysis.Status.PROVED, distinct.get(1).status());
        assertFalse(result.optimized().changed());
        assertEquals(sql, result.optimized().sql());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT DISTINCT name FROM customer",
            "SELECT DISTINCT ABS(id) FROM customer",
            "SELECT DISTINCT id + 1 AS x FROM customer",
            "SELECT DISTINCT 0 * id AS x FROM customer WHERE id BETWEEN 0 AND 12",
            "SELECT DISTINCT customer_id - 1 AS x FROM orders WHERE customer_id BETWEEN 0 AND 5 OR customer_id IS NULL",
            "SELECT DISTINCT customer_id FROM orders",
            "SELECT id FROM customer WHERE id > 0",
            "SELECT c.id FROM customer c LEFT JOIN orders o ON o.customer_id=c.id WHERE o.id IS NULL",
            "SELECT id FROM customer UNION SELECT customer_id FROM orders"
    })
    void doesNotTreatAnUnexcludedCollisionAsAProof(String sql) throws Exception {
        var result = analyzer.analyze(sql);
        assertFalse(result.properties().isEmpty());
        assertTrue(result.properties().stream().noneMatch(item -> item.status() == PropertyAnalysis.Status.PROVED),
                result.properties().toString());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT DISTINCT 'a' AS x FROM customer",
            "SELECT DISTINCT CAST(id AS VARCHAR(20)) FROM customer",
            "SELECT id FROM customer WHERE 'a' <> 'a '",
            "SELECT DISTINCT RAND() FROM customer"
    })
    void exposesUnsupportedExpressionsAndStringSemantics(String sql) throws Exception {
        var result = analyzer.analyze(sql);
        assertTrue(result.properties().stream().anyMatch(item -> item.status() == PropertyAnalysis.Status.UNSUPPORTED),
                result.properties().toString());
        assertTrue(result.properties().stream().noneMatch(item -> item.status() == PropertyAnalysis.Status.PROVED));
    }

    @Test
    void mergesUnionAlternativesWithoutLosingBranchIdentityOrNullDuplicates() throws Exception {
        String unique = "SELECT id FROM customer WHERE id = 1 UNION SELECT id FROM customer WHERE id = 2 "
                + "UNION SELECT id FROM customer WHERE id = 3 UNION SELECT id FROM customer WHERE id = 4 "
                + "UNION SELECT id FROM customer WHERE id = 5";
        var proved = analyzer.analyze(unique).properties().stream().filter(item -> item.kind().equals("union"))
                .findFirst().orElseThrow();
        assertEquals(PropertyAnalysis.Status.PROVED, proved.status(), proved.toString());
        assertEquals("guarded DAG", proved.representation());
        String duplicate = unique.replace("id = 5", "id = 1");
        var unknown = analyzer.analyze(duplicate).properties().stream().filter(item -> item.kind().equals("union"))
                .findFirst().orElseThrow();
        assertEquals(PropertyAnalysis.Status.UNKNOWN, unknown.status(), unknown.toString());
        var nulls = analyzer.analyze("SELECT DISTINCT k FROM (VALUES (CAST(NULL AS INTEGER)), "
                + "(CAST(NULL AS INTEGER))) AS t(k)");
        assertTrue(nulls.properties().stream().filter(item -> item.kind().equals("distinct"))
                .noneMatch(item -> item.status() == PropertyAnalysis.Status.PROVED), nulls.properties().toString());
    }

    @Test
    void recognizesRepeatUnionAsASeparateOperator() throws Exception {
        String sql = "WITH RECURSIVE d(k, depth) AS (SELECT DISTINCT customer_id, 0 FROM orders "
                + "UNION ALL SELECT k, depth + 1 FROM d WHERE depth < 2) SELECT k, depth FROM d";
        var result = analyzer.analyze(sql);
        assertTrue(result.plan().contains("RepeatUnion"), result.plan());
        assertFalse(result.optimized().changed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ABS(id)", "CASE WHEN customer_id > 0 THEN id ELSE ABS(id) END"})
    void doesNotHideIntegerMinimumOverflowBehindLimit(String expression) throws Exception {
        String sql = "SELECT * FROM (SELECT DISTINCT " + expression + " AS k FROM orders WHERE id<0) d LIMIT 1";
        var result = analyzer.analyze(sql);
        assertFalse(result.optimized().changed(), result.optimized().sql());
        assertTrue(result.properties().stream().noneMatch(r -> r.kind().equals("distinct")
                && r.status() == PropertyAnalysis.Status.PROVED));
    }

    private static Stream<PlanNode> nodes(PlanNode node) {
        return Stream.concat(Stream.of(node), node.inputs().stream().flatMap(AnalyzerTest::nodes));
    }
}
