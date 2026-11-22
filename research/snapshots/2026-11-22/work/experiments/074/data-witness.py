"""Finite authored-contract calculation, not MOAR/artifact execution."""
import hashlib,json
from pathlib import Path
base=Path(__file__).resolve().parent
path=base/'frozen'/'074-data-transfer-contract.json'
contract=json.loads(path.read_text())
expected_hash=json.loads((base/'freeze.json').read_text())['contracts'][path.name]['sha256']
if hashlib.sha256(path.read_bytes()).hexdigest()!=expected_hash:raise RuntimeError('frozen contract changed')
phase=contract['phase1_task_and_oracle']
docs={d['doc_id']:d for d in phase['documents']}
reference={tuple(x) for x in phase['reference_confirmed_identities']}
observed=[]
for candidate in contract['phase2_candidate_outputs']:
 records=candidate['records']
 predicted={(r['event_id'],r['attendee_id']) for r in records if r['claimed_status']=='confirmed' and r['event_id']=='DEMO-E1'}
 unsupported=[]
 for r in records:
  facts=docs.get(r['doc_id'],{}).get('facts',[])
  if not any(f['event_id']==r['event_id'] and f['attendee_id']==r['attendee_id'] and f['status']==r['claimed_status'] for f in facts):unsupported.append(r)
 proxy=sum(bool(r['attendee_id']) and r['attendee_id'] in docs.get(r['doc_id'],{}).get('text','') for r in records)
 missing=sorted(x[1] for x in reference-predicted)
 false=sorted(x[1] for x in predicted-reference)
 got={'weak_proxy':proxy,'raw_rows':len(records),'downstream_distinct_count':len(predicted),'aggregate_absolute_error':abs(len(predicted)-phase['reference_aggregate']['distinct_confirmed_attendees']),'missing_confirmed':missing,'false_confirmed':false,'task_acceptance':predicted==reference and not unsupported}
 observed.append({'id':candidate['id'],'observed':got,'matches_predeclared':got==candidate['expected_by_contract'],'unsupported_assertion_count':len(unsupported),'confirmed_identity_precision':len(predicted&reference)/len(predicted) if predicted else None,'confirmed_identity_recall':len(predicted&reference)/len(reference),'raw_confirmed_duplicate_count':sum(r['claimed_status']=='confirmed' and r['event_id']=='DEMO-E1' for r in records)-len(predicted)})
result={'origin':'Four fixed AUTHORED candidate records over three authored documents; no model, artifact code or real pipeline executed.','contract_sha256':expected_hash,'candidates':observed,'all_predeclared_matches':all(x['matches_predeclared'] for x in observed),'limits':'Finite arithmetic/set validation only; not an actual MOAR bug, generated-output benchmark, cost comparison or user utility measurement.'}
(base/'data-result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
print(json.dumps({'candidates':len(observed),'all_predeclared_matches':result['all_predeclared_matches']}))
