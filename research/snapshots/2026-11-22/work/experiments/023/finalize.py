from pathlib import Path
import json,hashlib,datetime
p=Path(__file__).parent;w=p.parents[1];now=datetime.datetime.now(datetime.timezone.utc).isoformat();j=lambda f:json.loads((w/f).read_text())
def put(f,d):(w/f).write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n')
def sha(f):return hashlib.sha256((w/f).read_bytes()).hexdigest()
proposal={
 'id':'CYCLE-024-EXTERNAL-APPLICABILITY-PREFLIGHT','status':'proposal_only_requires_review','question_id':'RQ-004','objective':'Move beyond authored key/guard fixtures: establish source/schema/dialect eligibility and actual analysis outcomes on a small application-derived fixed external selection. Use results to choose a real unresolved obligation for the next own-mechanism hypothesis;do not rescue023withmoreguardcases.',
 'source':'official WeTune issues atf99ee9ea0a1a4aa37d2a6f29f120fdaa92809bd4;externalsourcepair provenance,not independenthumantruth','inputs':['evidence/external-corpus-manifest-001.json','experiments/external-corpus-preflight/manifest.json','experiments/external-corpus-preflight/protocol.json','evidence/external-corpus-manifest-001-root-review.json','evidence/idea-queue.json'],
 'selection_frozen':'redmine:64,diaspora:57,redmine:65 heldout;solidus:79development. Noreservebackfill,noreselectionafterparseerrors. Discourse/GitLabexposurequarantine preserved.',
 'bounded_work':[
  'First resolve BASE vs OPT schema provenance using official pinned repository descriptions/schemaheaders and selectedapplicenseinventory,withoutopeningheldoutSQL for selection. Declare exactvariant before anyheldoutanalysis;neverchoosewhichevervariant makescandidatepass.',
  'InspectonlydevelopmentSoliduscase andschema tofixmechanicalparser/DDL/parameter policy. Freezeadapter/eligibility rules before inspecting3heldoutSQL cases. ThenreadallselectedexactSQLbytes withoutchangingselection.',
  'BeforeAnalyzer assign transparent case×namedrule labels onlywhen semanticargument underdeclaredschema isclear. AuthorafterSQL is externalprovenance/reference,not assumedcorrect/optimal. NA/unjudged remainsNA. This is agent/source-derived evaluation,notindependenthumanreview.',
  'Freezeexactsourcehashes,selectedDDL/SQL,parameterpolicy,currentPG18context,labelsanddenominators. Do notsilentlyconvertMySQL/SQLServersemantics intoPG;unsupported dialect/DDL/parameters retained.',
  'AttemptactualisolatedPGschema setup andstockpinnedJDBCAnalyzer onlywheredeclaredsourcecan beimportedfaithfully. Saveallsetup/load/parser/worker/Analyzer errors,initial/finalrules/properties,actualSQL,metadata/planandstatus. No productionpatches.',
  'Onchangedoutput validateSQLplanning onlywherepossible. EmptydatabaseorEXPLAIN success isNOTbag-equivalence/correctnesspass. Missingrepresentativedata isexplicitgap. Anyseparateauthoredwitnessdataset must be labelled synthetic and specifiedbeforeitsownfuture runtime,notcountedasnaturalexternalcoverage.'
 ],
 'denominators':{'external_source_pairs':4,'development':1,'heldout':3,'eligibility':'reportall4 and3heldout absolute statuses;allunsupported/errorsstaydenominator','detection':'onlyjudgedcase×rulecells;NAFOUNDreportseparately;pairrepairreference notbinarytruth','applicability':'authoredsemanticopportunitylabelsseparatefromchangedSQL andplanningcompleted','correctness':'no wrongresultratewithoutactualnontrivialdatasetoracle;do not turnemptyrowsinto0wrong result'},
 'status_taxonomy':['schema_variant_unresolved','schema_setup_error','unsupported_dialect','parameter_missing','loader_error','Analyzer_error','worker_UNKNOWN_UNSUPPORTED_TIMEOUT','completed_unchanged','completed_changed','output_planning_error','unjudged_semantics'],
 'falsifier':'No selectedpaircanfaithfully reachactualJDBC analysis underfixedsource/schema;thenreportexternalapplicabilitygapratherthanreplacecases. Ifmostcasesneedonlycheapmetadata, do not use them to claimsolver-specific utility.',
 'next_mechanism_gate':'Classify observed work as cheapmetadata-decidable,solver-needed,unsupported-obligation ormissingcatalogfact. Chooseoneownhypothesis onlyagainststrongestexistingbaseline;freshprimarysource scout must resolve that mechanism,not generate boilerplate summaries.',
 'scope':'One boundedexternalfeasibilitycycle;no broadbenchmark/latency/UI claim,no alteredproduction,no newguardframework. Schema provenance/adapterfreeze review before runtime.',
 'authorization':'proposalonly;no024sourceSQLsemanticinspection orruntime performed in023'
}
put('evidence/next-cycle024-proposal.json',proposal)
report='''# Цикл023 — проверка дополнительной пользы supports

**В проверенном scope дополнительной пользы two-level policy не показано.** Eager canonical semantic digest + тот же antichain дал одинаковые решения, тот же один catalog query с теми же parameters и ноль refresh proof calls. Cheap current Calcite metadata также решила все четыре состояния без antichain enumeration. По заранее заданному stop rule timing-study не запускался.

[Summary](../experiments/023/summary.json), [frozen corpus](../corpus/023/corpus.json), [contract/read shapes](../experiments/023/read-shapes.json), [source/harness freeze](../experiments/023/execution-freeze.json), [actual events](../experiments/023/events.json). Это отрицательный результат для дополнительной utility выбранной реализации на metadata-decidable family; не универсальная невозможность полезных premise/evidence supports.

## Фактический прогон

Один fresh PostgreSQL18.6 scratch, один JVM/JDK21 и stock Analyzer с request-capture-only hook. Тот же022S1 SQL/DDL импортирован в новом кластере. Перед использованием family выполнен **новый** actual E0 bootstrap: четыре hypothetical key subsets, genuine SAT nonvacuity, all-obligation collision checks, partition parity и actual4-entry→canonical2-fact parity. Из него получен `{Ua} OR {Ub}`; connection-local OID/proof из022 вслепую не переносился. [Bootstrap](../experiments/023/stored-supports.json), [independent root SMT audit](../evidence/cycle023-bootstrap-root-audit.json).

B менял только заранее объявленные ordinary indexes и в E3 добавил duplicate; каждый B commit завершался до A refresh. A analysis — autocommit; oracle transactions/savepoints завершались outer rollback до следующего события B. Нет concurrent check/use, lock/token/API/UI integration.

| Epoch | Фактические evidence objects | Cheap metadata / digest+antichain / two-level | Single Ua / all Ua AND Ub |
|---|---|---|---|
| E0 | Ua×2, Ub×2 | ADMIT | ADMIT |
| E1: drop первого Ua index | Ua×1, Ub×2 | ADMIT | ADMIT |
| E2: drop последнего Ua index | Ub×2 | ADMIT | REJECT |
| E3: drop обоих Ub, insert duplicate | нет | REJECT | REJECT |

Текущий actual relation binding, int4 columns/attnum, validated/enforced NOT NULL и source/initial plan/row type остались одинаковыми. Index evidence читалось заново, с gates по каждому фактическому ключу; факты не подставлялись вручную. Fresh Analyzer в E0–E2 удалял DISTINCT, в E3 сохранил. Его initial named redundant-distinct FOUND совпал с отдельным `Statistic.isKey({0,1})` в4/4 states. Это crosscheck: вызов Statistic сам по себе не означает исполнение всего named Analyzer path.

## Outcome и work accounting

20 stored-candidate policy attempts:13 admitted,7 rejected. Во всех13 admitted actual SELECT bags, EXCEPT ALL oracle и20 записанных JDBC metadata attributes/column совпали с original на том же состоянии. Во всех7 rejected counters до/после остались нулевыми, SELECT/EXPLAIN/bag phases отсутствуют. Отдельный authored mutant был выполнен независимо и в E3 дал bag difference1; это не dispatch отказавшего policy и не небезопасная рекомендация продукта.

Всего67 успешных phase savepoint recoveries с `SELECT1`. SQLSTATE-capable outcomes сохранены; runtime errors/timeout не наблюдалось. [Root raw audit](../evidence/cycle023-runtime-root-audit.json), [pure policy crosscheck](../experiments/023/policy-independent-check.json). Pure evaluator проверяет логику решений на captured inputs, а не SQL semantics. При точно одинаковом currentfactset и evidence-derived facts равенство digest/two-level следует из определения; actual JDBC проверил соответствие предпосылок этим состояниям, а не независимо «открыл» это тождество.

Явные catalog reads измерены на PreparedStatement.execute* boundary с SQL+parameters; driver-internal traffic не инструментировался. На epoch: shared hardframe3 reads, fresh Analyzer loader3, cheap policy4, каждый из четырёх остальных policies1. Итого56 recorded catalog reads. У digest и two-level по4 одинаковых refresh queries суммарно и по0 refresh proof calls. Cheap policy здесь использует stock loader3 + один дополнительный eligibility view; эту разницу реализации нельзя выдавать за преимущество proof family: cheap predicate не требует upfront enumeration вообще.

Fresh Analyzer comparator вызван4 раза и dispatch-нул7 worker requests. Это отдельная диагностическая работа harness; cheap policy сама worker не запускает. Family имеет реальную upfront стоимость нового E0 bootstrap (4subsets и parity/nonvacuity checks), поэтому она не бесплатный cache. Время worker.elapsedMillis не end-to-end cost. Ни latency benefit, ни speedup, ни performance значимость не оценивались. Helper explanation attempts не early-stop measurements.

## Вывод для идеи и дальнейшего исследования

022 показал идентифицируемость semantic supports × catalog evidence;023 не дал им дополнительной decision power или меньшего refresh work относительно сильного semantic-digest baseline. Сравнение только с full Analyzer или single support создало бы ложное впечатление преимущества. Данный strict-key direct projection уже решается текущим Calcite metadata. Новый framework/дополнительные fixtures ради спасения гипотезы не строились.

Результат не доказывает бесполезность альтернативных supports в solver-needed family, но такого положительного claim у нас пока нет. WeTune/MARCO enumeration, PG dependency invalidation и proof-caching prior art по-прежнему исключают generic novelty. Следующая полезная информация должна прийти извне направленных ключевых fixtures.

[024 proposal](../evidence/next-cycle024-proposal.json): четыре заранее выбранные application-derived пары WeTune, из них3 heldout, с явной BASE/OPT provenance, schema/dialect eligibility и actual JDBC analysis там, где source можно импортировать верно. Не менять selection по parse failures, не считать authorafter truth или пустые bags correctness. Цель — определить реальные cheap/solver-needed/unsupported obligations и выбрать следующую собственную гипотезу по этим данным. Нового024 исполнения в023 нет.

[Cleanup](../experiments/023/cleanup.json): scratch удалён, PG status3, порт35263 refused111, disposable container отсутствует; original git worktree чист.32 frozen files совпали, SQL/labels/epochs после runtime не менялись.
'''
(w/'reports/023.md').write_text(report)
s=j('sources.json');s['updated_at']=now;s['local_experiments'].append({'id':'EXP-023-SERIAL-SUPPORT-NULL','report':'reports/023.md','summary':'experiments/023/summary.json','corpus':'corpus/023/corpus.json','actual_epochs':4,'policy_attempts':20,'support_bootstrap_subsets':4,'source_arm':'pinnedstockcaptureonly;standaloneharnesspolicies','supported_observation':'digestandtwolevelactualsamequery/params/decisions/proofcalls;cheapStatisticalsoall4;13admittedbags/20metaequal,7rejectednodispatch','negative_result_scope':'noadditionalvalue in implementedfixedmetadata-decidablefamily;notuniversalimpossibility','timing':'notrunperprefrozenstructuralstop','cleanup':'experiments/023/cleanup.json'});put('sources.json',s)
i=j('evidence/idea-queue.json');i['updated_at']=now
for x in i['ideas']:
 if x['id']=='IDEA-001':x.update({'status':'negative_utility_in_declared023_scope_do_not_expand_framework','stage1_result':'023digestantichainmatchesdecisions/reads/calls;cheapmetadataalreadydecidesall4. No demonstratedadditionalvalue.','evidence':['reports/022.md','reports/023.md'],'next_action':'Stopcurrentframeworkbranch;solver-neededutility/generalnoveltyunestablished. Gatherexternalobligationevidencebeforechoosingnewadaptation.','next_proposal':'evidence/next-cycle024-proposal.json'})
i['research_direction_after_negative_result']='Keep source→mechanism→adaptation→experiment pipeline active;negativehypothesisresultsare evidence,notpermissiontoredefinegoal. Next externalcases informreal unresolvedobligations.';put('evidence/idea-queue.json',i)
st=j('state.json');st.update({'updated_at':now,'cycle':23,'status':'cycle_23_complete','active_question':None,'next_action':'Review024externalapplicationcaseeligibility/provenanceprotocol;noframeworkrescue ortimingexpansionafter023strongnull.','last_completed_cycle':{'id':23,'question_id':'RQ-008','report':'reports/023.md','experiment_id':'EXP-023-SERIAL-SUPPORT-NULL','result':'Noadditionalvalue in currentfixedfamily:digestsame1query/0proofcalls/decisions;cheapmetadataall4. 13admittedsafe,7rejectednodispatch.','experimental_execution':'onefreshPG/JVM lifecycle4serialepochs;freshE0subsetbootstrap4;20policyattempts67phase recoveries;notimingstudy'}})
st['verification']['cycle_23']='actual4epochs,13admittedbags/20metadataequal,7rejectedzero dispatch,67recoveries,56instrumentedcatalogreads;cheap/digest/twolevel decisionsidentical;digesttwolevel exactSQLparamsequal/0proofcalls;freshbootstrap4subsets,cleanuphashesverified'
st['tooling']['network']+=';023singleloopbackPGscratch/disposableJDBCcontainerhostnetwork,nopublishedports,freshE0nativepinnedPythonbootstrapinsidecontainer,allremoved'
st['tooling']['source_build']='023stockcaptureonly022hook reused,pinnedworker/SqlRewriteunchanged;standaloneTimelineProbe,purepolicychecker;originalgitclean'
for q in st['queue']:
 if q['id']=='RQ-008':q.update({'status':'partially_answered_negative_utility','next_action':'Stoptwolevelcacheframeworkbranchafter023strongnull. Novel/usefulmechanismmustsurvivecheapmetadata+semanticdigestbaseline;useexternalobligationevidencebeforeanotheradaptation.','evidence':q.get('evidence',[])+['reports/023.md','experiments/023/summary.json']})
 if q['id']=='RQ-004':q['next_action']='Review024fixedexternalmanifest4pairs(3heldout);source/schemaeligibilityfirst,unsupportedcounted,noemptydatacorrectnessclaim.'
put('state.json',st)
r=w/'README.md';r.write_text(r.read_text()+'\nДвадцать третий цикл: [023 — strong-baseline utility disconfirmation](reports/023.md), [summary](experiments/023/summary.json).4serialactualepochs:13admittedbags/20metadataequal,7rejectednodispatch;digest+antichain иtwolevelодинаковыdecisions/SQLreads/0proofcalls,cheapcurrentCalciteStatsтожеall4. Дополнительнаяпользавэтомscopeнепоказана;поstopruletimingнерасширялся.67recoveries,cleanupverified. Далее [024externalproposal](evidence/next-cycle024-proposal.json),толькоплан/review.\n')
files=['reports/023.md','experiments/023/summary.json','experiments/023/policy-independent-check.json','experiments/023/stored-supports.json','experiments/023/support-checker-output.json','experiments/023/execution-freeze.json','experiments/023/cleanup.json','evidence/next-cycle024-proposal.json']
put('experiments/023/artifact-manifest.json',{'at':now,'files':{f:sha(f) for f in files},'original_source_clean':not(p/'original-source-final-status.txt').read_text().strip(),'runtime_scope':'4epochs vs20policyattempts vs4freshE0subsets;do notconflate withrootSMTfileverification','no_timing_study':True})
freeze=j('experiments/023/execution-freeze.json');bad=[f for f,h in freeze['files'].items() if sha(f)!=h];assert not bad,bad
put('experiments/023/integrity.json',{'at':now,'frozen_files':len(freeze['files']),'hashes_match':True,'original_git_clean':not(p/'original-source-final-status.txt').read_text().strip(),'cleanup':j('experiments/023/cleanup.json')})
print('023checkpointcomplete;024proposal saved,no024execution')
