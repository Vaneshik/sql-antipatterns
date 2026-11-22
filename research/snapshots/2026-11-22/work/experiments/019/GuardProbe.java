import com.fasterxml.jackson.databind.*;
import io.github.vaneshik.sqlantipatterns.Analyzer;
import io.github.vaneshik.sqlantipatterns.PostgresSchema;
import java.sql.*;
import java.util.*;
import java.nio.file.*;
import org.apache.calcite.jdbc.JavaTypeFactoryImpl;
import org.apache.calcite.util.ImmutableBitSet;
import org.apache.calcite.sql.*;
import org.apache.calcite.sql.parser.SqlParser;
import org.apache.calcite.avatica.util.Casing;
import org.apache.calcite.avatica.util.Quoting;
public class GuardProbe {
 static final ObjectMapper JSON=new ObjectMapper();
 static boolean guardMonitor=false;
 static long guardOid;
 static int ownerPid;
 static String guardName,ownerPath;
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
  var out=new LinkedHashMap<String,Object>();out.put("sql",sql);out.put("observedPhase",planning?"plain_explain_parse_or_plan":"select_execute_or_fetch");if(guardMonitor)out.put("guardBefore",requireGuard(c));Savepoint sp=c.setSavepoint();
  try {
   if(planning){try(var s=c.createStatement()){s.setQueryTimeout(15);try(var rs=s.executeQuery("EXPLAIN (FORMAT JSON,VERBOSE) "+sql)){rs.next();out.put("plan",JSON.readTree(rs.getString(1)));}}}
   else out.put("result",snapshot(c,sql));
   out.put("status","success");out.put("sqlstate","00000");
  }catch(SQLException e){out.put("status","error");out.put("sqlstate",e.getSQLState());out.put("error",error(e));}
  finally {c.rollback(sp);c.releaseSavepoint(sp);out.put("savepointRestored",true);if(guardMonitor)out.put("guardAfterRollback",requireGuard(c));}
  out.put("connectionAliveAfterRestore",query(c,"SELECT 1 AS alive"));return out;
 }
 static Map<String,Object> variant(Connection c,String sql)throws Exception {
  var out=new LinkedHashMap<String,Object>();out.put("plainExplain",isolated(c,sql,true));out.put("actualExecution",isolated(c,sql,false));return out;
 }

 static Map<String,Object> context(Connection c)throws Exception {
  var out=new LinkedHashMap<String,Object>();out.put("autoCommit",c.getAutoCommit());out.put("jdbcIsolation",c.getTransactionIsolation());out.put("readOnly",c.isReadOnly());out.put("session",query(c,"SELECT pg_backend_pid() AS backend_pid,current_database() AS database,current_setting('transaction_isolation') AS isolation,current_setting('search_path') AS search_path,current_setting('statement_timeout') AS statement_timeout,current_setting('lock_timeout') AS lock_timeout,pg_current_snapshot()::text AS snapshot"));return out;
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

 static long number(Object x){return ((Number)x).longValue();}
 static boolean yes(Map<String,Object> m,String key){return Boolean.TRUE.equals(m.get(key));}
 static String sha(String s)throws Exception{return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8)));}
 static Map<String,Object> shape(String sql,JsonNode spec)throws Exception {
  String text=sql.strip().replaceFirst(";$","");SqlNode parsed=SqlParser.create(text,SqlParser.config().withQuoting(Quoting.DOUBLE_QUOTE).withUnquotedCasing(Casing.TO_LOWER).withQuotedCasing(Casing.UNCHANGED).withCaseSensitive(true)).parseQuery();
  var checks=new LinkedHashMap<String,Boolean>();boolean select=parsed instanceof SqlSelect;checks.put("plainSelect",select);boolean distinct=false;
  if(select){var q=(SqlSelect)parsed;distinct=q.isDistinct();checks.put("qualifiedExactTarget",q.getFrom() instanceof SqlIdentifier id && id.names.equals(List.of(spec.path("schema").asText(),spec.path("table").asText())));checks.put("noOtherClauses",q.getWhere()==null&&q.getGroup()==null&&q.getHaving()==null&&q.getQualify()==null&&q.getWindowList().isEmpty()&&(q.getOrderList()==null||q.getOrderList().isEmpty())&&q.getOffset()==null&&q.getFetch()==null&&!q.hasHints());var list=q.getSelectList();boolean projection=false;if(list.size()==1&&list.get(0) instanceof SqlCall call&&call.getKind()==SqlKind.AS&&call.operandCount()==2){projection=call.operand(0) instanceof SqlIdentifier id&&id.names.equals(List.of("id"))&&call.operand(1) instanceof SqlIdentifier alias&&alias.names.equals(List.of("item_id"));}checks.put("rawIdAliasOnly",projection);var modifiers=(SqlNodeList)q.getOperandList().get(0);checks.put("onlyDistinctOrNoModifier",modifiers.size()==(distinct?1:0));}
  return Map.of("checks",checks,"safe",checks.values().stream().allMatch(Boolean::booleanValue),"distinct",distinct,"canonicalAST",parsed.toString());
 }
 static Map<String,Object> catalog(Connection c,String target)throws Exception {
  var out=new LinkedHashMap<String,Object>();out.put("lookupName",target);
  out.put("relation",query(c,"SELECT c.oid::bigint AS oid,n.nspname AS schema,c.relname AS relation,c.relkind::text,c.relpersistence::text,c.relispartition,c.relrowsecurity,c.relforcerowsecurity,EXISTS(SELECT 1 FROM pg_catalog.pg_inherits h WHERE h.inhparent=c.oid OR h.inhrelid=c.oid) AS inheritance FROM pg_catalog.pg_class c JOIN pg_catalog.pg_namespace n ON n.oid=c.relnamespace WHERE c.oid=pg_catalog.to_regclass(?)",target));
  out.put("columns",query(c,"SELECT a.attnum,a.attname,a.attnotnull,a.atttypid::bigint AS type_oid,a.atttypmod,t.typname,n.nspname AS type_schema,a.attgenerated::text,a.attidentity::text FROM pg_catalog.pg_attribute a JOIN pg_catalog.pg_type t ON t.oid=a.atttypid JOIN pg_catalog.pg_namespace n ON n.oid=t.typnamespace WHERE a.attrelid=pg_catalog.to_regclass(?) AND a.attnum>0 AND NOT a.attisdropped ORDER BY a.attnum",target));
  out.put("notnull",query(c,"SELECT oid::bigint,conname,conkey::text,convalidated,conenforced,conislocal,coninhcount,conparentid::bigint FROM pg_catalog.pg_constraint WHERE conrelid=pg_catalog.to_regclass(?) AND contype='n' ORDER BY oid",target));
  out.put("primaryKey",query(c,"SELECT co.oid::bigint,co.conname,co.conkey::text,co.convalidated,co.conenforced,co.condeferrable,co.condeferred,co.conislocal,co.coninhcount,co.conparentid::bigint,co.conperiod,co.conindid::bigint,i.indisprimary,i.indisunique,i.indisvalid,i.indisready,i.indislive,i.indimmediate,i.indnkeyatts,i.indnatts,i.indkey::text,i.indcollation::text,i.indoption::text,i.indpred IS NULL AS full_index,i.indexprs IS NULL AS nonexpression,am.amname,op.opcname,opn.nspname AS opclass_schema,op.opcintype::bigint,op.opcdefault FROM pg_catalog.pg_constraint co JOIN pg_catalog.pg_index i ON i.indexrelid=co.conindid JOIN pg_catalog.pg_class ix ON ix.oid=i.indexrelid JOIN pg_catalog.pg_am am ON am.oid=ix.relam JOIN pg_catalog.pg_opclass op ON op.oid=i.indclass[0] JOIN pg_catalog.pg_namespace opn ON opn.oid=op.opcnamespace WHERE co.conrelid=pg_catalog.to_regclass(?) AND co.contype='p' ORDER BY co.oid",target));
  return out;
 }
 static Map<String,Object> requireGuard(Connection c)throws Exception {
  var ctx=context(c);var session=((List<Map<String,Object>>)ctx.get("session")).getFirst();var binding=query(c,"SELECT pg_catalog.to_regclass(?)::oid::bigint AS oid",guardName);var locks=query(c,"SELECT pid,relation::bigint AS relation_oid,mode,granted,virtualtransaction FROM pg_catalog.pg_locks WHERE pid=pg_backend_pid() AND relation=pg_catalog.to_regclass(?) AND mode='AccessShareLock' AND granted",guardName);
  boolean valid=!c.getAutoCommit()&&number(session.get("backend_pid"))==ownerPid&&ownerPath.equals(session.get("search_path"))&&number(binding.getFirst().get("oid"))==guardOid&&!locks.isEmpty();var out=new LinkedHashMap<String,Object>();out.put("valid",valid);out.put("context",ctx);out.put("targetOID",guardOid);out.put("locks",locks);if(!valid)throw new IllegalStateException("guard/context no longer valid: "+JSON.writeValueAsString(out));return out;
 }
 static Map<String,Object> eligibility(Connection c,String sql,JsonNode spec,boolean guarded)throws Exception {
  var evidence=catalog(c,spec.path("lookup_name").asText());var syntax=shape(sql,spec);var checks=new LinkedHashMap<String,Boolean>();checks.put("originalNarrowQualifiedDistinct",Boolean.TRUE.equals(syntax.get("safe"))&&Boolean.TRUE.equals(syntax.get("distinct")));checks.put("version18",number(query(c,"SELECT current_setting('server_version_num')::int AS n").getFirst().get("n"))/10000==18);
  var rels=(List<Map<String,Object>>)evidence.get("relation");var cols=(List<Map<String,Object>>)evidence.get("columns");var nns=(List<Map<String,Object>>)evidence.get("notnull");var pks=(List<Map<String,Object>>)evidence.get("primaryKey");Map<String,Object> r=rels.size()==1?rels.getFirst():Map.of(),col=cols.size()==1?cols.getFirst():Map.of(),nn=nns.size()==1?nns.getFirst():Map.of(),pk=pks.size()==1?pks.getFirst():Map.of();
  checks.put("actualTupleMatches",rels.size()==1&&spec.path("schema").asText().equals(r.get("schema"))&&spec.path("table").asText().equals(r.get("relation")));checks.put("ordinaryPermanentNoInheritanceNoRLS",rels.size()==1&&"r".equals(r.get("relkind"))&&"p".equals(r.get("relpersistence"))&&!yes(r,"relispartition")&&!yes(r,"inheritance")&&!yes(r,"relrowsecurity")&&!yes(r,"relforcerowsecurity"));
  checks.put("oneBuiltinInt4IdNotnull",cols.size()==1&&number(col.get("attnum"))==1&&"id".equals(col.get("attname"))&&number(col.get("type_oid"))==23&&number(col.get("atttypmod"))==-1&&"int4".equals(col.get("typname"))&&"pg_catalog".equals(col.get("type_schema"))&&yes(col,"attnotnull")&&"".equals(col.get("attgenerated"))&&"".equals(col.get("attidentity")));
  checks.put("validatedEnforcedLocalNotnull",nns.size()==1&&"{1}".equals(nn.get("conkey"))&&yes(nn,"convalidated")&&yes(nn,"conenforced")&&yes(nn,"conislocal")&&number(nn.get("coninhcount"))==0&&number(nn.get("conparentid"))==0);
  checks.put("PK_present",pks.size()==1);checks.put("PK_validatedEnforcedImmediateLocal",pks.size()==1&&"{1}".equals(pk.get("conkey"))&&yes(pk,"convalidated")&&yes(pk,"conenforced")&&!yes(pk,"condeferrable")&&!yes(pk,"condeferred")&&yes(pk,"conislocal")&&number(pk.get("coninhcount"))==0&&number(pk.get("conparentid"))==0&&!yes(pk,"conperiod"));
  checks.put("PK_indexEligible",pks.size()==1&&yes(pk,"indisprimary")&&yes(pk,"indisunique")&&yes(pk,"indisvalid")&&yes(pk,"indisready")&&yes(pk,"indislive")&&yes(pk,"indimmediate")&&number(pk.get("indnkeyatts"))==1&&number(pk.get("indnatts"))==1&&"1".equals(pk.get("indkey"))&&"0".equals(pk.get("indcollation"))&&"0".equals(pk.get("indoption"))&&yes(pk,"full_index")&&yes(pk,"nonexpression")&&"btree".equals(pk.get("amname"))&&"int4_ops".equals(pk.get("opcname"))&&"pg_catalog".equals(pk.get("opclass_schema"))&&number(pk.get("opcintype"))==23&&yes(pk,"opcdefault"));
  var result=new LinkedHashMap<String,Object>();if(guarded){result.put("guard",requireGuard(c));checks.put("guardedTransactionContext",true);}result.put("lifetimeGuardEnforced",guarded);result.put("checks",checks);result.put("status",checks.values().stream().allMatch(Boolean::booleanValue)?"ADMIT":"REJECT_REWRITE");result.put("reasons",checks.entrySet().stream().filter(e->!e.getValue()).map(Map.Entry::getKey).toList());result.put("syntax",syntax);result.put("catalog",evidence);return result;
 }
 static Map<String,Object> mutate(Connection b,JsonNode sqls,Map<String,Object> out,String cid,String label)throws Exception {
  b.setAutoCommit(false);event(out,cid,"B",label+"_begin",Map.of("context",context(b),"sql",sqls));var result=new LinkedHashMap<String,Object>();
  try{statements(b,sqls);b.commit();b.setAutoCommit(true);result.put("status","committed");result.put("sqlstate","00000");event(out,cid,"B",label+"_commit",Map.of("context",context(b)));}
  catch(SQLException e){b.rollback();b.setAutoCommit(true);result.put("status","error_rolled_back");result.put("sqlstate",e.getSQLState());result.put("error",error(e));event(out,cid,"B",label+"_error_rollback",Map.of("context",context(b),"error",error(e)));}
  return result;
 }
 public static void main(String[] args)throws Exception {
  if(args.length!=4||!args[2].matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/postgres\\?user=vkr019"))throw new IllegalArgumentException("scratchonly");var out=new LinkedHashMap<String,Object>();out.put("experiment","EXP-019-FINAL-CHECK-EXECUTION-BOUNDARY");out.put("case",args[1]);out.put("events",new ArrayList<Map<String,Object>>());String phase="input";
  try {
   JsonNode spec=null;for(var n:JSON.readTree(Path.of(args[0]).toFile()).path("cases"))if(n.path("id").asText().equals(args[1]))spec=n;if(spec==null)throw new IllegalArgumentException("unknowncase");String sql=spec.path("query").asText();guardName=spec.path("lookup_name").asText();boolean guarded=spec.path("guarded").asBoolean();out.put("query",sql);out.put("guarded",guarded);
   phase="connect";try(var a=DriverManager.getConnection(args[2]);var b=DriverManager.getConnection(args[2])){
    var servers=new ArrayList<Object>();for(var c:List.of(a,b)){var info=query(c,"SELECT current_setting('data_directory') AS data_directory,current_setting('listen_addresses') AS listen_addresses,current_setting('port') AS port,version() AS version,pg_backend_pid() AS backend_pid");if(!args[3].equals(info.getFirst().get("data_directory")))throw new IllegalStateException("notscratch");servers.add(info);try(var s=c.createStatement()){s.execute("SET statement_timeout='15s'");s.execute("SET lock_timeout='3s'");s.execute("SET search_path TO pg_catalog");}}out.put("servers",servers);out.put("jdbcDriverVersion",a.getMetaData().getDriverVersion());var owner=((List<Map<String,Object>>)context(a).get("session")).getFirst();ownerPid=(int)number(owner.get("backend_pid"));ownerPath=(String)owner.get("search_path");boolean setup=false;
    try {
     phase="setup";b.setAutoCommit(false);statements(b,spec.path("setup_B_sql"));b.commit();b.setAutoCommit(true);setup=true;event(out,args[1],"B","fixture_commit",Map.of("context",context(b)));
     if(spec.path("mutation_timing").asText().equals("before_guard")){phase="B_pre_guard_mutation";out.put("firstMutation",mutate(b,spec.path("mutation_B_sql"),out,args[1],"first_mutation"));}
     phase="original_AST_gate";out.put("preGuardSyntax",shape(sql,spec));if(!Boolean.TRUE.equals(((Map<?,?>)out.get("preGuardSyntax")).get("safe")))throw new IllegalStateException("originalASTscope");
     if(guarded){phase="acquire_guard";a.setAutoCommit(false);event(out,args[1],"A","guard_transaction_begin",Map.of("context",context(a)));try(var s=a.createStatement()){s.setQueryTimeout(15);s.execute("LOCK TABLE "+guardName+" IN ACCESS SHARE MODE");}guardOid=number(query(a,"SELECT pg_catalog.to_regclass(?)::oid::bigint AS oid",guardName).getFirst().get("oid"));guardMonitor=true;event(out,args[1],"A","guard_acquired_before_final_metadata",requireGuard(a));}
     phase="final_gate";var gate=eligibility(a,sql,spec,guarded);out.put("eligibility",gate);event(out,args[1],"A","final_metadata_gate",Map.of("status",gate.get("status"),"reasons",gate.get("reasons"),"context",context(a)));
     phase="actual_final_analysis";var analysis=analyze(a,sql,spec);out.put("finalAnalysis",analysis);String actual=(String)analysis.get("actualEmittedSQL");out.put("storedActualCandidateSQL",actual);var originalShape=shape(sql,spec);var candidateShape=shape(actual,spec);boolean identity=originalShape.get("canonicalAST").equals(candidateShape.get("canonicalAST"));boolean removal="ADMIT".equals(gate.get("status"))&&Boolean.TRUE.equals(candidateShape.get("safe"))&&!Boolean.TRUE.equals(candidateShape.get("distinct"));String disposition=identity?"IDENTITY_SQL_ALLOWED":removal?"DISTINCT_REMOVAL_ADMITTED":"BLOCKED_CHANGED_SQL";out.put("candidateAdmission",Map.of("disposition",disposition,"candidateShape",candidateShape,"rewriteEligibility",gate.get("status")));event(out,args[1],"A","final_analysis_saved_actual_SQL",Map.of("context",context(a),"candidate",actual,"disposition",disposition));
     out.put("certificateEvidence",Map.of("kind","descriptive_record_not_portable_API","originalSQLsha256",sha(sql),"actualSQLsha256",sha(actual),"eligibility",gate,"ownerBackendPID",ownerPid,"transactionGuardEnforced",guarded,"state",guarded?("ADMIT".equals(gate.get("status"))?"CURRENT_GUARDED_TRANSACTION":"REJECT_REWRITE"):"UNPROTECTED_CONTROL","expires","outer transaction end/context change;not valid for later editor execution"));save(out,args[1]);
     if(spec.path("mutation_timing").asText().equals("after_final_analysis")){phase="B_post_check_mutation";out.put("firstMutation",mutate(b,spec.path("mutation_B_sql"),out,args[1],"first_mutation"));save(out,args[1]);}
     if(disposition.equals("BLOCKED_CHANGED_SQL"))throw new IllegalStateException("candidategateblocked changed SQL");
     phase="current_state_oracle";if(!guarded)a.setAutoCommit(false);event(out,args[1],"A","execution_begin",Map.of("context",context(a),"B_writes_during_oracle",false));out.put("executionCatalogBefore",catalog(a,guardName));
     try {
      out.put("originalCurrentState",variant(a,sql));save(out,args[1]);out.put("actualCandidateCurrentState",variant(a,actual));save(out,args[1]);String clean=actual.strip().replaceFirst(";$","");String bag="SELECT count(*) AS differences FROM ((("+sql+") EXCEPT ALL ("+clean+")) UNION ALL (("+clean+") EXCEPT ALL ("+sql+"))) difference";out.put("bagOracle",isolated(a,bag,false));out.put("executionCatalogAfter",catalog(a,guardName));if(guarded)out.put("guardBeforeOuterRollback",requireGuard(a));
     }finally {a.rollback();guardMonitor=false;a.setAutoCommit(true);out.put("executionTransactionRolledBack",true);event(out,args[1],"A","outer_rollback_guard_expired",Map.of("context",context(a)));}
     out.put("targetLocksAfterOuterRollback",query(a,"SELECT pid,relation::bigint,mode,granted FROM pg_catalog.pg_locks WHERE pid=pg_backend_pid() AND relation=pg_catalog.to_regclass(?)",guardName));
     if(spec.path("postrelease_B_retry_sql").size()>0){var first=(Map<?,?>)out.get("firstMutation");if("error_rolled_back".equals(first.get("status"))&&"55P03".equals(first.get("sqlstate"))){phase="B_prefrozen_postrelease_retry";out.put("postreleaseRetry",mutate(b,spec.path("postrelease_B_retry_sql"),out,args[1],"postrelease_retry"));out.put("postreleaseCatalog",catalog(a,guardName));}else out.put("postreleaseRetry",Map.of("status","skipped_unexpected_first_outcome_no_forcing"));}else out.put("postreleaseRetry",Map.of("status","not_requested"));out.put("captureStatus","completed");
    }finally {
     guardMonitor=false;if(!a.getAutoCommit()){a.rollback();a.setAutoCommit(true);}if(!b.getAutoCommit()){b.rollback();b.setAutoCommit(true);}if(setup){try{b.setAutoCommit(false);statements(b,spec.path("cleanup_B_sql"));b.commit();b.setAutoCommit(true);out.put("fixtureCleanupStatus","committed");event(out,args[1],"B","fixture_cleanup_commit",Map.of("sql",spec.path("cleanup_B_sql")));}catch(Exception e){b.rollback();out.put("fixtureCleanupStatus","error");out.put("fixtureCleanupError",error(e));}}
    }
   }
  }catch(Exception e){out.put("captureStatus","error");out.put("errorPhase",phase);out.put("error",error(e));}
  save(out,args[1]);System.out.println(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(out));
 }
}
