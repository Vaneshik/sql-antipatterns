from pathlib import Path
import difflib,hashlib,json,datetime
P=Path(__file__).parent;relative=Path('src/main/java/io/github/vaneshik/sqlantipatterns/SqlRewrite.java');base=Path('sql-antipatterns-source/demo')/relative;original=base.read_text()
imports='''import java.math.BigDecimal;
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
'''
helpers='''    // EXP016 research-only guard, not a general PostgreSQL totality checker.
    private static final String EXPERIMENT_ARM = "__ARM__";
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
                Files.writeString(Path.of(directory,"events.jsonl"),new ObjectMapper().writeValueAsString(event)+"\\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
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

'''
manifest={'pre_runtime':True,'at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'changed_production_files':['SqlRewrite.java'],'arms':{}}
for arm in ['A','B']:
 s=original.replace('import java.util.ArrayList;',imports+'import java.util.ArrayList;');point='    private static void removeDistinct(';assert point in s;s=s.replace(point,helpers.replace('__ARM__',arm)+point)
 point='''                if (select.isDistinct()) {
                    removeDistinct(select);
                    changed = true;''';replacement='''                if (!experimentalGuard(query, validated, plan)) {
                    continue;
                }
'''+point;assert s.count(point)==1;s=s.replace(point,replacement)
 (P/arm/relative).write_text(s);diff=''.join(difflib.unified_diff(original.splitlines(True),s.splitlines(True),fromfile='stock/'+str(relative),tofile=arm+'/'+str(relative)));(P/(arm+'.patch')).write_text(diff);manifest['arms'][arm]={'source_sha256':hashlib.sha256(s.encode()).hexdigest(),'diff_sha256':hashlib.sha256(diff.encode()).hexdigest()}
(P/'patch-freeze.json').write_text(json.dumps(manifest,indent=2)+'\n');print('A.patch/B.patch sourcefrozen;onlySqlRewritechanged')
