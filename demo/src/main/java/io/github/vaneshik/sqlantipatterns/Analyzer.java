package io.github.vaneshik.sqlantipatterns;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.apache.calcite.avatica.util.Casing;
import org.apache.calcite.avatica.util.Quoting;
import org.apache.calcite.plan.RelOptUtil;
import org.apache.calcite.plan.Strong;
import org.apache.calcite.rel.RelNode;
import org.apache.calcite.rel.core.Aggregate;
import org.apache.calcite.rel.core.Filter;
import org.apache.calcite.rel.core.Intersect;
import org.apache.calcite.rel.core.Join;
import org.apache.calcite.rel.core.JoinRelType;
import org.apache.calcite.rel.core.Minus;
import org.apache.calcite.rel.core.Project;
import org.apache.calcite.rel.core.Sort;
import org.apache.calcite.rel.core.TableScan;
import org.apache.calcite.rex.RexCall;
import org.apache.calcite.rex.RexInputRef;
import org.apache.calcite.rex.RexNode;
import org.apache.calcite.rex.RexOver;
import org.apache.calcite.rex.RexSubQuery;
import org.apache.calcite.rex.RexUtil;
import org.apache.calcite.schema.SchemaPlus;
import org.apache.calcite.sql.JoinConditionType;
import org.apache.calcite.sql.SqlCall;
import org.apache.calcite.sql.SqlIdentifier;
import org.apache.calcite.sql.SqlJoin;
import org.apache.calcite.sql.SqlKind;
import org.apache.calcite.sql.SqlNode;
import org.apache.calcite.sql.SqlOrderBy;
import org.apache.calcite.sql.SqlSelect;
import org.apache.calcite.sql.SqlUtil;
import org.apache.calcite.sql.SqlWith;
import org.apache.calcite.sql.parser.SqlParseException;
import org.apache.calcite.sql.parser.SqlParser;
import org.apache.calcite.sql.parser.babel.SqlBabelParserImpl;
import org.apache.calcite.sql.validate.SqlConformanceEnum;
import org.apache.calcite.tools.Planner;
import org.apache.calcite.tools.RelConversionException;
import org.apache.calcite.tools.ValidationException;
import org.apache.calcite.util.ImmutableBitSet;

public final class Analyzer {
    static final SqlParser.Config PARSER = SqlParser.config()
            .withParserFactory(SqlBabelParserImpl.FACTORY)
            .withConformance(SqlConformanceEnum.LENIENT)
            .withQuoting(Quoting.DOUBLE_QUOTE)
            .withUnquotedCasing(Casing.TO_LOWER)
            .withQuotedCasing(Casing.UNCHANGED)
            .withCaseSensitive(true);

    public enum Status { FOUND, NOT_FOUND, UNSUPPORTED }

    public enum Category { FINDING, RISK, COST, EDIT }

    public record Result(String plan, PlanNode tree, List<RuleResult> rules,
                         List<PropertyAnalysis.Result> properties, Optimization optimized, Optimization firstStep,
                         SourceMatch sourceMatch) {}

    public record SourceMatch(int offset, int line, int column, int nodeId, String context) {}

    public record Optimization(String sql, String plan, PlanNode tree, List<RuleResult> rules,
                               List<PropertyAnalysis.Result> properties, boolean changed) {}

    public record RuleResult(String ruleId, String title, String pattern, Status status,
                             String explanation, String recommendation, List<Integer> matchedNodeIds,
                             Category category, String alternativeSql) {
        public RuleResult(String ruleId, String title, String pattern, Status status,
                          String explanation, String recommendation, List<Integer> matchedNodeIds) {
            this(ruleId, title, pattern, status, explanation, recommendation, matchedNodeIds, Category.FINDING, null);
        }

        private RuleResult(Status status, String explanation, String recommendation) {
            this("distinct-join", "DISTINCT после JOIN", "Aggregate → Project → [Filter] → Join",
                    status, explanation, recommendation, List.of());
        }
    }

    public Result analyze(String sql)
            throws SqlParseException, ValidationException, RelConversionException {
        return analyze(sql, DemoSchema.create());
    }

    public Result analyze(String sql, SchemaPlus schema)
            throws SqlParseException, ValidationException, RelConversionException {
        Result initial = analyzePass(sql, schema);
        Optimization current = initial.optimized();
        Optimization first = initial.firstStep();
        // A source edit can expose another independent simplification. Rebuild
        // every proof on the new SQL, reusing only the immutable catalog snapshot.
        while (current.changed() && current.tree().tableReads() > 1) {
            Result next = analyzePass(current.sql(), schema);
            if (!next.optimized().changed() || !simpler(current, next.optimized())) {
                break;
            }
            if (first == null) {
                first = new Optimization(current.sql(), next.plan(), next.tree(), next.rules(), next.properties(), true);
            }
            current = next.optimized();
        }
        // Prefer an isolated, source-located deletion to a wider reprint
        // unless combining the changes actually removes a table read.
        if (current == initial.optimized() || initial.sourceMatch() != null && initial.firstStep() == null
                && current.tree().tableReads() == initial.optimized().tree().tableReads()) {
            return initial;
        }
        return new Result(initial.plan(), initial.tree(), initial.rules(), initial.properties(),
                current, first, initial.sourceMatch());
    }

    // The pair of nonnegative counts must strictly decrease. This also
    // terminates opposing rewrites without comparing formatting or aliases.
    private static boolean simpler(Optimization prior, Optimization next) throws SqlParseException {
        int before = prior.tree().tableReads();
        int after = next.tree().tableReads();
        return after < before || after == before
                && SqlRewrite.size(statement(next.sql())) < SqlRewrite.size(statement(prior.sql()));
    }

    static String statement(String sql) {
        int end = sql.length();
        while (end > 0 && PostgresTypes.inputSpace(sql.charAt(end - 1))) {
            end--;
        }
        return sql.substring(0, end > 0 && sql.charAt(end - 1) == ';' ? end - 1 : end);
    }

    private Result analyzePass(String sql, SchemaPlus schema)
            throws SqlParseException, ValidationException, RelConversionException {
        String statement = statement(sql);
        PostgresPlanner.Parsed input = PostgresPlanner.parse(statement);
        SqlNode original = input.query();
        if (!original.isA(SqlKind.QUERY)) {
            throw new ValidationException("Демо принимает только запросы чтения: SELECT, WITH или VALUES.");
        }
        try (Planner planner = PostgresPlanner.open(input, schema)) {
            boolean with = original instanceof SqlWith || original instanceof SqlOrderBy order && order.query instanceof SqlWith;
            SqlNode validated = PostgresPlanner.validate(planner, input, schema);
            RelNode rel = PostgresPlanner.plan(planner, validated);
            String plan = RelOptUtil.toString(rel);
            PlanNode tree = PlanNode.from(rel);
            if (input.parameters()) {
                var rules = new ArrayList<>(checkRules(original, rel, List.of()));
                rules.add(new RuleResult("bind-parameters", "Параметры запроса", "", Status.UNSUPPORTED,
                        "Типы выведены из контекста. Привязка параметров не проверена, правки отключены.",
                        "", List.of()));
                var notices = PropertyAnalysis.reviewOnly(statement, rel).stream()
                        .filter(n -> n.category() == Category.RISK || n.category() == Category.FINDING).toList();
                return informational(sql, plan, tree, withNotices(rules, notices));
            }
            if (input.withTies()) {
                return informational(sql, statement, rel, plan, tree, List.of(new RuleResult(
                        "fetch-with-ties", "Граница страницы WITH TIES", "Sort → RANK", Status.UNSUPPORTED,
                        "План учитывает все строки с тем же ключом, что у последней строки страницы. "
                                + "Для этого в копии для планирования использован RANK. Правки отключены.", "", List.of())));
            }
            if (SqlUtil.containsCall(validated, call -> call.getOperator() instanceof PostgresValue.Function)) {
                return informational(sql, statement, rel, plan, tree, List.of(new RuleResult(
                        "native-domain", "Специальные типы PostgreSQL", "", Status.UNSUPPORTED,
                        "Тип результата сохранён. Для вычислений с этими типами правки отключены.", "", List.of())));
            }
            if (SqlUtil.containsCall(validated, call -> call.getOperator() instanceof PostgresBitwise)) {
                return informational(sql, statement, rel, plan, tree, List.of(new RuleResult(
                        "bitwise-operation", "Битовые операции PostgreSQL", "", Status.UNSUPPORTED,
                        "План учитывает разрядность целых операндов. Для битовых выражений правки отключены.",
                        "", List.of())));
            }
            if (SqlUtil.containsCall(validated, call -> call.getOperator() instanceof PostgresArray
                    || call.getOperator() instanceof PostgresJson.Operator && call.getOperator().getName().equals("&&"))) {
                return informational(sql, statement, rel, plan, tree, List.of(new RuleResult(
                        "array-operation", "Массивы PostgreSQL", "", Status.UNSUPPORTED,
                        "План учитывает тип элементов массива. Для этого выражения правки отключены.", "", List.of())));
            }
            if (SqlUtil.containsCall(validated, call -> call.getOperator() instanceof PostgresJson.Operator
                    || call.getOperator() instanceof PostgresJson.Function
                    || PostgresJson.AGGREGATES.contains(call.getOperator()) || PostgresJson.SORTED.contains(call.getOperator()))) {
                return informational(sql, statement, rel, plan, tree, List.of(new RuleResult(
                        "json-operator", "Документы и массивы PostgreSQL", "", Status.UNSUPPORTED,
                        "План учитывает типы операндов и возможный NULL при извлечении. "
                                + "Для этих операций правки отключены.", "", List.of())));
            }
            if (SqlUtil.containsCall(validated, PostgresRoutine::catalogCall)) {
                return informational(sql, statement, rel, plan, tree, List.of(new RuleResult(
                        "catalog-function", "Функция PostgreSQL", "", Status.UNSUPPORTED,
                        "Использована сигнатура функции PostgreSQL. Для правки требуется проверить "
                                + "её поведение на NULL и возможность ошибки.", "", List.of())));
            }
            if (SqlUtil.containsCall(original, PostgresTypes::unverifiedLiteral)) {
                return informational(sql, plan, tree, List.of(new RuleResult(
                        "literal-conversion", "Преобразование строкового литерала", "", Status.UNSUPPORTED,
                        "Не удалось подтвердить, что PostgreSQL примет значение указанного типа. "
                                + "Удаление выражения может скрыть ошибку. Правки отключены.", "", List.of())));
            }
            String boundary = PostgresSchema.proofBarrier(original, schema);
            if (boundary != null) {
                return informational(sql, statement, rel, plan, tree, List.of(new RuleResult(
                        "catalog-semantics", "Границы проверки PostgreSQL", "", Status.UNSUPPORTED,
                        boundary, "", List.of())));
            }
            if (tree.containsOperator("RepeatUnion") || tree.containsOperator("TableFunctionScan")) {
                var barrier = new RuleResult("row-generator", "Генератор строк", "", Status.UNSUPPORTED,
                        "Для рекурсии и табличных функций число порождённых строк не моделируется при проверке правок.",
                        "", List.of());
                return informational(sql, statement, rel, plan, tree, List.of(barrier));
            }
            if (with || input.planOnly() || tree.hasScalarSubquery() || hasDerivedSource(original)
                    || original instanceof SqlSelect && tree.containsOperator("Minus")) {
                var edit = PropertyAnalysis.simplifySources(statement, rel);
                if (edit != null && edit.tables().stream().allMatch(name ->
                        schema.getTable(name) instanceof PostgresSchema.CountSource)) {
                    var rules = withNotices(checkRules(original, rel, List.of()), PropertyAnalysis.reviewOnly(statement, rel));
                    var before = new Optimization(sql, plan, tree, rules, List.of(), false);
                    if (rules.stream().anyMatch(rule -> rule.category() == Category.RISK)) {
                        return new Result(plan, tree, rules, List.of(), before, null, null);
                    }
                    return simplifySources(planner, schema, rel, before, edit);
                }
                if (input.planOnly()) {
                    // The general SQL printer would lose the native syntax used for planning.
                    var rules = new ArrayList<>(checkRules(original, rel, List.of()));
                    rules.add(new RuleResult("native-plan", "Особенности PostgreSQL", "", Status.UNSUPPORTED,
                            "Для построения плана адаптирован синтаксис PostgreSQL. "
                                    + "Общие преобразования этого плана отключены.", "", List.of()));
                    return informational(sql, statement, rel, plan, tree, rules);
                }
            }
            var orderRisk = tree.containsOperator("Sort") ? OrderAnalysis.risk(rel) : null;
            if (orderRisk != null) {
                var diagnostics = new ArrayList<RuleResult>();
                var page = OrderAnalysis.countCutoff(rel);
                if (page != null) {
                    diagnostics.add(new RuleResult("count-page-ties", "Граница рейтинга по COUNT",
                            "Aggregate → Sort → LIMIT", Status.FOUND,
                            "У разных групп может совпасть COUNT. На границе LIMIT часть таких групп может не попасть в ответ.",
                            "Для фиксированного размера добавьте ключ группы в ORDER BY. Если нужны все группы "
                                    + "с тем же показателем на границе, рассмотрите FETCH FIRST … ROWS WITH TIES.",
                            List.of(page.getId())));
                }
                diagnostics.add(switch (orderRisk) {
                    case PARTIAL_EXPRESSION -> new RuleResult("partial-predicate", "Порядок вычисления условий", "",
                            Status.UNSUPPORTED, "При LIMIT или OFFSET правка может скрыть или вызвать ошибку "
                            + "в SELECT, WHERE или ON.", "", List.of());
                    case TIED_ROWS -> new RuleResult("page-order", "Порядок строк на странице", "", Status.UNSUPPORTED,
                            "Для LIMIT или OFFSET не удалось доказать, что ORDER BY однозначно задаёт страницу. "
                            + "Изменение плана может повлиять на выбор строк.", "", List.of());
                    case OUTPUT_TIES -> new RuleResult("output-order", "Равенство ключей сортировки", "",
                            Status.UNSUPPORTED, "ORDER BY допускает разный порядок строк с одинаковыми ключами. "
                            + "Чтобы сохранить их последовательность, уточните сортировку.", "", List.of());
                });
                for (var rule : checkRules(original, rel, List.of())) {
                    if (rule.category() == Category.RISK
                            || List.of("null-comparison", "cartesian-product", "false-filter").contains(rule.ruleId())) {
                        diagnostics.add(rule);
                    }
                }
                return informational(sql, statement, rel, plan, tree, diagnostics);
            }
            var analysis = PropertyAnalysis.analyze(statement, rel, false);
            List<PropertyAnalysis.Result> properties = analysis.properties();
            List<RuleResult> rules = withNotices(checkRules(original, rel, properties), analysis.notices());
            Optimization current = new Optimization(sql, plan, tree, rules, properties, false);
            // A suspected change of intent takes precedence over local simplifications.
            if (rules.stream().anyMatch(rule -> rule.category() == Category.RISK)) {
                return new Result(plan, tree, rules, properties, current, null, null);
            }
            Optimization first = null;
            SourceMatch sourceMatch = null;
            while (true) {
                var edit = propose(input, validated, rel, current, analysis.site());
                if (edit == null || edit.sql() == null || edit.sql().equals(statement)) {
                    break;
                }
                planner.close();
                planner.reset();
                SqlNode checked;
                RelNode actual;
                PostgresPlanner.Parsed next;
                try {
                    next = PostgresPlanner.parse(edit.sql());
                    checked = PostgresPlanner.validate(planner, next, schema);
                    actual = PostgresPlanner.plan(planner, checked);
                    boolean innerJoin = current.rules().stream().anyMatch(rule ->
                            rule.ruleId().equals("left-join-filter") && rule.status() == Status.FOUND);
                    if (!sameOutput(rel, actual, innerJoin)) {
                        throw new ValidationException("После правки изменился состав или тип столбцов.");
                    }
                } catch (SqlParseException | ValidationException | RelConversionException failure) {
                    rules = rejectedEdit(rules, "Calcite", failure.getMessage());
                    break;
                }
                var proof = edit.proofs().stream().filter(p -> p.matches(actual)).findFirst().orElse(null);
                if (!edit.proofs().isEmpty() && proof == null) {
                    break;
                }
                // Calcite can parse its own output even when PostgreSQL rejects it.
                var report = PropertyAnalysis.analyze(edit.sql(), actual, true);
                if (!report.syntaxError().isEmpty()) {
                    rules = rejectedEdit(rules, "PostgreSQL", report.syntaxError());
                    break;
                }
                if (!current.changed()) {
                    rules = edit.findings(rules, proof);
                    var site = analysis.site();
                    if (site != null && edit.sql().equals(site.edited())) {
                        RelNode node = rel;
                        while (node instanceof Project || node instanceof Sort) {
                            node = node.getInput(0);
                        }
                        int id = proof == null ? node.getId() : proof.findings().getFirst().matchedNodeIds().getFirst();
                        sourceMatch = new SourceMatch(site.offset(), site.line(), site.column(), id, site.context());
                    }
                } else if (first == null) {
                    first = new Optimization(current.sql(), current.plan(), current.tree(),
                            edit.findings(current.rules(), proof), current.properties(), true);
                }
                statement = edit.sql();
                // Both token positions and proofs refer to one particular version of the query.
                input = next;
                analysis = report;
                validated = checked;
                rel = actual;
                current = new Optimization(statement + ";", RelOptUtil.toString(actual), PlanNode.from(actual),
                        checkRules(input.query(), actual, report.properties()), report.properties(), true);
            }
            // A rejected plan edit need not invalidate an independent proposal
            // bound to the original AST. Never reuse that proposal after a change.
            if (!current.changed() && analysis.suggestion() != null) {
                var before = new Optimization(sql, plan, tree, rules, properties, false);
                return simplifySources(planner, schema, rel, before, analysis.suggestion());
            }
            return new Result(plan, tree, rules, properties, current, first, sourceMatch);
        }
    }

    // A product of single-row aggregates can have a computed projection.
    // A star can also forward a set expression or an inner identity source.
    private static boolean hasDerivedSource(SqlNode query) {
        SqlNode outer = query instanceof SqlOrderBy order ? order.query : query;
        if (outer instanceof SqlSelect top && top.getFrom() instanceof SqlJoin join
                && SqlUtil.stripAs(join.getRight()).isA(SqlKind.QUERY)
                && (join.getLeft() instanceof SqlJoin || SqlUtil.stripAs(join.getLeft()).isA(SqlKind.QUERY))) {
            return true;
        }
        return SqlUtil.containsCall(query, call -> call instanceof SqlSelect select
                && select.getSelectList().size() == 1
                && select.getSelectList().get(0) instanceof SqlIdentifier id && id.isStar()
                && (select != outer || select.getFrom() != null && (SqlUtil.stripAs(select.getFrom()).isA(SqlKind.SET_QUERY)
                        || select.getFrom() instanceof SqlJoin join && SqlUtil.stripAs(join.getRight()).isA(SqlKind.QUERY))));
    }

    // A planning or pagination barrier prohibits edits, but independent risks can still be shown.
    private static Result informational(String sql, String statement, RelNode rel, String plan, PlanNode tree,
                                        List<RuleResult> diagnostics) {
        return informational(sql, plan, tree, withNotices(diagnostics, PropertyAnalysis.reviewOnly(statement, rel)));
    }

    private static Result informational(String sql, String plan, PlanNode tree, List<RuleResult> rules) {
        return new Result(plan, tree, rules, List.of(),
                new Optimization(sql, plan, tree, rules, List.of(), false), null, null);
    }

    private static List<RuleResult> withNotices(List<RuleResult> rules, List<PropertyAnalysis.Notice> notices) {
        var combined = new ArrayList<>(rules);
        for (var notice : notices) {
            // A partial page already blocks the edit. Keep the specific divisor
            // in the scope explanation alongside the LIMIT evaluation hazard.
            boolean scoped = notice.ruleId().equals("zero-divisor")
                    && rules.stream().anyMatch(r -> r.ruleId().equals("partial-predicate") && r.status() == Status.UNSUPPORTED);
            combined.add(new RuleResult(notice.ruleId(), notice.title(), "", scoped ? Status.UNSUPPORTED : Status.FOUND,
                    notice.explanation(), notice.recommendation(), List.of(notice.nodeId()),
                    notice.category(), notice.alternativeSql()));
        }
        return List.copyOf(combined);
    }

    // Calcite treats scalar subqueries as nullable. A global COUNT returns
    // exactly one non-NULL value, also when used inside strict arithmetic.
    private static boolean nonNullCountExpression(RelNode input, RexNode value) {
        if (value instanceof RexInputRef ref && input instanceof Project project) {
            return nonNullCountExpression(project.getInput(), project.getProjects().get(ref.getIndex()));
        }
        if (value instanceof RexSubQuery scalar) {
            return scalar.getKind() == SqlKind.SCALAR_QUERY && scalar.rel instanceof Aggregate aggregate
                    && aggregate.getGroupCount() == 0 && aggregate.getGroupType() == Aggregate.Group.SIMPLE
                    && aggregate.getAggCallList().size() == 1
                    && aggregate.getAggCallList().getFirst().getAggregation().getKind() == SqlKind.COUNT;
        }
        return value instanceof RexCall call && switch (call.getKind()) {
            case CAST, PLUS, MINUS, TIMES, DIVIDE -> call.operands.stream()
                    .allMatch(arg -> !arg.getType().isNullable() || nonNullCountExpression(input, arg));
            default -> false;
        };
    }

    private static boolean sameOutput(RelNode before, RelNode after, boolean innerJoin) {
        if (before.getRowType().equals(after.getRowType())) {
            return true;
        }
        // Calcite combines nullability from both set operands. EXCEPT and INTERSECT
        // only emit rows of the left operand, so its stricter guarantee also holds.
        RelNode body = before instanceof Sort sort ? sort.getInput() : before;
        boolean subset = (body instanceof Minus || body instanceof Intersect)
                && body.getInput(0).getRowType().equals(after.getRowType());
        if (!before.getRowType().getFieldNames().equals(after.getRowType().getFieldNames())) {
            return false;
        }
        var factory = before.getCluster().getTypeFactory();
        for (var field : before.getRowType().getFieldList()) {
            var actual = after.getRowType().getFieldList().get(field.getIndex()).getType();
            if (field.getType().equals(actual)) {
                continue;
            }
            // A projected FK may be nullable in its base table but cannot be NULL
            // on any row surviving the new filter. Check the exact projected slot.
            if (actual.isNullable() && field.getType().equals(factory.createTypeWithNullability(actual, false))
                    && after instanceof Project projection && projection.getInput() instanceof Filter filter
                    && projection.getProjects().get(field.getIndex()) instanceof RexInputRef ref
                    && Strong.isNotTrue(filter.getCondition(), ImmutableBitSet.of(ref.getIndex()))) {
                continue;
            }
            boolean scalarCount = body instanceof Project project
                    && nonNullCountExpression(project.getInput(), project.getProjects().get(field.getIndex()));
            // Removing NULL-extended rows can also make a right-hand column non-nullable.
            if (!(subset || scalarCount || innerJoin) || !field.getType().equals(factory.createTypeWithNullability(actual, true))) {
                return false;
            }
        }
        return true;
    }

    private static Result simplifySources(Planner planner, SchemaPlus schema, RelNode rel,
                                          Optimization before, PropertyAnalysis.SourceEdit edit) {
        var rules = new ArrayList<>(before.rules());
        planner.close();
        planner.reset();
        try {
            PostgresPlanner.Parsed next = PostgresPlanner.parse(edit.sql());
            RelNode actual = PostgresPlanner.plan(planner, PostgresPlanner.validate(planner, next, schema));
            if (!sameOutput(rel, actual, false)) {
                throw new ValidationException("После правки изменился состав или тип столбцов.");
            }
            if (edit.kind().equals("set-projection") && !rel.deepEquals(actual)
                    && !(rel instanceof Project fields && RexUtil.isIdentity(fields.getProjects(), fields.getInput().getRowType())
                            && fields.getInput().deepEquals(actual))) {
                throw new ValidationException("Не подтверждён тот же план для всего выражения над множествами.");
            }
            if ((edit.kind().equals("projection-cte") || edit.kind().equals("cte-implied-filter"))
                    && before.tree().containsOperator("Sort")
                    && OrderAnalysis.risk(rel) != null && !rel.deepEquals(actual)) {
                throw new ValidationException("Не подтверждён тот же план при зависимом от порядка выборе строк.");
            }
            if ((edit.kind().equals("narrow-shared-cte")
                    || (edit.kind().equals("projection-join") || edit.kind().equals("shared-membership"))
                            && before.tree().containsOperator("Sort") && OrderAnalysis.risk(rel) != null)
                    && !OrderAnalysis.sameRequiredPlan(rel, actual)) {
                throw new ValidationException("После преобразования CTE изменился план для используемых полей.");
            }
            String costRule = switch (edit.kind()) {
                case "partial-preview" -> "partial-aggregate";
                case "detail-preview" -> "aggregate-before-join";
                case "correlated-preview" -> "correlated-aggregate";
                case "foreign-key-preview" -> "foreign-key-join";
                case "existence-preview" -> "join-existence";
                case "count-existence-preview" -> "count-existence";
                default -> null;
            };
            if (costRule != null) {
                boolean grouping = edit.kind().equals("partial-preview") || edit.kind().equals("detail-preview")
                        || edit.kind().equals("correlated-preview");
                rules.add(new RuleResult(costRule, grouping ? "Вариант с группировкой до JOIN" : "Стоимость замены JOIN",
                        grouping ? "Aggregate → Join" : "Filter → Join",
                        Status.FOUND, edit.proof(), "Сравните планы на характерных объёмах данных.",
                        List.of(rel.getId()), Category.COST, edit.sql() + ";"));
                return new Result(before.plan(), before.tree(), List.copyOf(rules), before.properties(),
                        before, null, null);
            }
            if (edit.kind().equals("shared-aggregate-preview")) {
                rules.add(new RuleResult("shared-aggregate-scan", "Общий проход для нескольких агрегатов",
                        "Подзапросы → Aggregate с FILTER", Status.FOUND, edit.proof(),
                        "Сравните затраты на раздельные запросы и общий проход по планам PostgreSQL.",
                        List.of(rel.getId()), Category.COST, edit.sql() + ";"));
                return new Result(before.plan(), before.tree(), List.copyOf(rules), before.properties(),
                        before, null, null);
            }
            if (edit.kind().equals("guarded-anti-preview")) {
                rules.add(new RuleResult("guarded-anti-membership", "Проверка отсутствия с учётом NULL",
                        "NOT IN → NOT EXISTS с проверками NULL", Status.FOUND,
                        "Проверки NULL и пустого подзапроса сохраняют условие прохождения WHERE.",
                        "Сравните планы. Для небольшого подзапроса исходный NOT IN может быть дешевле "
                                + "дополнительных чтений.", List.of(rel.getId()), Category.COST, edit.sql() + ";"));
                return new Result(before.plan(), before.tree(), List.copyOf(rules), before.properties(),
                        before, null, null);
            }
            if (edit.kind().equals("materialized-preview")) {
                rules.add(new RuleResult("materialized-filter", "Фильтр после материализации", "Filter → CTE",
                        Status.FOUND, "Фильтр обращается к исходным полям однократно используемых CTE. "
                                + "Можно проверить, уменьшится ли объём данных до соединения и агрегации.",
                        "Сравните планы и результаты. При вычисляемых агрегатах или ограничении выдачи "
                                + "этот вариант требует проверки.", List.of(rel.getId()), Category.COST, edit.sql() + ";"));
                return new Result(before.plan(), before.tree(), List.copyOf(rules), before.properties(),
                        before, null, null);
            }
            RelNode scope = rel;
            while (scope instanceof Project || scope instanceof Sort || scope instanceof Filter) {
                scope = scope.getInput(0);
            }
            var applied = switch (edit.kind()) {
                case "calendar-range" -> matched(edit.kind(), "Отбор за календарный период",
                        "Функция над датой → диапазон",
                        edit.proof() + " Начало периода включается, начало следующего периода исключается.",
                        "Сравните столбец с границами без вызова функции для каждой строки.", rel);
                case "common-filter" -> matched(edit.kind(), "Повторяющиеся условия в ветвях OR",
                        "OR → общий фильтр", "Одни и те же условия обязательны во всех ветвях. "
                                + "Вынесение их за скобки сохраняет TRUE, FALSE и UNKNOWN.",
                        "Проверьте общую часть один раз. Планировщик может выполнить такое упрощение самостоятельно.", scope);
                case "literal-like" -> matched(edit.kind(), "LIKE без подстановок", "LIKE → сравнение",
                        "У текстового поля обычное сравнение. В образце нет подстановок или экранирования. "
                                + "Для NULL оба условия дают UNKNOWN.",
                        "Используйте равенство или неравенство, если нужно точное совпадение.", rel);
                case "literal-list" -> matched(edit.kind(), "Повторные сравнения одного поля",
                        "OR → IN", "Сравнения используют одно поле и однородные константы. "
                                + "Для NULL обе записи дают UNKNOWN.",
                        "Объедините варианты в один список IN.", scope);
                case "shared-aggregate-scan" -> matched(edit.kind(), "Повторные чтения для вычисления итогов",
                        "Подзапросы → Aggregate с FILTER", edit.proof()
                                + " Каждый агрегат получает те же строки, включая случай без совпадений.",
                        "Вычислите итоги за один проход. Общие условия оставьте в WHERE, остальные перенесите в FILTER.", rel);
                case "shared-key-aggregate" -> matched(edit.kind(), "Одинаковые агрегаты по связанным столбцам",
                        "Aggregate → равенства Join",
                        "Для каждой строки выполняется " + edit.proof() + ". Целочисленные типы аргументов совпадают.",
                        "Укажите один и тот же аргумент. PostgreSQL сможет вычислить агрегат один раз для обоих полей.", scope);
                case "foreign-key-join" -> matched(edit.kind(), "Лишнее соединение по внешнему ключу",
                        "INNER JOIN → внешний ключ", edit.proof()
                                + " У полного ненулевого ключа ровно одна пара. Условие IS NOT NULL сохраняет отбор "
                                + "для допускающих NULL полей.",
                        "Уберите чтение родительской таблицы, если достаточно полей внешнего ключа.", scope);
                case "transitive-equality" -> matched(edit.kind(), "Лишнее равенство в условиях соединения",
                        "Filter → Join", edit.proof() + " Каждая оставшаяся связь требует ненулевых равных значений.",
                        "Упростите условие. PostgreSQL может сам вывести ту же связь при планировании.", scope);
                case "distinct-on-key" -> matched(edit.kind(), "Лишний DISTINCT ON по ключу",
                        "DISTINCT ON → уникальная группа",
                        "В каждой группе не более одной строки. Разные ключи могут иметь одинаковые выводимые значения.",
                        "Уберите DISTINCT ON целиком, не заменяя его обычным DISTINCT.", rel);
                case "cte-implied-filter" -> matched(edit.kind(), "Повторная проверка диапазона после CTE",
                        "Filter → CTE → Filter", "Внутренние условия уже гарантируют " + edit.proof()
                                + ". Поле передано без изменения и не дополнено NULL при соединении.",
                        "Уберите внешнюю проверку, если она не сужает диапазон.", scope);
                case "materialized-filter" -> matched(edit.kind(), "Фильтр после материализации", "Filter → CTE",
                        "Каждый CTE читается один раз. Фильтры проходят только через прямые столбцы и внутренние соединения.",
                        "Отберите строки до материализации, сохранив указания MATERIALIZED.", scope);
                case "intersect-subset" -> matched(edit.kind(), "Повторное чтение таблицы в INTERSECT",
                        "INTERSECT → фильтр над группами",
                        "У каждой группы справа есть исходная строка в таблице слева. Левая ветвь "
                                + "проверяет только выводимое значение. Разные группы могут дать одно значение.",
                        "Оставьте фильтр и DISTINCT после проверки групп, сохранив исходный HAVING.", rel);
                case "branch-aggregate" -> matched(edit.kind(), "Группировка независимых ветвей UNION ALL",
                        "Aggregate → UNION ALL", "В ключ группировки входит разная константа для каждой ветви. "
                                + "Строки разных ветвей не могут попасть в одну группу.",
                        "Сгруппируйте данные внутри ветвей и объедините результаты без повторной группировки.", scope);
                case "partial-aggregate" -> matched(edit.kind(), "Детальные строки до общей группировки",
                        "Aggregate → Join → Aggregate",
                        "Строки деталей можно сначала свернуть по ключу связи. Несколько родительских строк "
                                + "могут иметь один признак, поэтому их промежуточные итоги объединяются повторно.",
                        "Сохраните итоговую группировку и HAVING. Для AVG разделите общую сумму на общее число значений.", scope);
                case "aggregate-before-join" -> matched(edit.kind(), "Группировка после размножающего JOIN",
                        "Aggregate → Join",
                        "Ключ группировки определяет одну родительскую строку. Совпадающие детали "
                                + "можно сначала сгруппировать по всем полям соединения.",
                        "Сравните с группировкой до JOIN. Выигрыш зависит от числа деталей на ключ.", scope);
                case "partition-aggregate" -> matched(edit.kind(), "Повторный агрегат по тем же строкам",
                        "ScalarQuery → OVER (PARTITION BY)",
                        "Ключ другой таблицы уникален. Условие на неё сохраняет или исключает всю группу. "
                                + "Внутри группы остаются те же строки и те же повторы, что в подзапросе.",
                        "Вычислите агрегат один раз для группы и сравните с ним строки на внешнем уровне.", rel);
                case "correlated-lateral" -> matched("correlated-aggregate", "Повторный поиск итогов по ключу",
                        "ScalarQuery → LATERAL с FILTER",
                        "У подзапросов общая связь с отобранной строкой. Агрегаты без GROUP BY возвращают одну "
                                + "строку даже для пустого входа, а COUNT в этом случае равен нулю.",
                        "Соберите итоги одним запросом LATERAL для каждого подходящего ключа.", rel);
                case "correlated-aggregate" -> matched(edit.kind(), "Агрегат зависит от ключа внешней строки",
                        "ScalarQuery → GROUP BY + LEFT JOIN",
                        "Для каждого набора значений ключа достаточно одной группы. LEFT JOIN сохраняет строки без "
                                + "совпадений, а отсутствующая группа COUNT даёт ноль.",
                        "Сравните с предварительной группировкой. При редких ключах поиск по индексу может быть дешевле.", rel);
                case "scalar-lookup" -> matched(edit.kind(), "Повторный поиск по ключу", "ScalarQuery → LEFT JOIN",
                        "Подзапросы извлекают столбцы одной строки по одному ключу. "
                                + "Уникальность исключает размножение, LEFT JOIN сохранит строку без совпадения.",
                        "Прочитайте нужные поля через одно соединение. Выигрыш зависит от физического плана.", rel);
                case "count-difference" -> matched(edit.kind(), "Подсчёт после цепочки EXCEPT",
                        "COUNT → EXCEPT → EXCEPT",
                        "Значение учитывается один раз, если оно есть только в первой ветви. "
                                + "Внутри группы BOOL_AND проверяет, что все строки пришли из неё.",
                        "Пометьте источники в UNION ALL и посчитайте подходящие группы. "
                                + "При EXCEPT ALL нужно было бы учитывать число повторов.", rel);
                case "count-exists" -> matched(edit.kind(), "Подсчёт для проверки наличия", "COUNT(*) → [NOT] EXISTS",
                        "Условию достаточно знать, есть ли хотя бы одна подходящая строка.",
                        "Проверьте наличие через EXISTS или отсутствие через NOT EXISTS.", rel);
                case "conditional-share" -> matched(edit.kind(), "Доля строк по условию",
                        "SUM(CASE …) / COUNT(*) → COUNT(*) FILTER / NULLIF",
                        "Сумма единиц и нулей считает строки с истинным условием. На пустом входе она даёт NULL. "
                                + "Общий COUNT(*) равен нулю только на пустом входе.",
                        "Вынесите условие в FILTER и сохраните NULL для пустой выборки через NULLIF.", scope);
                case "conditional-ratio" -> matched(edit.kind(), "Условный счётчик в числителе",
                        "SUM(CASE …) / SUM(…) → COUNT(*) FILTER / SUM(…)",
                        "На непустом входе сумма единиц и нулей считает подходящие строки. На пустом входе "
                                + "SUM в знаменателе возвращает NULL, поэтому результат деления остаётся NULL.",
                        "Вынесите условие числителя в FILTER. Нулевой знаменатель по-прежнему может вызвать ошибку.", scope);
                case "conditional-count" -> matched(edit.kind(), "Подсчёт единиц через SUM",
                        "SUM(CASE … 1 ELSE 0 END) → COUNT(*) FILTER",
                        "В каждой непустой группе сумма индикаторов равна числу строк с истинным условием.",
                        "Укажите условие в FILTER. Для суммы по пустой таблице такая замена изменила бы NULL на ноль.", scope);
                case "conditional-filter" -> matched(edit.kind(), "Условие отбора внутри агрегата",
                        "CASE … ELSE NULL END → FILTER",
                        "При ложном или неопределённом условии CASE передаёт NULL, который агрегат пропускает.",
                        "Вынесите условие в FILTER и сохраните аргумент, если он сам может быть NULL.", scope);
                case "count-distinct-values" -> matched(edit.kind(), "Подсчёт разных значений при частых повторах",
                        "COUNT(DISTINCT x) → DISTINCT → COUNT(*)", edit.proof()
                                + " После исключения NULL каждое значение даёт одну строку для подсчёта.",
                        "Сравните планы. Отдельный DISTINCT позволяет использовать хеширование, "
                                + "но оценка числа разных значений может устареть.", scope);
                case "count-rows" -> matched(edit.kind(), "Лишняя проверка NULL в COUNT", "COUNT(аргумент) → COUNT(*)",
                        "Аргумент не может быть NULL на входе агрегата. Каждая строка уже учитывается.",
                        "Считайте строки с помощью COUNT(*).", scope);
                case "count-key" -> matched(edit.kind(), "Лишний DISTINCT внутри COUNT", "COUNT(DISTINCT ключ) → COUNT(*)",
                        "Внутри группы аргумент определяет не более одной строки результата и не бывает NULL.",
                        "Считайте строки без дополнительного устранения дублей.", scope);
                case "count-nullable-key" -> matched(edit.kind(), "Лишний DISTINCT внутри COUNT", "COUNT(DISTINCT x) → COUNT(x)",
                        "Внутри группы каждое значение аргумента, отличное от NULL, встречается не более одного раза.",
                        "Удалите DISTINCT, но оставьте аргумент COUNT, чтобы не учитывать NULL.", scope);
                case "extremum-distinct" -> matched(edit.kind(), "Лишний DISTINCT в MIN или MAX", "MIN/MAX(DISTINCT …)",
                        "Повторы одного значения не меняют минимум и максимум. NULL пропускается в обеих формах.",
                        "Уберите DISTINCT внутри агрегата.", scope);
                case "count-existence" -> matched(edit.kind(), "Размножение строк перед COUNT(DISTINCT)",
                        "COUNT(DISTINCT) + JOIN → EXISTS",
                        "Для подсчёта разных значений достаточно знать, есть ли подходящие связи. " + edit.proof(),
                        "Проверьте наличие связанных строк через EXISTS перед подсчётом.", scope);
                case "join-existence" -> matched(edit.kind(), "Связанные строки нужны только для отбора",
                        "DISTINCT / GROUP BY + Join → EXISTS",
                        "Результат зависит от одной таблицы. Независимые ветви соединения могут размножать её строки, "
                                + "хотя достаточно одного совпадения в каждой ветви.",
                        "Проверьте ветви через EXISTS. Без доказанной уникальности сохраните устранение повторов.", rel);
                case "anti-join" -> matched(edit.kind(), "Внешнее соединение для поиска отсутствующих строк",
                        "OUTER JOIN + IS NULL → NOT EXISTS",
                        "При совпадении проверяемое поле не бывает NULL. Через фильтр проходят только строки без пары.",
                        "Выразите отсутствие пары через NOT EXISTS. Совпадающие значения исходных строк сохранятся.", rel);
                case "anti-membership" -> matched(edit.kind(), "Проверка отсутствия без неопределённости",
                        "NOT IN → NOT EXISTS",
                        "Оба сравниваемых поля не бывают NULL по ограничениям схемы или обязательным условиям отбора.",
                        "NOT EXISTS позволяет PostgreSQL рассмотреть антисоединение. Выигрыш зависит от физического плана.", rel);
                case "guarded-anti-membership" -> matched(edit.kind(), "Проверка отсутствия с учётом NULL",
                        "NOT IN → NOT EXISTS с проверками NULL",
                        "В WHERE проходят только истинные результаты. NULL справа исключает все несовпадения, "
                                + "а NULL слева проходит только при пустой выборке справа.",
                        "По оценке каталога подзапрос может не поместиться в память для хеширования. "
                                + "Сравните планы с учётом дополнительных чтений.", rel);
                case "set-semijoin" -> matched(edit.kind(), "Сравнение множеств через проверку наличия",
                        "INTERSECT / EXCEPT → [NOT] EXISTS",
                        "Типы сравниваемых полей совпадают. В каждой паре хотя бы одна сторона не бывает NULL, "
                                + "поэтому обычное равенство не пропустит совпадение двух NULL.",
                        "Проверьте наличие совпадения. Сохраните DISTINCT, если значения слева могут повторяться.", rel);
                case "set-union-match" -> matched(edit.kind(), "Повторное чтение с проверкой связи",
                        "UNION + JOIN → OR IN",
                        "Условие второй ветви проверяет наличие ключа в независимом подзапросе. "
                                + "В этом WHERE и FALSE, и UNKNOWN исключают строку.",
                        "Сравните с одним проходом по основной таблице. Для избирательных условий проверьте стоимость плана.", rel);
                case "set-membership" -> matched(edit.kind(), "Повторная проверка связанных строк",
                        "SetOp → EXISTS",
                        "Вторая ветвь выбирает поля того же источника. Для результата достаточно факта совпадения.",
                        "Проверьте наличие или отсутствие связанных строк через EXISTS или NOT EXISTS.", rel);
                case "set-group-join" -> matched(edit.kind(), "Повторное чтение перед соединением",
                        "SetOp + JOIN → LEFT JOIN + GROUP BY",
                        "Сравниваются значения всей проекции. У разных строк они могут совпадать, в том числе при NULL.",
                        "Проверяйте совпадения в пределах всей группы, чтобы сохранить смысл операции над множествами.", rel);
                case "set-subset" -> matched(edit.kind(), "Вторая ветвь UNION входит в первую", "UNION → SELECT",
                        "Соединение выбирает те же поля части строк первой ветви. Новых значений оно не добавляет.",
                        "Оставьте один источник и сохраните устранение повторов, если оно необходимо.", rel);
                case "set-group" -> matched(edit.kind(), "Повторное чтение в операции над множествами",
                        "INTERSECT / EXCEPT → GROUP BY + BOOL_OR",
                        "Для каждого значения результата важен факт попадания хотя бы одной строки в каждую ветвь. "
                                + "Условия могут выполнять разные строки одной группы. NULL группируются вместе.",
                        "Проверьте обе ветви при одной группировке. Сравните физические планы, если фильтры избирательны.", rel);
                case "set-filter" -> matched(edit.kind(), "Повторная фильтрация одного источника",
                        "INTERSECT / EXCEPT → WHERE",
                        "Выводимые поля определяют результат обоих условий. Для EXCEPT исключаются только истинные совпадения.",
                        "Объедините условия в одном запросе, сохранив поведение NULL.", rel);
                case "set-disjoint" -> matched(edit.kind(), "Непересекающиеся ветви UNION ALL", "UNION ALL → WHERE",
                        "Одна входная строка не может удовлетворять обоим фильтрам. Разные строки с одинаковыми "
                                + "выходными значениями остаются разными в результате.",
                        "Читайте источник один раз с условием OR. Сохраните все повторы.", rel);
                case "set-union" -> matched(edit.kind(), "Повторное чтение в UNION", "UNION → WHERE",
                        "Обе ветви читают одни и те же строки и выводят одинаковые поля.",
                        "Объедините фильтры через OR. Если ключ не доказан, оставьте устранение дублей.", rel);
                case "group-primary-key" -> matched(edit.kind(), "Избыточные поля GROUP BY", "GROUP BY (первичный ключ, …)",
                        "Полный первичный ключ однозначно определяет остальные столбцы этой таблицы.",
                        "Оставьте в группировке только первичный ключ.", scope);
                case "unused-cte" -> matched(edit.kind(), "Неиспользуемый CTE", "WITH → SELECT",
                        "На часть выражений WITH нет ссылок. Они содержат только запросы чтения.",
                        "Удалите невостребованные определения, чтобы упростить запрос.", rel);
                case "self-filter" -> matched(edit.kind(), "Повторная проверка значения в той же таблице",
                        "IN → условие по тому же полю",
                        "Проверка зависит только от сравниваемого поля. Строка с подходящим значением сама "
                                + "подтверждает наличие, а значение NULL не даёт истинного совпадения.",
                        "Оставьте условие на внешнем поле, сохранив исключение NULL.", rel);
                case "narrow-shared-cte" -> matched(edit.kind(), "Лишние столбцы общего CTE",
                        "CTE → несколько потребителей", edit.proof()
                                + " План по полям, нужным всем потребителям, остался прежним.",
                        "Сузьте проекцию. При материализации ширина промежуточной строки влияет на объём записи.", rel);
                case "shared-membership" -> matched(edit.kind(), "Повторная выборка одного набора ключей",
                        "IN → общий CTE", "Несколько частей WITH независимо читают один столбец одной таблицы "
                                + "с одинаковым условием. Внешних ссылок внутри выборки нет.",
                        "Вынесите общий набор ключей в CTE. Проверьте стоимость материализации и повторных чтений.", rel);
                case "projection-join" -> matched(edit.kind(), "Промежуточный список столбцов перед JOIN",
                        "Join → CTE → Project",
                        "Однократно используемый CTE передаёт поля одной таблицы без фильтра и переименования. "
                                + "Привязки имён у потребителя не меняются.",
                        "Соедините таблицы напрямую, сохранив псевдонимы.", scope);
                case "projection-cte" -> matched(edit.kind(), "Передача столбцов через лишний CTE",
                        "WITH → Project → Project",
                        "Соседний CTE только выбирает поля предыдущего определения. Других потребителей у него нет.",
                        "Оставьте одно определение с нужными полями в исходном порядке.", rel);
                case "projection-source" -> matched(edit.kind(), "Промежуточный список столбцов",
                        "FROM (SELECT поля FROM таблица)",
                        "Подзапрос не фильтрует строки и не меняет значения. Внешние имена сохраняют привязку.",
                        "Обратитесь к таблице напрямую, сохранив её псевдоним.", rel);
                case "set-projection" -> matched(edit.kind(), "Лишняя проекция над операцией множеств",
                        "SELECT * → операция над множествами",
                        "Все столбцы передаются без изменений. Остальной логический план вместе с сортировкой совпадает.",
                        "Оставьте сортировку и границы страницы у результата всей операции.", rel);
                case "identity-source" -> matched(edit.kind(), "Лишняя обёртка SELECT *", "FROM (SELECT * FROM …)",
                        "Подзапрос возвращает все строки и столбцы одного источника без изменений.",
                        "Укажите источник напрямую и сохраните его псевдоним.", rel);
                case "duplicate-source-filter" -> matched(edit.kind(), "Повтор фильтра из подзапроса",
                        "Filter → Project → Filter", "Вложенный SELECT * уже исключил все строки, "
                                + "на которых это условие не истинно. Имена привязаны к тем же столбцам.",
                        "Оставьте условие только в подзапросе.", rel);
                case "identity-cte" -> matched(edit.kind(), "Лишние уровни WITH", "SELECT * → CTE",
                        "Последние CTE передают все столбцы и строки без изменений.",
                        "Обратитесь напрямую к исходному CTE.", rel);
                case "scalar-count-join" -> matched(edit.kind(), "Лишний CROSS JOIN со счётчиком", "CROSS JOIN → COUNT(*)",
                        "COUNT(*) без группировки даёт ровно одну строку даже на пустой таблице. "
                                + "Счётчик неотрицателен и не нужен в результате.",
                        "Уберите присоединение счётчика и его вычисление.", rel);
                default -> throw new IllegalArgumentException(edit.kind());
            };
            rules.add(new RuleResult(applied.ruleId(), applied.title(), applied.pattern(), applied.status(),
                    applied.explanation(), applied.recommendation(), applied.matchedNodeIds(), Category.EDIT, null));
            return new Result(before.plan(), before.tree(), List.copyOf(rules), before.properties(),
                    new Optimization(edit.sql() + ";", RelOptUtil.toString(actual), PlanNode.from(actual),
                            checkRules(next.query(), actual, List.of()), List.of(), true), null, null);
        } catch (SqlParseException | ValidationException | RelConversionException failure) {
            var rejected = rejectedEdit(rules, "Calcite", failure.getMessage());
            return new Result(before.plan(), before.tree(), rejected, before.properties(),
                    new Optimization(before.sql(), before.plan(), before.tree(), rejected, before.properties(), false), null, null);
        }
    }

    private record Edit(String sql, List<Multiplicity.Proof> proofs) {
        List<RuleResult> findings(List<RuleResult> rules, Multiplicity.Proof proof) {
            if (proof == null) {
                return rules;
            }
            var combined = new ArrayList<>(rules);
            for (var finding : proof.findings()) {
                if (!finding.ruleId().equals("key-dedup") || rules.stream().noneMatch(r ->
                        r.ruleId().equals("redundant-distinct")
                                && r.matchedNodeIds().getFirst().equals(finding.matchedNodeIds().getFirst()))) {
                    combined.add(finding);
                }
            }
            return List.copyOf(combined);
        }
    }

    private static Edit propose(PostgresPlanner.Parsed input, SqlNode validated, RelNode rel, Optimization current,
                                PropertyAnalysis.Site site) throws SqlParseException {
        SqlNode query = input.query();
        // Try the independent outer edit before changing any nested query.
        if (SqlRewrite.applyProperties(query, rel, current.properties())
                || SqlRewrite.apply(query, validated, rel, current.rules())) {
            return new Edit(SqlRewrite.renderEdit(input.sql(), query, site), List.of());
        }
        var proof = Multiplicity.analyze(rel, Set.of(), site);
        if (site != null || proof.findings().isEmpty()
                && !(query instanceof SqlSelect root && (isBaseTable(root.getFrom()) || root.getFrom() instanceof SqlJoin))) {
            Set<Integer> unique = new HashSet<>();
            for (var rule : current.rules()) {
                if (rule.ruleId().equals("redundant-distinct") && rule.status() == Status.FOUND) {
                    unique.add(rule.matchedNodeIds().getFirst());
                }
            }
            for (var property : current.properties()) {
                if (property.kind().equals("distinct") && property.status() == PropertyAnalysis.Status.PROVED) {
                    unique.add(property.nodeId());
                }
            }
            if (site != null && proof.findings().stream().noneMatch(r -> r.ruleId().equals("context-merge"))) {
                var options = Multiplicity.singleRemoval(rel, unique, proof, site);
                if (!options.isEmpty()) {
                    return new Edit(site.edited(), options);
                }
            }
            if (proof.findings().isEmpty() && !unique.isEmpty()) {
                proof = Multiplicity.analyze(rel, unique, site);
            }
        }
        if (proof.findings().isEmpty()) {
            return null;
        }
        var proposal = proof.findings().size() == 1 && proof.findings().getFirst().ruleId().equals("key-dedup")
                ? SqlRewrite.proposeKeyRemoval(query) : SqlRewrite.proposeDedup(query);
        if (proposal == null || proposal.edits() != proof.findings().size()) {
            return null;
        }
        if (proof.findings().stream().anyMatch(rule -> rule.ruleId().equals("context-merge"))) {
            query = proposal.mergeBranches(query);
        }
        return new Edit(proposal.render(input.sql(), query), List.of(proof));
    }

    private static List<RuleResult> rejectedEdit(List<RuleResult> rules, String parser, String reason) {
        var result = new ArrayList<>(rules);
        result.add(new RuleResult("rewrite-validation", "Проверка исправления", "", Status.UNSUPPORTED,
                "Правка отклонена при проверке " + parser + ". " + reason, "", List.of()));
        return List.copyOf(result);
    }

    private static List<RuleResult> checkRules(SqlNode original, RelNode rel, List<PropertyAnalysis.Result> properties) {
        List<RuleResult> rules = new ArrayList<>();
        RuleResult join = distinctJoin(original, rel);
        inspect(rel, rules, true);
        explainFoldedNull(original, rel, rules);
        if (join.status() == Status.FOUND) {
            int aggregate = join.matchedNodeIds().getFirst();
            // A proof about this projection takes precedence over a possible fan-out.
            if (rules.stream().anyMatch(r -> r.ruleId().equals("redundant-distinct")
                    && r.matchedNodeIds().getFirst() == aggregate)
                    || properties.stream().anyMatch(p -> p.nodeId() == aggregate
                    && p.kind().equals("distinct") && p.status() == PropertyAnalysis.Status.PROVED)) {
                join = new RuleResult(Status.NOT_FOUND, "До DISTINCT строки уже уникальны.", "");
            }
        }
        rules.addFirst(join);
        inspectCartesianProduct(rel, rules);
        return List.copyOf(rules);
    }

    private static RuleResult distinctJoin(SqlNode original, RelNode rel) {
        if (original instanceof SqlOrderBy orderBy) {
            original = orderBy.query;
        }
        if (!(original instanceof SqlSelect select)) {
            return new RuleResult(Status.UNSUPPORTED,
                    "Поддерживается один SELECT без CTE и операций над множествами.", "");
        }
        if (select.getGroup() != null || select.getHaving() != null
                || !select.getWindowList().isEmpty()) {
            return new RuleResult(Status.UNSUPPORTED,
                    "GROUP BY, HAVING и окна пока не поддерживаются.", "");
        }
        if (!select.isDistinct()) {
            return new RuleResult(Status.NOT_FOUND, "", "");
        }
        if (!(select.getFrom() instanceof SqlJoin sqlJoin)
                || sqlJoin.isNatural()
                || sqlJoin.getConditionType() != JoinConditionType.ON
                || !isBaseTable(sqlJoin.getLeft()) || !isBaseTable(sqlJoin.getRight())) {
            return new RuleResult(Status.UNSUPPORTED,
                    "Для этого правила нужен один INNER JOIN базовых таблиц с условием ON.", "");
        }
        Sort pagination = null;
        while (rel instanceof Project || rel instanceof Sort) {
            if (rel instanceof Sort sort && (sort.fetch != null || sort.offset != null)) {
                pagination = sort;
            }
            rel = rel.getInput(0);
        }
        if (!(rel instanceof Aggregate aggregate)
                || !aggregate.getAggCallList().isEmpty()
                || !(aggregate.getInput() instanceof Project project)) {
            return new RuleResult(Status.UNSUPPORTED,
                    "План не соответствует DISTINCT над простой проекцией.", "");
        }
        RelNode input = project.getInput();
        if (input instanceof Filter filter) {
            if (!deterministicScalar(filter.getCondition())) {
                return new RuleResult(Status.UNSUPPORTED,
                        "Условия с окнами, подзапросами и недетерминированными функциями не переносятся.", "");
            }
            input = filter.getInput();
        }
        if (!(input instanceof Join join)
                || join.getJoinType() != JoinRelType.INNER
                || !(join.getLeft() instanceof TableScan left)
                || !(join.getRight() instanceof TableScan right)
                || left.getTable().getQualifiedName().equals(right.getTable().getQualifiedName())) {
            return new RuleResult(Status.UNSUPPORTED,
                    "Нужен один INNER JOIN двух разных базовых таблиц.", "");
        }
        int leftWidth = left.getRowType().getFieldCount();
        if (!deterministicScalar(join.getCondition())
                || !RelOptUtil.InputFinder.bits(join.getCondition()).intersects(ImmutableBitSet.range(leftWidth))
                || !RelOptUtil.InputFinder.bits(join.getCondition()).intersects(
                        ImmutableBitSet.range(leftWidth, join.getRowType().getFieldCount()))) {
            return new RuleResult(Status.UNSUPPORTED,
                    "Нужно детерминированное условие ON, связывающее обе стороны соединения.", "");
        }
        ImmutableBitSet.Builder rightJoinColumns = ImmutableBitSet.builder();
        List<RexNode> conditions = new ArrayList<>(RelOptUtil.conjunctions(join.getCondition()));
        // An INNER JOIN and its direct filter restrict the same pair of rows.
        if (project.getInput() instanceof Filter filter) {
            conditions.addAll(RelOptUtil.conjunctions(filter.getCondition()));
        }
        for (RexNode condition : conditions) {
            if (condition instanceof RexCall call && call.getKind() == SqlKind.EQUALS
                    && call.operands.get(0) instanceof RexInputRef first
                    && call.operands.get(1) instanceof RexInputRef second
                    && (first.getIndex() < leftWidth) != (second.getIndex() < leftWidth)) {
                rightJoinColumns.set(Math.max(first.getIndex(), second.getIndex()) - leftWidth);
            }
        }
        ImmutableBitSet.Builder projectedColumns = ImmutableBitSet.builder();
        for (RexNode column : project.getProjects()) {
            if (!deterministicScalar(column)
                    || !ImmutableBitSet.range(leftWidth).contains(RelOptUtil.InputFinder.bits(column))) {
                return new RuleResult(Status.UNSUPPORTED,
                        "В SELECT допускаются детерминированные выражения только от левой таблицы.", "");
            }
            if (column instanceof RexInputRef ref) {
                projectedColumns.set(ref.getIndex());
            }
        }
        ImmutableBitSet columns = projectedColumns.build();
        if (!Multiplicity.safeToShortCircuit(project.getInput())) {
            return new RuleResult(Status.UNSUPPORTED,
                    "EXISTS может остановиться на первом совпадении и скрыть ошибку в условии JOIN или WHERE.", "");
        }
        if (pagination != null) {
            if (!Multiplicity.safeProjection(project)) {
                return new RuleResult(Status.UNSUPPORTED,
                        "При LIMIT или OFFSET нельзя исключить изменение числа вычислений выражения с ошибкой.", "");
            }
            if (pagination.getInput() != aggregate) {
                return new RuleResult(Status.UNSUPPORTED,
                        "Для LIMIT/OFFSET нужен ORDER BY непосредственно над результатом DISTINCT.", "");
            }
            if (!OrderAnalysis.determinesPage(pagination)) {
                return new RuleResult(Status.UNSUPPORTED,
                        "Для LIMIT/OFFSET нужен ORDER BY, однозначно определяющий порядок результата.", "");
            }
        }
        if (right.getTable().isKey(rightJoinColumns.build())) {
            return new RuleResult(Status.NOT_FOUND,
                    "Условия соединения и отбора определяют ключ правой таблицы. Для каждой левой строки подходит не более одной правой.", "");
        }
        List<Integer> matchedNodeIds = project.getInput() instanceof Filter filter
                ? List.of(aggregate.getId(), project.getId(), filter.getId(), join.getId())
                : List.of(aggregate.getId(), project.getId(), join.getId());
        if (!left.getTable().isKey(columns)) {
            return new RuleResult("distinct-join-keep-distinct", "JOIN с сохранением DISTINCT",
                    "Aggregate → Project → [Filter] → Join", Status.FOUND,
                    "JOIN используется для проверки существования строк. В проекции нет ключа: "
                            + "разные строки левой таблицы могут дать одинаковый результат.",
                    "Замените JOIN на EXISTS. Сохраните DISTINCT, чтобы не изменить число дублей.",
                    matchedNodeIds);
        }
        return new RuleResult("distinct-join", "DISTINCT после JOIN",
                "Aggregate → Project → [Filter] → Join", Status.FOUND,
                "INNER JOIN может размножать строки левой таблицы, а DISTINCT удаляет копии. "
                        + "В результате есть её ключ, колонки правой таблицы не выводятся.",
                "Рассмотрите WHERE EXISTS с сохранением всех условий ON и WHERE.",
                matchedNodeIds);
    }

    private static void inspect(RelNode node, List<RuleResult> rules, boolean safePath) {
        if (node instanceof Aggregate aggregate
                && aggregate.getGroupType() == Aggregate.Group.SIMPLE
                && aggregate.getGroupCount() > 0
                && aggregate.getAggCallList().isEmpty()
                && Multiplicity.safeProjection(aggregate.getInput())
                && aggregate.getGroupSet().equals(ImmutableBitSet.range(aggregate.getInput().getRowType().getFieldCount()))) {
            String reason = Boolean.TRUE.equals(node.getCluster().getMetadataQuery()
                    .areColumnsUnique(aggregate.getInput(), aggregate.getGroupSet()))
                    ? "Вход уже уникален по выводимым колонкам. Повторное устранение дубликатов ничего не меняет."
                    : aggregate.getInput() instanceof Project project ? Multiplicity.projectedKey(project) : null;
            if (reason != null && !safePath) {
                rules.add(new RuleResult("partial-predicate", "Порядок вычисления условий", "Filter → Aggregate",
                        Status.UNSUPPORTED, "Уникальность подтверждена, но удаление DISTINCT или GROUP BY может "
                                + "изменить набор строк, на которых вычисляется условие, и скрыть ошибку.",
                        "", List.of(aggregate.getId())));
            } else if (reason != null) {
                rules.add(matched("redundant-distinct", "Избыточный DISTINCT / GROUP BY", "Aggregate → уникальный вход",
                        reason, "Удалите избыточный DISTINCT или GROUP BY без агрегатных функций.", aggregate, aggregate.getInput()));
            }
        }
        if (node instanceof Filter filter) {
            for (var term : RelOptUtil.conjunctions(filter.getCondition())) {
                String name = Multiplicity.selfMembership(filter, term);
                if (name != null) {
                    rules.add(new RuleResult("self-membership", "Подзапрос возвращает внешнее поле", "IN → CorrelVariable",
                            Status.FOUND, "Обе стороны IN ссылаются на одно поле внешней строки «" + name + "». "
                            + "Если подзапрос вернул строки, обычное равенство даёт совпадение для любого значения "
                            + "кроме NULL. Для NULL в этом случае и IN, и NOT IN дают UNKNOWN.",
                            "Проверьте, какое поле внутренней таблицы нужно вывести. Если важна только непустота, "
                            + "рассмотрите EXISTS с учётом NULL.",
                            List.of(filter.getId()), Category.RISK, null));
                }
            }
            if (filter.getCondition().isAlwaysFalse()) {
                rules.add(matched("false-filter", "Всегда ложный фильтр", "Filter(false)",
                        "Условие фильтра всегда ложно: через этот узел не проходит ни одной строки.",
                        "Проверьте условие WHERE. Если пустой результат нужен намеренно, исправление не требуется.", filter));
            }
            if (filter.getInput() instanceof Aggregate aggregate
                    && aggregate.getGroupType() == Aggregate.Group.SIMPLE
                    && aggregate.getGroupCount() > 0
                    && deterministicScalar(filter.getCondition())) {
                boolean movable = RelOptUtil.conjunctions(filter.getCondition()).stream().anyMatch(predicate -> {
                    ImmutableBitSet columns = RelOptUtil.InputFinder.bits(predicate);
                    return !columns.isEmpty() && ImmutableBitSet.range(aggregate.getGroupCount()).contains(columns);
                });
                if (movable) {
                    rules.add(matched("group-filter", "Фильтр после группировки", "Filter → Aggregate",
                            "Часть HAVING зависит только от ключей группировки и может отсеивать строки до агрегации.",
                            "Перенесите условия по ключам в WHERE, сохранив условия по агрегатам в HAVING.", filter, aggregate));
                }
            }
            if (filter.getInput() instanceof Join join && join.getJoinType() == JoinRelType.LEFT
                    && deterministicScalar(filter.getCondition())
                    && Multiplicity.safeToShortCircuit(filter)
                    && Strong.isNotTrue(filter.getCondition(), ImmutableBitSet.range(
                            join.getLeft().getRowType().getFieldCount(), join.getRowType().getFieldCount()))) {
                rules.add(matched("left-join-filter", "Фильтр после LEFT JOIN", "Filter → Left Join",
                        "Фильтр отбрасывает строки без совпадения справа. LEFT JOIN здесь ведёт себя как INNER JOIN.",
                        "Используйте INNER JOIN, сохранив фильтр в WHERE.", filter, join));
            }
        }
        List<RexNode> expressions = switch (node) {
            case Filter filter -> List.of(filter.getCondition());
            case Project project -> project.getProjects();
            case Join join -> List.of(join.getCondition());
            default -> List.of();
        };
        if (expressions.stream().anyMatch(Analyzer::containsNullComparison)) {
            rules.add(nullComparison(node));
        }
        boolean safeInput = safePath && Multiplicity.canChangeInput(node);
        for (RelNode input : node.getInputs()) {
            inspect(input, rules, safeInput);
        }
    }

    private static void inspectCartesianProduct(RelNode node, List<RuleResult> rules) {
        List<RexNode> predicates = new ArrayList<>();
        while (!(node instanceof Join)) {
            if (node instanceof Project project) {
                predicates = new ArrayList<>(RelOptUtil.pushPastProject(predicates, project));
            } else if (node instanceof Filter filter) {
                predicates.addAll(RelOptUtil.conjunctions(filter.getCondition()));
            } else if (!(node instanceof Sort || node instanceof Aggregate && predicates.isEmpty())) {
                return;
            }
            node = node.getInput(0);
        }
        var groups = new ArrayList<ImmutableBitSet>();
        if (!joinComponents(node, 0, groups) || RexUtil.SubQueryFinder.find(predicates) != null) {
            return;
        }
        for (RexNode predicate : predicates) {
            if (predicate.isAlwaysFalse()) {
                return;
            }
            link(groups, RelOptUtil.InputFinder.bits(predicate));
        }
        if (groups.size() > 1) {
            rules.add(matched("cartesian-product", "Декартово произведение", "Join → TableScan × TableScan",
                    "Условия ON и WHERE оставляют независимые группы таблиц (" + groups.size()
                            + "). Строки разных групп образуют все сочетания.",
                    "Проверьте, все ли группы должны соединяться без ограничения.", node, node.getInput(0), node.getInput(1)));
        }
    }

    private static boolean joinComponents(RelNode input, int offset, List<ImmutableBitSet> groups) {
        if (input instanceof TableScan scan) {
            groups.add(ImmutableBitSet.range(offset, offset + scan.getRowType().getFieldCount()));
            return true;
        }
        if (!(input instanceof Join join) || join.getJoinType() != JoinRelType.INNER
                || join.getCondition().isAlwaysFalse() || RexUtil.SubQueryFinder.containsSubQuery(join)
                || !joinComponents(join.getLeft(), offset, groups)
                || !joinComponents(join.getRight(), offset + join.getLeft().getRowType().getFieldCount(), groups)) {
            return false;
        }
        for (RexNode term : RelOptUtil.conjunctions(join.getCondition())) {
            link(groups, RelOptUtil.InputFinder.bits(term).shift(offset));
        }
        return true;
    }

    // Conjuncts are independent. Two separate single-table filters do not link their tables.
    private static void link(List<ImmutableBitSet> groups, ImmutableBitSet columns) {
        var merged = ImmutableBitSet.of();
        for (var it = groups.iterator(); it.hasNext();) {
            var group = it.next();
            if (columns.intersects(group)) {
                merged = merged.union(group);
                it.remove();
            }
        }
        if (!merged.isEmpty()) {
            groups.add(merged);
        }
    }

    private static boolean comparesNull(SqlNode node) {
        return node != null && SqlUtil.containsCall(node, call -> (call.getKind() == SqlKind.EQUALS
                || call.getKind() == SqlKind.NOT_EQUALS) && call.getOperandList().stream()
                .anyMatch(arg -> SqlUtil.isNullLiteral(arg, true)));
    }

    private static void explainFoldedNull(SqlNode query, RelNode rel, List<RuleResult> rules) {
        // WHERE and ON can already be folded to FALSE before the plan arrives.
        // Attribute a folded WHERE to its own Filter instead of reporting it twice.
        if (rules.stream().anyMatch(r -> r.ruleId().equals("null-comparison")) || !comparesNull(query)) {
            return;
        }
        SqlNode body = query instanceof SqlOrderBy order ? order.query : query;
        if (body instanceof SqlSelect select && comparesNull(select.getWhere())) {
            while (rel instanceof Project || rel instanceof Sort || rel instanceof Aggregate) {
                rel = rel.getInput(0);
            }
            if (rel instanceof Filter filter && filter.getCondition().isAlwaysFalse()) {
                for (int i = 0; i < rules.size(); i++) {
                    var finding = rules.get(i);
                    if (finding.ruleId().equals("false-filter") && finding.matchedNodeIds().contains(filter.getId())) {
                        rules.set(i, matched("false-filter", "Фильтр не пропускает строки", "WHERE → Filter(false)",
                                "В WHERE есть обычное сравнение с NULL. Оно даёт UNKNOWN, тогда как для отбора нужен TRUE.",
                                "Для проверки отсутствующего значения используйте IS NULL или IS NOT NULL.", filter));
                        return;
                    }
                }
            }
        }
        rules.add(nullComparison(rel));
    }

    private static RuleResult nullComparison(RelNode node) {
        return matched("null-comparison", "Сравнение с NULL", "Выражение = NULL или <> NULL",
                "Обычное сравнение с NULL возвращает UNKNOWN. В WHERE или ON проходит только TRUE.",
                "Если нужна проверка отсутствующего значения, используйте IS NULL или IS NOT NULL.", node);
    }

    private static boolean containsNullComparison(RexNode node) {
        if (!(node instanceof RexCall call)) {
            return false;
        }
        if (List.of(SqlKind.EQUALS, SqlKind.NOT_EQUALS).contains(call.getKind())
                && call.operands.stream().anyMatch(operand -> RexUtil.isNullLiteral(operand, true))) {
            return true;
        }
        return List.of(SqlKind.AND, SqlKind.OR, SqlKind.NOT).contains(call.getKind())
                && call.operands.stream().anyMatch(Analyzer::containsNullComparison);
    }

    private static RuleResult matched(String ruleId, String title, String pattern,
                                      String explanation, String recommendation, RelNode... nodes) {
        return new RuleResult(ruleId, title, pattern, Status.FOUND, explanation, recommendation,
                java.util.Arrays.stream(nodes).map(RelNode::getId).toList());
    }

    static boolean isBaseTable(SqlNode node) {
        if (node instanceof SqlCall call && call.getKind() == SqlKind.AS) {
            node = call.operand(0);
        }
        return node instanceof SqlIdentifier;
    }

    static boolean deterministicScalar(RexNode expression) {
        return RexUtil.isDeterministic(expression)
                && RexUtil.SubQueryFinder.find(expression) == null
                && !RexOver.containsOver(expression);
    }
}
