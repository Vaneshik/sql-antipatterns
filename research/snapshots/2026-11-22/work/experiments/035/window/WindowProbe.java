package io.github.vaneshik.sqlantipatterns;
import java.nio.file.*;
import java.util.*;
import java.math.BigDecimal;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.calcite.avatica.util.*;
import org.apache.calcite.plan.RelOptUtil;
import org.apache.calcite.rel.*;
import org.apache.calcite.rel.core.Project;
import org.apache.calcite.rel.type.RelDataTypeSystemImpl;
import org.apache.calcite.rex.*;
import org.apache.calcite.sql.*;
import org.apache.calcite.sql.parser.SqlParser;
import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.sql2rel.SqlToRelConverter;
import org.apache.calcite.tools.*;

public class WindowProbe {
 static final ObjectMapper J=new ObjectMapper();
 static Map<String,Object> rex(RexNode r){
  var m=new LinkedHashMap<String,Object>();m.put("java_class",r.getClass().getSimpleName());m.put("kind",r.getKind().name());m.put("type",r.getType().getFullTypeString());
  if(r instanceof RexInputRef q)m.put("input_index",q.getIndex());
  if(r instanceof RexLiteral q)m.put("value",q.isNull()?null:String.valueOf(q.getValue2()));
  if(r instanceof RexCall q){m.put("operator",q.getOperator().getName());m.put("operands",q.operands.stream().map(WindowProbe::rex).toList());}
  return m;
 }
 static Map<String,Object> bound(RexWindowBound b){
  var m=new LinkedHashMap<String,Object>();m.put("current_row",b.isCurrentRow());m.put("unbounded",b.isUnbounded());m.put("preceding",b.isPreceding());m.put("following",b.isFollowing());m.put("offset",b.getOffset()==null?null:rex(b.getOffset()));return m;
 }
 static boolean zero(RexWindowBound b){return !b.isUnbounded()&&b.getOffset() instanceof RexLiteral l&&!l.isNull()&&l.getValueAs(BigDecimal.class)!=null&&l.getValueAs(BigDecimal.class).signum()==0;}
 static String classify(RexWindow x){
  var l=x.getLowerBound();var u=x.getUpperBound();
  if(l.isUnboundedPreceding()&&u.isUnboundedFollowing())return "WHOLE_PARTITION";
  if(!x.isRows()&&!x.orderKeys.isEmpty()&&((l.isCurrentRow()&&u.isCurrentRow())||(zero(l)&&zero(u))))return "PEER_GROUP";
  if(l.isUnboundedPreceding()&&u.isCurrentRow())return x.isRows()?"RUNNING_ROWS":"RUNNING_PEER_PREFIX";
  return "OTHER_FRAME_NOT_INTERPRETED";
 }
 static String explanation(String c){return switch(c){case "PEER_GROUP"->"RANGE frame covers rows equal under the window ordering; it is not necessarily one physical row. Intent UNKNOWN; no replacement proposed.";case "RUNNING_ROWS"->"ROWS prefix through current physical row under window order. Intent UNKNOWN; no replacement proposed.";case "RUNNING_PEER_PREFIX"->"RANGE prefix through current peer group, not necessarily current physical row. Intent UNKNOWN.";case "WHOLE_PARTITION"->"Unbounded frame spans the whole partition. Intent UNKNOWN; no replacement proposed.";default->"Bounds extracted but no interpretation in this small prototype.";};}
 static Map<String,Object> over(RexOver r){
  var x=r.getWindow();var m=new LinkedHashMap<String,Object>();m.put("function",r.getAggOperator().getName());m.put("args",r.operands.stream().map(WindowProbe::rex).toList());m.put("type",r.getType().getFullTypeString());m.put("distinct",r.isDistinct());m.put("ignore_nulls",r.ignoreNulls());m.put("partition",x.partitionKeys.stream().map(WindowProbe::rex).toList());
  m.put("order",x.orderKeys.stream().map(k->Map.of("expression",rex(k.left),"direction",k.getDirection().name(),"null_direction",k.getNullDirection().name())).toList());m.put("isRows",x.isRows());m.put("lower",bound(x.getLowerBound()));m.put("upper",bound(x.getUpperBound()));m.put("exclusion",x.getExclude().name());m.put("frame_class",classify(x));m.put("explanation",explanation(classify(x)));return m;
 }
 static void scanRex(RexNode r,String path,LinkedHashMap<RexOver,List<String>> found){
  if(r instanceof RexOver q)found.computeIfAbsent(q,k->new ArrayList<>()).add(path);
  if(r instanceof RexCall q)for(int i=0;i<q.operands.size();i++)scanRex(q.operands.get(i),path+"/operand"+i,found);
 }
 static void scanRel(RelNode rel,String relPath,List<Object> outputs){
  if(rel instanceof Project p)for(int i=0;i<p.getProjects().size();i++){
   var expr=p.getProjects().get(i);var found=new LinkedHashMap<RexOver,List<String>>();scanRex(expr,"projectExpression",found);
   if(!found.isEmpty()){
    var m=new LinkedHashMap<String,Object>();m.put("rel_path",relPath);m.put("rel_type",rel.getRelTypeName());m.put("output_ordinal",i);m.put("output_name",p.getRowType().getFieldNames().get(i));m.put("full_output_type",expr.getType().getFullTypeString());m.put("root_expression_class",expr.getClass().getSimpleName());m.put("root_operator",expr instanceof RexCall c?c.getOperator().getName():null);m.put("input_fields",p.getInput().getRowType().getFieldList().stream().map(f->Map.of("index",f.getIndex(),"name",f.getName(),"type",f.getType().getFullTypeString())).toList());
    var ovs=new ArrayList<Object>();for(var e:found.entrySet()){var item=over(e.getKey());item.put("occurrence_paths",e.getValue());ovs.add(item);}m.put("unique_typed_overs",ovs);outputs.add(m);
   }
  }
  for(int i=0;i<rel.getInputs().size();i++)scanRel(rel.getInput(i),relPath+"/input"+i,outputs);
 }
 static boolean astZero(SqlNode n){return n instanceof SqlCall c&&(c.getKind()==SqlKind.PRECEDING||c.getKind()==SqlKind.FOLLOWING)&&c.operand(0) instanceof SqlNumericLiteral l&&l.bigDecimalValue().signum()==0;}
 static String astClass(SqlWindow x){var l=x.getLowerBound();var u=x.getUpperBound();if(l==null||u==null)return "UNKNOWN_IMPLICIT_FRAME";if(SqlWindow.isUnboundedPreceding(l)&&SqlWindow.isUnboundedFollowing(u))return "WHOLE_PARTITION";if(!x.isRows()&&!x.getOrderList().isEmpty()&&((SqlWindow.isCurrentRow(l)&&SqlWindow.isCurrentRow(u))||(astZero(l)&&astZero(u))))return "PEER_GROUP";if(SqlWindow.isUnboundedPreceding(l)&&SqlWindow.isCurrentRow(u))return x.isRows()?"RUNNING_ROWS":"RUNNING_PEER_PREFIX";return "OTHER_FRAME_NOT_INTERPRETED";}
 static void scanAst(SqlNode n,String output,List<Object> rows){
  if(n instanceof SqlCall c){if(c.getKind()==SqlKind.OVER&&c.operand(1) instanceof SqlWindow x){var m=new LinkedHashMap<String,Object>();m.put("output_name",output);m.put("function",c.operand(0) instanceof SqlCall f?f.getOperator().getName():"UNKNOWN");m.put("partition",x.getPartitionList().toString());m.put("order",x.getOrderList().toString());m.put("isRows",x.isRows());m.put("lower",String.valueOf(x.getLowerBound()));m.put("upper",String.valueOf(x.getUpperBound()));m.put("frame_class",astClass(x));rows.add(m);}
   for(SqlNode op:c.getOperandList())if(op!=null)scanAst(op,output,rows);
  }else if(n instanceof SqlNodeList list)for(SqlNode op:list)scanAst(op,output,rows);
 }
 public static void main(String[] a)throws Exception{
  List<Map<String,Object>> cases=J.readValue(Files.readString(Path.of(a[0])),List.class);var out=new ArrayList<Object>();
  for(var input:cases){var row=new LinkedHashMap<String,Object>();row.put("input",input);String sql=((String)input.get("sql")).strip();if(sql.endsWith(";"))sql=sql.substring(0,sql.length()-1);
   var config=SqlParser.config().withQuoting(Quoting.DOUBLE_QUOTE).withUnquotedCasing(Casing.TO_LOWER).withQuotedCasing(Casing.UNCHANGED).withCaseSensitive(true);
   try(var p=Frameworks.getPlanner(Frameworks.newConfigBuilder().parserConfig(config).defaultSchema(DemoSchema.create()).typeSystem(new RelDataTypeSystemImpl(){@Override public int getMaxPrecision(SqlTypeName t){return t==SqlTypeName.TIMESTAMP?6:super.getMaxPrecision(t);}}).sqlToRelConverterConfig(SqlToRelConverter.config().withRelBuilderConfigTransform(c->c.withAggregateUnique(true).withSimplify(false))).build())){
    SqlNode ast=SqlParser.create(sql,config).parseQuery();SqlNode body=ast;while(true){if(body instanceof SqlOrderBy o)body=o.query;else if(body instanceof SqlWith q)body=q.body;else break;}var baseline=new ArrayList<Object>();if(body instanceof SqlSelect s)for(SqlNode expr:s.getSelectList()){String name="UNNAMED";SqlNode actual=expr;if(expr instanceof SqlCall c&&c.getKind()==SqlKind.AS){name=c.operand(1).toString();actual=c.operand(0);}scanAst(actual,name,baseline);}row.put("plain_ast_frame_checklist",baseline);
    var validated=p.validate(p.parse(sql));RelNode rel=p.rel(validated).project();var typed=new ArrayList<Object>();scanRel(rel,"root",typed);row.put("typed_output_mapping",typed);row.put("plan_for_human_context_only",RelOptUtil.toString(rel));row.put("status","COMPLETE");row.put("intent","UNKNOWN");row.put("autorepair",false);row.put("scope","Actual frontend Java objects; no Analyzer worker, SQL execution, manual IR, or plan-string regex extraction.");
   }catch(Throwable e){row.put("status","FAILED");row.put("exception",e.getClass().getName());row.put("message",e.getMessage());}
   out.add(row);
  }
  System.out.println(J.writerWithDefaultPrettyPrinter().writeValueAsString(out));
 }
}
