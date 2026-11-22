package io.github.vaneshik.sqlantipatterns;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Set;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.calcite.plan.RelOptUtil;
import org.apache.calcite.rel.core.TableScan;
import org.apache.calcite.rex.RexNode;
import org.apache.calcite.rex.RexInputRef;
import org.apache.calcite.rex.RexLiteral;
import org.apache.calcite.rex.RexCall;
import org.apache.calcite.rex.RexSubQuery;
import org.apache.calcite.rex.RexOver;
import org.apache.calcite.sql.SqlIdentifier;
import org.apache.calcite.sql.SqlNumericLiteral;
import org.apache.calcite.sql.type.SqlTypeName;
import java.util.ArrayList;
import java.util.List;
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
import org.apache.calcite.sql.SqlJoin;
import org.apache.calcite.sql.SqlKind;
import org.apache.calcite.sql.SqlLiteral;
import org.apache.calcite.sql.SqlNode;
import org.apache.calcite.sql.SqlNodeList;
import org.apache.calcite.sql.SqlOrderBy;
import org.apache.calcite.sql.SqlSelect;
import org.apache.calcite.sql.SqlSelectKeyword;
import org.apache.calcite.sql.SqlUtil;
import org.apache.calcite.sql.SqlWriter;
import org.apache.calcite.sql.dialect.PostgresqlSqlDialect;
import org.apache.calcite.sql.fun.SqlStdOperatorTable;
import org.apache.calcite.sql.pretty.SqlPrettyWriter;
import org.apache.calcite.util.Litmus;

final class SqlRewrite {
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
            SqlSelect exists = new SqlSelect(pos, SqlNodeList.EMPTY,
                    new SqlNodeList(List.of(SqlLiteral.createExactNumeric("1", pos)), pos),
                    join.getRight(), and(join.getCondition(), select.getWhere()),
                    null, null, SqlNodeList.EMPTY, null, null, null, null, null);
            if (rules.getFirst().ruleId().equals("distinct-join")) {
                removeDistinct(select);
            }
            select.setFrom(join.getLeft());
            select.setWhere(SqlStdOperatorTable.EXISTS.createCall(pos, exists));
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
                if (!experimentalGuard(query, validated, plan)) {
                    continue;
                }
                if (select.isDistinct()) {
                    removeDistinct(select);
                    changed = true;
                } else if (select.getGroup() != null && select.getHaving() == null) {
                    select.setGroupBy(null);
                    changed = true;
                }
            }
        }
        return changed;
    }

    static String format(SqlNode query) {
        return new SqlPrettyWriter(SqlPrettyWriter.config()
                .withDialect(new PostgresqlSqlDialect(PostgresqlSqlDialect.DEFAULT_CONTEXT) {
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

    // EXP016 research-only guard, not a general PostgreSQL totality checker.
    private static final String EXPERIMENT_ARM = "A";
    private static final Set<SqlKind> BOOL_OPS = Set.of(SqlKind.AND, SqlKind.OR, SqlKind.NOT,
            SqlKind.IS_TRUE, SqlKind.IS_FALSE, SqlKind.IS_NOT_TRUE, SqlKind.IS_NOT_FALSE);
    private static final Set<SqlKind> COMPARE_OPS = Set.of(SqlKind.EQUALS, SqlKind.NOT_EQUALS,
            SqlKind.LESS_THAN, SqlKind.LESS_THAN_OR_EQUAL, SqlKind.GREATER_THAN, SqlKind.GREATER_THAN_OR_EQUAL);
    private static boolean pagination(SqlNode query, RelNode plan) {
        if (query instanceof SqlOrderBy order && (order.fetch!=null || order.offset!=null)) return true;
        SqlNode body=query instanceof SqlOrderBy order ? order.query : query;
        if (body instanceof SqlSelect select && (select.getFetch()!=null || select.getOffset()!=null)) return true;
        RelNode cursor=plan;
        while (cursor instanceof Project || cursor instanceof Sort) {
            if (cursor instanceof Sort sort && (sort.fetch!=null || sort.offset!=null)) return true;
            cursor=cursor.getInput(0);
        }
        return false;
    }
    private static boolean experimentalGuard(SqlNode query, SqlNode validated, RelNode plan) {
        boolean limited=pagination(query,plan), allowed=true;
        String reason="no_pagination_gate_not_applicable";
        var typed=new ArrayList<Map<String,Object>>();
        if (limited && EXPERIMENT_ARM.equals("A")) { allowed=false; reason="blanket_fetch_offset_refusal"; }
        if (limited && EXPERIMENT_ARM.equals("B")) {
            try {
                int[] scans={0}; boolean relSafe=totalRel(plan,scans,typed);
                if (!totalQueryAst(query)) { allowed=false; reason="original_ast_outside_scope_or_scalar_fragment"; }
                else if (!totalQueryAst(validated)) { allowed=false; reason="validated_ast_outside_scope_or_scalar_fragment"; }
                else if (!relSafe || scans[0]!=1) { allowed=false; reason="typed_rel_outside_scope_or_scalar_fragment"; }
                else reason="whole_query_ast_and_typed_rel_total_fragment";
            } catch (RuntimeException inspectionFailure) { allowed=false; reason="inspection_refused:"+inspectionFailure.getClass().getSimpleName(); }
        }
        String directory=System.getProperty("vkr016.gateDir");
        if (directory!=null) {
            try {
                Files.createDirectories(Path.of(directory));var event=new LinkedHashMap<String,Object>();
                event.put("arm",EXPERIMENT_ARM);event.put("pagination",limited);event.put("allowed",allowed);event.put("reason",reason);
                event.put("queryClass",query.getClass().getSimpleName());event.put("validatedClass",validated.getClass().getSimpleName());
                event.put("originalAst",query.toString());event.put("validatedAst",validated.toString());event.put("plan",RelOptUtil.toString(plan));event.put("typedExpressions",typed);
                Files.writeString(Path.of(directory,"events.jsonl"),new ObjectMapper().writeValueAsString(event)+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
            } catch (Exception e) { throw new IllegalStateException("EXP016 cannot preserve gate evidence",e); }
        }
        return allowed;
    }
    private static boolean sqlCount(SqlNode node) {
        if (node==null) return true;
        if (!(node instanceof SqlNumericLiteral number) || !number.isExact() || number.getScale()==null || number.getScale()!=0) return false;
        try { return number.getValueAs(BigDecimal.class).intValueExact()>=0; } catch (RuntimeException e) { return false; }
    }
    private static boolean totalQueryAst(SqlNode node) {
        SqlNode body=node;
        if (node instanceof SqlOrderBy order) {
            if (!sqlCount(order.fetch) || !sqlCount(order.offset) || !sqlOrder(order.orderList)) return false;
            body=order.query;
        }
        if (!(body instanceof SqlSelect select) || !select.isDistinct() || select.getGroup()!=null
                || select.getHaving()!=null || select.getQualify()!=null || !select.getWindowList().isEmpty()
                || select.getHints()!=null && !select.getHints().isEmpty()) return false;
        SqlNode from=select.getFrom();
        if (from instanceof SqlCall call && call.getKind()==SqlKind.AS && call.operandCount()==2
                && call.operand(1) instanceof SqlIdentifier alias && alias.isSimple() && !alias.isStar()) from=call.operand(0);
        if (!(from instanceof SqlIdentifier table) || table.isStar() || table.names.size()!=2) return false;
        if (!sqlCount(select.getFetch()) || !sqlCount(select.getOffset()) || !sqlScalar(select.getWhere()) || !sqlOrder(select.getOrderList())) return false;
        for (SqlNode item:select.getSelectList()) {
            if (item instanceof SqlCall call && call.getKind()==SqlKind.AS && call.operandCount()==2
                    && call.operand(1) instanceof SqlIdentifier alias && alias.isSimple() && !alias.isStar()) item=call.operand(0);
            if (!sqlScalar(item)) return false;
        }
        return true;
    }
    private static boolean sqlOrder(SqlNodeList nodes) {
        if (nodes==null) return true;
        for (SqlNode item:nodes) {
            while (item instanceof SqlCall call && Set.of(SqlKind.DESCENDING,SqlKind.NULLS_FIRST,SqlKind.NULLS_LAST).contains(call.getKind()) && call.operandCount()==1) item=call.operand(0);
            if (!sqlScalar(item)) return false;
        }
        return true;
    }
    private static boolean sqlScalar(SqlNode node) {
        if (node==null) return true;
        if (node instanceof SqlIdentifier id) return !id.isStar();
        if (node instanceof SqlNumericLiteral number) {
            if (!number.isExact() || number.getScale()==null || number.getScale()!=0) return false;
            try { number.getValueAs(BigDecimal.class).intValueExact(); return true; } catch (RuntimeException e) { return false; }
        }
        if (node instanceof SqlLiteral literal) return literal.getTypeName()==SqlTypeName.BOOLEAN;
        if (!(node instanceof SqlCall call) || !call.getOperator().isDeterministic()
                || !(BOOL_OPS.contains(call.getKind()) || COMPARE_OPS.contains(call.getKind())
                || call.getKind()==SqlKind.IS_NULL || call.getKind()==SqlKind.IS_NOT_NULL)) return false;
        return call.getOperandList().stream().allMatch(operand -> operand!=null && sqlScalar(operand));
    }
    private static boolean primitive(SqlTypeName type) { return type==SqlTypeName.INTEGER || type==SqlTypeName.BOOLEAN; }
    private static boolean totalRex(RexNode expression) {
        if (!primitive(expression.getType().getSqlTypeName()) || expression instanceof RexSubQuery || expression instanceof RexOver) return false;
        if (expression instanceof RexInputRef || expression instanceof RexLiteral) return true;
        if (!(expression instanceof RexCall call) || call.getType().getSqlTypeName()!=SqlTypeName.BOOLEAN
                || !call.operands.stream().allMatch(SqlRewrite::totalRex)) return false;
        SqlKind kind=call.getKind();
        if (BOOL_OPS.contains(kind)) return call.operands.stream().allMatch(x -> x.getType().getSqlTypeName()==SqlTypeName.BOOLEAN);
        if (kind==SqlKind.IS_NULL || kind==SqlKind.IS_NOT_NULL) return call.operands.size()==1;
        if (COMPARE_OPS.contains(kind) && call.operands.size()==2) {
            SqlTypeName a=call.operands.get(0).getType().getSqlTypeName(),b=call.operands.get(1).getType().getSqlTypeName();
            return a==b && (a==SqlTypeName.INTEGER || a==SqlTypeName.BOOLEAN && (kind==SqlKind.EQUALS || kind==SqlKind.NOT_EQUALS));
        }
        return false;
    }
    private static boolean rexCount(RexNode expression) {
        if (expression==null) return true;
        if (!(expression instanceof RexLiteral literal)) return false;
        try { BigDecimal value=literal.getValueAs(BigDecimal.class); return value!=null && value.intValueExact()>=0; } catch (RuntimeException e) { return false; }
    }
    private static boolean auditRex(RexNode expression,String role,List<Map<String,Object>> audit) {
        boolean safe=totalRex(expression);audit.add(Map.of("role",role,"expression",expression.toString(),"type",expression.getType().getFullTypeString(),"safe",safe));return safe;
    }
    private static boolean totalRel(RelNode node,int[] scans,List<Map<String,Object>> audit) {
        boolean safe=node.getRowType().getFieldList().stream().allMatch(f -> primitive(f.getType().getSqlTypeName()));
        if (node instanceof TableScan) scans[0]++;
        else if (node instanceof Project project) { for (RexNode expression:project.getProjects()) safe &= auditRex(expression,"project",audit); }
        else if (node instanceof Filter filter) safe &= auditRex(filter.getCondition(),"filter",audit);
        else if (node instanceof Sort sort) {
            safe &= rexCount(sort.fetch) && rexCount(sort.offset);
            for (var field:sort.getCollation().getFieldCollations()) safe &= field.getFieldIndex()>=0 && field.getFieldIndex()<sort.getRowType().getFieldCount();
            if (sort.fetch!=null) audit.add(Map.of("role","fetch","expression",sort.fetch.toString(),"type",sort.fetch.getType().getFullTypeString(),"safePaginationConstant",rexCount(sort.fetch)));
            if (sort.offset!=null) audit.add(Map.of("role","offset","expression",sort.offset.toString(),"type",sort.offset.getType().getFullTypeString(),"safePaginationConstant",rexCount(sort.offset)));
        } else if (node instanceof Aggregate aggregate) safe &= aggregate.getGroupType()==Aggregate.Group.SIMPLE && aggregate.getAggCallList().isEmpty()
                && aggregate.getGroupSet().equals(org.apache.calcite.util.ImmutableBitSet.range(aggregate.getInput().getRowType().getFieldCount()));
        else safe=false;
        for (RelNode child:node.getInputs()) safe &= totalRel(child,scans,audit);
        return safe;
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
