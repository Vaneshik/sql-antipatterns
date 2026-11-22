"""Small source-fixture native PG replay. No SQLMesh engine, product, or generic framework."""
from pathlib import Path
import json,subprocess,tempfile,shutil,re,csv,io,datetime
O=Path(__file__).resolve().parent
PG=Path('/nix/store/flrwlz8saddhrcqy03csrxi28a3aa4bj-postgresql-18.6/bin')
fixture=json.loads((O/'fixture.json').read_text()); side=json.loads((O/'context-sidecar.json').read_text())
source=(O/'source-query.sql').read_text(); before=(O/'native-source-query.sql').read_text(); after=(O/'authored-variant.sql').read_text()
scratch=Path(tempfile.mkdtemp(prefix='vkr037-review-'));data=scratch/'data';sock=scratch/'socket';sock.mkdir(mode=0o700);port='56337';started=False;pid=None;commands=[];results=[]
def save(n,x):(O/n).write_text(json.dumps(x,ensure_ascii=False,indent=2)+'\n')
def cmd(args,stem):
 try:
  r=subprocess.run([str(x) for x in args],text=True,capture_output=True,timeout=20);x={'argv':[str(x) for x in args],'exit':r.returncode,'stdout':r.stdout,'stderr':r.stderr}
 except subprocess.TimeoutExpired as e:x={'argv':[str(x) for x in args],'exit':None,'timeout':True,'stdout':str(e.stdout or ''),'stderr':str(e.stderr or '')}
 commands.append(x);save('commands.json',commands);(O/(stem+'.stdout')).write_text(x['stdout']);(O/(stem+'.stderr')).write_text(x['stderr']);return x
def psql(sql,stem,desc=False):
 p=O/(stem+'.sql');p.write_text(sql.rstrip().rstrip(';')+('' if desc else ';')+'\n'+('\\gdesc\n' if desc else ''))
 wrapper=O/(stem+'.psql');wrapper.write_text('\\set ON_ERROR_STOP on\n\\set VERBOSITY verbose\n'+"\\i '"+str(p)+"'\n\\echo __STATE__ :SQLSTATE\n")
 x=cmd([PG/'psql','-X','--csv','-h',sock,'-p',port,'-U','vkr037','-d','postgres','-f',wrapper],stem)
 errors=re.findall(r'(?:ERROR|FATAL):\s+([A-Z0-9]{5}):',x['stderr']);m=re.search(r'__STATE__\s+([A-Z0-9]{5})',x['stdout'])
 r={'phase':stem,'sql_file':p.name,'exit':x['exit'],'sqlstate':errors[-1] if errors else m.group(1) if m else None,'stdout':x['stdout'],'stderr':x['stderr'],'description_only':desc};results.append(r);save('results.json',results);return r
try:
 assert cmd([PG/'initdb','-D',data,'-U','vkr037','-A','trust','--no-locale','--encoding=UTF8'],'initdb')['exit']==0
 conf="\nlisten_addresses = ''\nunix_socket_permissions = 0700\n"+f"unix_socket_directories = '{sock}'\nport = {port}\n"+"statement_timeout = '5s'\nlock_timeout = '2s'\nTimeZone = 'UTC'\nDateStyle = 'ISO, MDY'\n"
 (O/'scratch-settings.conf').write_text(conf)
 with (data/'postgresql.conf').open('a') as f:f.write(conf)
 assert cmd([PG/'pg_ctl','-D',data,'-l',scratch/'server.log','-w','start'],'start')['exit']==0
 started=True;pid=int((data/'postmaster.pid').read_text().splitlines()[0])
 meta=psql('SELECT version(); SHOW listen_addresses; SHOW unix_socket_directories; SHOW transaction_isolation; SHOW TimeZone; SHOW DateStyle; SHOW server_encoding; SHOW search_path; SELECT inet_server_addr(),inet_server_port()','server-context');save('server.json',meta)
 assert psql((O/'setup.sql').read_text(),'setup')['exit']==0
 raw=psql(source,'literal-source-attempt')
 q0=psql(before,'native-source-query');q1=psql(after,'authored-variant-query')
 # Exact CTE body retained, derived observation changes only the consumer to SELECT *.
 cte0=before.split('\nSELECT\n')[0]+'\nSELECT * FROM filtered_orders_cte';cte1=after.split('\nSELECT\n')[0]+'\nSELECT * FROM filtered_orders_cte'
 a0=psql(cte0,'native-source-cte');a1=psql(cte1,'authored-variant-cte')
 for name,q in [('native-source',before),('authored-variant',after),('native-source-cte',cte0),('authored-variant-cte',cte1)]:psql(q,name+'-description',True)
 checks=[]
 def check(name,q,cols,expected,prov):
  vals=', '.join('('+','.join(str(row[c]) for c in cols)+')' for row in expected)
  oracle=f"WITH actual AS ({q}), expected({','.join(cols)}) AS (VALUES {vals}) SELECT (SELECT count(*) FROM (SELECT * FROM actual EXCEPT ALL SELECT * FROM expected) d) AS actual_minus_expected, (SELECT count(*) FROM (SELECT * FROM expected EXCEPT ALL SELECT * FROM actual) d) AS expected_minus_actual"
  r=psql(oracle,name);checks.append({'name':name,'expected':expected,'expected_provenance':prov,'raw':r})
 check('source-query-vs-source-expectation',before,['item_id','num_orders'],fixture['outputs']['query']['rows'],'EXTERNAL_SOURCE_YAML')
 check('source-cte-vs-source-expectation',cte0,['id','item_id'],fixture['outputs']['ctes']['filtered_orders_cte']['rows'],'EXTERNAL_SOURCE_YAML')
 declared=side['authored_variant']['intended_expected']
 check('variant-query-vs-declared-delta',after,['item_id','num_orders'],declared['query']['rows'],'AUTHORED_REQUIREMENT_EXPECTATION_FIXED_BEFORE_RUNTIME')
 check('variant-cte-vs-declared-delta',cte1,['id','item_id'],declared['ctes']['filtered_orders_cte']['rows'],'AUTHORED_REQUIREMENT_EXPECTATION_FIXED_BEFORE_RUNTIME')
 for n,b,a in [('query',before,after),('cte',cte0,cte1)]:
  r=psql(f'WITH old AS ({b}), new AS ({a}) SELECT (SELECT count(*) FROM (SELECT * FROM old EXCEPT ALL SELECT * FROM new)d) AS old_minus_new, (SELECT count(*) FROM (SELECT * FROM new EXCEPT ALL SELECT * FROM old)d) AS new_minus_old','before-after-'+n);checks.append({'name':'before-after-'+n,'expected_provenance':'OBSERVED_BAG_DELTA_NOT_A_CORRECTNESS_LABEL','raw':r})
 save('checks.json',checks)
except Exception as e:save('error.json',{'type':type(e).__name__,'message':str(e)});raise
finally:
 clean={'scratch':str(scratch),'pid':pid,'started':started,'listen_addresses':'','Unix_socket_only':True}
 if started:
  stop=cmd([PG/'pg_ctl','-D',data,'-m','fast','-w','stop'],'stop');status=cmd([PG/'pg_ctl','-D',data,'status'],'stopped-status');clean.update(stop_exit=stop['exit'],poststop_status_exit=status['exit'])
 if (scratch/'server.log').exists():shutil.copyfile(scratch/'server.log',O/'server.log')
 clean['pid_exists']=Path('/proc/'+str(pid)).exists() if pid else None
 if not started or clean.get('stop_exit')==0:shutil.rmtree(scratch)
 clean['scratch_exists']=scratch.exists();clean['socket_exists']=(sock/('.s.PGSQL.'+port)).exists();save('cleanup.json',clean)
 print(json.dumps({'phases':len(results),'states':[(r['phase'],r['sqlstate']) for r in results],'cleanup':clean}))
