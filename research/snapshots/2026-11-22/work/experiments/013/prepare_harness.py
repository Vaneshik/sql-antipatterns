from pathlib import Path
import json,hashlib,datetime
P=Path(__file__).parent;W=P/'../..';s=(P/'../012/CorpusAnalyzerProbe.java').read_text().replace('vkr012','vkr013').replace('EXP-012-CONDITIONAL-UNIQUE-SIDECAR','EXP-013-EXECUTOR-PILOT')
s=s.replace('m.put("experimentalConditionalMetadata",((org.apache.calcite.schema.impl.AbstractTable)table).unwrap(PostgresSchema.ConditionalMetadata.class));','try { m.put("conditionalMetadata",((org.apache.calcite.schema.impl.AbstractTable)table).unwrap(Class.forName("io.github.vaneshik.sqlantipatterns.PostgresSchema$ConditionalMetadata"))); } catch(ClassNotFoundException expectedStock) { m.put("conditionalMetadata","stock: no sidecar class"); }')
s=s.replace('spec.path("mutant_sql")','spec.path("reference_sql")')
s=s.replace('out.put("jdbcDriverVersion",c.getMetaData().getDriverVersion());','out.put("jdbcDriverVersion",c.getMetaData().getDriverVersion());out.put("settings",query(c,"SELECT name,setting,unit,source,pending_restart FROM pg_settings ORDER BY name"));out.put("hostLoadBefore",Files.readString(Path.of("/proc/loadavg")));')
s=s.replace('out.put("query",sql);','out.put("query",sql);out.put("arm",spec.path("arm").asText());out.put("family",spec.path("family").asText());')
needle='     out.put("captureStatus","completed");'
replacement='''     phase="correctness_gate";
     var original=(Map<String,Object>)out.get("original");var emitted=(Map<String,Object>)out.get("emitted");var reference=(Map<String,Object>)out.get("authoredDedupRemoved");
     boolean correct=out.get("oracleStatus").equals("success") && ((Number)((Map<?,?>)((List<?>)out.get("bagDifference")).getFirst()).get("differences")).longValue()==0
       && bag(original.get("rows")).equals(bag(emitted.get("rows"))) && bag(original.get("rows")).equals(bag(reference.get("rows")))
       && original.get("metadata").equals(emitted.get("metadata")) && original.get("metadata").equals(reference.get("metadata"))
       && ((Number)original.get("rowCount")).longValue()==spec.path("expected_row_count").asLong()
       && advice.optimized().changed() && !finalSql.toUpperCase().contains(spec.path("family").asText().equals("unused_left_join_control")?"JOIN":"DISTINCT");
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
     out.put("hostLoadAfter",Files.readString(Path.of("/proc/loadavg")));out.put("captureStatus","completed");'''
assert needle in s;s=s.replace(needle,replacement)
point=' public static void main('
helpers=''' static Map<String,Integer> bag(Object object)throws Exception {var out=new TreeMap<String,Integer>();for(Object row:(List<?>)object)out.merge(JSON.writeValueAsString(row),1,Integer::sum);return out;}
 static void saveCapture(Map<String,Object> out,String id)throws Exception {Files.createDirectories(Path.of("captures"));JSON.writerWithDefaultPrettyPrinter().writeValue(Path.of("captures",id+".json").toFile(),out);}
''';s=s.replace(point,helpers+point);s=s.replace('  System.out.println(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(out));','  saveCapture(out,args[1]);System.out.println(JSON.writerWithDefaultPrettyPrinter().writeValueAsString(out));')
(P/'CorpusAnalyzerProbe.java').write_text(s)
r=(P/'../012/run.sh').read_text().replace('vkr012','vkr013').replace('corpus/012','corpus/013')
r=r.replace('    mvn -o -q -f demo-copy/pom.xml compile >&2\n    cp_probe="dependencies/postgresql-42.7.8.jar:demo-copy/target/classes:$(find /root/.m2/repository -name "*.jar" -printf "%p:")"\n    javac -cp "$cp_probe" CorpusAnalyzerProbe.java >&2\n    for case_id in A01 A02 A03 A04 A05 A06 A07 A08 D09 D10 D11; do', '''    for arm in stock conditional012; do
      mvn -o -q -f "$arm/pom.xml" compile >&2
    done
    cp_jars="dependencies/postgresql-42.7.8.jar:$(find /root/.m2/repository -name "*.jar" -printf "%p:")"
    javac -cp "stock/target/classes:$cp_jars" CorpusAnalyzerProbe.java >&2
    while read -r case_id arm; do
      cp_probe="$arm/target/classes:$cp_jars"''')
r=r.replace('45s java -Dvkr013.profileDir="profiles/$case_id"','90s java -Dvkr012.profileDir="profiles/$case_id"').replace('/corpus/input-corpus.json','/corpus/fixtures.json').replace('    done\n  \' probe','    done < case-order.txt\n  \' probe');(P/'run.sh').write_text(r)
corpus=json.loads((W/'corpus/013/fixtures.json').read_text());(P/'case-order.txt').write_text(''.join(f"{c['id']} {c['arm']}\n" for c in corpus['cases']))
for d in ['raw','profiles','captures','timings']:(P/d).mkdir(exist_ok=True)
sha=lambda f:hashlib.sha256(f.read_bytes()).hexdigest();source={arm:{str(f.relative_to(P/arm)):sha(f) for f in sorted((P/arm/'src/main').rglob('*')) if f.is_file()} for arm in ['stock','conditional012']};files={x:sha(P/x) for x in ['CorpusAnalyzerProbe.java','run.sh','case-order.txt','prepare.py','prepare_harness.py']};(P/'execution-freeze.json').write_text(json.dumps({'pre_runtime':True,'at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'harness_hashes':files,'source_arms':source,'input_sha256':sha(W/'corpus/013/fixtures.json'),'rule':'no results-dependent configuration changes; setup fixes preserve failed attempt logs'},indent=2)+'\n');print('harness/source arms/config frozen')
