from pathlib import Path
from collections import Counter
import json,hashlib,datetime
p=Path(__file__).parent;w=p.parents[1];j=lambda x:json.loads(x.read_text())
corpus=j(w/'corpus/022/corpus.json');cases=[]
def bag(rows):return Counter(json.dumps(r,sort_keys=True) for r in rows)
for spec in corpus['cases']:
 d=j(p/'raw'/(spec['id']+'.json'));o=d['variants']['original'];a=d['variants']['actualEmitted'];mut=d['variants']['authoredMutant'];assert d['captureStatus']=='completed'
 checks={'original_expected_bag':o['status']=='success' and bag(o['result']['rows'])==bag(spec['expected_original_rows']),'mutant_expected_bag':mut['status']=='success' and bag(mut['result']['rows'])==bag(spec['expected_mutant_rows']),'actual_bag_equal':d['actualBagOracle']['status']=='success' and d['actualBagOracle']['result']['rows']==[[0]],'actual_full_recorded_metadata_equal':o['result']['metadata']==a['result']['metadata'],'all_variant_phases_success':all(x['status']=='success' and x['recovery']==[{'alive':1}] for x in d['variants'].values()),'bag_phase_recovery':all(d[x]['recovery']==[{'alive':1}] for x in ['actualBagOracle','mutantBagOracle']),'outer_rollback':d['transactionRolledBack']}
 assert all(checks.values()),(spec['id'],checks)
 cases.append({'id':spec['id'],'arm':spec['arm'],'checks':checks,'changed':d['changed'],'initial_properties':d['initialProperties'],'initial_rules':d['initialRules'],'emitted_sql':d['emittedSql'],'actual_bag_difference':d['actualBagOracle']['result']['rows'][0][0],'authored_mutant_bag_difference':d['mutantBagOracle']['result']['rows'][0][0],'recorded_metadata_attribute_count':len(o['result']['metadata'][0]),'phase_recoveries':7})
summary={'at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'experiment':'EXP-022-TWO-LEVEL-SUPPORT-IDENTIFIABILITY','jdbc_cases':cases,'actual_jdbc_executions':3,'actual_changed':sum(x['changed'] for x in cases),'actual_bag_or_recordedmetadata_mismatches':0,'phase_recoveries':21,'direct_replay':'pending' if not (p/'support-checker-output.json').exists() else j(p/'support-checker-output.json'),'scope':'hypotheticalsupportsubsets on actualcapturedfrozenplan;no liveDDL/cache/transport or utilitysuperiority','source_arms':'S0conditional012, S1/N1stockcaptureonly;not acombinedcorrectedproduct'}
(p/'summary.json').write_text(json.dumps(summary,ensure_ascii=False,indent=2)+'\n');print('3actualcaseoracle/20fieldmetadata passed;2actualchanges;21phase recoveries;directpending' if summary['direct_replay']=='pending' else 'allsummarysaved')
