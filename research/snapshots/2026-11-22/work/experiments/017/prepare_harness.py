from pathlib import Path
import shutil,json,hashlib,datetime
W=Path('vkr-research/work');P=W/'experiments/017'
s=(W/'experiments/016/CorpusAnalyzerProbe.java').read_text().replace('vkr016','vkr017').replace('EXP-016-WHOLE-INPUT-TOTALITY-GATE','EXP-017-RESOLVED-RELATION-IDENTITY')
s=s.replace('static final ObjectMapper JSON=new ObjectMapper();','''static final ObjectMapper JSON=new ObjectMapper();
 static String quote(String part){return "\\\""+part.replace("\\\"","\\\"\\\"")+"\\\"";}
 static Object binding(org.apache.calcite.schema.Table table)throws Exception {
  try {var type=Class.forName("io.github.vaneshik.sqlantipatterns.PostgresSchema$RelationBinding");return ((org.apache.calcite.schema.impl.AbstractTable)table).unwrap(type);}
  catch(ClassNotFoundException e){return Map.of("status","stock_no_binding_extension");}
 }''')
s=s.replace('q=sn+"."+tn','q=quote(sn)+"."+quote(tn)')
s=s.replace('m.put("keys",table.getStatistic().getKeys().stream().map(ImmutableBitSet::asList).toList());','m.put("keys",table.getStatistic().getKeys().stream().map(ImmutableBitSet::asList).toList());m.put("binding",binding(table));')
s=s.replace('phase="authored_reference";out.put("authoredReferenceSql",spec.path("authored_reference_sql").asText());out.put("authoredReference",variant(c,spec.path("authored_reference_sql").asText()));','phase="authored_reference";String reference=spec.has("authored_reference_sql")?spec.path("authored_reference_sql").asText():spec.path("candidates").get(0).path("sql").asText();out.put("authoredReferenceSql",reference);out.put("authoredReference",variant(c,reference));')
(P/'CorpusAnalyzerProbe.java').write_text(s)
s=(W/'experiments/016/run.sh').read_text().replace('vkr016','vkr017').replace('corpus/016','corpus/017').replace('for arm in stock A B','for arm in stock patched').replace('-Dvkr017.gateDir="traces/$arm/$case_id"','-Dvkr017.requestDir="requests/$arm/$case_id"')
(P/'run.sh').write_text(s);(P/'run.sh').chmod(0o755)
shutil.copy2(W/'experiments/016/finalize_cleanup.py',P/'finalize_cleanup.py')
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
files=['CorpusAnalyzerProbe.java','run.sh','finalize_cleanup.py','case-order.txt','prepare.py','prepare_harness.py','patch.py','contract.md','patch-freeze.json','stock-PropertyAnalysis.java.patch','patched-PostgresSchema.java.patch','patched-PropertyAnalysis.java.patch','patched-symbolic.py.patch']
source={}
for a in ['stock','patched']:
 d={str(f.relative_to(P/a)):sha(f) for f in sorted((P/a/'src/main').rglob('*')) if f.is_file()}
 source[a]={'files':d,'changed_paths':[name for name,h in d.items() if h!=sha(Path('sql-antipatterns-source/demo')/name)]}
freeze={'at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'pre_runtime':True,'corpus_sha256':sha(W/'corpus/017/corpus.json'),'source_commit':'7924e9dbd3fd9c8572492f7208144d6aec8e822d','source_arms':source,'harness':{f:sha(P/f) for f in files},'actual_analyzer_processes':12,'stock_capture_only':True,'source_patches_frozen_before_execution':True}
(P/'execution-freeze.json').write_text(json.dumps(freeze,indent=2)+'\n')
print('harness+source freeze ready,12actualJDBC processes')
