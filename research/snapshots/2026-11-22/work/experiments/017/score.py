from pathlib import Path
from collections import Counter
import json,hashlib,datetime,subprocess,socket
P=Path(__file__).resolve().parent;W=P.parent.parent;repo=W.parent.parent/'sql-antipatterns-source';sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest();load=lambda p:json.loads(p.read_text());write=lambda p,d:p.write_text(json.dumps(d,indent=2)+'\n')
freeze=load(P/'execution-freeze.json');corpus=load(W/'corpus/017/corpus.json');assert sha(W/'corpus/017/corpus.json')==freeze['corpus_sha256']
assert corpus['cases'][0]==next(c for c in load(W/'corpus/007/corpus.json')['cases'] if c['id']=='R15')
for arm,data in freeze['source_arms'].items():
 for name,h in data['files'].items():assert sha(P/arm/name)==h,(arm,name)
for name,h in freeze['harness'].items():assert sha(P/name)==h,name
for name,h in load(P/'direct-execution-freeze.json')['helper_files'].items():assert sha(P/name)==h,name
rows=[];registry=[];recoveries=0;bagrecoveries=0;auto=set();request_count=0
bag=lambda rows:Counter(json.dumps(r,sort_keys=True) for r in rows)
for case in corpus['cases']:
 cid=case['id'];pair={}
 for arm in ['stock','patched']:
  raw=P/'raw'/arm/(cid+'.json');d=load(raw);assert d['captureStatus']=='completed' and d['analyzerStatus']=='success' and d['transactionRolledBack'];assert (raw.with_suffix('.exit')).read_text().strip()=='0'
  variants={}
  for v in ['original','actualEmitted','authoredReference']:
   for phase in ['plainExplain','actualExecution']:
    x=d[v][phase];assert x['status']=='success' and x['sqlstate']=='00000' and x['savepointRestored'] and x['connectionAliveAfterRestore']==[{'alive':1}];recoveries+=1
   variants[v]=d[v]['actualExecution']['result']
  assert bag(variants['original']['rows'])==bag(case['expected_original_rows']);assert bag(variants['authoredReference']['rows'])==bag(case['expected_original_rows'])
  b=d['bagOracle'];assert b['status']=='success' and b['savepointRestored'] and b['connectionAliveAfterRestore']==[{'alive':1}];bagrecoveries+=1
  difference=b['result']['rows'][0][0];md=variants['original']['metadata']==variants['actualEmitted']['metadata'];assert md
  pair[arm]=d
  requestfiles=sorted((P/'requests'/arm/cid).glob('*.json'));request_count+=len(requestfiles)
  row={'case':cid,'arm':arm,'raw':str(raw.relative_to(W)),'changed':d['changed'],'emittedSQL':d['emittedSql'],'bag_difference':difference,'full_JDBCmetadata_equal':md,'original_rows':variants['original']['rows'],'emitted_rows':variants['actualEmitted']['rows'],'initial_properties':d['initialProperties'],'final_properties':d['finalProperties'],'initial_rules':d['initialRules'],'request_count':len(requestfiles)};rows.append(row)
  auto.update(x['representation'] for x in d['initialProperties'])
  if arm=='patched':
   rr=[]
   for f in requestfiles:
    req=load(f);occ=[]
    def visit(nid,path):
     n=req['analysis']['nodes'][str(nid)]
     if n['kind'].endswith('TableScan'):occ.append({'nodeId':nid,'path':path,'CalciteSpelling':n['table'],'relationID':n['relation_id'],'resolvedTuple':n['resolved_table'],'localOID':n['relation_oid'],'fields':n['fields']})
     for i,ch in enumerate(n['inputs']):visit(ch,path+[i])
    visit(req['analysis']['root'],[])
    rr.append({'request':str(f.relative_to(W)),'sha256':sha(f),'actualIterationSQL':req['sql'],'registry':req['schema'],'occurrences':occ})
   registry.append({'case':cid,'actualRequests':rr})
 assert pair['stock']['initialPlan']==pair['patched']['initialPlan'],cid
 for a,b in zip(pair['stock']['loadedMetadata'],pair['patched']['loadedMetadata']):
  assert (a['schema'],a['table'],a['fields'],a['keys'])==(b['schema'],b['table'],b['fields'],b['keys']),cid
assert sum(x['bag_difference']!=0 for x in rows if x['arm']=='stock')==1
assert all(x['bag_difference']==0 for x in rows if x['arm']=='patched')
replay=[];invariants=[];faults=[]
for f in sorted((P/'direct').glob('*.json')):
 d=load(f);assert d['capture_status']=='completed',f;assert f.with_suffix('.exit').read_text().strip()=='0'
 assert sha(P/d['request_source'])==d['request_sha256'],f
 if d['kind']=='direct_fault_injection_validation_control':
  assert all(r['status']=='UNSUPPORTED' and r['reason'].startswith('EXP017 identity:') for r in d['results']);faults.append({'file':str(f.relative_to(W)),'mode':d['forced_representation'],'mutation':d['mutation'],'results':d['results']})
 else:
  replay.append({'file':str(f.relative_to(W)),'arm':d['arm'],'case':d['case'],'mode':d['forced_representation'],'results':d['results']})
  if 'invariants' in d:
   assert all(c['actual']==c['expected'] for c in d['invariants']['checks']);oc=d['invariants']['occurrences'];assert oc[0]['tableID']==oc[1]['tableID'] and oc[0]['rid']!=oc[1]['rid'] and oc[0]['path']!=oc[1]['path'];invariants.append({'file':str(f.relative_to(W)),'arm':d['arm'],'case':d['case'],'mode':d['forced_representation'],'checks':[{k:v for k,v in c.items() if k not in ['smt2','model']}for c in d['invariants']['checks']]})
assert len(replay)==24 and len(faults)==6 and len(invariants)==8
for mode in ['enumeration','mux']:
 s=next(x for x in replay if x['arm']=='stock' and x['case']=='R15' and x['mode']==mode);p=next(x for x in replay if x['arm']=='patched' and x['case']=='R15' and x['mode']==mode)
 assert next(r for r in s['results'] if r['kind']=='distinct')['status']=='PROVED'
 assert next(r for r in p['results'] if r['kind']=='distinct')['status']=='UNKNOWN'
 assert next(r for r in p['results'] if r['kind']=='join_remove')['status']=='PROVED'
cleanup=load(P/'cleanup.json');r=subprocess.run(['docker','inspect',(P/'direct-container.id').read_text().strip()],capture_output=True,text=True);(P/'direct-container-final-inspect.stderr').write_text(r.stderr);cleanup['direct_container_inspect_exit']=r.returncode;cleanup['direct_container_absent']=r.returncode==1 and ('no such object' in r.stderr.lower() or 'no such container' in r.stderr.lower());assert cleanup['direct_container_absent'];write(P/'cleanup.json',cleanup)
status=subprocess.run(['git','status','--porcelain'],cwd=repo,capture_output=True,text=True,check=True);assert not status.stdout;(P/'source-git-status.txt').write_text(status.stdout)
write(P/'registry-occurrence-evidence.json',registry)
write(P/'direct-summary.json',{'direct_replays':replay,'occurrence_invariants':invariants,'validation_fault_controls':faults,'warning':'Helper-forced engine, not actual Analyzer dispatch; base-present invariants do not exhaust mux presence choices.'})
summary={'experiment':corpus['id'],'at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'actualAnalyzerLifecycle':{'case_processes':12,'cases':6,'all_completed':True,'all_changed':True,'stock_capture_only':True,'stock_wrong_bag':1,'patched_wrong_bag':0,'patched_bag_and_fullmetadata_equal':6,'initial_plan_and_fields_keys_parity':6,'all_SQLSTATE_success':'00000','variant_phase_savepoint_recoveries':recoveries,'bag_savepoint_recoveries':bagrecoveries,'transactions_rolled_back':12,'actual_auto_representations':sorted(auto),'unchanged_actual_requests':request_count},'actualResults':rows,'separateDirectEvidence':{'forced_worker_replays':24,'selfjoin_invariant_records':8,'SAT_UNSAT_checks':16,'fault_control_replays':6,'fault_target_UNSUPPORTED_count':sum(len(x['results']) for x in faults)},'integrity':{'corpus_frozen_hash_ok':True,'exact008R15_dictionary_unchanged':True,'source_and_harness_freeze_ok':True,'original_git_clean':True},'cleanup':cleanup,'limitations':['directed knownregression+controls not independent benchmark','stock instrumentation dumps actualrequests only','workerJSON validator scoped to producer outputs and frozen faultforms;not complete arbitraryJSON validation','singleconnection loader binding not catalogsnapshot coherence or later execution lifetime','base-present selfjoin constraints,not all guardedDAG presence combinations','006/012/016fixes not combined;not productrelease;UI untested']}
write(P/'summary.json',summary)
print(json.dumps({k:v for k,v in summary.items() if k not in ['actualResults','limitations']},indent=2))
