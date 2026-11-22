"""Post-capture correctness and executor timing summary; never executes SQL."""
from pathlib import Path
from collections import Counter
import json,hashlib,statistics,datetime,subprocess
P=Path(__file__).parent;W=P/'../..';read=lambda p:json.loads(p.read_text());sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest();F=read(W/'corpus/013/fixtures.json');assert sha(W/'corpus/013/fixtures.json')==read(W/'corpus/013/freeze.json')['fixtures_sha256'];assert all(sha(P/k)==v for k,v in read(P/'raw-capture-manifest.json')['files'].items())
def bag(s):return Counter(json.dumps(x) for x in s['rows'])
def dist(v):
 q=statistics.quantiles(v,n=4,method='inclusive');return {'n':len(v),'median':statistics.median(v),'min':min(v),'max':max(v),'q1':q[0],'q3':q[2]}
def shape(p):return {k:v for k,v in p.items() if k in ['Node Type','Strategy','Partial Mode','Join Type','Relation Name','Index Name','Alias','Index Cond','Filter','Group Key']}|({'Plans':[shape(x) for x in p['Plans']]} if p.get('Plans') else {})
def nodes(p,path='root'):
 yield path,p
 for i,x in enumerate(p.get('Plans',[])):yield from nodes(x,path+'/'+str(i))
B=['Shared Hit Blocks','Shared Read Blocks','Shared Dirtied Blocks','Shared Written Blocks','Local Hit Blocks','Local Read Blocks','Temp Read Blocks','Temp Written Blocks']
result={'experiment':'EXP-013-EXECUTOR-PILOT','scored_at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'metric':'PG EXPLAIN ANALYZE executor Execution Time ms;not endtoend/model latency','cases':[]}
for s in F['cases']:
 cid=s['id'];r=read(P/'raw'/f'{cid}.json');assert int((P/'raw'/f'{cid}.exit').read_text())==0 and r['captureStatus']=='completed' and r['transactionRolledBack'] and r['correctnessGatePassed'];a,b,ref=r['original'],r['emitted'],r['authoredDedupRemoved'];assert bag(a)==bag(b)==bag(ref);assert a['metadata']==b['metadata']==ref['metadata'];assert a['rowCount']==s['expected_row_count'];assert r['bagDifference'][0]['differences']==0 and r['authoredDedupRemovedBagDifference'][0]['differences']==0
 x={'case':cid,'family':s['family'],'arm':s['arm'],'size':s.get('n_nonnull_rows',s.get('n_left_rows')),'selectivity':s.get('selectivity','unfiltered_control'),'row_count':a['rowCount'],'correctness_gate':True,'bag_difference':0,'full_metadata_equal':True,'initial_properties':r['initialProperties'],'changed':r['changed'],'original_sql':r['query'],'emitted_sql':r['emittedSql'],'variants':{}}
 measured=[t for t in r['timings'] if t['stage']=='measured'];warmup=[t for t in r['timings'] if t['stage']=='warmup'];assert len(measured)==20 and len(warmup)==4
 for stage,records,n in [('measured',measured,10),('warmup',warmup,2)]:
  for pair in range(n):
   rr=[v for v in records if v['pair']==pair];assert [v['variant'] for v in rr]==(['original','emitted'] if pair%2==0 else ['emitted','original']);assert [v['orderWithinPair'] for v in rr]==[0,1]
 for v in ['original','emitted']:
  ts=[t for t in measured if t['variant']==v];plans=[t['explain'][0] for t in ts];assert all(p['Plan']['Actual Rows']==s['expected_row_count'] and p['Plan']['Actual Loops']==1 for p in plans);shapes=[shape(p['Plan']) for p in plans];assert all(z==shapes[0] for z in shapes)
  heap=[{'run':i,'path':path,'node':n['Node Type'],'heap_fetches':n['Heap Fetches']} for i,p in enumerate(plans) for path,n in nodes(p['Plan']) if 'Heap Fetches' in n]
  x['variants'][v]={'executor_ms':dist([p['Execution Time'] for p in plans]),'planning_ms':dist([p['Planning Time'] for p in plans]),'plan_shape':shapes[0],'root_buffers':{k:{'min':min(p['Plan'].get(k,0) for p in plans),'max':max(p['Plan'].get(k,0) for p in plans)} for k in B},'heap_fetches_per_node':heap,'hash_disk_usage_kb_max':max(n.get('Disk Usage',0) for p in plans for _,n in nodes(p['Plan'])),'hash_peak_memory_kb_max':max(n.get('Peak Memory Usage',0) for p in plans for _,n in nodes(p['Plan']))}
 pairs=[]
 for i in range(10):
  d={t['variant']:t['explain'][0]['Execution Time'] for t in measured if t['pair']==i};pairs.append({'pair':i,'original_ms':d['original'],'emitted_ms':d['emitted'],'original_minus_emitted_ms':d['original']-d['emitted'],'original_over_emitted':d['original']/d['emitted']})
 x['paired']=pairs;x['paired_delta_ms']=dist([p['original_minus_emitted_ms'] for p in pairs]);x['paired_ratio']=dist([p['original_over_emitted'] for p in pairs]);x['emitted_slower_pairs']=sum(z['emitted_ms']>z['original_ms'] for z in pairs);x['ratio_of_medians']=x['variants']['original']['executor_ms']['median']/x['variants']['emitted']['executor_ms']['median'];x['same_plan_shape']=x['variants']['original']['plan_shape']==x['variants']['emitted']['plan_shape']
 if s['arm']=='conditional012':
  m=r['loadedMetadata'][0];assert m['keys']==[] and m['fields'][0]['nullable'];assert len(m['conditionalMetadata']['keys'])==1;requests=[]
  for f in (P/'profiles'/cid).glob('*.json'):
   q=read(f);profile=next(iter(q['schema'].values()));assert profile['strict']==[] and profile['nullable_unique']==[[0]];requests.append(str(f.relative_to(P)))
  assert requests;x['conditional012_actual_profiles']=requests
 result['cases'].append(x)
cs=result['cases'];result['summary']={'final_fixture_captures_complete':len(cs),'changed_correct_SQL_pairs':len(cs),'wrong_result_on_changed':{'numerator':0,'denominator':len(cs)},'measured_explain_executions':sum(20 for x in cs),'warmup_explain_executions':sum(4 for x in cs),'initial_harness_gate_failures_preserved':2,'setup_failure_before_case_execution':1,'PG_lifecycles_total':3,'case_JVMs_total':12,'ABS_cases':8,'control_cases':2,'control_same_plan_shape':all(x['same_plan_shape'] for x in cs if x['family']=='unused_left_join_control'),'all_measured_temp_read_write_blocks_zero':all(v['root_buffers'][k]['max']==0 for x in cs for v in x['variants'].values() for k in ['Temp Read Blocks','Temp Written Blocks']),'all_measured_shared_reads_zero':all(v['root_buffers']['Shared Read Blocks']['max']==0 for x in cs for v in x['variants'].values()),'all_pairs_emitted_slower_count':sum(x['emitted_slower_pairs'] for x in cs),'limitations':['shared workstation;warm cache;10pairs not independent repeated lifecycle/statistical significance','ascending data/simple predicates/twoNULL only;no skew/nullfraction study','no VACUUM;index-only Heap Fetches preserved;visibility map may differ production','PG executor only;no parse/rewrite/planning/outputtransfer/model/UI latency claim','stock and conditional012 arms separate;not global speedup or representative benchmark']}
(P/'summary.json').write_text(json.dumps(result,indent=2)+'\n');print(json.dumps(result['summary'],indent=2));print('\ncase original_median emitted_median ratio slowerpairs sameplan')
for x in cs:print(x['case'],x['variants']['original']['executor_ms']['median'],x['variants']['emitted']['executor_ms']['median'],round(x['ratio_of_medians'],3),x['emitted_slower_pairs'],x['same_plan_shape'])
