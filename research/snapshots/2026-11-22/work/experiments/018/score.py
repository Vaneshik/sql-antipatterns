from pathlib import Path
from collections import Counter
import json,hashlib,datetime,subprocess
P=Path(__file__).resolve().parent;W=P.parent.parent;repo=W.parent.parent/'sql-antipatterns-source';load=lambda p:json.loads(p.read_text());write=lambda p,x:p.write_text(json.dumps(x,indent=2)+'\n');sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest();f=load(P/'execution-freeze.json');c=load(W/'corpus/018/corpus.json');assert sha(W/'corpus/018/corpus.json')==f['corpus_sha256']
for name,h in f['unmodified_stock_src_main'].items():assert sha(P/'stock'/name)==h and sha(repo/'demo'/name)==h,name
for name,h in f['harness'].items():assert sha(P/name)==h,name
first=load(W/'corpus/018/initial-draft-before-lookup-name.json')
for a,b in zip(first['cases'],c['cases']):assert a=={k:v for k,v in b.items() if k!='lookup_name'}
assert sha(W/'corpus/018/initial-draft-before-lookup-name.json')==load(P/'pre-runtime-amendment.json')['original_draft_reconstructed_by_removing_only_lookup_name']
rows=[];recoveries=0;bagextra=0;jsonbag=lambda rs:Counter(json.dumps(r,sort_keys=True) for r in rs)
for case in c['cases']:
 cid=case['id'];d=load(P/'raw'/(cid+'.json'));assert d['captureStatus']=='completed' and d['fixtureCleanupStatus']=='committed' and d['executionTransactionRolledBack'];assert (P/'raw'/(cid+'.exit')).read_text().strip()=='0'
 initial=d['initialAnalysis'];fresh=d['freshAnalysis'];assert initial['context']['autoCommit'] and fresh['context']['autoCommit'];assert initial['changed'];stored=d['storedActualCandidateSQL'];assert stored==initial['actualEmittedSQL'];assert 'DISTINCT' not in stored.upper()
 for n in ['beforeAnalysis','afterChangeBeforeExecution']:assert d[n]['context']['autoCommit'] and d[n]['context']['jdbcIsolation']==2
 before=d['beforeAnalysis']['catalog'];after=d['afterChangeBeforeExecution']['catalog'];boid=before['binding'][0]['oid'];aoid=after['binding'][0]['oid'];assert boid==aoid if cid!='T03' else boid!=aoid
 assert not [l for l in d['locksBeforeScheduledChange'] if l.get('relation_oid')==boid]
 assert d['executionCatalogBefore']==d['executionCatalogAfter']==after
 result={}
 for name in ['originalPostchange','storedCandidatePostchange']:
  for phase in ['plainExplain','actualExecution']:
   x=d[name][phase];assert x['status']=='success' and x['sqlstate']=='00000' and x['savepointRestored'] and x['connectionAliveAfterRestore']==[{'alive':1}];recoveries+=1
  result[name]=d[name]['actualExecution']['result']
 assert jsonbag(result['originalPostchange']['rows'])==jsonbag(case['expected_postchange_original_rows'])
 assert jsonbag(result['storedCandidatePostchange']['rows'])==jsonbag(case['expected_postchange_candidate_if_actual_distinct_removed'])
 assert result['originalPostchange']['metadata']==result['storedCandidatePostchange']['metadata']
 b=d['bagOracle'];assert b['status']=='success' and b['savepointRestored'] and b['connectionAliveAfterRestore']==[{'alive':1}];bagextra+=1;diff=b['result']['rows'][0][0];assert diff==case['expected_difference_if_candidate_removed_DISTINCT']
 events=d['events'];assert [e['sequence'] for e in events]==list(range(len(events)));assert all(a['monotonicNanos']<b['monotonicNanos'] for a,b in zip(events,events[1:]))
 positions={e['event']:i for i,e in enumerate(events)};assert positions['fixture_commit']<positions['initial_analysis_saved_actual_SQL']<positions['session_change_complete']<positions['postchange_execution_begin']<positions['execution_rollback_autocommit_restored']<positions['fresh_analysis_complete_separate_boundary']<positions['fixture_cleanup_commit']
 execution=next(e for e in events if e['event']=='postchange_execution_begin');assert not execution['details']['context']['autoCommit'] and execution['details']['context']['jdbcIsolation']==2 and not execution['details']['B_writes_until_oracle_complete']
 if cid=='T02':assert d['mutationStatus']=='committed' and positions['initial_analysis_saved_actual_SQL']<positions['mutation_begin']<positions['mutation_commit']<positions['session_change_complete']
 else:assert d['mutationStatus']=='not_requested'
 if cid=='T01':assert fresh['changed'] and fresh['actualEmittedSQL']==stored
 else:assert not fresh['changed'] and 'DISTINCT' in fresh['actualEmittedSQL'].upper()
 rows.append({'case':cid,'raw':str((P/'raw'/(cid+'.json')).relative_to(W)),'storedCandidateLiteral':stored,'initialBinding':before['binding'],'postchangeBinding':after['binding'],'initialConstraints':before['constraints'],'postchangeConstraints':after['constraints'],'initialLoadedMetadata':initial['loadedMetadata'],'freshLoadedMetadata':fresh['loadedMetadata'],'originalPostchangeRows':result['originalPostchange']['rows'],'storedCandidatePostchangeRows':result['storedCandidatePostchange']['rows'],'bagDifference':diff,'recordedJDBCmetadataExactlyEqual':True,'SQLSTATE':'00000','freshAnalysisChanged':fresh['changed'],'freshActualSQL':fresh['actualEmittedSQL'],'eventCount':len(events),'heldTargetLocksBeforeChange':[]})
status=subprocess.run(['git','status','--porcelain'],cwd=repo,capture_output=True,text=True,check=True);assert not status.stdout;(P/'source-git-status.txt').write_text(status.stdout)
cleanup=load(P/'cleanup.json');assert cleanup['container_absent'] and not cleanup['scratch_exists'] and cleanup['port_connect_ex']==111 and cleanup['pg_ctl_after_stop_exit']==3 and cleanup['task_exit_code']==0
summary={'experiment':c['id'],'at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'actualStockCaseProcesses':3,'actualConnections':6,'singleFreshClusterLifecycle':True,'variantPhaseSavepointRecoveries':recoveries,'bagOracleSavepointRecoveries':bagextra,'postchangeOracleTransactionsRolledBack':3,'fixtureCleanupCommitted':3,'allSetupsAndScheduledChangesAsFrozen':True,'candidateLiteralPreserved':True,'recordedJDBCmetadataEqual':3,'stableControlDifference':0,'conditionalReuseBagMismatches':2,'freshAnalysisRetainsDistinctOnBothChangedPremiseCases':True,'cases':rows,'integrity':{'sourceAndHarnessFreezeMatch':True,'stockSrcMainExactPinned':True,'originalGitClean':True,'executionCorpusFreezeMatch':True,'preRuntimeLookupNameAmendmentExplicit':True},'cleanup':cleanup,'interpretation':'conditional reuse after explicitly changed premise,not unsoundness underoriginalpremises or liveUIreproduction','limits':['two directed changes,not all metadata races','defaultReadCommitted only,no generalisolationremedy','freshanalysis is observedseparateboundary,not atomic executioncertificate','no targetSQL oracle before scheduledchange;locks capture shows no heldtargetrelationlock','JDBCmetadata record includeslabel/typecode/typename/precision/scale/nullability;not every ResultSetMetaData API attribute']}
write(P/'summary.json',summary);print(json.dumps({k:v for k,v in summary.items() if k not in ['cases','limits']},indent=2))
