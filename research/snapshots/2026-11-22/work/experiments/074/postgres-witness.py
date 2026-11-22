"""Read-only query witnesses over frozen author fixtures, isolated PostgreSQL."""
import csv,hashlib,io,json,os,shutil,subprocess,tempfile
from pathlib import Path
base=Path(__file__).resolve().parent
pg=Path(os.environ.get('VKR_PG_BIN','/nix/store/flrwlz8saddhrcqy03csrxi28a3aa4bj-postgresql-18.6/bin'))
freeze=json.loads((base/'freeze.json').read_text())
def contract(name):
 p=base/'frozen'/('074-'+name+'-transfer-contract.json')
 if hashlib.sha256(p.read_bytes()).hexdigest()!=freeze['contracts'][p.name]['sha256']:raise RuntimeError('contract changed')
 return json.loads(p.read_text())
h=contract('human');o=contract('operations')
root=Path(tempfile.mkdtemp(prefix='vkr074-pg-'));os.chmod(root,0o700)
data=root/'data';sock=root/'socket';sock.mkdir(mode=0o700)
result={'origin':'Frozen AUTHORED finite SQL fixtures; no actual diagnosis, learners or method implementation','postgres':subprocess.check_output([str(pg/'postgres'),'--version'],text=True).strip(),'human':{},'operations':{},'cleanup':{}}
started=False
setup=[]
def command(args,timeout=30):
 r=subprocess.run(args,capture_output=True,text=True,timeout=timeout)
 if r.returncode:raise RuntimeError(str(args[:2])+' failed: '+r.stderr)
 return r.stdout
args=[str(pg/'psql'),'-X','-q','-v','ON_ERROR_STOP=1','-h',str(sock),'-p','55474','-d','postgres']
def sql(text):return command(args+['-c',text])
def lit(x):
 if x is True:return 'TRUE'
 if x is False:return 'FALSE'
 if x is None:return 'NULL'
 if isinstance(x,int):return str(x)
 return "'"+str(x).replace("'","''")+"'"
def load(table,columns,rows):
 if rows:sql('INSERT INTO '+table+' ('+','.join(columns)+') VALUES '+','.join('('+','.join(lit(v) for v in row)+')' for row in rows)+';')
def query(q):
 raw=sql('COPY ('+q.strip().rstrip(';')+') TO STDOUT WITH (FORMAT CSV, HEADER TRUE);')
 parsed=list(csv.reader(io.StringIO(raw)))
 return {'columns':parsed[0],'rows':[[r[0]]+[int(v) for v in r[1:]] for r in parsed[1:]]}
def bag(rows):return sorted(tuple(r) for r in rows)
try:
 setup.append(command([str(pg/'initdb'),'-D',str(data),'--no-locale','--encoding=UTF8','--auth-local=trust','--auth-host=reject']))
 setup.append(command([str(pg/'pg_ctl'),'-D',str(data),'-l',str(base/'postgres.log'),'-o',"-k "+str(sock)+" -p 55474 -c listen_addresses='' -c unix_socket_permissions=0700",'-w','-t','10','start']))
 started=True
 sql("SET statement_timeout='5s';")
 for key,table,idcol,predicate in [('training','employees','employee_id','active = TRUE'),('matched_new_query_outcome','tickets','ticket_id','resolved = TRUE')]:
  f=h[key];sql(f['schema_sql']);load(table,f['fixture_columns'],f['fixture_rows'])
  snapshot=sql('COPY (SELECT * FROM '+table+' ORDER BY '+idcol+') TO STDOUT WITH (FORMAT CSV);')
  got=query(f['sql']);ids_raw=sql('COPY (SELECT '+idcol+' FROM '+table+' WHERE '+predicate+' ORDER BY '+idcol+') TO STDOUT WITH (FORMAT CSV);')
  ids=[int(line) for line in ids_raw.splitlines() if line]
  got.update(count_input_ids=ids,bag_matches_predeclared=bag(got['rows'])==bag(f['reference']['output_bag']),input_ids_match_predeclared=ids==f['reference']['count_input_ids'])
  if key=='training':
   foil=query('SELECT department, COUNT(*) AS n FROM employees GROUP BY department;');got['authored_foil_query']=foil;got['foil_matches_predeclared']=bag(foil['rows'])==bag(f['predeclared_foil']['output_bag']);got['reference_distinct_from_foil']=bag(got['rows'])!=bag(foil['rows'])
  got['fixture_unchanged']=snapshot==sql('COPY (SELECT * FROM '+table+' ORDER BY '+idcol+') TO STDOUT WITH (FORMAT CSV);')
  result['human'][key]=got
 sql('TRUNCATE employees;');load('employees',h['training']['fixture_columns'],h['negative_control']['fixture_rows'])
 neg=query(h['training']['sql']);foil=query('SELECT department, COUNT(*) AS n FROM employees GROUP BY department;')
 result['human']['negative_control']={'reference':neg,'authored_foil_query':foil,'same_bag':bag(neg['rows'])==bag(foil['rows']),'reference_matches_predeclared':bag(neg['rows'])==bag(h['negative_control']['reference_output_bag']),'foil_matches_predeclared':bag(foil['rows'])==bag(h['negative_control']['foil_model_output_bag']),'interpretation':'Same observed bag does not identify which reading a learner used; no learner was observed.'}
 f=o['fixture'];sql('CREATE TABLE '+f['schema']+';');columns=['id','region','amount','state'];load('sales',columns,[[r[k] for k in columns] for r in f['rows']])
 before=sql('COPY (SELECT * FROM sales ORDER BY id) TO STDOUT WITH (FORMAT CSV);')
 original=query(f['original_workload']);wrong=query(o['candidate_controls'][1]['query'])
 result['operations']={'original':original,'original_matches_predeclared':original['rows']==f['expected_observable']['ordered_rows'] and original['columns']==f['expected_observable']['columns'],'distinct_candidate':wrong,'candidate_matches_its_predeclared_wrong_rows':wrong['rows']==o['candidate_controls'][1]['predeclared_expected_rows'],'candidate_violates_task':wrong['rows']!=f['expected_observable']['ordered_rows'],'fixture_unchanged':before==sql('COPY (SELECT * FROM sales ORDER BY id) TO STDOUT WITH (FORMAT CSV);'),'limits':'No slow execution, plan, environmental anomaly/remediation, repair causality or timing comparison measured.'}
except Exception as e:
 result['error']=str(e)
 raise
finally:
 (base/'setup.log').write_text('\n'.join(setup))
 stopped=False
 if started:
  stop=subprocess.run([str(pg/'pg_ctl'),'-D',str(data),'-m','fast','-w','-t','10','stop'],capture_output=True,text=True,timeout=20)
  status=subprocess.run([str(pg/'pg_ctl'),'-D',str(data),'status'],capture_output=True,text=True,timeout=10)
  stopped=stop.returncode==0 and status.returncode==3
  result['cleanup'].update(stop_returncode=stop.returncode,post_stop_status=status.returncode,postmaster_stopped=stopped)
 if not started or stopped:
  shutil.rmtree(root);result['cleanup']['temporary_cluster_removed']=not root.exists()
 else:result['cleanup']['temporary_cluster_removed']=False
 (base/'postgres-result.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
 if started and not stopped:raise RuntimeError('cluster cleanup failed')
print(json.dumps({'human_training_matches':result['human']['training']['bag_matches_predeclared'],'new_query_matches':result['human']['matched_new_query_outcome']['bag_matches_predeclared'],'negative_control_same_bag':result['human']['negative_control']['same_bag'],'wrong_repair_rejected':result['operations']['candidate_violates_task'],'cleanup':result['cleanup']}))
