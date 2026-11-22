import com.fasterxml.jackson.databind.*;
import io.github.vaneshik.sqlantipatterns.Analyzer;
import io.github.vaneshik.sqlantipatterns.PostgresSchema;
import java.sql.*;
import java.util.*;
import java.nio.file.*;
import org.apache.calcite.jdbc.JavaTypeFactoryImpl;
import org.apache.calcite.util.ImmutableBitSet;
public class LifetimeProbe {
 static final ObjectMapper JSON=new ObjectMapper();
 static String quote(String s){return "\""+s.replace("\"","\"\"")+"\"";}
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

 static Map<String,Object> context(Connection c)throws Exception {
  var out=new LinkedHashMap<String,Object>();out.put("autoCommit",c.getAutoCommit());out.put("jdbcIsolation",c.getTransactionIsolation());out.put("readOnly",c.isReadOnly());out.put("session",query(c,"SELECT pg_backend_pid() AS backend_pid,current_database() AS database,current_setting('transaction_isolation') AS isolation,current_setting('search_path') AS search_path,current_setting('statement_timeout') AS statement_timeout,current_setting('lock_timeout') AS lock_timeout,pg_current_snapshot()::text AS snapshot"));return out;
 }
 static Map<String,Object> catalog(Connection c,String name)throws Exception {
  var out=new LinkedHashMap<String,Object>();out.put("lookupName",name);
  out.put("binding",query(c,"SELECT cl.oid::bigint AS oid,ns.nspname AS schema,cl.relname AS relation FROM pg_catalog.pg_class cl JOIN pg_catalog.pg_namespace ns ON ns.oid=cl.relnamespace WHERE cl.oid=pg_catalog.to_regclass(?)",name));
  out.put("columns",query(c,"SELECT attnum,attname,attnotnull,atttypid::bigint AS type_oid,atttypmod FROM pg_catalog.pg_attribute WHERE attrelid=pg_catalog.to_regclass(?) AND attnum>0 AND NOT attisdropped ORDER BY attnum",name));
  out.put("constraints",query(c,"SELECT oid::bigint AS oid,conname,contype,conkey::text,convalidated,condeferrable,condeferred FROM pg_catalog.pg_constraint WHERE conrelid=pg_catalog.to_regclass(?) ORDER BY oid",name));
  out.put("indexes",query(c,"SELECT indexrelid::bigint,indisunique,indisvalid,indisready,indimmediate,indkey::text,indpred IS NULL AS full_index,indexprs IS NULL AS nonexpression FROM pg_catalog.pg_index WHERE indrelid=pg_catalog.to_regclass(?) ORDER BY indexrelid",name));return out;
 }
 static Map<String,Object> analyze(Connection c,String sql,JsonNode spec)throws Exception {
  var out=new LinkedHashMap<String,Object>();out.put("context",context(c));var schema=PostgresSchema.load(c,sql);var loaded=new ArrayList<Map<String,Object>>();
  for(var t:spec.path("tables")){var m=new LinkedHashMap<String,Object>();String sn=t.path("schema").asText(),tn=t.path("name").asText();m.put("schema",sn);m.put("table",tn);var sub=schema.getSubSchema(sn);var table=sub==null?null:sub.getTable(tn);m.put("loaded",table!=null);if(table!=null){var fields=new ArrayList<Map<String,Object>>();for(var f:table.getRowType(new JavaTypeFactoryImpl()).getFieldList())fields.add(Map.of("name",f.getName(),"type",f.getType().getFullTypeString(),"nullable",f.getType().isNullable()));m.put("fields",fields);m.put("keys",table.getStatistic().getKeys().stream().map(ImmutableBitSet::asList).toList());}loaded.add(m);}out.put("loadedMetadata",loaded);
  var a=new Analyzer().analyze(sql,schema);out.put("initialRules",a.rules());out.put("initialProperties",a.properties());out.put("initialPlan",a.plan());out.put("initialTree",a.tree());out.put("finalRules",a.optimized().rules());out.put("finalProperties",a.optimized().properties());out.put("finalPlan",a.optimized().plan());out.put("changed",a.optimized().changed());out.put("actualEmittedSQL",a.optimized().sql());return out;
 }
 static void save(Map<String,Object> out,String id)throws Exception {JSON.writerWithDefaultPrettyPrinter().writeValue(Path.of("captures",id+".json").toFile(),out);}
 static void event(Map<String,Object> out,String id,String actor,String name,Map<String,Object> details)throws Exception {
  var events=(List<Map<String,Object>>)out.get("events");var e=new LinkedHashMap<String,Object>();e.put("sequence",events.size());e.put("utc",java.time.Instant.now().toString());e.put("monotonicNanos",System.nanoTime());e.put("actor",actor);e.put("event",name);e.put("details",details);events.add(e);save(out,id);
 }
 static void statements(Connection c,JsonNode sqls)throws Exception {try(var s=c.createStatement()){s.setQueryTimeout(15);for(var sql:sqls)s.execute(sql.asText());}}
 public static void main(String[] args)throws Exception {
  if(args.length!=4||!args[2].matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/postgres\\?user=vkr018"))throw new IllegalArgumentException("scratchloopbackonly");
  var out=new LinkedHashMap<String,Object>();out.put("experiment","EXP-018-METADATA-EVIDENCE-LIFETIME");out.put("case",args[1]);out.put("events",new ArrayList<Map<String,Object>>());String phase="input";
  try {
   JsonNode spec=null;for(var n:JSON.readTree(Path.of(args[0]).toFile()).path("cases"))if(n.path("id").asText().equals(args[1]))spec=n;if(spec==null)throw new IllegalArgumentException("unknowncase");String sql=spec.path("query").asText(),lookup=spec.path("lookup_name").asText();out.put("query",sql);
   phase="connect";try(var a=DriverManager.getConnection(args[2]);var b=DriverManager.getConnection(args[2])){
    var servers=new ArrayList<Object>();for(var c:List.of(a,b)){var info=query(c,"SELECT current_setting('data_directory') AS data_directory,current_setting('listen_addresses') AS listen_addresses,current_setting('port') AS port,version() AS version,pg_backend_pid() AS backend_pid");if(!args[3].equals(info.getFirst().get("data_directory")))throw new IllegalStateException("notthisscratchcluster");servers.add(info);try(var s=c.createStatement()){s.execute("SET statement_timeout='15s'");s.execute("SET lock_timeout='3s'");}}out.put("servers",servers);out.put("jdbcDriverVersion",a.getMetaData().getDriverVersion());String bpid=query(b,"SELECT pg_backend_pid() AS pid").getFirst().get("pid").toString();
    boolean setupCommitted=false;
    try {
     phase="B_setup";b.setAutoCommit(false);statements(b,spec.path("setup_B_sql"));b.commit();b.setAutoCommit(true);setupCommitted=true;event(out,args[1],"B","fixture_commit",Map.of("context",context(b),"sql",spec.path("setup_B_sql")));
     phase="A_preanalysis";try(var s=a.createStatement()){s.execute(spec.path("A_before_analysis_sql").asText());}out.put("beforeAnalysis",Map.of("context",context(a),"catalog",catalog(a,lookup)));event(out,args[1],"A","before_analysis_autocommit",Map.of("no_user_table_query_or_explain_yet",true));
     phase="A_initial_analysis";var initial=analyze(a,sql,spec);out.put("initialAnalysis",initial);String stored=(String)initial.get("actualEmittedSQL");out.put("storedActualCandidateSQL",stored);event(out,args[1],"A","initial_analysis_saved_actual_SQL",Map.of("context",context(a),"candidate",stored));
     out.put("locksBeforeScheduledChange",query(a,"SELECT pid,locktype,relation::bigint AS relation_oid,mode,granted FROM pg_catalog.pg_locks WHERE pid IN (pg_backend_pid(),?::int) ORDER BY pid,relation,mode",bpid));save(out,args[1]);
     phase="B_scheduled_mutation";if(spec.path("B_after_analysis_sql").size()>0){b.setAutoCommit(false);event(out,args[1],"B","mutation_begin",Map.of("context",context(b),"sql",spec.path("B_after_analysis_sql")));try{statements(b,spec.path("B_after_analysis_sql"));b.commit();out.put("mutationStatus","committed");event(out,args[1],"B","mutation_commit",Map.of("context",context(b)));}catch(SQLException e){b.rollback();out.put("mutationStatus","error_rolled_back");out.put("mutationError",error(e));event(out,args[1],"B","mutation_error_rollback",Map.of("error",error(e)));}finally{b.setAutoCommit(true);}}else{out.put("mutationStatus","not_requested");event(out,args[1],"B","mutation_noop",Map.of("context",context(b)));}
     phase="A_session_change";statements(a,spec.path("A_after_analysis_sql"));event(out,args[1],"A","session_change_complete",Map.of("sql",spec.path("A_after_analysis_sql"),"context",context(a)));out.put("afterChangeBeforeExecution",Map.of("context",context(a),"catalog",catalog(a,lookup)));save(out,args[1]);
     phase="A_postchange_execution";a.setAutoCommit(false);event(out,args[1],"A","postchange_execution_begin",Map.of("context",context(a),"B_writes_until_oracle_complete",false));
     try {
      out.put("executionCatalogBefore",catalog(a,lookup));out.put("originalPostchange",variant(a,sql));save(out,args[1]);out.put("storedCandidatePostchange",variant(a,stored));save(out,args[1]);
      String candidateForWrapper=stored.strip().replaceFirst(";$","");String d="SELECT count(*) AS differences FROM ((("+sql+") EXCEPT ALL ("+candidateForWrapper+")) UNION ALL (("+candidateForWrapper+") EXCEPT ALL ("+sql+"))) difference";
      var original=(Map<?,?>)((Map<?,?>)out.get("originalPostchange")).get("actualExecution");var candidate=(Map<?,?>)((Map<?,?>)out.get("storedCandidatePostchange")).get("actualExecution");
      if(original.get("status").equals("success")&&candidate.get("status").equals("success"))out.put("bagOracle",isolated(a,d,false));else out.put("bagOracle",Map.of("status","not_applicable_errors"));
      out.put("executionCatalogAfter",catalog(a,lookup));
     }finally{a.rollback();out.put("executionTransactionRolledBack",true);a.setAutoCommit(true);event(out,args[1],"A","execution_rollback_autocommit_restored",Map.of("context",context(a)));}
     phase="A_fresh_analysis";out.put("freshAnalysis",analyze(a,sql,spec));out.put("freshCatalog",catalog(a,lookup));event(out,args[1],"A","fresh_analysis_complete_separate_boundary",Map.of("context",context(a)));out.put("captureStatus","completed");
    }finally {
     if(!a.getAutoCommit()){a.rollback();a.setAutoCommit(true);}if(!b.getAutoCommit()){b.rollback();b.setAutoCommit(true);}
     if(setupCommitted){try{b.setAutoCommit(false);statements(b,spec.path("cleanup_B_sql"));b.commit();out.put("fixtureCleanupStatus","committed");event(out,args[1],"B","fixture_cleanup_commit",Map.of("sql",spec.path("cleanup_B_sql")));}catch(Exception e){b.rollback();out.put("fixtureCleanupStatus","error");out.put("fixtureCleanupError",error(e));}finally{b.setAutoCommit(true);}}
    }
   }
  }catch(Exception e){out.put("captureStatus","error");out.put("errorPhase",phase);out.put("error",error(e));}
  save(out,args[1]);System.out.println(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(out));
 }
}
