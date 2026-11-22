import com.fasterxml.jackson.databind.*;
import java.sql.*;
import java.util.*;
import java.nio.file.*;

/** Standalone research consumer. No changes to stock Analyzer or 019 helpers. */
public class TokenProbe extends GuardProbe {
 static final IdentityHashMap<Connection,String> scopes=new IdentityHashMap<>();
 static final IdentityHashMap<EvidenceToken,Connection> issued=new IdentityHashMap<>();
 static final LinkedHashMap<String,Integer> dispatchCounters=new LinkedHashMap<>();
 public record EvidenceToken(String issuanceNonce,String connectionScope,String holdingGeneration,int backendPID,
    long databaseOID,String database,List<String> relationTuple,long relationOID,String originalSQLsha256,
    String candidateSQLsha256,String contextFingerprint,String catalogFingerprint) {
  public EvidenceToken { relationTuple=List.copyOf(relationTuple); }
 }
 record Issuance(EvidenceToken token,String actualSQL) {}
 static String fingerprint(Object value)throws Exception {
  return sha(JSON.copy().configure(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS,true).writeValueAsString(value));
 }
 static Map<String,Object> stableContext(Connection c)throws Exception {
  var row=query(c,"SELECT pg_backend_pid() AS backend_pid,current_database() AS database,(SELECT oid::bigint FROM pg_catalog.pg_database WHERE datname=current_database()) AS database_oid,current_user AS current_user,session_user AS session_user,current_setting('search_path') AS search_path,current_setting('transaction_isolation') AS isolation,current_setting('server_version_num') AS server_version").getFirst();
  var result=new LinkedHashMap<String,Object>(row);result.put("autoCommit",c.getAutoCommit());result.put("jdbcIsolation",c.getTransactionIsolation());return result;
 }
 static String generation(Map<String,Object> guard) {
  var locks=(List<Map<String,Object>>)guard.get("locks");String value=(String)locks.getFirst().get("virtualtransaction");
  if(value==null||value.isEmpty())throw new IllegalStateException("missing holding transaction generation");return value;
 }
 static List<String> tuple(Map<String,Object> catalog) {
  var relation=((List<Map<String,Object>>)catalog.get("relation")).getFirst();return List.of((String)relation.get("schema"),(String)relation.get("relation"));
 }
 static Issuance issue(Connection a,String original,JsonNode spec,Map<String,Object> out,String id,String label)throws Exception {
  var gate=eligibility(a,original,spec,true);if(!"ADMIT".equals(gate.get("status")))throw new IllegalStateException("issuer eligibility rejected");
  var analysis=analyze(a,original,spec);String actual=(String)analysis.get("actualEmittedSQL");var candidate=shape(actual,spec);
  if(!Boolean.TRUE.equals(analysis.get("changed"))||!Boolean.TRUE.equals(candidate.get("safe"))||Boolean.TRUE.equals(candidate.get("distinct")))throw new IllegalStateException("actual candidate outside frozen DISTINCT removal scope");
  var guard=requireGuard(a);var ctx=stableContext(a);var cat=(Map<String,Object>)gate.get("catalog");
  EvidenceToken token=new EvidenceToken(UUID.randomUUID().toString(),scopes.get(a),generation(guard),(int)number(ctx.get("backend_pid")),number(ctx.get("database_oid")),(String)ctx.get("database"),tuple(cat),guardOid,sha(original),sha(actual),fingerprint(ctx),fingerprint(cat));
  issued.put(token,a);
  var record=new LinkedHashMap<String,Object>();record.put("label",label);record.put("token",token);record.put("objectIdentity",System.identityHashCode(token));record.put("gate",gate);record.put("actualAnalysis",analysis);record.put("stableContext",ctx);record.put("guardAtIssue",guard);record.put("actualSQL",actual);
  ((List<Map<String,Object>>)out.get("issuances")).add(record);event(out,id,"A",label+"_actual_analysis_and_token_issued",Map.of("token",token,"objectIdentity",System.identityHashCode(token),"actualSQL",actual));return new Issuance(token,actual);
 }
 static Map<String,Object> checkToken(Connection a,EvidenceToken token,String original,String actual,JsonNode spec)throws Exception {
  // This independently reproduces the old current-state predicate, without generation comparison.
  var legacy=requireGuard(a);var gate=eligibility(a,original,spec,true);var ctx=stableContext(a);var cat=(Map<String,Object>)gate.get("catalog");String currentGeneration=generation(legacy);
  var checks=new LinkedHashMap<String,Boolean>();checks.put("exactIssuedObjectOwner",issued.get(token)==a);checks.put("connectionScope",Objects.equals(scopes.get(a),token.connectionScope()));checks.put("transactionGeneration",currentGeneration.equals(token.holdingGeneration()));checks.put("backendPID",number(ctx.get("backend_pid"))==token.backendPID());checks.put("database",number(ctx.get("database_oid"))==token.databaseOID()&&Objects.equals(ctx.get("database"),token.database()));checks.put("originalSQLhash",sha(original).equals(token.originalSQLsha256()));checks.put("candidateSQLhash",sha(actual).equals(token.candidateSQLsha256()));checks.put("actualTupleAndLocalOID",tuple(cat).equals(token.relationTuple())&&number(((List<Map<String,Object>>)cat.get("relation")).getFirst().get("oid"))==token.relationOID());checks.put("contextFingerprint",fingerprint(ctx).equals(token.contextFingerprint()));checks.put("catalogFingerprint",fingerprint(cat).equals(token.catalogFingerprint()));checks.put("currentEligibility",gate.get("status").equals("ADMIT"));checks.put("currentGrantedLock",Boolean.TRUE.equals(legacy.get("valid")));
  var result=new LinkedHashMap<String,Object>();result.put("status",checks.values().stream().allMatch(Boolean::booleanValue)?"ADMIT":"REJECT");result.put("checks",checks);result.put("reasons",checks.entrySet().stream().filter(e->!e.getValue()).map(Map.Entry::getKey).toList());result.put("old019StylePredicatePasses",legacy.get("valid"));result.put("issuedHoldingGeneration",token.holdingGeneration());result.put("currentHoldingGeneration",currentGeneration);result.put("legacyGuardEvidence",legacy);result.put("currentContext",ctx);result.put("currentCatalogFingerprint",fingerprint(cat));result.put("tokenObjectIdentity",System.identityHashCode(token));return result;
 }
 static Map<String,Object> dispatch(Connection a,EvidenceToken token,String original,String actual,JsonNode spec,Map<String,Object> out,String cid,String label,String role,String sql,boolean explain)throws Exception {
  var decision=checkToken(a,token,original,actual,spec);if(!"ADMIT".equals(decision.get("status")))throw new IllegalStateException("per-phase token rejection before dispatch: "+JSON.writeValueAsString(decision));
  String counter=role+"."+(explain?"EXPLAIN":"SELECT");dispatchCounters.merge(counter,1,Integer::sum);
  var log=new LinkedHashMap<String,Object>();log.put("attempt",label);log.put("role",role);log.put("phase",explain?"EXPLAIN":"SELECT");log.put("sql",sql);log.put("tokenDecision",decision);log.put("counterSnapshot",new LinkedHashMap<>(dispatchCounters));((List<Map<String,Object>>)out.get("dispatches")).add(log);event(out,cid,"A","sql_dispatch",Map.of("attempt",label,"role",role,"phase",explain?"EXPLAIN":"SELECT","counters",new LinkedHashMap<>(dispatchCounters)));
  var result=isolated(a,sql,explain);log.put("phaseResult",result);save(out,cid);return result;
 }
 static Map<String,Object> consume(Connection a,EvidenceToken token,EvidenceToken exactIssuedReference,String original,String actual,JsonNode spec,Map<String,Object> out,String cid,String label)throws Exception {
  var attempt=new LinkedHashMap<String,Object>();attempt.put("label",label);attempt.put("token",token);attempt.put("sameObjectAsIssuedReference",token==exactIssuedReference);attempt.put("objectIdentity",System.identityHashCode(token));attempt.put("countersBefore",new LinkedHashMap<>(dispatchCounters));attempt.put("dispatchCountBefore",((List<?>)out.get("dispatches")).size());var decision=checkToken(a,token,original,actual,spec);attempt.put("decision",decision);((List<Map<String,Object>>)out.get("attempts")).add(attempt);event(out,cid,"A",label+"_token_decision",Map.of("decision",decision,"sameObjectAsIssuedReference",token==exactIssuedReference));
  if(!"ADMIT".equals(decision.get("status"))){attempt.put("status","REJECTED_NO_DISPATCH");attempt.put("countersAfter",new LinkedHashMap<>(dispatchCounters));attempt.put("dispatchCountAfter",((List<?>)out.get("dispatches")).size());save(out,cid);return attempt;}
  attempt.put("catalogBefore",catalog(a,guardName));
  var originalResult=new LinkedHashMap<String,Object>();originalResult.put("plainExplain",dispatch(a,token,original,actual,spec,out,cid,label,"original",original,true));originalResult.put("actualExecution",dispatch(a,token,original,actual,spec,out,cid,label,"original",original,false));attempt.put("original",originalResult);save(out,cid);
  var candidateResult=new LinkedHashMap<String,Object>();candidateResult.put("plainExplain",dispatch(a,token,original,actual,spec,out,cid,label,"candidate",actual,true));candidateResult.put("actualExecution",dispatch(a,token,original,actual,spec,out,cid,label,"candidate",actual,false));attempt.put("candidate",candidateResult);save(out,cid);
  String clean=actual.strip().replaceFirst(";$","");String bag="SELECT count(*) AS differences FROM ((("+original+") EXCEPT ALL ("+clean+")) UNION ALL (("+clean+") EXCEPT ALL ("+original+"))) difference";attempt.put("bagOracle",dispatch(a,token,original,actual,spec,out,cid,label,"bagOracle",bag,false));attempt.put("catalogAfter",catalog(a,guardName));attempt.put("status","EXECUTED");attempt.put("countersAfter",new LinkedHashMap<>(dispatchCounters));attempt.put("dispatchCountAfter",((List<?>)out.get("dispatches")).size());save(out,cid);return attempt;
 }
 static List<Map<String,Object>> observedLocks(Connection observer)throws Exception {
  return query(observer,"SELECT pid,relation::bigint AS relation_oid,mode,granted,virtualtransaction FROM pg_catalog.pg_locks WHERE pid=?::int AND relation=?::oid ORDER BY mode",Integer.toString(ownerPid),Long.toString(guardOid));
 }
 static void lock(Connection a,Map<String,Object> out,String id,String label)throws Exception {
  try(var s=a.createStatement()){s.setQueryTimeout(15);s.execute("LOCK TABLE "+guardName+" IN ACCESS SHARE MODE");}guardOid=number(query(a,"SELECT pg_catalog.to_regclass(?)::oid::bigint AS oid",guardName).getFirst().get("oid"));guardMonitor=true;event(out,id,"A",label+"_guard_acquired",requireGuard(a));
 }
 public static void main(String[] args)throws Exception {
  if(args.length!=4||!args[2].matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/postgres\\?user=vkr020"))throw new IllegalArgumentException("scratchonly");var out=new LinkedHashMap<String,Object>();out.put("experiment","EXP-020-TRANSACTION-GENERATION-INVALIDATION");out.put("case",args[1]);out.put("events",new ArrayList<Map<String,Object>>());out.put("issuances",new ArrayList<Map<String,Object>>());out.put("attempts",new ArrayList<Map<String,Object>>());out.put("dispatches",new ArrayList<Map<String,Object>>());String phase="input";
  try {
   JsonNode spec=null;for(var n:JSON.readTree(Path.of(args[0]).toFile()).path("cases"))if(n.path("id").asText().equals(args[1]))spec=n;if(spec==null)throw new IllegalArgumentException("unknowncase");String original=spec.path("query").asText();guardName=spec.path("lookup_name").asText();out.put("originalSQL",original);
   phase="connect";try(var a=DriverManager.getConnection(args[2]);var observer=DriverManager.getConnection(args[2])) {
    var servers=new ArrayList<Object>();for(var c:List.of(a,observer)){var server=query(c,"SELECT current_setting('data_directory') AS data_directory,current_setting('listen_addresses') AS listen_addresses,current_setting('port') AS port,version() AS version,pg_backend_pid() AS backend_pid");if(!args[3].equals(server.getFirst().get("data_directory")))throw new IllegalStateException("notscratch");servers.add(server);try(var s=c.createStatement()){s.execute("SET statement_timeout='15s'");s.execute("SET lock_timeout='3s'");s.execute("SET search_path TO pg_catalog");}}out.put("servers",servers);out.put("jdbcDriverVersion",a.getMetaData().getDriverVersion());scopes.put(a,UUID.randomUUID().toString());var owner=stableContext(a);ownerPid=(int)number(owner.get("backend_pid"));ownerPath=(String)owner.get("search_path");boolean setup=false;
    try {
     phase="setup";observer.setAutoCommit(false);statements(observer,spec.path("setup_B_sql"));observer.commit();observer.setAutoCommit(true);setup=true;event(out,args[1],"B","fixture_commit",Map.of("no_key_or_data_changes_later",true));
     phase="original_AST";var syntax=shape(original,spec);out.put("originalShape",syntax);if(!Boolean.TRUE.equals(syntax.get("safe"))||!Boolean.TRUE.equals(syntax.get("distinct")))throw new IllegalStateException("scope");
     phase="initial_guard_and_issuance";a.setAutoCommit(false);lock(a,out,args[1],"initial");Issuance first=issue(a,original,spec,out,args[1],"initial");EvidenceToken exactOld=first.token();
     if(args[1].equals("C02")){
      phase="control_savepoint";Savepoint sp=a.setSavepoint();out.put("controlSavepointRead",query(a,"SELECT 1 AS harmless"));a.rollback(sp);a.releaseSavepoint(sp);out.put("guardAfterControlSavepoint",requireGuard(a));event(out,args[1],"A","control_savepoint_rollback_complete",Map.of("guard",out.get("guardAfterControlSavepoint")));
     }
     if(args[1].equals("C03")){
      phase="outer_COMMIT";a.commit();guardMonitor=false;out.put("observerLocksAfterCommit",observedLocks(observer));event(out,args[1],"A","outer_COMMIT",Map.of("autoCommitStillFalse",!a.getAutoCommit(),"observerLocksAfterCommit",out.get("observerLocksAfterCommit"))); // No A SQL after COMMIT before next LOCK.
      phase="reacquire_new_transaction";lock(a,out,args[1],"new_transaction");out.put("observerLocksAfterReacquire",observedLocks(observer));out.put("legacy019AfterReacquire",requireGuard(a));
      phase="consume_expired_exact_old_object";consume(a,exactOld,first.token(),original,first.actualSQL(),spec,out,args[1],"old_after_COMMIT_reacquire");
      phase="separate_fresh_recovery";Issuance fresh=issue(a,original,spec,out,args[1],"fresh_recovery");out.put("freshTokenDifferentObject",fresh.token()!=exactOld);consume(a,fresh.token(),fresh.token(),original,fresh.actualSQL(),spec,out,args[1],"fresh_new_token_recovery");
     }else{phase="same_generation_consume";consume(a,exactOld,first.token(),original,first.actualSQL(),spec,out,args[1],args[1].equals("C01")?"same_transaction":"after_savepoint_rollback");}
     phase="final_outer_rollback";a.rollback();guardMonitor=false;a.setAutoCommit(true);out.put("oracleTransactionRolledBack",true);out.put("observerLocksAfterFinalRollback",observedLocks(observer));event(out,args[1],"A","final_outer_rollback",Map.of("observerLocks",out.get("observerLocksAfterFinalRollback")));out.put("finalDispatchCounters",new LinkedHashMap<>(dispatchCounters));out.put("captureStatus","completed");
    }finally {
     guardMonitor=false;if(!a.getAutoCommit()){a.rollback();a.setAutoCommit(true);}if(!observer.getAutoCommit()){observer.rollback();observer.setAutoCommit(true);}if(setup){try{observer.setAutoCommit(false);statements(observer,spec.path("cleanup_B_sql"));observer.commit();observer.setAutoCommit(true);out.put("fixtureCleanupStatus","committed");event(out,args[1],"B","fixture_cleanup_commit",Map.of("sql",spec.path("cleanup_B_sql")));}catch(Exception e){observer.rollback();out.put("fixtureCleanupStatus","error");out.put("fixtureCleanupError",error(e));}}
    }
   }
  }catch(Exception e){out.put("captureStatus","error");out.put("errorPhase",phase);out.put("error",error(e));}
  save(out,args[1]);System.out.println(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(out));
 }
}
