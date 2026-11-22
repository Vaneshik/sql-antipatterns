from pathlib import Path
from collections import Counter
import json,hashlib,datetime,subprocess
P=Path(__file__).resolve().parent;W=P.parent.parent;repo=W.parent.parent/'sql-antipatterns-source';load=lambda p:json.loads(p.read_text());sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest();write=lambda p,d:p.write_text(json.dumps(d,indent=2)+'\n');f=load(P/'execution-freeze.json');c=load(W/'corpus/019/corpus.json');assert sha(W/'corpus/019/corpus.json')==f['corpus_sha256']
for name,h in f['stock_src_main'].items():assert sha(P/'stock'/name)==h and sha(repo/'demo'/name)==h,name
for name,h in f['harness'].items():assert sha(P/name)==h,name
rows=[];recoveries=0;phaseguards=0;suppguards=0;bag=lambda rs:Counter(json.dumps(r,sort_keys=True) for r in rs)
for case in c['cases']:
 cid=case['id'];d=load(P/'raw'/(cid+'.json'));assert d['captureStatus']=='completed' and d['fixtureCleanupStatus']=='committed' and d['executionTransactionRolledBack'];assert (P/'raw'/(cid+'.exit')).read_text().strip()=='0'
 gate=d['eligibility'];analysis=d['finalAnalysis'];stored=d['storedActualCandidateSQL'];assert gate['status']==case['expected_gate'];assert stored==analysis['actualEmittedSQL'];assert d['certificateEvidence']['kind']=='descriptive_record_not_portable_API' and d['certificateEvidence']['transactionGuardEnforced']==case['guarded'];assert gate['lifetimeGuardEnforced']==case['guarded'];assert not d['targetLocksAfterOuterRollback'];assert d['executionCatalogBefore']==d['executionCatalogAfter']
 result={};guardrecords=[]
 for name in ['originalCurrentState','actualCandidateCurrentState']:
  for phase in ['plainExplain','actualExecution']:
   x=d[name][phase];assert x['status']=='success' and x['sqlstate']=='00000' and x['savepointRestored'] and x['connectionAliveAfterRestore']==[{'alive':1}];recoveries+=1
   if case['guarded']:
    for loc in ['guardBefore','guardAfterRollback']:guardrecords.append((name+'.'+phase+'.'+loc,x[loc]));phaseguards+=1
  result[name]=d[name]['actualExecution']['result']
 assert bag(result['originalCurrentState']['rows'])==bag(case['expected_original_rows']);assert bag(result['actualCandidateCurrentState']['rows'])==bag(case['expected_candidate_rows']);assert result['originalCurrentState']['metadata']==result['actualCandidateCurrentState']['metadata']
 b=d['bagOracle'];assert b['status']=='success' and b['savepointRestored'] and b['connectionAliveAfterRestore']==[{'alive':1}];recoveries+=1;difference=b['result']['rows'][0][0];assert difference==case['expected_difference']
 if case['guarded']:
  for loc in ['guardBefore','guardAfterRollback']:guardrecords.append(('bagOracle.'+loc,b[loc]));phaseguards+=1
  acquired=next(e['details'] for e in d['events'] if e['event']=='guard_acquired_before_final_metadata');guardrecords += [('guardAcquisition',acquired),('eligibility.guard',gate['guard']),('beforeOuterRollback',d['guardBeforeOuterRollback'])];suppguards+=3
  epoch=set()
  for path,x in guardrecords:
   assert x['valid'] and x['locks'] and not x['context']['autoCommit']
   for lock in x['locks']:assert lock['mode']=='AccessShareLock' and lock['granted'] and lock['relation_oid']==x['targetOID'];epoch.add(lock['virtualtransaction'])
  assert len(epoch)==1
 else:assert not guardrecords;epoch=set()
 ev=d['events'];positions={e['event']:i for i,e in enumerate(ev)};assert [e['sequence']for e in ev]==list(range(len(ev)));assert all(a['monotonicNanos']<b['monotonicNanos']for a,b in zip(ev,ev[1:]));assert positions['final_metadata_gate']<positions['final_analysis_saved_actual_SQL']<positions['execution_begin']<positions['outer_rollback_guard_expired']<positions['fixture_cleanup_commit']
 if case['guarded']:assert positions['guard_acquired_before_final_metadata']<positions['final_metadata_gate']
 if cid=='G02':
  assert d['firstMutation']['status']=='error_rolled_back' and d['firstMutation']['sqlstate']=='55P03';assert d['postreleaseRetry']['status']=='committed' and d['postreleaseRetry']['sqlstate']=='00000';assert positions['final_analysis_saved_actual_SQL']<positions['first_mutation_error_rollback']<positions['execution_begin']<positions['outer_rollback_guard_expired']<positions['postrelease_retry_begin']<positions['postrelease_retry_commit'];assert d['postreleaseCatalog']['primaryKey']==[]
 else:
  assert d['firstMutation']['status']=='committed' and d['postreleaseRetry']['status']=='not_requested'
  if cid=='G01':assert positions['final_analysis_saved_actual_SQL']<positions['first_mutation_commit']<positions['execution_begin']
  else:assert positions['first_mutation_commit']<positions['guard_acquired_before_final_metadata']
 if cid=='G03':assert not analysis['changed'] and d['candidateAdmission']['disposition']=='IDENTITY_SQL_ALLOWED' and 'DISTINCT' in stored.upper() and 'PK_present' in gate['reasons']
 else:assert analysis['changed'] and d['candidateAdmission']['disposition']=='DISTINCT_REMOVAL_ADMITTED' and 'DISTINCT' not in stored.upper()
 rows.append({'case':cid,'gateStatus':gate['status'],'gateChecks':gate['checks'],'gateReasons':gate['reasons'],'guardEnforced':case['guarded'],'certificateKind':d['certificateEvidence']['kind'],'candidateDisposition':d['candidateAdmission']['disposition'],'actualStoredSQL':stored,'actualOriginalRows':result['originalCurrentState']['rows'],'actualCandidateRows':result['actualCandidateCurrentState']['rows'],'bagDifference':difference,'recordedJDBCmetadataEqual':True,'firstMutation':d['firstMutation'],'postreleaseRetry':d['postreleaseRetry'],'phaseGuardChecks':10 if case['guarded'] else 0,'otherDistinctGuardChecks':3 if case['guarded'] else 0,'observedVirtualTransaction':sorted(epoch),'guardLocations':[path for path,_ in guardrecords],'targetLocksAfterOuterRollback':d['targetLocksAfterOuterRollback'],'raw':str((P/'raw'/(cid+'.json')).relative_to(W))})
status=subprocess.run(['git','status','--porcelain'],cwd=repo,capture_output=True,text=True,check=True);assert not status.stdout;(P/'source-git-status.txt').write_text(status.stdout);cleanup=load(P/'cleanup.json');assert cleanup['task_exit_code']==0 and not cleanup['scratch_exists'] and cleanup['pg_ctl_after_stop_exit']==3 and cleanup['port_connect_ex']==111 and cleanup['container_absent']
summary={'experiment':c['id'],'at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'actualCases':3,'actualConnections':6,'singleFreshPGLifecycle':True,'bagDifferences':[r['bagDifference']for r in rows],'variantAndBagSavepointRecoveries':recoveries,'phaseGuardChecks':phaseguards,'otherDistinctGuardChecks':suppguards,'repeatedCertificateSerializationNotExtraChecks':True,'recordedJDBCmetadataEqual':3,'oracleTransactionsRolledBack':3,'fixtureCleanupCommitted':3,'actualBTimeoutSQLSTATE':'55P03','prefrozenPostreleaseRetryCommits':1,'implemented':'narrow original/candidate AST+catalog eligibility and in-process context/lock monitoring','certificate':'descriptive evidence record,not portableAPI','cases':rows,'cleanup':cleanup,'integrity':{'executionSourceHarnessCorpusHashesMatch':True,'stockAllSrcMainExactPinned':True,'originalGitClean':True},'limits':['three directed schedules and one DROP PK DDL family,not allmetadata orDDLprotection','G03exercisesmissingPKreject;other implemented rejectbranchesnot runtimevalidated','requireGuard records but doesnotcompare transactiongeneration;finite harness controls outer boundaries','virtualtransaction same observedpercase,not persistentglobalidentifier or reusable API guarantee','no DBeaver/UI/executionpolicyintegration','initial Pythonprepare syntaxdraft preserved,not semantic/runtimefailure']};write(P/'summary.json',summary);print(json.dumps({k:v for k,v in summary.items()if k not in ['cases','limits']},indent=2))
