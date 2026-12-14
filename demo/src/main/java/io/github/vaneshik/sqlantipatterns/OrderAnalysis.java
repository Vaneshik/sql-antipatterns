package io.github.vaneshik.sqlantipatterns;

import org.apache.calcite.plan.RelOptUtil;
import org.apache.calcite.rel.RelNode;
import org.apache.calcite.rel.core.Aggregate;
import org.apache.calcite.rel.core.Filter;
import org.apache.calcite.rel.core.Join;
import org.apache.calcite.rel.core.JoinRelType;
import org.apache.calcite.rel.core.Project;
import org.apache.calcite.rel.core.Sort;
import org.apache.calcite.rel.core.TableScan;
import org.apache.calcite.rex.RexCall;
import org.apache.calcite.rex.RexInputRef;
import org.apache.calcite.rex.RexLiteral;
import org.apache.calcite.rex.RexNode;
import org.apache.calcite.rex.RexShuttle;
import org.apache.calcite.rex.RexSubQuery;
import org.apache.calcite.sql.SqlKind;
import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.sql2rel.RelFieldTrimmer;
import org.apache.calcite.tools.RelBuilder;
import org.apache.calcite.util.ImmutableBitSet;

/** Which output fields are fixed when two rows tie on the sort keys? */
final class OrderAnalysis {
    enum Risk { PARTIAL_EXPRESSION, TIED_ROWS, OUTPUT_TIES }

    // For a direct column-only CTE, the sole difference can be unused
    // scan fields. Compare the plans after pruning precisely those fields.
    static boolean sameRequiredPlan(RelNode original, RelNode candidate) {
        return required(original).deepEquals(required(candidate));
    }

    private static RelNode required(RelNode node) {
        var builder = RelBuilder.proto().create(node.getCluster(), null);
        return new RelFieldTrimmer(null, builder).trim(node);
    }

    static Risk risk(RelNode root) {
        var risk = pageRisk(root);
        if (risk != null) {
            return risk;
        }
        // SQL permits permutations inside a tie. Use the stricter contract for
        // visible output, but do not require a total order inside every subquery.
        while (root instanceof Project) {
            root = root.getInput(0);
        }
        return root instanceof Sort sort && sort.fetch == null && sort.offset == null
                && !determinesPage(sort) ? Risk.OUTPUT_TIES : null;
    }

    private static Risk pageRisk(RelNode node) {
        if (node instanceof Sort sort && (sort.fetch != null || sort.offset != null)) {
            // A positive LIMIT above one global aggregate cannot cut its result short.
            boolean complete = positiveLimit(sort) && sort.getInput() instanceof Aggregate aggregate
                    && aggregate.getGroupType() == Aggregate.Group.SIMPLE && aggregate.getGroupCount() == 0;
            if (!complete && !Multiplicity.safeToShortCircuit(sort.getInput())) {
                return Risk.PARTIAL_EXPRESSION;
            }
            if (!complete && !determinesPage(sort)) {
                return Risk.TIED_ROWS;
            }
        }
        for (var input : node.getInputs()) {
            var risk = pageRisk(input);
            if (risk != null) {
                return risk;
            }
        }
        var nested = new RexShuttle() {
            Risk risk;

            @Override
            public RexNode visitSubQuery(RexSubQuery query) {
                if (risk == null) {
                    // Direct EXISTS observes non-emptiness, not which row is first.
                    risk = query.getKind() == SqlKind.EXISTS && query.rel instanceof Sort page && positiveLimit(page)
                            ? pageRisk(page.getInput()) : pageRisk(query.rel);
                }
                return super.visitSubQuery(query);
            }
        };
        node.accept(nested);
        return nested.risk;
    }

    static boolean positiveLimit(Sort page) {
        return page.offset == null && page.fetch instanceof RexLiteral limit && !limit.isNull()
                && RexLiteral.bigDecimalValue(limit).signum() > 0;
    }

    // ORDER BY can address a hidden aggregate, an alias or an output position.
    // Follow the sort slot, not the spelling of the expression.
    static Sort countCutoff(RelNode root) {
        while (root instanceof Project project) {
            root = project.getInput();
        }
        if (!(root instanceof Sort page) || !positiveLimit(page) || page.getCollation().getKeys().size() != 1) {
            return null;
        }
        int key = page.getCollation().getKeys().getFirst();
        var source = page.getInput();
        while (source instanceof Project project) {
            if (!(project.getProjects().get(key) instanceof RexInputRef ref)) {
                return null;
            }
            key = ref.getIndex();
            source = project.getInput();
        }
        if (!(source instanceof Aggregate group) || group.getGroupType() != Aggregate.Group.SIMPLE
                || group.getGroupCount() == 0 || key < group.getGroupCount()) {
            return null;
        }
        var call = group.getAggCallList().get(key - group.getGroupCount());
        return call.getAggregation().getKind() == SqlKind.COUNT && !determinesPage(page) ? page : null;
    }

    // Eliminating a blocking operator can change which tied rows cross a page boundary.
    // The ordering must distinguish every observable row, even when DISTINCT itself is redundant.
    static boolean determinesPage(Sort page) {
        var order = ImmutableBitSet.of(page.getCollation().getKeys());
        var input = page.getInput();
        if (order.isEmpty()) {
            return false;
        }
        if (Boolean.TRUE.equals(input.getCluster().getMetadataQuery().areColumnsUnique(input, order))
                || ordersGroups(input, order)) {
            return true;
        }
        var exact = ImmutableBitSet.builder();
        for (int index : order) {
            if (Multiplicity.exactValue(input, index) || fixedWidthText(input, index)) {
                exact.set(index);
            }
        }
        return fixed(input, exact.build()).contains(all(input));
    }

    // PostgreSQL may order by the same already-cast text key that defines
    // the groups. Calcite can retain an identity CAST in a hidden sort field.
    private static boolean ordersGroups(RelNode input, ImmutableBitSet order) {
        if (!(input instanceof Project project) || !(project.getInput() instanceof Aggregate group)
                || group.getGroupType() != Aggregate.Group.SIMPLE || group.getGroupCount() == 0) {
            return false;
        }
        var known = ImmutableBitSet.builder();
        for (int i : order) {
            RexNode key = project.getProjects().get(i);
            if (key instanceof RexCall cast && cast.getKind() == SqlKind.CAST
                    && cast.getType().getSqlTypeName() == SqlTypeName.VARCHAR
                    && cast.getType().equals(cast.operands.getFirst().getType())) {
                key = cast.operands.getFirst();
            }
            if (key instanceof RexInputRef ref) {
                known.set(ref.getIndex());
            }
        }
        return known.build().contains(ImmutableBitSet.range(group.getGroupCount()));
    }

    // A single stored CHAR(n) column pads every value to that same width.
    // Do not infer this across expressions, mixed widths or non-default collations.
    private static boolean fixedWidthText(RelNode input, int index) {
        var type = input.getRowType().getFieldList().get(index).getType();
        if (type.getSqlTypeName() != SqlTypeName.CHAR) {
            return false;
        }
        var origins = input.getCluster().getMetadataQuery().getColumnOrigins(input, index);
        if (origins == null || origins.size() != 1) {
            return false;
        }
        var origin = origins.iterator().next();
        var metadata = origin.getOriginTable().unwrap(PostgresSchema.KeyMetadata.class);
        if (origin.isDerived() || metadata == null) {
            return false;
        }
        var column = metadata.columns().get(origin.getOriginColumnOrdinal());
        return column.postgresType().equals("bpchar") && column.defaultCollation()
                && column.modifier() > 4 && column.modifier() - 4 == type.getPrecision();
    }

    private static ImmutableBitSet all(RelNode input) {
        return ImmutableBitSet.range(input.getRowType().getFieldCount());
    }

    private static ImmutableBitSet fixed(RelNode input, ImmutableBitSet given) {
        if (given.isEmpty() || given.contains(all(input))) {
            return given;
        }
        if (input instanceof TableScan scan && Multiplicity.hasStrictKey(scan, given)) {
            return all(input);
        }
        if (input instanceof Filter || input instanceof Sort) {
            return fixed(input.getInput(0), given);
        }
        if (input instanceof Project project) {
            var refs = ImmutableBitSet.builder();
            for (int i : given) {
                if (project.getProjects().get(i) instanceof RexInputRef ref) {
                    refs.set(ref.getIndex());
                }
            }
            var known = fixed(project.getInput(), refs.build());
            var result = given.rebuild();
            for (int i = 0; i < project.getProjects().size(); i++) {
                RexNode expr = project.getProjects().get(i);
                if (Analyzer.deterministicScalar(expr)
                        && known.contains(RelOptUtil.InputFinder.bits(expr))) {
                    result.set(i);
                }
            }
            return result.build();
        }
        if (input instanceof Aggregate group && group.getGroupType() == Aggregate.Group.SIMPLE) {
            var keys = ImmutableBitSet.builder();
            for (int i : given) {
                if (i < group.getGroupCount()) {
                    keys.set(group.getGroupSet().nth(i));
                }
            }
            if (fixed(group.getInput(), keys.build()).contains(group.getGroupSet())) {
                return all(input);
            }
        }
        if (input instanceof Join join && join.getSystemFieldList().isEmpty()
                && join.getJoinType().projectsRight() && join.getJoinType() != JoinRelType.FULL) {
            return throughJoin(join, given);
        }
        return given;
    }

    private static ImmutableBitSet throughJoin(Join join, ImmutableBitSet given) {
        var type = join.getJoinType();
        var left = join.getLeft();
        var right = join.getRight();
        int width = left.getRowType().getFieldCount();
        var a = given.intersect(all(left));
        var b = given.except(all(left)).shift(-width);
        if (!type.generatesNullsOnLeft()) {
            a = fixed(left, a);
        }
        if (!type.generatesNullsOnRight()) {
            b = fixed(right, b);
        }
        // Never infer a preserved tuple from a NULL-extended one. For an outer
        // join every preserved field used in ON must be fixed. Earlier joins
        // can still multiply a row without changing this next set of matches.
        var used = RelOptUtil.InputFinder.bits(join.getCondition());
        boolean forward = type == JoinRelType.INNER || type == JoinRelType.LEFT
                && a.contains(used.intersect(all(left))) && Multiplicity.total(join.getCondition());
        boolean backward = type == JoinRelType.INNER || type == JoinRelType.RIGHT
                && b.contains(used.except(all(left)).shift(-width)) && Multiplicity.total(join.getCondition());
        var addLeft = ImmutableBitSet.builder();
        var addRight = ImmutableBitSet.builder();
        for (RexNode term : RelOptUtil.conjunctions(join.getCondition())) {
            if (!(term instanceof RexCall eq) || eq.getKind() != SqlKind.EQUALS
                    || !(eq.operands.get(0) instanceof RexInputRef x)
                    || !(eq.operands.get(1) instanceof RexInputRef y)) {
                continue;
            }
            int i = Math.min(x.getIndex(), y.getIndex());
            int j = Math.max(x.getIndex(), y.getIndex()) - width;
            if (i >= width || j < 0 || !Multiplicity.exactValue(left, i) || !Multiplicity.exactValue(right, j)) {
                continue;
            }
            if (forward && a.get(i)) {
                addRight.set(j);
            }
            if (backward && b.get(j)) {
                addLeft.set(i);
            }
        }
        var l = addLeft.build();
        var r = addRight.build();
        if (!l.isEmpty() && (type.generatesNullsOnLeft() || !a.contains(l))) {
            a = fixed(left, a.union(l));
        }
        if (!r.isEmpty() && (type.generatesNullsOnRight() || !b.contains(r))) {
            b = fixed(right, b.union(r));
        }
        return a.union(b.shift(width));
    }
}
