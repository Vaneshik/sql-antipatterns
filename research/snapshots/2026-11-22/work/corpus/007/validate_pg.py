"""Bounded PG-only fixture validator. Does not import or run project code."""
from pathlib import Path
import json,hashlib,datetime,subprocess,tempfile,os,shutil
P=Path(__file__).parent;B=Path('/nix/store/flrwlz8saddhrcqy03csrxi28a3aa4bj-postgresql-18.6/bin');V=P/'validation';V.mkdir(exist_ok=True)
raw=(P/'corpus.json').read_bytes();corpus=json.loads(raw);frozen=json.loads((P/'freeze.json').read_text());assert hashlib.sha256(raw).hexdigest()==frozen['corpus_sha256']
assert len(corpus['cases'])==16 and len(set(c['id'] for c in corpus['cases']))==16
for c in corpus['cases']:
 assert set(c['named_diagnostic_labels'])==set(corpus['rule_semantics'])
 assert all(v['label'] in corpus['label_values'] and v['reason'] for v in c['named_diagnostic_labels'].values())
 assert all(ref in corpus['sources'] for ref in c['source_refs'])
 assert all(len(row)==len(c['runtime_oracle']['expected_labels']) for row in c['expected_original_rows'])
 assert c['candidates']
 assert c['rewrite_applicability']['label']==('positive' if any(x['role']=='legal_reference' for x in c['candidates']) else 'negative')
(V/'structure.json').write_text(json.dumps({'valid':True,'case_count':16,'source_hash':frozen['corpus_sha256'],'checked':'IDs,5 rule cells/case,label enums,reasons,source refs,row arity,candidate presence,applicability consistency'},indent=2)+'\n')
scratch=Path(tempfile.mkdtemp(prefix='vkr007-pg.'));sock=scratch/'socket';sock.mkdir();started=False
results=[];exit_code=0

def run(name,args):
 r=subprocess.run(args,capture_output=True,text=True);(V/(name+'.stdout')).write_text(r.stdout);(V/(name+'.stderr')).write_text(r.stderr);return r

def rows_expr(q):return "COALESCE((SELECT jsonb_agg(to_jsonb(z)) FROM ("+q+") z), '[]'::jsonb)"
def meta_expr(name):return "(SELECT jsonb_agg(jsonb_build_object('name',attname,'type',pg_catalog.format_type(atttypid,atttypmod),'notNull',attnotnull) ORDER BY attnum) FROM pg_catalog.pg_attribute WHERE attrelid='pg_temp."+name+"'::regclass AND attnum>0 AND NOT attisdropped)"
def bagdiff(q,c):return "(SELECT count(*) FROM ((("+q+") EXCEPT ALL ("+c+")) UNION ALL (("+c+") EXCEPT ALL ("+q+"))) diff)"
def bag(rows):return sorted(json.dumps(r,sort_keys=True) for r in rows)
try:
 r=run('init',[str(B/'initdb'),'-D',str(scratch/'data'),'--no-locale','--encoding=UTF8','-U','vkr007','--auth-local=trust']);r.check_returncode()
 r=run('start',[str(B/'pg_ctl'),'-D',str(scratch/'data'),'-l',str(scratch/'server.log'),'-o',f"-k {sock} -c listen_addresses=''",'-w','start']);r.check_returncode();started=True
 endpoint=[str(B/'psql'),'-X','-qAt','-v','ON_ERROR_STOP=1','-h',str(sock),'-U','vkr007','-d','postgres']
 r=run('server',endpoint+['-c',"SELECT json_build_object('version',version(),'listen_addresses',current_setting('listen_addresses'),'data_directory',current_setting('data_directory'))"]);r.check_returncode();server=json.loads(r.stdout);assert server['data_directory']==str(scratch/'data') and server['listen_addresses']==''
 for c in corpus['cases']:
  sql=['BEGIN','SET LOCAL statement_timeout = \'15s\'']+c['setup_sql']+[f"CREATE TEMP VIEW original_capture AS {c['query']}"]
  sql += [f"CREATE TEMP VIEW candidate_capture_{i} AS {a['sql']}" for i,a in enumerate(c['candidates'])]
  fields=["'case',"+"'"+c['id']+"'","'original',"+rows_expr(c['query']),"'originalMetadata',"+meta_expr('original_capture')]
  for i,a in enumerate(c['candidates']):fields+= ["'candidate_"+str(i)+"',jsonb_build_object('id','"+a['id']+"','rows',"+rows_expr(a['sql'])+",'metadata',"+meta_expr('candidate_capture_'+str(i))+",'bagDifference',"+bagdiff(c['query'],a['sql'])+")"]
  sql+=['SELECT jsonb_build_object('+','.join(fields)+')','ROLLBACK']
  path=V/(c['id']+'.sql');path.write_text(';\n'.join(sql)+';\n')
  r=run(c['id'],endpoint+['-f',str(path)])
  item={'case':c['id'],'partition':c['partition'],'psql_exit':r.returncode,'transaction':'explicit ROLLBACK on success; connection close aborts on failure'}
  if r.returncode==0:
   actual=json.loads(r.stdout);labels=c['runtime_oracle']['expected_labels'];rs=[[z[k] for k in labels] for z in actual['original']]
   checks={'original_bag_matches_authored':bag(rs)==bag(c['expected_original_rows']),'original_labels_match_authored':[v['name'] for v in actual['originalMetadata']]==labels}
   if c['runtime_oracle']['ordered_sequence']:checks['original_sequence_matches_authored']=rs==c['expected_original_rows']
   for i,a in enumerate(c['candidates']):
    x=actual['candidate_'+str(i)];rr=[[z[k] for k in labels] for z in x['rows']]
    checks[a['id']+'_bag_matches_authored']=bag(rr)==bag(a['expected_fixture_rows']);checks[a['id']+'_difference_matches_authored']=x['bagDifference']==a['expected_bag_difference'];checks[a['id']+'_labels_match_authored']=[v['name'] for v in x['metadata']]==labels
    checks[a['id']+'_types_equal_original']=[v['type'] for v in x['metadata']]==[v['type'] for v in actual['originalMetadata']]
    if c['runtime_oracle']['ordered_sequence']:checks[a['id']+'_sequence_matches_authored']=rr==a['expected_fixture_rows']
   item.update(actual=actual,checks=checks,passed=all(checks.values()))
  else:item.update(passed=False,setup_or_execution_error=r.stderr)
  results.append(item);(V/'results.json').write_text(json.dumps({'corpus_hash':frozen['corpus_sha256'],'kind':'PG-only reference/mutation fixture validation, not Analyzer results','server':server,'cases':results,'all_passed':all(x['passed'] for x in results)},indent=2)+'\n')
 if not all(x['passed'] for x in results):exit_code=1
finally:
 stop=run('stop',[str(B/'pg_ctl'),'-D',str(scratch/'data'),'-m','immediate','-w','stop']) if started else None
 status=run('final-status',[str(B/'pg_ctl'),'-D',str(scratch/'data'),'status'])
 if (scratch/'server.log').exists():shutil.copy2(scratch/'server.log',V/'server.log')
 shutil.rmtree(scratch)
 cleanup={'scratch_dir':str(scratch),'scratch_exists':scratch.exists(),'private_socket_exists':sock.exists(),'listen_addresses':'','tcp_listener':'disabled for this cluster','stop_exit':stop.returncode if stop else None,'pg_ctl_final_status_exit':status.returncode,'all_transactions':'16 explicit rollback statements if all cases succeed; no persistent fixture writes','analyzer_execution':'none','corpus_hash_after':hashlib.sha256((P/'corpus.json').read_bytes()).hexdigest(),'runner_exit':exit_code}
 (V/'cleanup.json').write_text(json.dumps(cleanup,indent=2)+'\n')
print(json.dumps({'cases':len(results),'all_passed':all(x['passed'] for x in results),'runner_exit':exit_code}))
raise SystemExit(exit_code)
