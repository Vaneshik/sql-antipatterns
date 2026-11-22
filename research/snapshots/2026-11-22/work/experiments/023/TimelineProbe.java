import java.sql.*;
import java.util.*;
import java.nio.file.*;
import java.lang.reflect.*;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import io.github.vaneshik.sqlantipatterns.*;
import org.apache.calcite.jdbc.JavaTypeFactoryImpl;
import org.apache.calcite.util.ImmutableBitSet;

public class TimelineProbe extends SupportProbe {
 static final java.nio.file.Path OUT=java.nio.file.Path.of("/experiment");
 static final List<Map<String,Object>> events=new ArrayList<>();
 static void event(String epoch,String name,Object detail)throws Exception{events.add(Map.of("sequence",events.size(),"at",Instant.now().toString(),"epoch",epoch,"name",name,"detail",detail));save("events.json",events);}
 static void save(String name,Object value)throws Exception{JSON.writerWithDefaultPrettyPrinter().writeValue(OUT.resolve(name).toFile(),value);}
 static Object invoke(Object o,Method m,Object[] args)throws Throwable{try{return m.invoke(o,args);}catch(InvocationTargetException e){throw e.getCause();}}
 static Connection counted(Connection original,List<Map<String,Object>> reads){
  return (Connection)Proxy.newProxyInstance(TimelineProbe.class.getClassLoader(),new Class[]{Connection.class},(proxy,m,args)->{
   Object value=invoke(original,m,args);
   if(m.getName().equals("prepareStatement")&&args[0] instanceof String sql){
    var params=new TreeMap<String,Object>();PreparedStatement statement=(PreparedStatement)value;
    return Proxy.newProxyInstance(TimelineProbe.class.getClassLoader(),new Class[]{PreparedStatement.class},(x,sm,sa)->{
     if(sm.getName().startsWith("set")&&sa!=null&&sa.length>=2&&sa[0] instanceof Integer)params.put(sa[0].toString(),sa[1]);
     if(Set.of("execute","executeQuery","executeUpdate","executeLargeUpdate").contains(sm.getName()))reads.add(Map.of("sql",sql,"parameters",new TreeMap<>(params),"method",sm.getName()));
     return invoke(statement,sm,sa);
    });
   }
   return value;
  });
 }
 static long num(Object o){return ((Number)o).longValue();}
 static void require(boolean b,String why){if(!b)throw new IllegalStateException(why);}
 static Map<String,Object> frame(Connection c)throws Exception{
  var f=new LinkedHashMap<String,Object>();f.put("query","SELECT DISTINCT a,b FROM vkr022_s1.samples");
  f.put("binding",query(c,"SELECT r.oid::bigint AS oid,n.nspname,r.relname,r.relkind,EXISTS(SELECT 1 FROM pg_catalog.pg_inherits h WHERE h.inhparent=r.oid OR h.inhrelid=r.oid) AS inherited,current_database() AS database,current_setting('search_path') AS search_path,current_setting('server_version_num') AS server_version FROM pg_catalog.pg_class r JOIN pg_catalog.pg_namespace n ON n.oid=r.relnamespace WHERE r.oid=pg_catalog.to_regclass(?)","vkr022_s1.samples"));
  f.put("attributes",query(c,"SELECT a.attnum,a.attname,a.attnotnull,a.atttypid::bigint AS type_oid,t.typname,n.nspname AS type_namespace FROM pg_catalog.pg_attribute a JOIN pg_catalog.pg_type t ON t.oid=a.atttypid JOIN pg_catalog.pg_namespace n ON n.oid=t.typnamespace WHERE a.attrelid=pg_catalog.to_regclass(?) AND a.attnum>0 AND NOT a.attisdropped ORDER BY a.attnum","vkr022_s1.samples"));
  f.put("constraints",query(c,"SELECT oid::bigint,contype::text,conkey::text,convalidated,condeferrable,condeferred,to_jsonb(p)->>'conenforced' AS conenforced FROM pg_catalog.pg_constraint p WHERE conrelid=pg_catalog.to_regclass(?) ORDER BY oid","vkr022_s1.samples"));
  var b=((List<Map<String,Object>>)f.get("binding"));require(b.size()==1,"binding cardinality");require(b.getFirst().get("relkind").equals("r")&&b.getFirst().get("inherited").equals(false)&&b.getFirst().get("server_version").equals("180006"),"ordinaryPG18.6scope");
  var attrs=(List<Map<String,Object>>)f.get("attributes");require(attrs.size()==2,"two-columnframe");var cs=(List<Map<String,Object>>)f.get("constraints");
  for(int i=0;i<2;i++){var a=attrs.get(i);require(a.get("attname").equals(i==0?"a":"b")&&num(a.get("attnum"))==i+1&&a.get("attnotnull").equals(true)&&num(a.get("type_oid"))==23&&a.get("typname").equals("int4")&&a.get("type_namespace").equals("pg_catalog"),"attribute frame");final String ck="{"+(i+1)+"}";require(cs.stream().anyMatch(x->x.get("contype").equals("n")&&x.get("conkey").equals(ck)&&x.get("convalidated").equals(true)&&x.get("conenforced").equals("true")&&x.get("condeferrable").equals(false)&&x.get("condeferred").equals(false)),"validatedNNframe");}
  return f;
 }
 static Map<String,Object> view(Connection c,Map<String,Object> frame)throws Exception{
  var rows=catalog(c,"vkr022_s1.samples");var evidence=new TreeMap<String,List<Map<String,Object>>>();var oid=num(((List<Map<String,Object>>)frame.get("binding")).getFirst().get("oid"));
  for(var r:rows){
   for(String flag:List.of("indisunique","indisvalid","indisready","indimmediate","full_index","simple_columns","indislive","opcdefault","attnotnull"))require(r.get(flag).equals(true),"indexgate:"+flag);
   for(String flag:List.of("indnullsnotdistinct","indcheckxmin","inherited","attisdropped"))require(r.get(flag).equals(false),"indexgate:"+flag);
   require(num(r.get("relation_oid"))==oid&&r.get("relkind").equals("r")&&num(r.get("indnkeyatts"))==1&&num(r.get("indnatts"))==1&&num(r.get("key_position"))==1&&num(r.get("type_oid"))==23&&r.get("typname").equals("int4")&&r.get("amname").equals("btree")&&r.get("opcnamespace").equals("pg_catalog")&&r.get("opcname").equals("int4_ops")&&num(r.get("collation_oid"))==0&&num(r.get("index_option"))==0,"extendedindexscope");
   require(r.get("constraint_oid")==null,"standaloneindexfixture");long a=num(r.get("attnum"));require((a==1&&r.get("attname").equals("a"))||(a==2&&r.get("attname").equals("b")),"attnum/name mapping");String fact=a==1?"Ua":"Ub";evidence.computeIfAbsent(fact,k->new ArrayList<>()).add(Map.of("id","index:"+r.get("index_oid"),"eligible",true,"index_oid",r.get("index_oid")));
  }
  return Map.of("indexRows",rows,"current_eligible_facts",new ArrayList<>(evidence.keySet()),"evidence_map",evidence);
 }
 static boolean anySupport(List<List<String>> supports,Set<String> facts){return supports.stream().anyMatch(facts::containsAll);}
 static List<Map<String,Object>> fields(org.apache.calcite.schema.Table t){var f=new ArrayList<Map<String,Object>>();for(var x:t.getRowType(new JavaTypeFactoryImpl()).getFieldList())f.add(Map.of("name",x.getName(),"nullable",x.getType().isNullable(),"type",x.getType().getFullTypeString()));return f;}
 static String bagSQL(String original,String candidate){return "SELECT count(*) AS differences FROM ((("+original+") EXCEPT ALL ("+candidate+")) UNION ALL (("+candidate+") EXCEPT ALL ("+original+"))) d";}
 static Map<String,Object> attempt(Connection a,String name,boolean admit,String original,String candidate)throws Exception{
  var result=new LinkedHashMap<String,Object>();var counters=new LinkedHashMap<String,Integer>();counters.put("explain",0);counters.put("execute",0);counters.put("bag_oracle",0);result.put("admitted",admit);result.put("countersBefore",new LinkedHashMap<>(counters));result.put("storedCandidateSql",candidate);
  if(admit){counters.put("explain",1);result.put("explain",phase(a,name+"Explain",candidate,true));counters.put("execute",1);result.put("execution",phase(a,name+"Select",candidate,false));counters.put("bag_oracle",1);result.put("bag",phase(a,name+"Bag",bagSQL(original,candidate),false));}
  result.put("countersAfter",counters);result.put("operationalCertificateAPI",false);return result;
 }
 public static void main(String[] args)throws Exception{
  String current="input",epoch="setup";
  try{
   require(args.length==2&&args[0].matches("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/postgres\\?user=vkr023"),"scratchonly");var corpus=JSON.readTree(java.nio.file.Path.of("/corpus/corpus.json").toFile());String sql=corpus.path("query").asText(),mutant=corpus.path("authored_mutant_sql").asText();
   try(var a=DriverManager.getConnection(args[0]);var b=DriverManager.getConnection(args[0])){
    require(query(a,"SELECT current_setting('data_directory') AS data_directory").getFirst().get("data_directory").equals(args[1]),"actualscratchidentity");b.setAutoCommit(false);
    try(var s=b.createStatement()){for(var x:corpus.path("setup_sql"))s.execute(x.asText());}b.commit();event("setup","B_setup_commit",query(b,"SELECT pg_backend_pid() AS pid"));b.commit();
    try(var s=a.createStatement()){s.execute("SET statement_timeout='15s'");s.execute("SET lock_timeout='3s'");}try(var s=b.createStatement()){s.execute("SET statement_timeout='15s'");s.execute("SET lock_timeout='3s'");}b.commit();
    String initialFrame=null,initialPlan=null,initialFields=null,storedSQL=null;List<List<String>> supports=null;
    for(var spec:corpus.path("epochs")){
     epoch=spec.path("id").asText();current="mutation";require(a.getAutoCommit(),"AautocommitbeforeBchange");
     var mutations=new ArrayList<String>();for(var x:spec.path("mutation_sql"))mutations.add(x.asText());event(epoch,"B_mutation_begin",Map.of("sql",mutations,"AautoCommit",a.getAutoCommit()));
     try(var s=b.createStatement()){s.setQueryTimeout(15);for(String x:mutations)s.execute(x);}b.commit();event(epoch,"B_mutation_commit",Map.of("sql",mutations,"committed",true));
     var out=new LinkedHashMap<String,Object>();out.put("epoch",epoch);out.put("query",sql);out.put("mutation",mutations);out.put("server",query(a,"SELECT version() AS version,pg_backend_pid() AS pid,current_setting('transaction_isolation') AS isolation,current_setting('search_path') AS search_path"));out.put("analysisAutoCommit",a.getAutoCommit());
     current="shared_frame";var frReads=new ArrayList<Map<String,Object>>();var fr=frame(counted(a,frReads));out.put("frame",fr);out.put("sharedFrameReads",frReads);String frText=JSON.writeValueAsString(fr);if(initialFrame==null)initialFrame=frText;out.put("frameMatchesInitial",initialFrame.equals(frText));require(initialFrame.equals(frText),"changedhardframe");
     current="fresh_analysis";var freshReads=new ArrayList<Map<String,Object>>();var schema=PostgresSchema.load(counted(a,freshReads),sql);var table=schema.getSubSchema("vkr022_s1").getTable("samples");out.put("freshLoadedKeys",table.getStatistic().getKeys().stream().map(ImmutableBitSet::asList).toList());out.put("freshLoadedFields",fields(table));out.put("freshLoaderReads",freshReads);
     System.setProperty("vkr022.profileDir",OUT.resolve("requests/"+epoch).toString());var advice=new Analyzer().analyze(sql,schema);out.put("initialRules",advice.rules());out.put("initialProperties",advice.properties());out.put("initialPlan",advice.plan());out.put("initialTree",advice.tree());out.put("finalRules",advice.optimized().rules());out.put("finalProperties",advice.optimized().properties());out.put("finalPlan",advice.optimized().plan());out.put("finalTree",advice.optimized().tree());out.put("freshChanged",advice.optimized().changed());String freshSql=advice.optimized().sql().strip().replaceFirst(";$","");out.put("freshEmittedSql",freshSql);
     if(initialPlan==null)initialPlan=advice.plan();out.put("initialPlanMatchesE0",initialPlan.equals(advice.plan()));require(initialPlan.equals(advice.plan()),"changedtypedplanshape");String fieldText=JSON.writeValueAsString(fields(table));if(initialFields==null)initialFields=fieldText;require(initialFields.equals(fieldText),"changedrowtype");
     try(var stream=Files.list(OUT.resolve("requests/"+epoch))){out.put("freshWorkerDispatchRequests",stream.filter(x->x.getFileName().toString().startsWith("request-")).count());}
     save("raw/"+epoch+"-initial.json",out);
     if(epoch.equals("E0")){
      current="fresh_E0_support_bootstrap";var proc=new ProcessBuilder("python3","-I","-B",OUT.resolve("bootstrap_supports.py").toString()).redirectOutput(OUT.resolve("bootstrap.stdout").toFile()).redirectError(OUT.resolve("bootstrap.stderr").toFile()).start();require(proc.waitFor(90,TimeUnit.SECONDS),"bootstrapdeadline");require(proc.exitValue()==0,"bootstrapfailed");storedSQL=freshSql;save("stored-sql.json",Map.of("sql",storedSQL,"origin","actualE0Analyzer"));
     }
     supports=JSON.convertValue(JSON.readTree(OUT.resolve("stored-supports.json").toFile()).path("supports"),new com.fasterxml.jackson.core.type.TypeReference<List<List<String>>>(){});out.put("storedSupports",supports);out.put("storedCandidateSql",storedSQL);
     current="policy_refresh";var policies=new LinkedHashMap<String,Object>();var decisions=new LinkedHashMap<String,Boolean>();
     for(var policy:corpus.path("policy_order")){
      String name=policy.asText();var reads=new ArrayList<Map<String,Object>>();Connection pc=counted(a,reads);Boolean cheap=null;Object cheapKeys=null;
      if(name.equals("cheap_current_metadata")){var cs=PostgresSchema.load(pc,sql);var ct=cs.getSubSchema("vkr022_s1").getTable("samples");cheap=ct.getStatistic().isKey(ImmutableBitSet.of(0,1));cheapKeys=ct.getStatistic().getKeys().stream().map(ImmutableBitSet::asList).toList();}
      var view=view(pc,fr);var facts=new TreeSet<String>((List<String>)view.get("current_eligible_facts"));boolean admit;
      if(name.equals("cheap_current_metadata"))admit=cheap;
      else if(name.equals("one_fixed_support"))admit=facts.contains("Ua");
      else if(name.equals("all_original_conjunction"))admit=facts.containsAll(List.of("Ua","Ub"));
      else if(name.equals("two_level_evidence")){var ev=(Map<String,List<Map<String,Object>>>)view.get("evidence_map");admit=supports.stream().anyMatch(s->s.stream().allMatch(k->facts.contains(k)&&ev.containsKey(k)&&ev.get(k).stream().anyMatch(x->x.get("eligible").equals(true))));}
      else admit=anySupport(supports,facts);
      var record=new LinkedHashMap<String,Object>();record.put("view",view);record.put("refreshReads",reads);record.put("directProofCalls",0);record.put("decision",admit);record.put("policyInput",Map.of("current_eligible_facts",new ArrayList<>(facts),"stored_antichain",supports,"original_facts",List.of("Ua","Ub"),"fixed_support",List.of("Ua"),"evidence_map",view.get("evidence_map")));
      if(cheap!=null){record.put("currentStatisticIsKey",cheap);record.put("currentStatisticKeys",cheapKeys);record.put("freshNamedFound",advice.rules().stream().anyMatch(x->x.ruleId().equals("redundant-distinct")&&x.status().toString().equals("FOUND")));}
      policies.put(name,record);decisions.put(name,admit);
     }out.put("policies",policies);out.put("decisions",decisions);event(epoch,"policy_decisions_before_oracles",decisions);
     current="oracles";a.setAutoCommit(false);try{
      var oracles=new LinkedHashMap<String,Object>();oracles.put("originalExplain",phase(a,"originalExplain",sql,true));oracles.put("original",phase(a,"original",sql,false));oracles.put("freshExplain",phase(a,"freshExplain",freshSql,true));oracles.put("fresh",phase(a,"fresh",freshSql,false));oracles.put("freshBag",phase(a,"freshBag",bagSQL(sql,freshSql),false));oracles.put("authoredMutant",phase(a,"authoredMutant",mutant,false));oracles.put("authoredMutantBag",phase(a,"authoredMutantBag",bagSQL(sql,mutant),false));out.put("oracles",oracles);
      var attempts=new LinkedHashMap<String,Object>();for(var entry:decisions.entrySet())attempts.put(entry.getKey(),attempt(a,entry.getKey(),entry.getValue(),sql,storedSQL));out.put("storedCandidatePolicyAttempts",attempts);
     }finally{a.rollback();a.setAutoCommit(true);out.put("outerRollback",true);}
     out.put("captureStatus","completed");save("raw/"+epoch+".json",out);event(epoch,"A_oracles_rollback_before_next_B_mutation",Map.of("AautoCommit",a.getAutoCommit()));
    }
   }
  }catch(Exception e){save("run-error.json",Map.of("epoch",epoch,"phase",current,"error",error(e)));throw e;}
 }
}
