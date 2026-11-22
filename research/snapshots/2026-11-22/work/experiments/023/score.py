from pathlib import Path
from collections import Counter
import json,datetime,hashlib
p=Path(__file__).parent;w=p.parents[1];j=lambda f:json.loads(f.read_text());corpus=j(w/'corpus/023/corpus.json')
def bag(rows):return Counter(json.dumps(x,sort_keys=True) for x in rows)
records=[];recoveries=0;admitted=0;rejected=0;explicit_reads=0
for spec in corpus['epochs']:
 cid=spec['id'];d=j(p/'raw'/f'{cid}.json');assert d['captureStatus']=='completed' and d['outerRollback'] and d['frameMatchesInitial'] and d['initialPlanMatchesE0'];o=d['oracles']['original'];fresh=d['oracles']['fresh'];assert bag(o['result']['rows'])==bag(corpus['expected_original_rows_by_epoch'][cid])
 for v in d['oracles'].values():assert v['status']=='success' and v['recovery']==[{'alive':1}];recoveries+=1
 assert d['oracles']['freshBag']['result']['rows']==[[0]] and o['result']['metadata']==fresh['result']['metadata'];assert d['oracles']['authoredMutantBag']['result']['rows']==[[1 if cid=='E3' else 0]]
 got=[];counts={};viewfacts={};phasecounts={}
 for policy in corpus['policy_order']:
  r=d['policies'][policy];a=d['storedCandidatePolicyAttempts'][policy];got.append(r['decision']);assert a['admitted']==r['decision'] and all(x==0 for x in a['countersBefore'].values())
  expectedfacts=spec['expected_facts'];assert r['view']['current_eligible_facts']==expectedfacts
  counts[policy]=len(r['refreshReads']);viewfacts[policy]=r['view']['current_eligible_facts'];phasecounts[policy]=a['countersAfter'];assert r['directProofCalls']==0
  groups=r['view']['evidence_map'];assert {k:len(v) for k,v in groups.items()}==spec['expected_index_counts']
  if a['admitted']:
   admitted+=1;assert a['countersAfter']=={'explain':1,'execute':1,'bag_oracle':1}
   for phase in ['explain','execution','bag']:assert a[phase]['status']=='success' and a[phase]['recovery']==[{'alive':1}];recoveries+=1
   assert a['bag']['result']['rows']==[[0]] and a['execution']['result']['metadata']==o['result']['metadata'] and bag(a['execution']['result']['rows'])==bag(o['result']['rows'])
  else:
   rejected+=1;assert a['countersAfter']=={'explain':0,'execute':0,'bag_oracle':0} and not any(k in a for k in ['explain','execution','bag'])
 assert got==corpus['expected_admit'][cid]
 digest=d['policies']['eager_semantic_digest'];two=d['policies']['two_level_evidence'];cheap=d['policies']['cheap_current_metadata']
 assert digest['refreshReads']==two['refreshReads'] and digest['decision']==two['decision'] and counts['two_level_evidence']==1
 assert cheap['decision']==cheap['currentStatisticIsKey']==cheap['freshNamedFound']
 assert len(d['sharedFrameReads'])==3 and len(d['freshLoaderReads'])==3 and counts['cheap_current_metadata']==4 and all(counts[x]==1 for x in corpus['policy_order'] if x!='cheap_current_metadata')
 reads=3+3+sum(counts.values());explicit_reads+=reads
 records.append({'id':cid,'facts':spec['expected_facts'],'decisions':d['decisions'],'policy_explicit_refresh_reads':counts,'shared_frame_reads':3,'fresh_comparator_loader_reads':3,'total_instrumented_catalog_reads':reads,'digest_twolevel_exactSQLparameters_equal':True,'all_direct_refresh_proof_calls':0,'cheapStatistic_namedParity':True,'policy_dispatch_counters':phasecounts,'fresh_worker_dispatch_requests':d['freshWorkerDispatchRequests'],'authored_mutant_bag_difference':1 if cid=='E3' else 0,'frame_plan_fields_stable':True})
assert admitted==13 and rejected==7 and recoveries==67 and explicit_reads==56
bootstrap=j(p/'stored-supports.json');check=j(p/'support-checker-output.json');assert check['all_complete'] and check['valid'] and bootstrap['supports']==[['Ua'],['Ub']]
summary={'at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'experiment':'EXP-023-SERIAL-SUPPORT-NULL','verdict':'NO_ADDITIONAL_VALUE_SHOWN_IN_THIS_IMPLEMENTED_SCOPE','reason':'With currentfacts exactlyderivedfromeligibleevidence, eagersemanticdigest+sameantichain andtwolevelare analyticallydecisionequivalent;actual4epochsconfirm sameone-index-queryshape/params,zero refreshproofcalls. CheapcurrentCalciteStatsalso decidesall4 withoutsupportenumeration.','epochs':records,'totals':{'epochs':4,'policy_attempts':20,'admitted':13,'rejected':7,'admitted_bag_or_20field_metadata_mismatches':0,'rejected_candidate_dispatches':0,'phase_recoveries':67,'catalog_reads_explicit_instrumented':56,'fresh_Analyzer_invocations':4,'fresh_Analyzer_worker_dispatch_requests':7,'family_refresh_direct_solver_calls':0,'initial_support_subset_checks':4,'initial_support_nonvacuity_checks':4,'initial_partition_parity_checks':4,'initial_actualcanonical_parity_checks':1},'timing_study':'NOT_RUN_PER_PREFROZEN_STRUCTURAL_STOP','limitations':['finitefixedint4directprojection familyalreadymetadata-decidable','noextraaccuracyclaimedfrompureevaluatoridentity','no liveconcurrentcheckuse/lock/token/UIcertificate','driverinternaltraffic notinstrumented','proof/evidencealternatives maymatterelsewhere butno broaderadvantageestablished','noCPU/latencysuperiority or combinedcorrectedproduct claim']}
(p/'summary.json').write_text(json.dumps(summary,ensure_ascii=False,indent=2)+'\n');print(summary['verdict'],summary['totals'])
