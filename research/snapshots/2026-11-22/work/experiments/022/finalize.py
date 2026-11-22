from pathlib import Path
import json,hashlib,datetime
p=Path(__file__).parent;w=p.parents[1];now=datetime.datetime.now(datetime.timezone.utc).isoformat()
j=lambda f:json.loads((w/f).read_text())
def put(f,d):(w/f).write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n')
def sha(f):return hashlib.sha256((w/f).read_bytes()).hexdigest()
nextp={
 'id':'EXP-023-SUPPORT-UTILITY-DISCONFIRMATION-PROPOSAL','status':'proposal_only_not_authorized_runtime','question_id':'RQ-008','objective':'Test whether two-level catalog evidence adds anything beyond an eagerly refreshed canonical semantic-key digest plus the same established all-support antichain. A no-additional-value result is acceptable and should stop framework development.',
 'inputs':['reports/022.md','experiments/022/catalog-evidence-map.json','experiments/022/support-checker-output.json','evidence/cycle022-stock-friendly-preflight.json','evidence/active-utility-scout-001.json'],
 'candidate_hypothesis':'Fixed-scope catalog evidence mapping may avoid rebuilding or reproving a rewrite after one admissible physical support disappears, while safely refusing after the last semantic support disappears. This is not generic all-support enumeration novelty and may be matched completely by semantic digest refresh.',
 'strongest_null_hypothesis':'Refresh all eligible logical keys, canonicalize them, and test the already stored antichain. This baseline already ignores duplicate index objects and survives loss of one independent semantic support. If two-level evidence has no lower total cost or simpler trustworthy update path, it adds no demonstrated utility in this scope.',
 'bounded_scope':'Reuse only the fixed022S1 directprojection query with unchanged int4/validatedNN/source;serial externallyscheduled postcommit catalog states,no concurrentcheck-execute race,noUI/lock/token extension. Freeze new source/harness/corpus/timing before runtime. Use actualcatalog rows,never fabricatedlivefacts.',
 'suggested_epochs_prefreeze_exact_before_run':[
  {'id':'E0','event':'initial4uniqueindexes','expected_semanticfacts':['Ua','Ub'],'expected_usable':True},
  {'id':'E1','event':'droponeof2Uaindexes','expected_semanticfacts':['Ua','Ub'],'expected_usable':True,'purpose':'physicalevidence loss with unchanged semantic digest'},
  {'id':'E2','event':'droplastUaindex','expected_semanticfacts':['Ub'],'expected_usable':True,'purpose':'one semantic support lost; alternate alreadyproven support survives'},
  {'id':'E3','event':'dropbothUbindexes and insert one duplicatepair','expected_semanticfacts':[],'expected_usable':False,'purpose':'reject beforecandidate dispatch;separateauthoredcounterfactualbag witness only,notproductfinding'}
 ],
 'baselines':[
  'Fresh stock Analyzer at every epoch;actualcurrentSQL/oracles and fullcost counted.',
  'Eager fullcatalog refresh -> canonical semanticfact digest -> SAME stored complete antichain;no unnecessaryproof when any support remains. This is the strongest simple acceptance baseline.',
  'One deterministic first minimal support (Ua) with refresh;notcherrypicked and not solecomparison.',
  'Alloriginalfacts conjunctive dependency policy;safe but deliberately coarser lowerbaseline,not strongestcompetitor.',
  'Two-level eligible evidence map with frozen semantic antichain;declare exactlywhichcatalog reads andchecks actuallysaved. If it reads the same rows, do not claim acquisitioncost advantage.'
 ],
 'required_oracles':[
  'At every epoch fresh actualcatalog/rowshape/plan observations and independently fresh proof;unchangedSQL alone doesnot justifytransport.',
  'Exact eligiblecatalog mapping and stablehardframe;source/type/nullability/mapping change forcesfreshanalysis,rejectreuse.',
  'Original/admittedactualcandidate bags+allrecordedJDBCmetadata/SQLSTATE on SAME postchange state;rejectedpolicy has executioncounters provingno candidate dispatch.',
  'Storedsemanticantichain acceptedonlywithin022frozenfactsemantics;anyUNKNOWNfreshoracle leaves policycomparisonunresolved.',
  'No live race/lifetime guarantee: schedulechangesbefore eachrefresh/executionphase;existing019/020helpers are not silently integrated.'
 ],
 'cost_requirements':[
  'Measure matched totalwallcost perpolicy includinginitialsupportenumeration,metadataSQL,canonicalization,evidencevalidation,workerstartup/import/IPC/solve andrefresh costs,not onlysolver.elapsedMillis.',
  'Warm/cold lifecycle,pairedorder,repeats anddataset size must be exactfrozen in finalprotocol after feasibilityreview;no results-driven cacheflush/VACUUM/planforcing.',
  'Report solvercalls/catalogstatements and actual readshape beforelatency. With just4indexes anytimingdifference may be noise;no broadspeedupclaim.',
  'If two-level and semanticdigest policy have same decisions,readsandcalls, record structural noadvantage without forcing a largertimingstudy.'
 ],
 'falsifiers':['Semanticdigest+antichain completely matches safeacceptance and resource work;candidate shows no additionalvalue in declaredscope.','Evidence update hides requiredeligibility/framechange or fails freshproof/oracle.','Initialenumeration/validation cost outweighs savedreproof within observedvalidity horizon.'],
 'stop_rule':'One finitecomparison;do not grow a generalcacheframework to rescue negativeoutcome. Then prioritize application-derived independentworkload or matchedanalysiscost gap, using external-corpus-scout001.',
 'needs_review_before_runtime':True,'performance_or_novelty_claim_now':False
}
put('evidence/next-experiment023-proposal.json',nextp)
# Stage0 representation result, distinct from an implemented lifetime/caching policy.
reprs={'at':now,'semantic_supports':{'S0':[['U_k']],'S1':[['U_a'],['U_b']]},'baseline_representations':{'S1':{'all_facts_conjunction':['U_a','U_b'],'first_prefrozen_lex_support':['U_a'],'complete_antichain':[['U_a'],['U_b']],'two_level_evidence':'For eachU its2actualindexOID alternatives;same antichain above. See catalog-evidence-map.json.'}},'scope':'representation/encoding identificationonly;noevidenceloss orpolicyutilitytested','important_negative':'S0globalNN-vs-localfilter story rejected:fixedquerypredicate yields singleton{U};not two alternativecatalogsupports.'}
put('experiments/022/representation-result.json',reprs)
summary=j('experiments/022/summary.json');summary.update({'stage0_verdict':'identifiability_supported_within_frozen_plan_and_fact_universe','direct_subset_count':6,'direct_obligation_count':6,'direct_partition_parity_checks':6,'direct_nonvacuity_SAT_checks':6,'actual_to_canonical_profile_parity_checks':2,'certified_inclusion_minimal_supports':{'S0':[['U_k']],'S1':[['U_a'],['U_b']]},'semantic_fact_count_S1':2,'physical_evidence_object_count_S1':4,'live_reuse_or_utility_tested':False,'next_proposal':'evidence/next-experiment023-proposal.json'});put('experiments/022/summary.json',summary)
report='''# Цикл022 — два уровня premise supports: stage0

Гипотеза идентифицируемости выдержала малую проверку. Actual JDBC/profile даёт два независимых semantic facts `U_a`, `U_b`, каждый подтверждён двумя разными eligible index objects. Для frozen typed plan достаточны `{U_a}` или `{U_b}`; наличие четырёх индексов не означает четыре логические предпосылки. Это результат о mapping и конечном encoding. Безопасный live reuse, новая теория supports и практическое ускорение не установлены.

[Corpus/freeze](../corpus/022/corpus.json), [contract](../experiments/022/contract.md), [summary](../experiments/022/summary.json), [actual catalog map](../experiments/022/catalog-evidence-map.json), [independent status checker](../experiments/022/support-checker-output.json). Корпус и39 source/harness files заморожены до JDBC;19 direct-replay files — до первого replay. После результатов labels/fixtures/budget не менялись.

## Actual JDBC

PostgreSQL18.6, JDK21, Calcite1.42.0; scratch на127.0.0.1, без published ports. S0 использует отдельную012conditional loader/exporter copy, S1/N1 — stock analytical code с capture-only hook. Worker/SqlRewrite не менялись. Никаких006/016/017 исправлений и совместно проверенного продукта.

| Case | Фактические предпосылки | Initial property / actual SQL | Bag / metadata |
|---|---|---|---|
| S0: nullable UNIQUE + `k>=0`, DISTINCT ABS | strictkeys `[]`, nullable `true`, conditional `[[0]]`; bounded int4 CHECK в loader не импортируется | distinct PROVED; emitted SQL без DISTINCT | actual diff0;20 записанных JDBC attributes/column совпали |
| S1: DISTINCT a,b, обе NN | loaded/exported strict entries `[[0],[0],[1],[1]]`;4 разных index OID | property PROVED; named redundant-distinct FOUND; emitted SQL без DISTINCT | actual diff0; metadata совпали |
| N1: no-key duplicate pairs | keys `[]`, обе NN | property UNKNOWN; SQL сохранён | actual diff0; metadata совпали; authored no-DISTINCT mutant diff1 |

S1 named path имеет приоритет `apply || applyProperties`; initial property request захвачен до этого. Нельзя приписывать испускание S1 solver path лишь по PROVED. S0 named redundant-distinct отсутствует, property path применим. Authored mutant N1 — отдельный semantic negative control, не небезопасная рекомендация продукта. Для всех трёх сохранены SQL, планы, rows,20-field JDBC descriptors, SQLSTATE-capable per-phase outcomes и rollback.21 phase recovery подтвердили `SELECT1`; errors/timeouts этого прогона нет.

Catalog checker перед replay проверил actual relation/attnum/name/type mapping, per-index unique/valid/ready/immediate/live/full/nonexpression/singlekey/noINCLUDE, ordinary NULL semantics, builtin int4 default btree/opclass/options, отсутствие inheritance. Для S1 проверены отдельные validated/enforced NN constraints; whole-table one-column gate019 не копировался. Semantic identity не содержит indexOID; indexOID/constraintOID и snapshot сохранены как connection-local evidence provenance. Это проверка captured rows, не постоянно действующий API или гарантия snapshot coherence.

## Гипотетические subsets frozen profile

Direct replay отделён от actual Analyzer executions. В каждом subset заново построены terms с неизменными source, typed plan, fields/nullability и query predicates; удалён весь bundle дублирующих key entries. S0 fact остаётся `nullable_unique`, strict `[]`. Для S1 полная canonical profile с двумя facts отдельно сопоставлена исходной с четырьмя entries: XOR UNSAT. S0 actual/canonical parity также UNSAT.

| Case / selected facts | Nonvacuity B+A | Collision | Вывод в объявленном universe |
|---|---|---|---|
| S0 / empty | SAT | SAT | insufficient |
| S0 / U_k | SAT | UNSAT | inclusion-minimal |
| S1 / empty | SAT | SAT | insufficient |
| S1 / U_a | SAT | UNSAT | inclusion-minimal |
| S1 / U_b | SAT | UNSAT | inclusion-minimal |
| S1 / U_a,U_b | SAT | UNSAT | sufficient, nonminimal |

По одной collision obligation на subset; все шесть проверены. Дополнительно6 XOR partition checks UNSAT и6 genuine source/nonvacuity checks SAT. Background включает row-validity/query/type и consistency; collision добавляет равенство observed outputs и различную provenance. Partition явно воспроизводит bounded DISTINCT construction. XOR parity проверяет воспроизведение формулы, но не является независимым доказательством семантической корректности разделения B/A/C. [Helper](../experiments/022/replay_supports.py), [normalization parity](../experiments/022/actual_profile_parity.py), SMT2/models сохранены. SAT model — модель encoding, не автоматически PostgreSQL witness.

Независимый checker читает statuses без solver imports и без expected labels до вычисления supports: оба expected sets совпали, все subsets разрешены, monotonicity contradictions нет. Root отдельно re-solved24 сохранённых формулы:18 subset collision/parity/nonvacuity +6 actual/canonical/XOR; [audit](../evidence/cycle022-direct-SMT-root-audit.json), [parity/checker audit](../evidence/cycle022-profile-parity-checker-root-audit.json). Это дополнительная проверка сохранённых SMT, не второй JDBC run и не proof SQL semantics.

S0 — намеренный отрицательный вывод для первоначальной идеи альтернатив: фиксированный NULL-rejecting sign predicate уже входит в background, поэтому минимален `{U_k}`. Добавленный globalNN не второй минимальный catalog support; он здесь вообще не импортирован. Нельзя получать красивые альтернативы, делая часть исходного SQL selectable assumption.

## Что это даёт и чего не даёт

Подтверждена возможность различать semantic OR `{Ua} OR {Ub}` и physical evidence OR под каждым U на фактически импортированных объектах. Полная conjunction — достаточна, но не минимальна; один prefrozen support сохраняет лишь Ua; semantic antichain хранит оба. Two-level representation добавляет фактические evidence alternatives, но в022 ни один объект после capture не исчезал. Сведения о duplicate objects сами по себе не новая proof technique.

[WeTune§4.3](https://ipads.se.sjtu.edu.cn/_media/publications/wetune_final.pdf) и [Programming Z3§5.3](https://theory.stanford.edu/~nikolaj/programmingz3.html) уже содержат alternative supports/enumeration. PostgreSQL dependency invalidation и Boogie verification caching ограничивают broad novelty. Следующий кандидат отличия — actual eligible evidence mapping и его полезность относительно сильного semantic-digest baseline; это пока гипотеза.

Область ограничена frozen plan, одной базовой таблицей, direct int4 projection/ABS-sign примером, enum bound≤4, двумя selectable facts максимум в этом прогоне. Нет transport на изменённые metadata/Calcite plan, live DDL, concurrency/UI, complete/global minimum, performance comparison или independent workload. Solver timings в raw не end-to-end benefit.

[Cleanup](../experiments/022/cleanup.json): PG stopped/removed, scratch отсутствует, порт38617 refused111, disposable container отсутствует. Original clone clean. Native replay/checker processes завершились; новых сервисов нет.

[Следующий023 proposal](../evidence/next-experiment023-proposal.json) специально пытается опровергнуть дополнительную пользу: сравнить два уровня с eagerly refreshed canonical semantic digest + тем же полным support antichain. Эта простая база уже переживает redundant-index loss и альтернативный semantic support. Если decisions/reads/proof calls одинаковы, следует зафиксировать no additional value, а не раздувать framework. Runtime023 требует review; далее остаются application-derived independent corpus, полный analysis cost и live UI.
'''
(w/'reports/022.md').write_text(report)
s=j('sources.json');s['updated_at']=now;s['local_experiments'].append({'id':'EXP-022-TWO-LEVEL-SUPPORT-IDENTIFIABILITY','report':'reports/022.md','summary':'experiments/022/summary.json','corpus':'corpus/022/corpus.json','actual_jdbc_cases':3,'direct_hypothetical_subsets':6,'source_arms':['stockcaptureonlyS1N1','012conditionalS0'],'supported_observation':'actual4indexobjects→2semanticfacts;S1supportsUaORUb;S0singletonU;actualSQLbags/20recordedJDBCmetadataequal3/3','not_established':['novelty','liveDDLreuse','performanceadvantage','generalSQLproof'],'cleanup':'experiments/022/cleanup.json','source_commit':'7924e9dbd3fd9c8572492f7208144d6aec8e822d'})
put('sources.json',s)
st=j('state.json');st.update({'updated_at':now,'cycle':22,'status':'cycle_22_complete','active_question':None,'next_action':'Review023strongsemanticdigest/nullhypothesisprotocol before anyruntime;022stage0doesnotjustifylivecacheframework. Preserveindependentcorpus/cost/UIgaps.','last_completed_cycle':{'id':22,'question_id':'RQ-008','experiment_id':'EXP-022-TWO-LEVEL-SUPPORT-IDENTIFIABILITY','report':'reports/022.md','result':'S1UaORUb supports and2physicalindexalternativeseach;S0singletondisconfirmer;actual3bags/metadataequal;finiteencodingonly','experimental_execution':'3actualJVM/JDBCcases;6directhypotheticalsubsetreplays;independentstatuschecker;noDDLaftercapture'}})
st['verification']['cycle_22']='actualJDBC3/3bag+20metadataattributes equal;N1authoredmutantdiff1;6NV SAT/6partitionparity UNSAT;supportsS0{Uk},S1{Ua},{Ub};actual/canonicalparity2verified;21phase recoveries;cleanupverified'
for q in st['queue']:
 if q['id']=='RQ-008':q.update({'status':'partially_answered','next_action':'022stage0identifiabilitysupported;review023strongsemanticdigest/eagerantichainbaseline. Usefuldifference/noveltyunproved.','evidence':q.get('evidence',[])+['reports/022.md','experiments/022/support-checker-output.json']})
put('state.json',st)
i=j('evidence/idea-queue.json');i['updated_at']=now
for x in i['ideas']:
 if x['id']=='IDEA-001':x.update({'status':'stage0_identifiability_supported_utility_unproved','stage0_result':'022S0singleton;S1independentUaORUb with2physicalindexalternativeseach;6subsetsnonvacuous determinate.','next_proposal':'evidence/next-experiment023-proposal.json','strong_null_hypothesis':'eager canonical semanticdigest+sameantichain may match decisions and work completely.'})
i['external_evaluation_lead']='evidence/external-corpus-scout-001.json;application-derivedsourcepair labels,not independenthumanlabels;futureheldoutworkflow';put('evidence/idea-queue.json',i)
r=w/'README.md';r.write_text(r.read_text()+'\nДвадцать второй цикл: [022 — two-level supports stage0](reports/022.md), [actual catalog map](experiments/022/catalog-evidence-map.json), [independent checker](experiments/022/support-checker-output.json).3actual JDBC cases bags/20-field metadataequal;6hypothetical subsets даютS0{Uk},S1{Ua}OR{Ub},всеnonvacuous.4physicalindexes≠4semanticfacts.Новизна/live reuse/utilityнеустановлены;cleanupverified. [023proposal](evidence/next-experiment023-proposal.json) проверяетvalueпротивstrongsemanticdigest+allsupportbaseline,толькоreview/план.\n')
files=['reports/022.md','experiments/022/summary.json','experiments/022/catalog-evidence-map.json','experiments/022/support-checker-output.json','experiments/022/representation-result.json','experiments/022/execution-freeze.json','experiments/022/direct-execution-freeze.json','experiments/022/cleanup.json','evidence/next-experiment023-proposal.json']
put('experiments/022/artifact-manifest.json',{'at':now,'files':{f:sha(f) for f in files},'original_source_expected_clean':True,'executiondistinction':'3JDBCactualcases vs6directhypotheticalsubsets vs24rootSMTfilechecks;notmergedruntimecounts'})
print('report022/state/sources/README/proposal023 saved')
