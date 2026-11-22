package io.github.vaneshik.sqlantipatterns;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.calcite.avatica.util.Casing;
import org.apache.calcite.avatica.util.Quoting;
import org.apache.calcite.plan.RelOptUtil;
import org.apache.calcite.rel.RelNode;
import org.apache.calcite.rel.type.RelDataTypeSystemImpl;
import org.apache.calcite.sql.*;
import org.apache.calcite.sql.parser.SqlParser;
import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.sql2rel.SqlToRelConverter;
import org.apache.calcite.tools.*;

public class AdmissionProbe {
 static final ObjectMapper JSON=new ObjectMapper();
 static Map<String,Object> failure(Throwable e) {
  if(e instanceof java.lang.reflect.InvocationTargetException && e.getCause()!=null)e=e.getCause();
  var x=new LinkedHashMap<String,Object>(); x.put("class",e.getClass().getName());x.put("message",e.getMessage());
  x.put("stack",Arrays.stream(e.getStackTrace()).map(Object::toString).toList());
  if(e.getCause()!=null) x.put("cause",failure(e.getCause()));return x;
 }
 public static void main(String[] args) throws Exception {
  List<Map<String,Object>> inputs=JSON.readValue(Files.readString(Path.of(args[0])),List.class);
  Map<String,Object> input=inputs.stream().filter(x->args[1].equals(x.get("id"))).findFirst().orElseThrow();
  String sql=(String)input.get("sql");String statement=sql.strip();if(statement.endsWith(";"))statement=statement.substring(0,statement.length()-1);
  var out=new LinkedHashMap<String,Object>();out.put("input",input);out.put("java",System.getProperty("java.version"));
  out.put("calcite",RelNode.class.getPackage().getImplementationVersion());out.put("PATH",System.getenv("PATH"));
  out.put("parser_config",Map.of("quoting","DOUBLE_QUOTE","unquotedCasing","TO_LOWER","quotedCasing","UNCHANGED","caseSensitive",true));
  out.put("schema","stock DemoSchema.create(); no functions or tables added");
  out.put("worker_policy","No solver: JVM PATH restricted to JDK, python3 unavailable. Real stock Analyzer may fail at ProcessBuilder; no stub/modified worker.");
  var config=SqlParser.config().withQuoting(Quoting.DOUBLE_QUOTE).withUnquotedCasing(Casing.TO_LOWER).withQuotedCasing(Casing.UNCHANGED).withCaseSensitive(true);
  SqlNode original=null;String stage="parse";
  try {
   original=SqlParser.create(statement,config).parseQuery();out.put("parse_status","SUCCESS");out.put("parsed_kind",original.getKind().toString());
   if(!original.isA(SqlKind.QUERY))throw new ValidationException("Демо принимает только запросы чтения: SELECT, WITH или VALUES.");
   try(Planner planner=Frameworks.getPlanner(Frameworks.newConfigBuilder().parserConfig(config).defaultSchema(DemoSchema.create())
    .typeSystem(new RelDataTypeSystemImpl(){@Override public int getMaxPrecision(SqlTypeName type){return type==SqlTypeName.TIMESTAMP?6:super.getMaxPrecision(type);}})
    .sqlToRelConverterConfig(SqlToRelConverter.config().withRelBuilderConfigTransform(c->c.withAggregateUnique(true).withSimplify(false))).build())) {
    stage="planner_parse";var parsed=planner.parse(statement);stage="validate";var validated=planner.validate(parsed);out.put("validate_status","SUCCESS");out.put("validated_sql",validated.toString());
    stage="convert";RelNode rel=planner.rel(validated).project();out.put("convert_status","SUCCESS");out.put("plan",RelOptUtil.toString(rel));out.put("row_type",rel.getRowType().getFullTypeString());
    stage="named_rules";var check=Analyzer.class.getDeclaredMethod("checkRules",SqlNode.class,RelNode.class);check.setAccessible(true);out.put("initial_named_rules",check.invoke(null,original,rel));out.put("named_rules_status","SUCCESS");
   }
   out.put("instrumented_frontend_status","COMPLETE_THROUGH_NAMED_RULES");
  }catch(Throwable e){out.put("instrumented_frontend_status","FAILED");out.put("instrumented_failure_stage",stage);out.put("instrumented_failure",failure(e));}
  try {
   var result=new Analyzer().analyze(sql);out.put("actual_analyzer_status","COMPLETE");out.put("actual_analyzer_result",result);
  }catch(Throwable e){out.put("actual_analyzer_status","FAILED");out.put("actual_analyzer_failure",failure(e));out.put("actual_analyzer_stage_attribution","Inspect stock stack; independent frontend stage is evidence, no per-step instrumentation added to Analyzer.");}
  System.out.println(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(out));
 }
}
