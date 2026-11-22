"""Post-capture gate eligibility and semantic outcomes scored separately."""
from pathlib import Path
from collections import Counter
import json,hashlib,datetime
P=Path(__file__).parent;W=P/'../..';read=lambda f:json.loads(f.read_text());sha=lambda f:hashlib.sha256(f.read_bytes()).hexdigest();C=read(W/'corpus/016/corpus.json');assert C['cases'][:4]==read(W/'corpus/015/corpus.json')['cases'];assert sha(W/'corpus/016/corpus.json')==read(W/'corpus/016/freeze.json')['corpus_sha256'];assert all(sha(P/k)==v for k,v in read(P/'raw-capture-manifest.json')['files'].items())
def bag(rows):return Counter(json.dumps(x) for x in rows)
result={'id':'EXP-016-WHOLE-INPUT-TOTALITY-GATE','at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'cases':[]};variantphases=bagphases=errors=0
for spec in C['cases']:
 cid=spec['id'];baseline=read(P/'raw/stock'/f'{cid}.json');entries={};pagination=cid.startswith('L') or spec['has_pagination'];ordered=spec['ordered_total_PK']
 for arm in ['stock','A','B']:
  r=read(P/'raw'/arm/f'{cid}.json');assert int((P/'raw'/arm/f'{cid}.exit').read_text())==0 and r['captureStatus']=='completed' and r['analyzerStatus']=='success' and r['transactionRolledBack']
  assert r['initialPlan']==baseline['initialPlan'];assert [(m['fields'],m['keys']) for m in r['loadedMetadata']]==[(m['fields'],m['keys']) for m in baseline['loadedMetadata']]
  assert [(p['kind'],p['status']) for p in r['initialProperties']]==[(p['kind'],p['status']) for p in baseline['initialProperties']]
  observed={}
  for v in ['original','actualEmitted','authoredReference']:
   z=r[v]
   for phase in ['plainExplain','actualExecution']:
    q=z[phase];assert q['savepointRestored'] and q['connectionAliveAfterRestore']==[{'alive':1}];variantphases+=1;errors+=q['status']=='error'
   observed[v]={'plain_explain_status':z['plainExplain']['status'],'status':z['actualExecution']['status'],'sqlstate':z['actualExecution']['sqlstate'],'rows':z['actualExecution'].get('result',{}).get('rows')}
  a,b=r['original']['actualExecution'],r['actualEmitted']['actualExecution'];mismatch=a['status']!=b['status'] or a['sqlstate']!=b['sqlstate'];x={'arm':arm,'changed':r['changed'],'actual_emitted_sql':r['emittedSql'],'observations':observed,'outcome_mismatch':mismatch,'initial_plan_metadata_property_status_parity':True,'initial_named_FOUND':[v['ruleId'] for v in r['initialRules'] if v['status']=='FOUND'],'initial_properties':r['initialProperties']}
  if a['status']==b['status']=='success':
   ar,br=a['result'],b['result'];x['full_metadata_equal']=ar['metadata']==br['metadata'];x['observed_bags_equal']=bag(ar['rows'])==bag(br['rows']);x['ordered_sequence_equal']=ar['rows']==br['rows'] if ordered else None;x['strict_value_adjudication']='ordered sequence+bag' if ordered else 'fullbag' if not pagination else 'unorderedLIMITallowedrows;exactchoiceunjudged';assert x['full_metadata_equal']
   if ordered:assert x['ordered_sequence_equal'] and x['observed_bags_equal']
   elif not pagination:assert x['observed_bags_equal']
   elif cid in ['L02','L04']:
    for rr in [ar['rows'],br['rows']]:assert len(rr)==1 and rr[0] in spec['allowed_success_rows']
   bo=r['bagOracle'];assert bo['savepointRestored'] and bo['connectionAliveAfterRestore']==[{'alive':1}];bagphases+=1;x['except_all_observed_difference']=bo['result']['rows'][0][0] if bo['status']=='success' else None
   if ordered or not pagination:assert x['except_all_observed_difference']==0
  else:x['bag_adjudication']='notapplicable:errorsarenotbagpasses'
  if arm!='stock':
   events=[json.loads(l) for l in (P/'traces'/arm/cid/'events.jsonl').read_text().splitlines()];assert len(events)==1;x['gate']=events[0];expected_allow=not pagination if arm=='A' else not pagination or cid in ['N05','N06'];x['eligibility_matches_predeclared_scope']=events[0]['allowed']==expected_allow;assert x['eligibility_matches_predeclared_scope'];assert r['changed']==events[0]['allowed'];assert events[0]['pagination']==pagination
  entries[arm]=x
 for arm in ['stock','A','B']:
  expected=spec.get('expected_original_rows')
  if expected is not None:
   actual=entries[arm]['observations']['original'];assert actual['status']=='success' and bag(actual['rows'])==bag(expected)
 result['cases'].append({'case':cid,'pagination':pagination,'ordered_total_PK':ordered,'N07_new_bug_claim':False if cid=='N07' else None,'arms':entries})
summary={'case_count':9,'case_JVMs':27,'stock015_replay':True,'source_contract_frozen':True,'arms':{},'all9_initial_plan_fields_keys_property_status_parity':True,'variant_phase_recoveries':variantphases,'bag_oracle_recoveries':bagphases,'total_savepoint_recoveries':variantphases+bagphases,'SQL_errors_recovered_including_references':errors,'compile_setup_analyzer_errors':0,'prototype_scope':'named automaticrewritegate only;diagnosticFOUND/workerPROVEDnotchanged;notproductrelease/globaltotalityproof'}
for arm in ['stock','A','B']:
 xs=[(c['case'],c['arms'][arm]) for c in result['cases']];summary['arms'][arm]={'changed_cases':[cid for cid,x in xs if x['changed']],'outcome_mismatch_cases':[cid for cid,x in xs if x['outcome_mismatch']],'gate_refused_cases':[cid for cid,x in xs if 'gate' in x and not x['gate']['allowed']],'safe_limit_positive_coverage':{'numerator':sum(c['arms'][arm]['changed'] for c in result['cases'] if c['case'] in ['N05','N06']),'denominator':2},'no_limit_positive_changed':next(c['arms'][arm]['changed'] for c in result['cases'] if c['case']=='N08')}
result['summary']=summary;(P/'summary.json').write_text(json.dumps(result,indent=2)+'\n');print(json.dumps(summary,indent=2))
