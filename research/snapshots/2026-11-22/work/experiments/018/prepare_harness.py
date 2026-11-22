from pathlib import Path
import json,hashlib,datetime,shutil
W=Path('vkr-research/work');P=W/'experiments/018'
old=(W/'experiments/017/CorpusAnalyzerProbe.java').read_text()
start=old[old.index(' static List<Map<String,Object>> query'):old.index(' static void save')]
header='''import com.fasterxml.jackson.databind.*;
import io.github.vaneshik.sqlantipatterns.Analyzer;
import io.github.vaneshik.sqlantipatterns.PostgresSchema;
import java.sql.*;
import java.util.*;
import java.nio.file.*;
import org.apache.calcite.jdbc.JavaTypeFactoryImpl;
import org.apache.calcite.util.ImmutableBitSet;
public class LifetimeProbe {
 static final ObjectMapper JSON=new ObjectMapper();
 static String quote(String s){return "\\\""+s.replace("\\\"","\\\"\\\"")+"\\\"";}
'''
body=r'''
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
'''
(P/'LifetimeProbe.java').write_text(header+start+body)
s=(W/'experiments/017/run.sh').read_text().replace('vkr017','vkr018').replace('corpus/017','corpus/018')
s=s.replace('for arm in stock patched; do\n      mvn -o -q -f "$arm/pom.xml" compile >&2\n    done','mvn -o -q -f stock/pom.xml compile >&2').replace('CorpusAnalyzerProbe.java','LifetimeProbe.java')
oldblock='''      for arm in stock patched; do
        cp_probe="$arm/target/classes:$cp_jars"
        if timeout --kill-after=5s 60s java -Dvkr018.arm="$arm" -Dvkr018.requestDir="requests/$arm/$case_id" -cp "$cp_probe:." CorpusAnalyzerProbe /corpus/corpus.json "$case_id" "$1" "$2" >"raw/$arm/$case_id.json" 2>"raw/$arm/$case_id.stderr"; then code=0; else code=$?; fi
        echo "$code" >"raw/$arm/$case_id.exit"
      done'''
newblock='''      cp_probe="stock/target/classes:$cp_jars"
      if timeout --kill-after=5s 60s java -cp "$cp_probe:." LifetimeProbe /corpus/corpus.json "$case_id" "$1" "$2" >"raw/$case_id.json" 2>"raw/$case_id.stderr"; then code=0; else code=$?; fi
      echo "$code" >"raw/$case_id.exit"'''
assert oldblock in s;s=s.replace(oldblock,newblock);(P/'run.sh').write_text(s);shutil.copy2(W/'experiments/017/finalize_cleanup.py',P/'finalize_cleanup.py')
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest();source={str(f.relative_to(P/'stock')):sha(f) for f in sorted((P/'stock/src/main').rglob('*')) if f.is_file()};assert all(sha(Path('sql-antipatterns-source/demo')/name)==h for name,h in source.items())
freeze={'pre_runtime':True,'at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'source_commit':'7924e9dbd3fd9c8572492f7208144d6aec8e822d','unmodified_stock_src_main':source,'harness':{name:sha(P/name)for name in ['LifetimeProbe.java','run.sh','finalize_cleanup.py','prepare.py','prepare_harness.py','contract.md','case-order.txt']},'corpus_sha256':sha(W/'corpus/018/corpus.json'),'actual_processes':3,'connections_per_process':2,'JVM_timeout_seconds':60,'statement_timeout_seconds':15,'lock_timeout_seconds':3,'no_target_select_or_explain_before_scheduled_change':True};(P/'execution-freeze.json').write_text(json.dumps(freeze,indent=2)+'\n');print('018executionfreeze saved;stockexact;readycompile')
