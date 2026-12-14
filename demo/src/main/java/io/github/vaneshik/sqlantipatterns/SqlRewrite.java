package io.github.vaneshik.sqlantipatterns;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import org.apache.calcite.rel.RelNode;
import org.apache.calcite.rel.core.Aggregate;
import org.apache.calcite.rel.core.Filter;
import org.apache.calcite.rel.core.Join;
import org.apache.calcite.rel.core.Project;
import org.apache.calcite.rel.core.Sort;
import org.apache.calcite.rel.core.Union;
import org.apache.calcite.sql.JoinConditionType;
import org.apache.calcite.sql.JoinType;
import org.apache.calcite.sql.SqlBasicCall;
import org.apache.calcite.sql.SqlCall;
import org.apache.calcite.sql.SqlDataTypeSpec;
import org.apache.calcite.sql.SqlIdentifier;
import org.apache.calcite.sql.SqlJoin;
import org.apache.calcite.sql.SqlKind;
import org.apache.calcite.sql.SqlLiteral;
import org.apache.calcite.sql.SqlNode;
import org.apache.calcite.sql.SqlNodeList;
import org.apache.calcite.sql.SqlNumericLiteral;
import org.apache.calcite.sql.SqlOrderBy;
import org.apache.calcite.sql.SqlSelect;
import org.apache.calcite.sql.SqlSelectKeyword;
import org.apache.calcite.sql.SqlSetOperator;
import org.apache.calcite.sql.SqlUtil;
import org.apache.calcite.sql.SqlWriter;
import org.apache.calcite.sql.dialect.PostgresqlSqlDialect;
import org.apache.calcite.sql.fun.SqlLibraryOperators;
import org.apache.calcite.sql.fun.SqlStdOperatorTable;
import org.apache.calcite.sql.parser.SqlParseException;
import org.apache.calcite.sql.parser.SqlParser;
import org.apache.calcite.sql.parser.SqlParserPos;
import org.apache.calcite.sql.parser.SqlParserUtil;
import org.apache.calcite.sql.pretty.SqlPrettyWriter;
import org.apache.calcite.sql.util.SqlBasicVisitor;
import org.apache.calcite.sql.util.SqlShuttle;
import org.apache.calcite.sql.validate.SqlValidatorUtil;
import org.apache.calcite.util.Litmus;

final class SqlRewrite {
    static int size(String statement) throws SqlParseException {
        var counter = new SqlBasicVisitor<Void>() {
            int count;

            @Override
            public Void visit(SqlCall call) {
                count++;
                return super.visit(call);
            }

            @Override
            public Void visit(SqlLiteral literal) {
                count++;
                return null;
            }

            @Override
            public Void visit(SqlIdentifier identifier) {
                count++;
                return null;
            }
        };
        PostgresPlanner.parse(statement).query().accept(counter);
        return counter.count;
    }

    static final class DedupProposal {
        private final List<SqlParserPos> removals = new ArrayList<>();
        private final Set<SqlCall> changedUnions = Collections.newSetFromMap(new IdentityHashMap<>());

        int edits() {
            return removals.size() + changedUnions.size();
        }

        private void drop(SqlSelect select) {
            removals.add(select.getModifierNode(SqlSelectKeyword.DISTINCT).getParserPosition());
            removeDistinct(select);
        }

        // Preserve comments, dialect-specific spellings and set-operator parentheses.
        String render(String statement, SqlNode query) {
            if (!changedUnions.isEmpty()) {
                return format(query);
            }
            StringBuilder output = new StringBuilder(statement);
            var positions = removals.stream()
                    .map(p -> SqlParserUtil.lineColToIndex(statement, p.getLineNum(), p.getColumnNum()))
                    .sorted(Collections.reverseOrder()).toList();
            for (int start : positions) {
                int end = start + "DISTINCT".length();
                if (!statement.regionMatches(true, start, "DISTINCT", 0, end - start)) {
                    return null;
                }
                output.delete(start, statement.startsWith(" ", end) ? end + 1 : end);
            }
            return output.toString();
        }

        SqlNode mergeBranches(SqlNode query) {
            return SqlRewrite.mergeBranches(query, changedUnions);
        }
    }

    static DedupProposal proposeKeyRemoval(SqlNode query) {
        List<SqlSelect> targets = new ArrayList<>();
        query.accept(new SqlBasicVisitor<Void>() {
            @Override
            public Void visit(SqlCall call) {
                if (call instanceof SqlSelect select && select.isDistinct()) {
                    targets.add(select);
                }
                return super.visit(call);
            }
        });
        if (targets.size() != 1) {
            return null;
        }
        var proposal = new DedupProposal();
        proposal.drop(targets.getFirst());
        return proposal;
    }

    private static SqlNode mergeBranches(SqlNode query, Set<SqlCall> changedUnions) {
        return query.accept(new SqlShuttle() {
            @Override
            public SqlNode visit(SqlCall call) {
                SqlNode result = super.visit(call);
                if (changedUnions.contains(call) && result instanceof SqlCall set
                        && set.operand(0) instanceof SqlSelect left && set.operand(1) instanceof SqlSelect right
                        && !left.isDistinct() && !right.isDistinct()
                        && Analyzer.isBaseTable(left.getFrom()) && left.getFrom().equalsDeep(right.getFrom(), Litmus.IGNORE)
                        && left.getSelectList().equalsDeep(right.getSelectList(), Litmus.IGNORE)
                        && left.getWhere() != null && right.getWhere() != null) {
                    left.setWhere(SqlStdOperatorTable.OR.createCall(call.getParserPosition(), left.getWhere(), right.getWhere()));
                    return left;
                }
                return result;
            }
        });
    }

    // Propose edits on a separate parse. Only the typed plan check may authorize this batch.
    static DedupProposal proposeDedup(SqlNode query) {
        var proposal = new DedupProposal();
        proposeDedup(query, false, proposal);
        return proposal;
    }

    private static void proposeDedup(SqlNode node, boolean support, DedupProposal proposal) {
        if (node instanceof SqlNodeList list) {
            list.forEach(item -> proposeDedup(item, support, proposal));
        } else if (node instanceof SqlOrderBy order) {
            proposeDedup(order.query, support && order.fetch == null && order.offset == null, proposal);
        } else if (node instanceof SqlSelect select) {
            boolean distinct = select.isDistinct();
            if (distinct && support && select.getFetch() == null && select.getOffset() == null) {
                proposal.drop(select);
            }
            boolean aggregate = SqlUtil.containsCall(select.getSelectList(), c ->
                    c.getOperator().isAggregator() || c.getFunctionQuantifier() != null
                            || switch (c.getOperator().getName().toLowerCase(java.util.Locale.ROOT)) {
                                case "min", "max", "bool_and", "bool_or" -> true;
                                default -> false;
                            });
            proposeDedup(select.getFrom(), support || distinct || aggregate || select.getGroup() != null, proposal);
            proposeDedup(select.getWhere(), false, proposal);
            proposeDedup(select.getSelectList(), false, proposal);
            proposeDedup(select.getHaving(), false, proposal);
        } else if (node instanceof SqlBasicCall set && set.getOperator() instanceof SqlSetOperator op) {
            if (support && !op.isAll() && set.getKind() == SqlKind.UNION) {
                set.setOperator(SqlStdOperatorTable.UNION_ALL);
                proposal.changedUnions.add(set);
            }
            boolean child = !op.isAll() || support && set.getKind() != SqlKind.EXCEPT;
            proposeDedup(set.operand(0), child, proposal);
            proposeDedup(set.operand(1), child, proposal);
        } else if (node instanceof SqlCall exists && exists.getKind() == SqlKind.EXISTS
                && exists.operand(0) instanceof SqlOrderBy page && page.offset == null
                && page.fetch instanceof SqlNumericLiteral limit && limit.bigDecimalValue().signum() > 0) {
            proposeDedup(page.query, true, proposal);
        } else if (node instanceof SqlCall call) {
            for (SqlNode child : call.getOperandList()) {
                boolean pass = switch (call.getKind()) {
                    case IN, NOT_IN, EXISTS, ALL, SOME -> child != null && child.isA(SqlKind.QUERY);
                    case AS, JOIN -> support;
                    default -> false;
                };
                proposeDedup(child, pass, proposal);
            }
        }
    }

    static boolean applyProperties(SqlNode query, RelNode plan, List<PropertyAnalysis.Result> properties) {
        if (query instanceof SqlBasicCall union && union.getKind() == SqlKind.UNION
                && plan instanceof Union relUnion && !relUnion.all
                && properties.stream().anyMatch(result -> result.kind().equals("union")
                    && result.nodeId() == plan.getId() && result.status() == PropertyAnalysis.Status.PROVED)) {
            union.setOperator(SqlStdOperatorTable.UNION_ALL);
            return true;
        }
        if (!(query instanceof SqlSelect select) || select.getFetch() != null || select.getOffset() != null
                || select.getOrderList() != null && !select.getOrderList().isEmpty()
                || !select.getWindowList().isEmpty() || select.getHaving() != null) {
            return false;
        }
        SqlNode from = select.getFrom();
        if (!Analyzer.isBaseTable(from) && !(from instanceof SqlJoin join && !join.isNatural()
                && join.getConditionType() == JoinConditionType.ON
                && Analyzer.isBaseTable(join.getLeft()) && Analyzer.isBaseTable(join.getRight()))) {
            return false;
        }
        RelNode node = plan;
        while (node instanceof Project) {
            node = node.getInput(0);
        }
        if (node instanceof Aggregate aggregate) {
            if (aggregate.getGroupType() != Aggregate.Group.SIMPLE || !aggregate.getAggCallList().isEmpty()) {
                return false;
            }
            for (PropertyAnalysis.Result property : properties) {
                if (property.kind().equals("distinct") && property.nodeId() == aggregate.getId()
                        && property.status() == PropertyAnalysis.Status.PROVED) {
                    if (select.isDistinct()) {
                        removeDistinct(select);
                        return true;
                    }
                    if (select.getGroup() != null) {
                        select.setGroupBy(null);
                        return true;
                    }
                }
            }
            node = aggregate.getInput();
        }
        while (node instanceof Project || node instanceof Filter) {
            node = node.getInput(0);
        }
        if (!(node instanceof Join join) || !(from instanceof SqlJoin sqlJoin)
                || sqlJoin.getJoinType() != JoinType.LEFT && sqlJoin.getJoinType() != JoinType.RIGHT) {
            return false;
        }
        for (PropertyAnalysis.Result property : properties) {
            if (property.nodeId() != join.getId() || property.status() != PropertyAnalysis.Status.PROVED) {
                continue;
            }
            if (property.kind().equals("join_remove")) {
                select.setFrom(sqlJoin.getJoinType() == JoinType.LEFT ? sqlJoin.getLeft() : sqlJoin.getRight());
                return true;
            }
            if (property.kind().equals("outer_inner")) {
                select.setFrom(new SqlJoin(sqlJoin.getParserPosition(), sqlJoin.getLeft(), sqlJoin.isNaturalNode(),
                        JoinType.INNER.symbol(sqlJoin.getParserPosition()), sqlJoin.getRight(),
                        sqlJoin.getConditionTypeNode(), sqlJoin.getCondition()));
                return true;
            }
        }
        return false;
    }

    private record Range(SqlNode outer, SqlNode inner) {}

    private static boolean integerField(RelNode input, SqlIdentifier column) {
        var field = input.getRowType().getField(column.names.getLast(), true, false);
        return field != null && switch (field.getType().getSqlTypeName()) {
            case SMALLINT, INTEGER, BIGINT -> true;
            default -> false;
        };
    }

    // EXISTS may otherwise build a hash table for every key of a large detail
    // relation. An ordinary integer equality transfers a literal range exactly.
    private static Range transferRange(SqlNode term, SqlJoin sql, Join typed) {
        if (!(term instanceof SqlCall range)
                || !(range.isA(SqlKind.ORDER_COMPARISON) || range.getKind() == SqlKind.BETWEEN)
                || !(range.operand(0) instanceof SqlIdentifier key) || key.names.size() != 2
                || !range.getOperandList().stream().skip(1).allMatch(n -> n instanceof SqlNumericLiteral v && v.isInteger())) {
            return null;
        }
        String left = SqlValidatorUtil.alias(sql.getLeft());
        String right = SqlValidatorUtil.alias(sql.getRight());
        for (SqlNode conjunct : conjunctions(sql.getCondition())) {
            if (!(conjunct instanceof SqlCall eq) || eq.getKind() != SqlKind.EQUALS
                    || !(eq.operand(0) instanceof SqlIdentifier a) || !(eq.operand(1) instanceof SqlIdentifier b)
                    || a.names.size() != 2 || b.names.size() != 2) {
                continue;
            }
            SqlIdentifier outer = a.names.getFirst().equals(left) ? a : b;
            SqlIdentifier inner = outer == a ? b : a;
            if (!outer.names.getFirst().equals(left) || !inner.names.getFirst().equals(right)
                    || !integerField(typed.getLeft(), outer) || !integerField(typed.getRight(), inner)) {
                continue;
            }
            boolean fromOuter = key.names.equals(outer.names);
            if (fromOuter || key.names.equals(inner.names)) {
                SqlCall copy = SqlNode.clone(range);
                copy.setOperand(0, fromOuter ? inner : outer);
                return fromOuter ? new Range(term, copy) : new Range(copy, term);
            }
        }
        return null;
    }

    static boolean apply(SqlNode query, SqlNode validated, RelNode plan, List<Analyzer.RuleResult> rules) {
        SqlNode body = query instanceof SqlOrderBy orderBy ? orderBy.query : query;
        if (!(body instanceof SqlSelect select)) {
            return false;
        }
        SqlNode from = select.getFrom();
        if (!Analyzer.isBaseTable(from) && !(from instanceof SqlJoin join
                && Analyzer.isBaseTable(join.getLeft()) && Analyzer.isBaseTable(join.getRight()))) {
            return false;
        }
        if (rules.getFirst().status() == Analyzer.Status.FOUND) {
            SqlJoin join = (SqlJoin) from;
            var pos = select.getParserPosition();
            SqlNode outer = null;
            SqlNode inner = join.getCondition();
            if (select.getWhere() != null) {
                RelNode input = plan;
                while (input.getInputs().size() == 1) {
                    input = input.getInput(0);
                }
                for (var term : conjunctions(select.getWhere())) {
                    var bounds = input instanceof Join typed ? transferRange(term, join, typed) : null;
                    if (bounds != null) {
                        outer = and(outer, bounds.outer());
                    }
                    inner = and(inner, bounds == null ? term : bounds.inner());
                }
            }
            SqlSelect exists = new SqlSelect(pos, SqlNodeList.EMPTY,
                    new SqlNodeList(List.of(SqlLiteral.createExactNumeric("1", pos)), pos),
                    join.getRight(), inner,
                    null, null, SqlNodeList.EMPTY, null, null, null, null, null);
            if (rules.getFirst().ruleId().equals("distinct-join")) {
                removeDistinct(select);
            }
            select.setFrom(join.getLeft());
            select.setWhere(and(outer, SqlStdOperatorTable.EXISTS.createCall(pos, exists)));
            return true;
        }
        boolean changed = false;
        for (Analyzer.RuleResult rule : rules) {
            if (rule.status() != Analyzer.Status.FOUND) {
                continue;
            }
            if (rule.ruleId().equals("group-filter") && select.getHaving() != null
                    && validated instanceof SqlSelect resolved && resolved.getHaving() != null) {
                List<SqlNode> originalTerms = conjunctions(select.getHaving());
                List<SqlNode> resolvedTerms = conjunctions(resolved.getHaving());
                if (originalTerms.size() != resolvedTerms.size()) {
                    continue;
                }
                SqlNode remaining = null;
                for (int i = 0; i < originalTerms.size(); i++) {
                    if (groupPredicate(resolvedTerms.get(i), resolved.getGroup())) {
                        select.setWhere(and(select.getWhere(), originalTerms.get(i)));
                        changed = true;
                    } else {
                        remaining = and(remaining, originalTerms.get(i));
                    }
                }
                select.setHaving(remaining);
            }
            if (rule.ruleId().equals("left-join-filter") && from instanceof SqlJoin join
                    && join.getJoinType() == JoinType.LEFT) {
                select.setFrom(new SqlJoin(join.getParserPosition(), join.getLeft(), join.isNaturalNode(),
                        JoinType.INNER.symbol(join.getParserPosition()), join.getRight(),
                        join.getConditionTypeNode(), join.getCondition()));
                changed = true;
            }
            if (rule.ruleId().equals("redundant-distinct")) {
                RelNode aggregate = plan;
                while (aggregate instanceof Project || aggregate instanceof Sort) {
                    aggregate = aggregate.getInput(0);
                }
                if (!(aggregate instanceof Aggregate) || !rule.matchedNodeIds().contains(aggregate.getId())) {
                    continue;
                }
                if (select.isDistinct()) {
                    removeDistinct(select);
                    return true;
                } else if (select.getGroup() != null && select.getHaving() == null) {
                    select.setGroupBy(null);
                    changed = true;
                }
            }
        }
        return changed;
    }

    static String renderEdit(String statement, SqlNode rewritten, PropertyAnalysis.Site site) throws SqlParseException {
        SqlNode original = SqlParser.create(statement, Analyzer.PARSER).parseQuery();
        SqlNode body = original instanceof SqlOrderBy order ? order.query : original;
        if (body instanceof SqlSelect select && select.isDistinct()) {
            var edit = new DedupProposal();
            edit.drop(select);
            if (original.equalsDeep(rewritten, Litmus.IGNORE)) {
                return site == null ? edit.render(statement, original) : site.edited();
            }
        }
        return format(rewritten);
    }

    private static String format(SqlNode query) {
        return new SqlPrettyWriter(SqlPrettyWriter.config()
                .withDialect(new PostgresqlSqlDialect(PostgresqlSqlDialect.DEFAULT_CONTEXT) {
                    @Override
                    public void unparseCall(SqlWriter writer, SqlCall call, int leftPrec, int rightPrec) {
                        // PostgreSQL binds :: more tightly than arithmetic and concatenation.
                        if (call.getOperator() == SqlLibraryOperators.INFIX_CAST && call.operand(0) instanceof SqlCall) {
                            SqlStdOperatorTable.CAST.createCall(call.getParserPosition(), call.getOperandList())
                                    .unparse(writer, leftPrec, rightPrec);
                            return;
                        }
                        // PostgreSQL treats the IS predicates as non-associative.
                        if (call.getOperator().getName().startsWith("IS ")
                                && call.operand(0) instanceof SqlCall inner && inner.getOperator().getName().startsWith("IS ")) {
                            var frame = writer.startList("(", ")");
                            inner.unparse(writer, 0, 0);
                            writer.endList(frame);
                            writer.keyword(call.getOperator().getName());
                            if (call.operandCount() == 2) {
                                call.operand(1).unparse(writer, call.getOperator().getRightPrec(), rightPrec);
                            }
                            return;
                        }
                        super.unparseCall(writer, call, leftPrec, rightPrec);
                    }

                    @Override
                    public void unparseOffsetFetch(SqlWriter writer, SqlNode offset, SqlNode fetch) {
                        unparseFetchUsingLimit(writer, offset, fetch);
                    }
                })
                .withQuoteAllIdentifiers(false)
                .withIndentation(2)
                .withSelectListItemsOnSeparateLines(false)
                .withWhereListItemsOnSeparateLines(true)) {
            private int subqueryDepth;

            @Override
            protected Frame startList(FrameType type, String keyword, String open, String close) {
                Frame frame = super.startList(type, keyword, open, close);
                if (type == FrameTypeEnum.SUB_QUERY) {
                    newlineAndIndent(++subqueryDepth * 4);
                }
                return frame;
            }

            @Override
            public void endList(Frame frame) {
                if (frame.getFrameType() == FrameTypeEnum.SUB_QUERY) {
                    newlineAndIndent(--subqueryDepth * 4);
                }
                super.endList(frame);
            }
        }.format(query);
    }

    private static void removeDistinct(SqlSelect select) {
        SqlNodeList keywords = (SqlNodeList) select.getOperandList().getFirst();
        select.setOperand(0, new SqlNodeList(keywords.getList().stream()
                .filter(node -> ((SqlLiteral) node).symbolValue(SqlSelectKeyword.class) != SqlSelectKeyword.DISTINCT)
                .toList(), keywords.getParserPosition()));
    }

    private static List<SqlNode> conjunctions(SqlNode expression) {
        if (!(expression instanceof SqlCall call) || call.getKind() != SqlKind.AND) {
            return List.of(expression);
        }
        List<SqlNode> terms = new ArrayList<>();
        for (SqlNode operand : call.getOperandList()) {
            terms.addAll(conjunctions(operand));
        }
        return terms;
    }

    private static boolean groupPredicate(SqlNode expression, SqlNodeList keys) {
        if (SqlUtil.containsCall(expression, call -> call.getOperator().isAggregator()
                || !call.getOperator().isDeterministic() || call.isA(SqlKind.QUERY))) {
            return false;
        }
        if (keys.stream().anyMatch(key -> key.equalsDeep(expression, Litmus.IGNORE))) {
            return true;
        }
        if (expression instanceof SqlLiteral || expression instanceof SqlDataTypeSpec) {
            return true;
        }
        if (expression instanceof SqlCall call) {
            return call.getOperandList().stream().allMatch(operand -> operand == null || groupPredicate(operand, keys));
        }
        if (expression instanceof SqlNodeList list) {
            return list.stream().allMatch(item -> groupPredicate(item, keys));
        }
        return false;
    }

    private static SqlNode and(SqlNode left, SqlNode right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return SqlStdOperatorTable.AND.createCall(left.getParserPosition(), left, right);
    }

}
