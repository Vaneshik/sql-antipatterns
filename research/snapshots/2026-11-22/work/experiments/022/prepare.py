from pathlib import Path
import json,hashlib,shutil,difflib,datetime
w=Path('vkr-research/work');e=w/'experiments/022';c=w/'corpus/022';base=Path('sql-antipatterns-source/demo')
def dump(p,d):p.write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n')
def h(p):return hashlib.sha256(p.read_bytes()).hexdigest()
cases=[]
def add(i,arm,ddl,q,m,rows,mrows,reason):
 sn='vkr022_'+i.lower();cases.append({'id':i,'arm':arm,'tables':[{'schema':sn,'name':'samples'}],'setup_sql':[f'CREATE SCHEMA {sn}']+[x.replace('@T@',sn+'.samples') for x in ddl],'query':q.replace('@T@',sn+'.samples'),'mutant_sql':m.replace('@T@',sn+'.samples'),'expected_original_rows':rows,'expected_mutant_rows':mrows,'semantic_argument':reason})
add('S0','conditional',['CREATE TABLE @T@(k integer UNIQUE CHECK(k BETWEEN -100 AND 100))','INSERT INTO @T@ VALUES(-100),(-2),(0),(2),(100),(NULL),(NULL)'],'SELECT DISTINCT ABS(k) AS magnitude FROM @T@ WHERE k>=0','SELECT ABS(k) AS magnitude FROM @T@ WHERE k>=0',[[0],[2],[100]],[[0],[2],[100]],'Nullable ordinary UNIQUE gives nonNULL injectivity; fixed k>=0 rejectsNULL and ABS is identity on admitted boundedint4. Only U selectable; no globalNN premise.')
add('S1','stock',['CREATE TABLE @T@(a integer NOT NULL,b integer NOT NULL)','CREATE UNIQUE INDEX s1_a_one ON @T@(a)','CREATE UNIQUE INDEX s1_a_two ON @T@(a)','CREATE UNIQUE INDEX s1_b_one ON @T@(b)','CREATE UNIQUE INDEX s1_b_two ON @T@(b)','INSERT INTO @T@ VALUES(1,10),(2,20),(3,30)'],'SELECT DISTINCT a,b FROM @T@','SELECT a,b FROM @T@',[[1,10],[2,20],[3,30]],[[1,10],[2,20],[3,30]],'Either actual UNIQUE(a) or UNIQUE(b) suffices for projectedpair distinctness with bothNN fixed. Two indexes percolumn are alternate evidence for oneU, not distinctlogicalfacts.')
add('N1','stock',['CREATE TABLE @T@(a integer NOT NULL,b integer NOT NULL)','INSERT INTO @T@ VALUES(1,10),(1,10),(2,20)'],'SELECT DISTINCT a,b FROM @T@','SELECT a,b FROM @T@',[[1,10],[2,20]],[[1,10],[1,10],[2,20]],'Without keypremises duplicate pairs legal; authoreddedupremoval changesbag. This is separate actualnegativefixture, not allowedS1data.')
corpus={'id':'EXP-022-STAGE0-v1','label_origin':'agent-authored pre-runtime semantic predictions;not independentbenchmark','source':'7924e9dbd3fd9c8572492f7208144d6aec8e822d','scope':'frozenplanonly;noDDLaftercapture,cacheortransport','cases':cases,'expected_supports':{'S0':[['U_k']],'S1':[['U_a'],['U_b']],'N1':[]},'subset_order':'increasingcardinality thenlexfactID','expected_bags_unordered':True,'nonnull_frame':'S1/N1 validatedNN fixed;S0 nullable throughout','solver_timeout_ms':10000,'enum_bound_cap':4}
dump(c/'corpus.json',corpus)
(e/'contract.md').write_text('''# EXP022 stage0 contract

Actual JDBC imports S0 via preserved012conditional loader/exporter, S1/N1 via stock analytical logic plus capture-only hook. These are separate arms; no006/016/017 changes. Main source untouched. PostgreSQL18.6 scratch only, loopback, per-case rollback. No postcapture DDL, live certificate reuse or UI.

S1 keeps int4/validated NOT NULL and source/typed plan fixed. Its four physical unique indexes represent two incomparable semantic facts Ua/Ub. Actual evidence queried per index key attnum; eligibility is not a one-column-table restriction. Semantic IDs exclude physicalOID. Duplicate stock entries removed as a whole fact bundle in hypothetical subset copies; metadata nullability stays unchanged.

S0 is intentional singleton disconfirmation: fixed query-local sign predicate is background, not selectable catalog evidence. No globalNN support asserted. N1 independently executes duplicate counterexample.

Before solver, capture full actual request, metadata/catalog object rows and source hashes. Freeze helper after review and before ANY replay. Fresh-term exhaustive subsets: separate SAT nonvacuity B+A, then all collision formulas UNSAT. B includes valid row/query/type/same-row consistency; collision consists of equal observed outputs and different provenance. All-enabled full formula must match original obligations. UNKNOWN/unsupported/error cannot prove minimality. Frozen-plan-only scope is explicit: no transport to any changed catalog or regenerated Calcite plan. Independent regeneration does not prove correctness of B/A/C partition. Save SMT2/status/models. Actual JDBC observations are separate from hypothetical counterfactual profile replays.

Expected S1 supports {{Ua},{Ub}}, S0 {{U}} only; physical alternatives beneath facts are not semantic alternatives. Enumerating supports is WeTune/MARCO prior art. Two-level mapping candidate, novelty and usefulness unresolved. No cache API/framework, no performance superiority.
''')
for arm,source in [('stock',base),('conditional',w/'experiments/012/demo-copy')]:
 dest=e/arm
 shutil.copytree(source,dest,ignore=shutil.ignore_patterns('target'),dirs_exist_ok=True)
 f=dest/'src/main/java/io/github/vaneshik/sqlantipatterns/PropertyAnalysis.java';s=f.read_text()
 if arm=='conditional':
  start=s.index('        String captureDirectory = System.getProperty("vkr012.profileDir");');end=s.index('        Process process = null;',start);s=s[:start]+s[end:]
 hook='''        String captureDirectory = System.getProperty("vkr022.profileDir");
        if (captureDirectory != null) {
            try {
                Files.createDirectories(Path.of(captureDirectory));
                JSON.writeValue(Path.of(captureDirectory).resolve(String.format("request-%03d.json", captureSequence++)).toFile(), request);
            } catch (IOException e) { throw new IllegalStateException("EXP022 request capture failed", e); }
        }
'''
 s=s.replace('    private static final Path WORKER = extractWorker();','    private static final Path WORKER = extractWorker();\n    private static int captureSequence = 0;')
 s=s.replace('        Process process = null;',hook+'        Process process = null;');f.write_text(s)
 (e/'patches'/arm).mkdir(parents=True,exist_ok=True)
 for src in (base/'src/main').rglob('*'):
  if not src.is_file():continue
  rel=src.relative_to(base);new=dest/rel
  if src.read_bytes()!=new.read_bytes():
   (e/'patches'/arm/(src.name+'.patch')).write_text(''.join(difflib.unified_diff(src.read_text().splitlines(True),new.read_text().splitlines(True),fromfile='a/'+str(rel),tofile='b/'+str(rel))))
for case in cases:
 (e/'raw').mkdir(exist_ok=True);(e/'requests'/case['id']).mkdir(parents=True,exist_ok=True)
shutil.copytree(w/'experiments/005/dependencies',e/'dependencies',dirs_exist_ok=True)
dump(c/'freeze.json',{'at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'pre_runtime':True,'corpus_sha256':h(c/'corpus.json'),'contract_sha256':h(e/'contract.md'),'cases':3,'source_main':{arm:{str(p.relative_to(e/arm)):h(p) for p in (e/arm/'src/main').rglob('*') if p.is_file()} for arm in ['stock','conditional']}})
print('0223fixtures and separate stock/conditionalcopies frozen before runtime')
