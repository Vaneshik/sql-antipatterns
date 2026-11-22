import com.fasterxml.jackson.databind.*;
import io.github.vaneshik.sqlantipatterns.Analyzer;
import io.github.vaneshik.sqlantipatterns.PostgresSchema;
import java.sql.*;
import java.util.*;
import java.nio.file.*;
import org.apache.calcite.jdbc.JavaTypeFactoryImpl;
import org.apache.calcite.util.ImmutableBitSet;

/** Raw capture only; frozen expected outcomes are not consulted. */
public class CorpusAnalyzerProbe {
 static final ObjectMapper JSON=new ObjectMapper();
 static String quote(String part){return "\""+part.replace("\"","\"\"")+"\"";}
 static Object binding(org.apache.calcite.schema.Table table)throws Exception {
  try {var type=Class.forName("io.github.vaneshik.sqlantipatterns.PostgresSchema$RelationBinding");return ((org.apache.calcite.schema.impl.AbstractTable)table).unwrap(type);}
  catch(ClassNotFoundException e){return Map.of("status","stock_no_binding_extension");}
 }
 static List<Map<String,Object>> query(Connection c,String sql,String...args)throws SQLException {
  try(var p=c.prepareStatement(sql)){p.setQueryTimeout(15);for(int i=0;i<args.length;i++)p.setString(i+1,args[i]);try(var rs=p.executeQuery()){
   var out=new ArrayList<Map<String,Object>>();var md=rs.getMetaData();while(rs.next()){var row=new LinkedHashMap<String,Object>();for(int i=1;i<=md.getColumnCount();i++)row.put(md.getColumnLabel(i),rs.getObject(i));out.add(row);}return out;}}
 }
 static Map<String,Object> snapshot(Connection c,String sql)throws SQLException {
  try(var s=c.createStatement()){s.setQueryTimeout(15);try(var rs=s.executeQuery(sql)){
   var md=rs.getMetaData();var meta=new ArrayList<Map<String,Object>>();for(int i=1;i<=md.getColumnCount();i++){var col=new LinkedHashMap<String,Object>();col.put("label",md.getColumnLabel(i));col.put("jdbcType",md.getColumnType(i));col.put("typeName",md.getColumnTypeName(i));col.put("precision",md.getPrecision(i));col.put("scale",md.getScale(i));col.put("nullable",md.isNullable(i));meta.add(col);}
   var rows=new ArrayList<List<Object>>();var nulls=new long[md.getColumnCount()];while(rs.next()){var row=new ArrayList<Object>();for(int i=1;i<=md.getColumnCount();i++){var value=rs.getObject(i);row.add(value);if(value==null)nulls[i-1]++;}rows.add(row);}return Map.of("rows",rows,"rowCount",rows.size(),"metadata",meta,"nullCountsByColumn",nulls);
  }}
 }
 static List<String> explain(Connection c,String sql)throws SQLException {try(var s=c.createStatement()){s.setQueryTimeout(15);try(var rs=s.executeQuery("EXPLAIN (COSTS OFF) "+sql)){var l=new ArrayList<String>();while(rs.next())l.add(rs.getString(1));return l;}}}
 static Map<String,Object> error(Throwable e){var x=new LinkedHashMap<String,Object>();x.put("class",e.getClass().getName());x.put("message",e.getMessage());if(e instanceof SQLException s)x.put("sqlState",s.getSQLState());x.put("stack",Arrays.stream(e.getStackTrace()).limit(10).map(Object::toString).toList());return x;}

 static Map<String,Object> isolated(Connection c,String sql,boolean planning)throws Exception {
  var out=new LinkedHashMap<String,Object>();out.put("sql",sql);out.put("observedPhase",planning?"plain_explain_parse_or_plan":"select_execute_or_fetch");Savepoint sp=c.setSavepoint();
  try {
   if(planning){try(var s=c.createStatement()){s.setQueryTimeout(15);try(var rs=s.executeQuery("EXPLAIN (FORMAT JSON,VERBOSE) "+sql)){rs.next();out.put("plan",JSON.readTree(rs.getString(1)));}}}
   else out.put("result",snapshot(c,sql));
   out.put("status","success");out.put("sqlstate","00000");
  }catch(SQLException e){out.put("status","error");out.put("sqlstate",e.getSQLState());out.put("error",error(e));}
  finally {c.rollback(sp);c.releaseSavepoint(sp);out.put("savepointRestored",true);}
  out.put("connectionAliveAfterRestore",query(c,"SELECT 1 AS alive"));return out;
 }
 static Map<String,Object> variant(Connection c,String sql)throws Exception {
  var out=new LinkedHashMap<String,Object>();out.put("plainExplain",isolated(c,sql,true));out.put("actualExecution",isolated(c,sql,false));return out;
 }
 static void save(Map<String,Object> out,String id)throws Exception {Files.createDirectories(Path.of("captures",System.getProperty("vkr017.arm")));JSON.writerWithDefaultPrettyPrinter().writeValue(Path.of("captures",System.getProperty("vkr017.arm"),id+".json").toFile(),out);}
 public static void main(String[] args)throws Exception {
  if(args.length!=4||!args[2].matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/postgres\\?user=vkr017"))throw new IllegalArgumentException("scratch loopback only");
  var out=new LinkedHashMap<String,Object>();out.put("experiment","EXP-017-RESOLVED-RELATION-IDENTITY");out.put("case",args[1]);out.put("arm",System.getProperty("vkr017.arm"));String phase="input";
  try {
   JsonNode corpus=JSON.readTree(Path.of(args[0]).toFile());JsonNode spec=null;for(var n:corpus.path("cases"))if(n.path("id").asText().equals(args[1]))spec=n;if(spec==null)throw new IllegalArgumentException("unknown case");String sql=spec.path("query").asText();out.put("query",sql);
   phase="connect";try(var c=DriverManager.getConnection(args[2])) {
    out.put("server",query(c,"SELECT current_setting('data_directory') AS data_directory,current_setting('listen_addresses') AS listen_addresses,current_setting('port') AS port,version() AS version"));
    if(!args[3].equals(((List<Map<String,Object>>)out.get("server")).getFirst().get("data_directory")))throw new IllegalStateException("Not this scratchcluster");out.put("jdbcDriverVersion",c.getMetaData().getDriverVersion());c.setAutoCommit(false);
    try {
     phase="setup";try(var s=c.createStatement()){s.setQueryTimeout(15);s.execute("SET LOCAL statement_timeout='15s'");for(var stmt:spec.path("setup_sql"))s.execute(stmt.asText());}out.put("setupStatus","success");
     phase="original";out.put("original",variant(c,sql));save(out,args[1]);
     phase="loader_and_analyzer";Savepoint analyzerSave=c.setSavepoint();String emitted=null;
     try {
      var schema=PostgresSchema.load(c,sql);var loaded=new ArrayList<Map<String,Object>>();
      for(var t:spec.path("tables")) {
       String sn=t.path("schema").asText(),tn=t.path("name").asText(),q=quote(sn)+"."+quote(tn);var m=new LinkedHashMap<String,Object>();m.put("schema",sn);m.put("table",tn);m.put("attributes",query(c,"SELECT attnum,attname,attnotnull FROM pg_catalog.pg_attribute WHERE attrelid=pg_catalog.to_regclass(?) AND attnum>0 AND NOT attisdropped ORDER BY attnum",q));m.put("constraints",query(c,"SELECT oid,conname,contype,conkey::text,convalidated,condeferrable FROM pg_catalog.pg_constraint WHERE conrelid=pg_catalog.to_regclass(?) ORDER BY oid",q));
       var sub=schema.getSubSchema(sn);var table=sub==null?null:sub.getTable(tn);if(table==null){m.put("loaded",false);}else{m.put("loaded",true);var fields=new ArrayList<Map<String,Object>>();for(var f:table.getRowType(new JavaTypeFactoryImpl()).getFieldList())fields.add(Map.of("name",f.getName(),"type",f.getType().getFullTypeString(),"nullable",f.getType().isNullable()));m.put("fields",fields);m.put("keys",table.getStatistic().getKeys().stream().map(ImmutableBitSet::asList).toList());m.put("binding",binding(table));}loaded.add(m);
      }out.put("loadedMetadata",loaded);out.put("loaderStatus","success");
      phase="analyzer";var a=new Analyzer().analyze(sql,schema);out.put("initialRules",a.rules());out.put("initialProperties",a.properties());out.put("initialPlan",a.plan());out.put("initialTree",a.tree());out.put("finalRules",a.optimized().rules());out.put("finalProperties",a.optimized().properties());out.put("finalPlan",a.optimized().plan());out.put("finalTree",a.optimized().tree());out.put("changed",a.optimized().changed());emitted=a.optimized().sql().strip().replaceFirst(";$","");out.put("emittedSql",emitted);out.put("analyzerStatus","success");
     }catch(Exception e){c.rollback(analyzerSave);out.put("analyzerStatus","error");out.put("analyzerErrorPhase",phase);out.put("analyzerError",error(e));}finally{c.releaseSavepoint(analyzerSave);}save(out,args[1]);
     if(emitted!=null){phase="actual_emitted";out.put("actualEmitted",variant(c,emitted));}else out.put("actualEmitted",Map.of("status","unavailable_no_analyzer_output"));save(out,args[1]);
     phase="authored_reference";String reference=spec.has("authored_reference_sql")?spec.path("authored_reference_sql").asText():spec.path("candidates").get(0).path("sql").asText();out.put("authoredReferenceSql",reference);out.put("authoredReference",variant(c,reference));save(out,args[1]);
     if(emitted!=null && ((Map<?,?>)((Map<?,?>)out.get("original")).get("actualExecution")).get("status").equals("success") && ((Map<?,?>)((Map<?,?>)out.get("actualEmitted")).get("actualExecution")).get("status").equals("success")) {
      phase="bag_oracle";String d="SELECT count(*) AS differences FROM ((("+sql+") EXCEPT ALL ("+emitted+")) UNION ALL (("+emitted+") EXCEPT ALL ("+sql+"))) difference";out.put("bagOracle",isolated(c,d,false));
     }else out.put("bagOracle",Map.of("status","not_applicable_error_or_no_output"));
     out.put("captureStatus","completed");
    }finally{c.rollback();out.put("transactionRolledBack",true);}
   }
  }catch(Exception e){out.put("captureStatus","error");out.put("errorPhase",phase);out.put("error",error(e));}
  save(out,args[1]);System.out.println(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(out));
 }
}
