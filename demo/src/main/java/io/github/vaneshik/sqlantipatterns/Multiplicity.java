package io.github.vaneshik.sqlantipatterns;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.apache.calcite.plan.RelOptUtil;
import org.apache.calcite.rel.RelNode;
import org.apache.calcite.rel.core.Aggregate;
import org.apache.calcite.rel.core.Filter;
import org.apache.calcite.rel.core.Join;
import org.apache.calcite.rel.core.JoinRelType;
import org.apache.calcite.rel.core.Project;
import org.apache.calcite.rel.core.SetOp;
import org.apache.calcite.rel.core.Sort;
import org.apache.calcite.rel.core.TableScan;
import org.apache.calcite.rel.core.Union;
import org.apache.calcite.rel.core.Values;
import org.apache.calcite.rex.RexCall;
import org.apache.calcite.rex.RexCorrelVariable;
import org.apache.calcite.rex.RexFieldAccess;
import org.apache.calcite.rex.RexInputRef;
import org.apache.calcite.rex.RexLiteral;
import org.apache.calcite.rex.RexNode;
import org.apache.calcite.rex.RexOver;
import org.apache.calcite.rex.RexShuttle;
import org.apache.calcite.rex.RexSubQuery;
import org.apache.calcite.rex.RexUtil;
import org.apache.calcite.sql.SqlKind;
import org.apache.calcite.sql.fun.SqlStdOperatorTable;
import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.util.ImmutableBitSet;

/** Derive the exact plan permitted by duplicate-insensitive consumers, including Rex edges. */
final class Multiplicity {
    private final List<Analyzer.RuleResult> findings = new ArrayList<>();
    private final Set<Integer> unique;
    private final Integer target;
    private final PropertyAnalysis.Site site;
    private boolean pure = true;

    private Multiplicity(Set<Integer> unique, Integer target, PropertyAnalysis.Site site) {
        this.unique = unique;
        this.target = target;
        this.site = site;
    }

    record Proof(RelNode expected, List<Analyzer.RuleResult> findings) {
        boolean matches(RelNode actual) {
            return expected.getRowType().equals(actual.getRowType()) && expected.deepEquals(actual);
        }
    }

    static Proof analyze(RelNode plan, Set<Integer> unique, PropertyAnalysis.Site site) {
        var analysis = new Multiplicity(unique, null, site);
        RelNode expected = analysis.visit(plan, null, false);
        return new Proof(expected, analysis.pure ? List.copyOf(analysis.findings) : List.of());
    }

    // A SQL block can contain both DISTINCT and GROUP BY, each represented by
    // an Aggregate. Try one node at a time and require the edited plan to match.
    static List<Proof> singleRemoval(RelNode plan, Set<Integer> unique, Proof context, PropertyAnalysis.Site site) {
        var ids = new LinkedHashSet<>(unique);
        for (var finding : context.findings()) {
            ids.add(finding.matchedNodeIds().getFirst());
        }
        List<Proof> proofs = new ArrayList<>();
        for (int id : ids) {
            var analysis = new Multiplicity(unique, id, site);
            RelNode expected = analysis.visit(plan, null, false);
            if (analysis.pure && analysis.findings.size() == 1) {
                proofs.add(new Proof(expected, List.copyOf(analysis.findings)));
            }
        }
        return proofs;
    }

    // A key only rules out duplicates. Removing a blocking Aggregate can let LIMIT
    // skip a failing expression. Checked arithmetic needs a separate solver proof.
    static boolean safeProjection(RelNode input) {
        return !(input instanceof Project project) || project.getProjects().stream().allMatch(Multiplicity::total);
    }

    // LIMIT or EXISTS can stop a scan early. A predicate may also read an
    // expression from a lower projection instead of computing it in the filter.
    static boolean safeToShortCircuit(RelNode node) {
        if (!safeProjection(node) || node instanceof Filter filter && !total(filter.getCondition())
                || node instanceof Join join && !total(join.getCondition())) {
            return false;
        }
        return node.getInputs().stream().allMatch(Multiplicity::safeToShortCircuit);
    }

    static boolean canChangeInput(RelNode node) {
        return (!(node instanceof Filter filter) || total(filter.getCondition()))
                && (!(node instanceof Join) || safeToShortCircuit(node));
    }

    static boolean total(RexNode expression) {
        if (expression instanceof RexInputRef || expression instanceof RexLiteral
                || expression instanceof RexFieldAccess field && field.getReferenceExpr() instanceof RexCorrelVariable) {
            return true;
        }
        if (expression instanceof RexSubQuery sub) {
            return totalSubquery(sub);
        }
        if (expression instanceof RexOver over) {
            return over.getKind() == SqlKind.ROW_NUMBER
                    && over.getWindow().partitionKeys.stream().allMatch(Multiplicity::total)
                    && over.getWindow().orderKeys.stream().allMatch(key -> total(key.getKey()));
        }
        if (!(expression instanceof RexCall call) || !call.getOperator().isDeterministic()) {
            return false;
        }
        boolean supported = switch (call.getKind()) {
            case AND, OR, NOT, IS_NULL, IS_NOT_NULL, IS_TRUE, IS_FALSE, IS_NOT_TRUE, IS_NOT_FALSE,
                    IS_DISTINCT_FROM, IS_NOT_DISTINCT_FROM, EQUALS, NOT_EQUALS, LESS_THAN, LESS_THAN_OR_EQUAL,
                    GREATER_THAN, GREATER_THAN_OR_EQUAL, CASE, COALESCE -> true;
            // Calcite's default precision cannot bound a PostgreSQL NUMERIC.
            case CAST -> validLiteralCast(call) || call.operands.getFirst().getType().getSqlTypeName() != SqlTypeName.DECIMAL
                    && RexUtil.isLosslessCast(call);
            case LIKE -> call.operands.size() == 2 && call.operands.get(1) instanceof RexLiteral pattern
                    && !pattern.isNull() && !RexLiteral.stringValue(pattern).contains("\\");
            case PLUS, MINUS, TIMES -> boundedIntegerOperation(call);
            default -> call.getOperator().getName().equals("UPPER") || call.getOperator().getName().equals("LOWER")
                    || boundedSubstring(call);
        };
        return supported && call.getOperands().stream().allMatch(Multiplicity::total);
    }

    private static boolean validLiteralCast(RexCall cast) {
        if (!(cast.operands.getFirst() instanceof RexLiteral value) || value.isNull()
                || !SqlTypeName.CHAR_TYPES.contains(value.getType().getSqlTypeName())) {
            return false;
        }
        try {
            String text = RexLiteral.stringValue(value);
            var type = cast.getType().getSqlTypeName();
            if (type == SqlTypeName.DATE) {
                return text.length() == 10 && LocalDate.parse(text).getYear() > 0;
            }
            if (!SqlTypeName.INT_TYPES.contains(type) || !text.matches("[+-]?[0-9]{1,19}")) {
                return false;
            }
            long number = Long.parseLong(text);
            return switch (type) {
                case SMALLINT -> number >= Short.MIN_VALUE && number <= Short.MAX_VALUE;
                case INTEGER -> number >= Integer.MIN_VALUE && number <= Integer.MAX_VALUE;
                case BIGINT -> true;
                default -> false;
            };
        } catch (DateTimeParseException | NumberFormatException invalid) {
            return false;
        }
    }

    private static boolean totalSubquery(RexSubQuery sub) {
        if (sub.getKind() == SqlKind.IN) {
            var fields = sub.rel.getRowType().getFieldList();
            if (sub.operands.isEmpty() || sub.operands.size() != fields.size()) {
                return false;
            }
            for (int i = 0; i < fields.size(); i++) {
                RexNode key = sub.operands.get(i);
                var left = key.getType().getSqlTypeName();
                var right = fields.get(i).getType().getSqlTypeName();
                if (!total(key) || !(SqlTypeName.CHAR_TYPES.contains(left) && SqlTypeName.CHAR_TYPES.contains(right)
                        || SqlTypeName.INT_TYPES.contains(left) && SqlTypeName.INT_TYPES.contains(right))) {
                    return false;
                }
            }
        } else if (sub.getKind() == SqlKind.SCALAR_QUERY) {
            // A plain scalar SELECT can raise a cardinality error before
            // the enclosing predicate decides to discard the row.
            if (!(sub.rel instanceof Aggregate aggregate) || aggregate.getGroupCount() != 0
                    || aggregate.getGroupType() != Aggregate.Group.SIMPLE) {
                return false;
            }
        } else if (sub.getKind() != SqlKind.EXISTS) {
            return false;
        }
        return totalInput(sub.rel);
    }

    private static boolean totalInput(RelNode node) {
        if (node instanceof TableScan || node instanceof Values) {
            return true;
        }
        if (node instanceof Aggregate group && group.getGroupType() == Aggregate.Group.SIMPLE) {
            for (var call : group.getAggCallList()) {
                if (call.getAggregation().getKind() == SqlKind.COUNT) {
                    continue;
                }
                // A unique int4 has at most 2^32 non-NULL inputs and
                // even the worst signed sum of that many int4s fits in int8.
                if (call.getAggregation().getKind() != SqlKind.SUM || call.getArgList().size() != 1
                        || !(group.getInput() instanceof TableScan scan)
                        || scan.getRowType().getFieldList().get(call.getArgList().getFirst())
                                .getType().getSqlTypeName() != SqlTypeName.INTEGER
                        || !hasStrictKey(scan, ImmutableBitSet.of(call.getArgList().getFirst()))) {
                    return false;
                }
            }
        } else if (!(node instanceof Project && safeProjection(node)
                || node instanceof Filter filter && total(filter.getCondition()))) {
            return false;
        }
        return totalInput(node.getInput(0));
    }

    private static boolean integerLiteral(RexNode node) {
        return node instanceof RexLiteral literal && !literal.isNull()
                && literal.getType().getSqlTypeName() == SqlTypeName.INTEGER;
    }

    private static boolean boundedIntegerOperation(RexCall call) {
        if (call.operands.size() != 2 || !call.operands.stream().allMatch(Multiplicity::integerLiteral)) {
            return false;
        }
        // The intermediate fits in a Java long even for MIN_VALUE * MIN_VALUE.
        long a = RexLiteral.intValue(call.operands.getFirst());
        long b = RexLiteral.intValue(call.operands.getLast());
        long result = switch (call.getKind()) {
            case PLUS -> a + b;
            case MINUS -> a - b;
            case TIMES -> a * b;
            default -> throw new IllegalArgumentException(call.getKind().name());
        };
        return result >= Integer.MIN_VALUE && result <= Integer.MAX_VALUE;
    }

    private static boolean boundedSubstring(RexCall call) {
        if (!call.getOperator().getName().equals("SUBSTRING") || call.operands.size() != 3
                || !SqlTypeName.CHAR_TYPES.contains(call.operands.getFirst().getType().getSqlTypeName())
                || !integerLiteral(call.operands.get(1)) || !integerLiteral(call.operands.get(2))) {
            return false;
        }
        long start = RexLiteral.intValue(call.operands.get(1));
        long length = RexLiteral.intValue(call.operands.get(2));
        return start > 0 && length >= 0 && start + length <= Integer.MAX_VALUE;
    }

    // Test the bound field, not the spelling. An unqualified reference inside
    // IN can resolve to the outer query when the inner table lacks that column.
    static String selfMembership(Filter filter, RexNode term) {
        if (term instanceof RexCall not && not.getKind() == SqlKind.NOT) {
            term = not.operands.getFirst();
        }
        if (!(term instanceof RexSubQuery sub) || sub.getKind() != SqlKind.IN || sub.operands.size() != 1
                || !(sub.operands.getFirst() instanceof RexInputRef compared)) {
            return null;
        }
        int index = 0;
        RelNode input = sub.rel;
        while (true) {
            if (input instanceof Project project) {
                var expr = project.getProjects().get(index);
                if (expr instanceof RexFieldAccess field && field.getReferenceExpr() instanceof RexCorrelVariable row
                        && filter.getVariablesSet().contains(row.id) && field.getField().getIndex() == compared.getIndex()) {
                    return field.getField().getName();
                }
                if (!(expr instanceof RexInputRef ref)) {
                    return null;
                }
                index = ref.getIndex();
            } else if (input instanceof Aggregate group && group.getGroupType() == Aggregate.Group.SIMPLE
                    && index < group.getGroupCount()) {
                index = group.getGroupSet().nth(index);
            } else if (!(input instanceof Sort) && !(input instanceof Filter)) {
                return null;
            }
            input = input.getInput(0);
        }
    }

    static String projectedKey(Project project) {
        var columns = ImmutableBitSet.builder();
        for (RexNode expression : project.getProjects()) {
            if (expression instanceof RexInputRef ref) {
                columns.set(ref.getIndex());
            } else if (!(expression instanceof RexOver over && over.getKind() == SqlKind.ROW_NUMBER)) {
                return null;
            }
        }
        var visible = columns.build();
        if (project.getInput() instanceof Filter filter && filter.getInput() instanceof TableScan scan) {
            for (var term : RelOptUtil.conjunctions(filter.getCondition())) {
                if (term instanceof RexSubQuery membership && membership.getKind() == SqlKind.IN
                        && membership.rel instanceof Aggregate grouped
                        && grouped.getGroupType() == Aggregate.Group.SIMPLE
                        && grouped.getGroupCount() > 0 && !grouped.getAggCallList().isEmpty()
                        && RelOptUtil.getVariablesUsed(grouped).isEmpty()
                        && determinesKey(scan, visible, membership, grouped)) {
                    return "Для каждого видимого ключа группировки подзапрос IN даёт не более одной строки. "
                            + "Её значения вместе с полями результата определяют ключ исходной таблицы.";
                }
            }
        }
        if (project.getInput() instanceof Join join && join.getJoinType() == JoinRelType.FULL
                && join.getLeft() instanceof TableScan left && join.getRight() instanceof TableScan right) {
            int width = left.getRowType().getFieldCount();
            var before = ImmutableBitSet.range(width);
            if (hasStrictKey(left, visible.intersect(before))
                    && hasStrictKey(right, visible.except(before).shift(-width))) {
                return "В результате есть ключи обоих входов FULL JOIN. Они различают пары и строки без совпадения.";
            }
        }
        if (project.getInput() instanceof Aggregate grouped && grouped.getGroupSets().size() > 1
                && grouped.getGroupSets().stream().distinct().count() == grouped.getGroupSets().size()
                && visible.contains(ImmutableBitSet.range(grouped.getGroupCount()))) {
            for (int i = 0; i < grouped.getAggCallList().size(); i++) {
                var call = grouped.getAggCallList().get(i);
                if (visible.get(grouped.getGroupCount() + i) && call.getAggregation().getKind() == SqlKind.GROUPING
                        && call.getArgList().size() <= 31 && ImmutableBitSet.of(call.getArgList()).equals(grouped.getGroupSet())) {
                    return "Все ключи группировки сохранены, а GROUPING различает наборы ключей даже при NULL.";
                }
            }
        }
        if (project.getInput() instanceof TableScan scan) {
            for (RexNode expression : project.getProjects()) {
                if (expression instanceof RexOver over && over.getKind() == SqlKind.ROW_NUMBER
                        && project.getProjects().containsAll(over.getWindow().partitionKeys)) {
                    var order = ImmutableBitSet.builder();
                    for (var field : over.getWindow().orderKeys) {
                        if (field.getKey() instanceof RexInputRef ref) {
                            order.set(ref.getIndex());
                        }
                    }
                    if (hasStrictKey(scan, order.build())) {
                        return "ROW_NUMBER уникален внутри раздела, и в результате есть все поля PARTITION BY.";
                    }
                }
            }
        }
        return null;
    }

    // A positive row-IN fixes the remaining key fields only when all grouping
    // fields of the same, uncorrelated right-hand relation are already known.
    private static boolean determinesKey(TableScan scan, ImmutableBitSet visible,
                                         RexSubQuery membership, Aggregate grouped) {
        RelNode input = grouped.getInput();
        if (input instanceof Project project && project.getProjects().stream().allMatch(RexInputRef.class::isInstance)) {
            input = project.getInput();
        }
        if (input instanceof Filter filter && simplePredicate(filter.getCondition())) {
            input = filter.getInput();
        }
        if (!(input instanceof TableScan source)
                || source.getTable().unwrap(PostgresSchema.StableScan.class) == null
                || grouped.getAggCallList().stream().anyMatch(a -> switch (a.getAggregation().getKind()) {
                    case MIN, MAX, COUNT -> false;
                    default -> true;
                })) {
            return false;
        }
        var determined = visible.rebuild();
        for (int i = 0; i < membership.operands.size(); i++) {
            if (!(membership.operands.get(i) instanceof RexInputRef ref)
                    || i < grouped.getGroupCount() && !visible.get(ref.getIndex())) {
                return false;
            }
            var type = ref.getType().getSqlTypeName();
            if (type != grouped.getRowType().getFieldList().get(i).getType().getSqlTypeName()) {
                return false;
            }
            switch (type) {
                case SMALLINT, INTEGER, BIGINT, BOOLEAN, DATE -> determined.set(ref.getIndex());
                default -> { return false; }
            }
        }
        return hasStrictKey(scan, determined.build());
    }

    static boolean hasStrictKey(TableScan scan, ImmutableBitSet visible) {
        var nonNull = ImmutableBitSet.builder();
        for (int index : visible) {
            if (!scan.getRowType().getFieldList().get(index).getType().isNullable()) {
                nonNull.set(index);
            }
        }
        return scan.getTable().isKey(nonNull.build());
    }

    // A null observer requires exact multiplicities. Revisit shared inputs per occurrence.
    private RelNode visit(RelNode node, String observer, boolean countOnly) {
        String demand = null;
        if (node instanceof Aggregate aggregate) {
            if (aggregate.getAggCallList().isEmpty()) {
                demand = "DISTINCT или GROUP BY";
            } else if (aggregate.getAggCallList().stream().allMatch(call -> switch (call.getAggregation().getKind()) {
                case MIN, MAX, GROUPING -> true;
                case COUNT -> call.isDistinct();
                default -> false;
            })) {
                demand = "агрегация без зависимости от числа повторов";
            }
        } else if (node instanceof SetOp set) {
            // min(a,b) > 0 depends only on support. max(a-b,0) > 0 needs both counts.
            demand = !set.all ? set.kind.name() : set.kind == SqlKind.EXCEPT ? null : observer;
        } else if (node instanceof Filter || node instanceof Project || node instanceof Join
                || node instanceof Sort sort && sort.fetch == null && sort.offset == null) {
            demand = observer;
        }
        boolean plainCounts = node instanceof Aggregate count && count.getGroupType() == Aggregate.Group.SIMPLE
                && !count.getAggCallList().isEmpty()
                && count.getAggCallList().stream().allMatch(call -> call.getAggregation().getKind() == SqlKind.COUNT
                    && call.getArgList().isEmpty() && !call.hasFilter() && !call.hasCollation());
        boolean countsRows = plainCounts && ((Aggregate) node).getGroupCount() == 0;
        boolean countsClasses = countOnly && node instanceof SetOp set && !set.all && sameEquality(set);
        List<RelNode> inputs = new ArrayList<>();
        for (RelNode input : node.getInputs()) {
            inputs.add(visit(input, demand, countsRows || countsClasses));
        }
        // Removing a blocking input can change which rows reach a failing
        // predicate. Even without LIMIT, the other side of a join can be empty.
        if (!inputs.equals(node.getInputs()) && !canChangeInput(node)) {
            pure = false;
        }
        if ((target == null || target == node.getId()) && node instanceof Aggregate aggregate
                && aggregate.getGroupType() == Aggregate.Group.SIMPLE
                && aggregate.getAggCallList().isEmpty() && aggregate.getGroupCount() > 0
                && aggregate.getGroupSet().equals(ImmutableBitSet.range(aggregate.getInput().getRowType().getFieldCount()))) {
            if (observer != null && safeProjection(aggregate.getInput()) && (exactValues(node) || countOnly)) {
                record(node, countOnly ? observer + " → COUNT(*)" : observer, "DISTINCT", "Удалите внутренний DISTINCT.");
                return inputs.getFirst();
            }
            // A key certified for the original input need not survive another edit underneath it.
            boolean singleton = aggregate.getInput() instanceof Aggregate global
                    && global.getGroupType() == Aggregate.Group.SIMPLE && global.getGroupCount() == 0;
            if ((singleton || unique.contains(node.getId())) && inputs.getFirst() == aggregate.getInput()) {
                findings.add(new Analyzer.RuleResult("key-dedup", "Уникальный вход DISTINCT",
                        "Aggregate → уникальный вход", Analyzer.Status.FOUND,
                        singleton ? "Агрегация без GROUP BY возвращает одну строку даже при пустом входе."
                                : "Вход уже содержит уникальные строки. Кратность сохранится у всех потребителей.",
                        "Удалите DISTINCT.", List.of(node.getId())));
                return inputs.getFirst();
            }
        }
        if (target == null && observer != null && exactValues(node)) {
            if (node instanceof Union union && !union.all) {
                if (inputs.size() == 2 && inputs.getFirst() instanceof Project left
                        && inputs.getLast() instanceof Project right && left.getProjects().equals(right.getProjects())
                        && left.getProjects().stream().allMatch(RexInputRef.class::isInstance)
                        && left.getInput() instanceof Filter a && right.getInput() instanceof Filter b
                        && a.getInput() instanceof TableScan scan
                        && scan.getTable().unwrap(PostgresSchema.StableScan.class) != null
                        && scan.deepEquals(b.getInput())
                        && simplePredicate(a.getCondition()) && simplePredicate(b.getCondition())) {
                    // The SQL parser flattens OR and keeps repeated operands when simplification is disabled.
                    var either = node.getCluster().getRexBuilder().makeCall(SqlStdOperatorTable.OR,
                            RexUtil.flatten(List.of(a.getCondition(), b.getCondition()), SqlStdOperatorTable.OR));
                    findings.add(new Analyzer.RuleResult("context-merge", "Две выборки из одной таблицы",
                            "UNION → " + observer, Analyzer.Status.FOUND,
                            "Обе ветви возвращают одни и те же столбцы. Для " + observer
                                    + " достаточно, чтобы строка прошла хотя бы один фильтр. Пересечение допустимо.",
                            "Замените UNION одним SELECT с условием OR.", List.of(node.getId())));
                    return left.copy(left.getTraitSet(), List.of(a.copy(a.getTraitSet(), a.getInput(), either)));
                }
                record(node, observer, "UNION", "Можно заменить UNION на UNION ALL. Сравните планы выполнения.");
                return union.copy(node.getTraitSet(), inputs, true);
            }
        }
        // After a proved edit, Calcite prunes unused input columns under COUNT(*)
        // and COUNT(non-null). Grouped counts still need their entire key.
        if (plainCounts && inputs.getFirst() != node.getInput(0) && inputs.getFirst() instanceof Project project
                && project.getProjects().stream().allMatch(RexInputRef.class::isInstance)) {
            var count = (Aggregate) node;
            int width = count.getGroupCount();
            if (width == 0) {
                inputs.set(0, project.getInput());
            } else if (width < project.getProjects().size() && count.getGroupSet().equals(ImmutableBitSet.range(width))) {
                var heading = node.getCluster().getTypeFactory().builder()
                        .addAll(project.getRowType().getFieldList().subList(0, width)).build();
                inputs.set(0, project.copy(project.getTraitSet(), project.getInput(),
                        project.getProjects().subList(0, width), heading));
            }
        }
        RelNode result = inputs.equals(node.getInputs()) ? node : node.copy(node.getTraitSet(), inputs);
        // After trimming a key, Calcite can push a pure rename through the
        // grouped count. Only fold it if the resulting heading is identical.
        if (node instanceof Project rename && rename.getInput() instanceof Aggregate previous
                && inputs.getFirst() instanceof Aggregate group && group.getGroupType() == Aggregate.Group.SIMPLE
                && previous.getInput().getRowType().getFieldCount() > group.getInput().getRowType().getFieldCount()
                && group.getInput() instanceof Project keys && group.getGroupCount() == keys.getProjects().size()
                && group.getGroupCount() > 0 && RexUtil.isIdentity(rename.getProjects(), group.getRowType())) {
            var heading = node.getCluster().getTypeFactory().builder().addAll(
                    rename.getRowType().getFieldList().subList(0, group.getGroupCount())).build();
            var renamed = keys.copy(keys.getTraitSet(), keys.getInput(), keys.getProjects(), heading);
            var folded = group.copy(group.getTraitSet(), List.of(renamed));
            if (folded.getRowType().equals(rename.getRowType())) {
                return folded;
            }
        }
        // After removing DISTINCT Calcite can combine two projections on reparse.
        // Keep the full set of grouping fields when composing projections across query blocks.
        if (node instanceof Project project && inputs.getFirst() instanceof Project child && child != project.getInput()) {
            if (RexUtil.isIdentity(project.getProjects(), project.getInput().getRowType())) {
                return child;
            }
            if (child.getProjects().stream().allMatch(RexInputRef.class::isInstance)
                    && (target != null || RelOptUtil.InputFinder.bits(project.getProjects(), null)
                            .contains(ImmutableBitSet.range(child.getRowType().getFieldCount())))) {
                result = project.copy(project.getTraitSet(), child.getInput(),
                        RelOptUtil.pushPastProject(project.getProjects(), child), project.getRowType());
            }
        }
        return result.accept(new RexShuttle() {
            @Override
            public RexNode visitSubQuery(RexSubQuery query) {
                String consumer = switch (query.getKind()) {
                    case IN, EXISTS -> query.getKind().name();
                    // Calcite lowers ALL to a negated SOME. Only the PostgreSQL
                    // source confirms a standard comparison without a slice.
                    case SOME -> site != null && site.context().equals("quantified") ? "ANY / ALL" : null;
                    default -> null;
                };
                RelNode body;
                // A positive LIMIT preserves non-emptiness only at the direct EXISTS boundary.
                // Even a single intervening filter can observe which values made the page.
                if (query.getKind() == SqlKind.EXISTS && query.rel instanceof Sort page && OrderAnalysis.positiveLimit(page)) {
                    var input = visit(page.getInput(), "EXISTS с положительным LIMIT", false);
                    body = input == page.getInput() ? page : page.copy(page.getTraitSet(), List.of(input));
                } else {
                    body = visit(query.rel, consumer, false);
                }
                if (body != query.rel && query.getKind() == SqlKind.EXISTS && body instanceof Project project
                        && project.getProjects().stream().allMatch(x -> x instanceof RexInputRef || x instanceof RexLiteral)) {
                    body = project.getInput();
                }
                return super.visitSubQuery(body == query.rel ? query : query.clone(body));
            }

            @Override
            public RexNode visitCall(RexCall call) {
                pure &= call.getOperator().isDeterministic() && !call.getOperator().isDynamicFunction();
                // A context edit can change how many expressions get evaluated before LIMIT.
                pure &= !call.getOperator().getName().equals("ABS");
                return super.visitCall(call);
            }

            @Override
            public RexNode visitOver(RexOver over) {
                pure = false;
                return over;
            }
        });
    }

    // COUNT(*) sees the number of equivalence classes, not the representative of each class.
    // Text comparisons must refer to the same unmodified source column in all set inputs.
    private static boolean sameEquality(SetOp set) {
        var metadata = set.getCluster().getMetadataQuery();
        for (var field : set.getRowType().getFieldList()) {
            switch (field.getType().getSqlTypeName()) {
                case SMALLINT, INTEGER, BIGINT, BOOLEAN, DATE -> { }
                case CHAR, VARCHAR -> {
                    var origins = metadata.getColumnOrigins(set, field.getIndex());
                    if (origins == null || origins.size() != 1 || origins.iterator().next().isDerived()
                            || set.getInputs().stream().anyMatch(input ->
                                !origins.equals(metadata.getColumnOrigins(input, field.getIndex())))) {
                        return false;
                    }
                }
                default -> { return false; }
            }
        }
        return true;
    }

    private static boolean simplePredicate(RexNode expression) {
        if (expression instanceof RexCall call) {
            return switch (call.getKind()) {
                case AND, OR, NOT, IS_NULL, IS_NOT_NULL, EQUALS, NOT_EQUALS, LESS_THAN,
                        LESS_THAN_OR_EQUAL, GREATER_THAN, GREATER_THAN_OR_EQUAL ->
                        call.getOperands().stream().allMatch(Multiplicity::simplePredicate);
                default -> false;
            };
        }
        return expression instanceof RexInputRef || expression instanceof RexLiteral;
    }

    // A computed text value or a different collation may pick a different representative.
    private static boolean exactValues(RelNode node) {
        return node.getRowType().getFieldList().stream().allMatch(field -> exactValue(node, field.getIndex()));
    }

    static boolean exactValue(RelNode node, int index) {
        return switch (node.getRowType().getFieldList().get(index).getType().getSqlTypeName()) {
            case SMALLINT, INTEGER, BIGINT, BOOLEAN, DATE -> true;
            case VARCHAR -> rawText(node, index);
            default -> false;
        };
    }

    // Column origins mark an outer join's null-extended side as derived.
    // The only extra value there is NULL. No computed expression is admitted.
    private static boolean rawText(RelNode node, int index) {
        if (node instanceof TableScan scan) {
            var semantics = scan.getTable().unwrap(PostgresSchema.TextSemantics.class);
            var keys = scan.getTable().unwrap(PostgresSchema.KeyMetadata.class);
            return semantics != null && !semantics.hasUnsupportedCollation()
                    && (keys == null || keys.builtinTextEquality())
                    && scan.getRowType().getFieldList().get(index).getType().getSqlTypeName() == SqlTypeName.VARCHAR;
        }
        if (node instanceof Project project) {
            return project.getProjects().get(index) instanceof RexInputRef ref && rawText(project.getInput(), ref.getIndex());
        }
        if (node instanceof Filter || node instanceof Sort) {
            return rawText(node.getInput(0), index);
        }
        if (node instanceof Join join && join.getSystemFieldList().isEmpty()) {
            int width = join.getLeft().getRowType().getFieldCount();
            return index < width ? rawText(join.getLeft(), index) : rawText(join.getRight(), index - width);
        }
        if (node instanceof Aggregate group && index < group.getGroupCount()) {
            return rawText(group.getInput(), group.getGroupSet().nth(index));
        }
        return node instanceof SetOp && node.getInputs().stream().allMatch(input -> rawText(input, index));
    }

    private void record(RelNode node, String observer, String operation, String recommendation) {
        findings.add(new Analyzer.RuleResult("context-dedup", "Лишняя дедупликация " + operation + " → " + observer,
                operation + " → " + observer, Analyzer.Status.FOUND,
                "Потребитель (" + observer + ") учитывает наличие значений. Повторы, в том числе повторные NULL, "
                        + "не меняют результат. Уникальность входа не требуется.",
                recommendation, List.of(node.getId())));
    }
}
