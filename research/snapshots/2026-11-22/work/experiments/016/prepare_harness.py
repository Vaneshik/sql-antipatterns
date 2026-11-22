from pathlib import Path
import json,hashlib,datetime
P=Path(__file__).parent;s=(P/'../014/CorpusAnalyzerProbe.java').read_text().replace('vkr014','vkr016').replace('EXP-014-ERROR-SEMANTICS','EXP-016-WHOLE-INPUT-TOTALITY-GATE')
s=s.replace('Files.createDirectories(Path.of("captures"));','Files.createDirectories(Path.of("captures",System.getProperty("vkr016.arm")));').replace('Path.of("captures",id+".json")','Path.of("captures",System.getProperty("vkr016.arm"),id+".json")').replace('out.put("case",args[1]);','out.put("case",args[1]);out.put("arm",System.getProperty("vkr016.arm"));');(P/'CorpusAnalyzerProbe.java').write_text(s)
r=(P/'../014/run.sh').read_text().replace('vkr014','vkr016').replace('corpus/014','corpus/016')
a=r.index('    mvn -o -q -f demo-copy/pom.xml compile');b=r.index("  ' probe",a)
r=r[:a]+'''    for arm in stock A B; do
      mvn -o -q -f "$arm/pom.xml" compile >&2
    done
    cp_jars="dependencies/postgresql-42.7.8.jar:$(find /root/.m2/repository -name "*.jar" -printf "%p:")"
    javac -cp "stock/target/classes:$cp_jars" CorpusAnalyzerProbe.java >&2
    while read -r case_id; do
      for arm in stock A B; do
        cp_probe="$arm/target/classes:$cp_jars"
        if timeout --kill-after=5s 60s java -Dvkr016.arm="$arm" -Dvkr016.gateDir="traces/$arm/$case_id" -cp "$cp_probe:." CorpusAnalyzerProbe /corpus/corpus.json "$case_id" "$1" "$2" >"raw/$arm/$case_id.json" 2>"raw/$arm/$case_id.stderr"; then code=0; else code=$?; fi
        echo "$code" >"raw/$arm/$case_id.exit"
      done
    done < case-order.txt
'''+r[b:];(P/'run.sh').write_text(r)
sha=lambda f:hashlib.sha256(f.read_bytes()).hexdigest();base=Path('sql-antipatterns-source/demo');source={}
for arm in ['stock','A','B']:
 entries={str(f.relative_to(P/arm)):sha(f) for f in sorted((P/arm/'src/main').rglob('*')) if f.is_file()};changes=[k for k,v in entries.items() if sha(base/k)!=v];assert changes==([] if arm=='stock' else ['src/main/java/io/github/vaneshik/sqlantipatterns/SqlRewrite.java']);source[arm]={'files':entries,'changed_paths':changes}
(P/'execution-freeze.json').write_text(json.dumps({'pre_runtime':True,'at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'source_commit':'7924e9dbd3fd9c8572492f7208144d6aec8e822d','source_arms':source,'harness':{x:sha(P/x) for x in ['CorpusAnalyzerProbe.java','run.sh','case-order.txt','prepare.py','patch.py','prepare_harness.py','contract.md','A.patch','B.patch','patch-freeze.json']},'corpus_hash':sha(P/'../../corpus/016/corpus.json'),'case_processes':27,'stock015_replay':True},indent=2)+'\n');print('three sourcearms+27caseprogram frozen')
