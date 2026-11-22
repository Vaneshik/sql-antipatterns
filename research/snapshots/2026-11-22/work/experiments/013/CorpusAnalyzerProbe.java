import com.fasterxml.jackson.databind.*;
import io.github.vaneshik.sqlantipatterns.Analyzer;
import io.github.vaneshik.sqlantipatterns.PostgresSchema;
import java.sql.*;
import java.util.*;
import java.nio.file.*;
import org.apache.calcite.jdbc.JavaTypeFactoryImpl;
import org.apache.calcite.util.ImmutableBitSet;

/** Raw capture only: reads setup/query/table descriptors, never expected labels or outcomes. */
public class CorpusAnalyzerProbe {
 static final ObjectMapper JSON=new ObjectMapper();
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
 static Map<String,Integer> bag(Object object)throws Exception {var out=new TreeMap<String,Integer>();for(Object row:(List<?>)object)out.merge(JSON.writeValueAsString(row),1,Integer::sum);return out;}
 static void saveCapture(Map<String,Object> out,String id)throws Exception {Files.createDirectories(Path.of("captures"));JSON.writerWithDefaultPrettyPrinter().writeValue(Path.of("captures",id+".json").toFile(),out);}
 public static void main(String[] args)throws Exception {
  if(args.length!=4||!args[2].matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/postgres\\?user=vkr013"))throw new IllegalArgumentException("scratch loopback only");
  var out=new LinkedHashMap<String,Object>();out.put("experiment","EXP-013-EXECUTOR-PILOT");out.put("case",args[1]);String phase="input";
  try {
   JsonNode corpus=JSON.readTree(Path.of(args[0]).toFile());JsonNode spec=null;for(var node:corpus.path("cases"))if(node.path("id").asText().equals(args[1]))spec=node;if(spec==null)throw new IllegalArgumentException("unknown case");
   String sql=spec.path("query").asText();out.put("query",sql);out.put("arm",spec.path("arm").asText());out.put("family",spec.path("family").asText());
   phase="connect";try(var c=DriverManager.getConnection(args[2])){
    out.put("server",query(c,"SELECT current_setting('data_directory') AS data_directory,current_setting('listen_addresses') AS listen_addresses,current_setting('port') AS port,version() AS version"));
    if(!args[3].equals(((List<Map<String,Object>>)out.get("server")).getFirst().get("data_directory")))throw new IllegalStateException("Not this scratch cluster");out.put("jdbcDriverVersion",c.getMetaData().getDriverVersion());out.put("settings",query(c,"SELECT name,setting,unit,source,pending_restart FROM pg_settings ORDER BY name"));out.put("hostLoadBefore",Files.readString(Path.of("/proc/loadavg")));c.setAutoCommit(false);
    try {
     phase="setup";try(var s=c.createStatement()){s.setQueryTimeout(15);s.execute("SET LOCAL statement_timeout='15s'");for(var stmt:spec.path("setup_sql"))s.execute(stmt.asText());}out.put("setupStatus","success");
     phase="original_execution";out.put("original",snapshot(c,sql));out.put("originalExplain",explain(c,sql));
     phase="loader";var schema=PostgresSchema.load(c,sql);var loaded=new ArrayList<Map<String,Object>>();
     for(var t:spec.path("tables")){
      String sn=t.path("schema").asText(),tn=t.path("name").asText(),qualified=sn+"."+tn;var m=new LinkedHashMap<String,Object>();m.put("schema",sn);m.put("table",tn);
      m.put("attributes",query(c,"SELECT attnum,attname,attnotnull FROM pg_catalog.pg_attribute WHERE attrelid=pg_catalog.to_regclass(?) AND attnum>0 AND NOT attisdropped ORDER BY attnum",qualified));
      m.put("constraints",query(c,"SELECT oid,conname,contype,conkey::text,convalidated,condeferrable,condeferred,to_jsonb(p)->>'conenforced' AS conenforced FROM pg_catalog.pg_constraint p WHERE conrelid=pg_catalog.to_regclass(?) ORDER BY oid",qualified));
      m.put("indexes",query(c,"SELECT indexrelid,indisunique,indisvalid,indisready,indimmediate,indnullsnotdistinct,indkey::text FROM pg_catalog.pg_index WHERE indrelid=pg_catalog.to_regclass(?) ORDER BY indexrelid",qualified));
      var sub=schema.getSubSchema(sn);var table=sub==null?null:sub.getTable(tn);if(table==null){m.put("loaded",false);}else{m.put("loaded",true);var fields=new ArrayList<Map<String,Object>>();for(var f:table.getRowType(new JavaTypeFactoryImpl()).getFieldList())fields.add(Map.of("name",f.getName(),"type",f.getType().getFullTypeString(),"nullable",f.getType().isNullable()));m.put("fields",fields);m.put("keys",table.getStatistic().getKeys().stream().map(ImmutableBitSet::asList).toList());try { m.put("conditionalMetadata",((org.apache.calcite.schema.impl.AbstractTable)table).unwrap(Class.forName("io.github.vaneshik.sqlantipatterns.PostgresSchema$ConditionalMetadata"))); } catch(ClassNotFoundException expectedStock) { m.put("conditionalMetadata","stock: no sidecar class"); }}loaded.add(m);
     }out.put("loadedMetadata",loaded);out.put("loaderStatus","success");
     phase="analyzer";var advice=new Analyzer().analyze(sql,schema);out.put("initialRules",advice.rules());out.put("initialProperties",advice.properties());out.put("initialPlan",advice.plan());out.put("initialTree",advice.tree());out.put("finalRules",advice.optimized().rules());out.put("finalProperties",advice.optimized().properties());out.put("finalPlan",advice.optimized().plan());out.put("finalTree",advice.optimized().tree());out.put("changed",advice.optimized().changed());String finalSql=advice.optimized().sql().strip().replaceFirst(";$","");out.put("emittedSql",finalSql);out.put("analyzerStatus","success");
     var save=c.setSavepoint("before_output");
     try {phase="emitted_execution";out.put("emitted",snapshot(c,finalSql));out.put("emittedExplain",explain(c,finalSql));out.put("emittedStatus","success");
      phase="bag_oracle";String d="SELECT count(*) AS differences FROM ((("+sql+") EXCEPT ALL ("+finalSql+")) UNION ALL (("+finalSql+") EXCEPT ALL ("+sql+"))) difference";out.put("bagDifference",query(c,d));out.put("oracleStatus","success");
     }catch(Exception e){c.rollback(save);out.put("outputErrorPhase",phase);out.put("outputError",error(e));out.put("emittedStatus",phase.equals("emitted_execution")?"error":"success");out.put("oracleStatus","incomplete");}
     phase="reference_or_mutation";String mutantSql=spec.path("reference_sql").asText();out.put("authoredDedupRemovedSql",mutantSql);out.put("authoredDedupRemoved",snapshot(c,mutantSql));String mutationDifference="SELECT count(*) AS differences FROM ((("+sql+") EXCEPT ALL ("+mutantSql+")) UNION ALL (("+mutantSql+") EXCEPT ALL ("+sql+"))) difference";out.put("authoredDedupRemovedBagDifference",query(c,mutationDifference));out.put("authoredReferenceStatus","executed");
     phase="correctness_gate";
     var original=(Map<String,Object>)out.get("original");var emitted=(Map<String,Object>)out.get("emitted");var reference=(Map<String,Object>)out.get("authoredDedupRemoved");
     boolean correct=out.get("oracleStatus").equals("success") && ((Number)((Map<?,?>)((List<?>)out.get("bagDifference")).getFirst()).get("differences")).longValue()==0
       && bag(original.get("rows")).equals(bag(emitted.get("rows"))) && bag(original.get("rows")).equals(bag(reference.get("rows")))
       && original.get("metadata").equals(emitted.get("metadata")) && original.get("metadata").equals(reference.get("metadata"))
       && ((Number)original.get("rowCount")).longValue()==spec.path("expected_row_count").asLong()
       && advice.optimized().changed() && !java.util.regex.Pattern.compile("\\b"+(spec.path("family").asText().equals("unused_left_join_control")?"JOIN":"DISTINCT")+"\\b",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(finalSql).find();
     out.put("correctnessGatePassed",correct);saveCapture(out,args[1]);
     if(!correct)throw new IllegalStateException("Predeclared correctness gate failed; timing prohibited");
     phase="timing";var records=new ArrayList<Map<String,Object>>();out.put("timings",records);
     for(String stage:List.of("warmup","measured")) {
      int count=stage.equals("warmup")?corpus.path("warmup_pairs").asInt():corpus.path("measured_pairs").asInt();
      for(int pair=0;pair<count;pair++)for(String variant:pair%2==0?List.of("original","emitted"):List.of("emitted","original")) {
       var rec=new LinkedHashMap<String,Object>();rec.put("stage",stage);rec.put("pair",pair);rec.put("variant",variant);rec.put("orderWithinPair",(pair%2==0)==variant.equals("original")?0:1);
       String timedSql=variant.equals("original")?sql:finalSql;rec.put("sql",timedSql);
       try(var st=c.createStatement()){st.setQueryTimeout(15);try(var rs=st.executeQuery("EXPLAIN (ANALYZE, BUFFERS, TIMING OFF, FORMAT JSON) "+timedSql)){rs.next();rec.put("explain",JSON.readTree(rs.getString(1)));}}
       Files.createDirectories(Path.of("timings",args[1]));JSON.writerWithDefaultPrettyPrinter().writeValue(Path.of("timings",args[1],stage+"-"+pair+"-"+variant+".json").toFile(),rec);records.add(rec);saveCapture(out,args[1]);
      }
     }
     out.put("hostLoadAfter",Files.readString(Path.of("/proc/loadavg")));out.put("captureStatus","completed");
    }finally{c.rollback();out.put("transactionRolledBack",true);}
   }
  }catch(Exception e){out.put("captureStatus","error");out.put("errorPhase",phase);out.put("error",error(e));}
  saveCapture(out,args[1]);System.out.println(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(out));
 }
}
