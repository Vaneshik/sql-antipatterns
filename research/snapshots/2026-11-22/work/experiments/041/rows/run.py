from pathlib import Path
import json,subprocess,tempfile,shutil,re,datetime,hashlib,sys
import sqlglot
from generate import generate,Unsupported
O=Path(__file__).resolve().parent
PG=Path('/nix/store/flrwlz8saddhrcqy03csrxi28a3aa4bj-postgresql-18.6/bin')
def save(n,x):(O/n).write_text(json.dumps(x,ensure_ascii=False,indent=2)+'\n')
queries={
 'pairs':"SELECT p1.city, COUNT(*) AS pair_count FROM personnel AS p1 JOIN personnel AS p2 ON p1.city = p2.city AND p1.id < p2.id GROUP BY p1.city",
 'ordered-control':"SELECT p1.city, COUNT(*) AS pair_count FROM personnel AS p1 JOIN personnel AS p2 ON p1.city = p2.city GROUP BY p1.city"}
save('inputs.json',{'origin':'AUTHORED fixture and SQL, anchored to ProvSQL sr_why self-join/city/group mechanism; not literal source fixture or extension execution',
 'source':'https://github.com/PierreSenellart/provsql/blob/master/test/sql/sr_why.sql',
 'source_blob_sha1':'6fc3576d3ebadac6bae96dec3047d1aa09341323',
 'queries':queries,'question':{'selected_group':'Paris','task':'inspect COUNT contributors','warning_positive':False,'intent':'UNKNOWN'},
 'control':'Removing id-order predicate is a clearly AUTHORED legal query variation; ordered occurrence tuples, including self pairs, remain distinct derivations.',
 'expected_before_runtime':{'pairs':{'Paris_count':3,'selected_identity_pairs':[[1,2],[1,3],[2,3]]},'ordered-control':{'Paris_count':9,'unordered_base_support_count':6}},
 'closure':'Authored setup.sql with declared PK, nullable city, no concurrent writers; no external app fixture or native provenance package.'})
scratch=Path(tempfile.mkdtemp(prefix='vkr041-rows-'));data=scratch/'data';sock=scratch/'socket';sock.mkdir(mode=0o700)
port='56441';started=False;pid=None;commands=[];captures={}
def command(args,stem):
 try:
  r=subprocess.run([str(a) for a in args],text=True,capture_output=True,timeout=20)
  x={'argv':[str(a) for a in args],'exit':r.returncode,'stdout':r.stdout,'stderr':r.stderr}
 except subprocess.TimeoutExpired as e:
  x={'argv':[str(a) for a in args],'exit':None,'timeout':True,'stdout':str(e.stdout or ''),'stderr':str(e.stderr or '')}
 commands.append(x);save('commands.json',commands)
 (O/(stem+'.stdout')).write_text(x['stdout']);(O/(stem+'.stderr')).write_text(x['stderr'])
 return x
def psql(sql,stem,json_result=False):
 (O/(stem+'.sql')).write_text(sql.rstrip().rstrip(';')+';\n')
 r=command([PG/'psql','-X','-q','-A','-t','-v','ON_ERROR_STOP=1','-v','VERBOSITY=verbose','-h',sock,'-p',port,'-U','vkr041','-d','postgres','-f',O/(stem+'.sql')],stem)
 states=re.findall(r'(?:ERROR|FATAL):\s+([A-Z0-9]{5}):',r['stderr'])
 r['sqlstate']=states[-1] if states else '00000' if r['exit']==0 else None
 if json_result and r['exit']==0:r['value']=json.loads(r['stdout'])
 captures[stem]=r;save('captures.json',captures)
 if r['exit']!=0:raise RuntimeError(stem+' failed: '+r['stderr'])
 return r.get('value',r['stdout'])
def rows(sql,stem):
 return psql("SELECT COALESCE(json_agg(row_to_json(q)),'[]'::json) FROM ("+sql.rstrip().rstrip(';')+") q",stem,True)
try:
 assert command([PG/'initdb','-D',data,'-U','vkr041','-A','trust','--no-locale','--encoding=UTF8'],'initdb')['exit']==0
 conf=f"\nlisten_addresses = ''\nunix_socket_permissions = 0700\nunix_socket_directories = '{sock}'\nport = {port}\nstatement_timeout = '5s'\nlock_timeout = '2s'\nTimeZone = 'UTC'\n"
 (O/'scratch-settings.conf').write_text(conf)
 with (data/'postgresql.conf').open('a') as f:f.write(conf)
 assert command([PG/'pg_ctl','-D',data,'-l',scratch/'server.log','-w','start'],'start')['exit']==0
 started=True;pid=int((data/'postmaster.pid').read_text().splitlines()[0])
 psql("SELECT json_build_object('version',version(),'listen_addresses',current_setting('listen_addresses'),'socket',current_setting('unix_socket_directories'),'isolation',current_setting('transaction_isolation'),'server_addr',inet_server_addr())",'server-context',True)
 psql((O/'setup.sql').read_text(),'setup')
 catalog=psql("SELECT json_build_object('table_oid',c.oid,'relkind',c.relkind,'id_attnum',a.attnum,'id_not_null',a.attnotnull,'primary_key',con.contype='p','validated',con.convalidated,'immediate',NOT con.condeferrable,'key_attnums',con.conkey) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace JOIN pg_attribute a ON a.attrelid=c.oid AND a.attname='id' JOIN pg_constraint con ON con.conrelid=c.oid AND con.contype='p' WHERE n.nspname='public' AND c.relname='personnel'",'identity-catalog',True)
 assert catalog['relkind']=='r' and catalog['id_not_null'] and catalog['primary_key'] and catalog['validated'] and catalog['immediate'] and catalog['key_attnums']==[catalog['id_attnum']]
 identity={a:{'table':'personnel','id_column':'id','verified_primary_key':True} for a in ['p1','p2']}
 save('identity.json',{'catalog':catalog,'occurrence_map':identity,'binding_scope':'single fresh cluster public.personnel; fixed no-writer dataset. OID not global identity; no generic catalog loader/Rel mapping implemented.'})
 generated={};out={}
 for case,sql in queries.items():
  (O/(case+'-input.sql')).write_text(sql+';\n')
  g=generate(sql,identity,'Paris');generated[case]=g;(O/(case+'-generated.sql')).write_text(g['sql']+';\n')
  manual=(O/('manual.sql' if case=='pairs' else 'manual-control.sql')).read_text()
  observed=rows(sql,case+'-source-results');ev=rows(g['sql'],case+'-generated-results');base=rows(manual,case+'-manual-results')
  # SQL-native bag comparison; independent direct SQL baseline has different aliases/WHERE syntax.
  m='\n'.join(l for l in manual.splitlines() if not l.startswith('--')).rstrip().rstrip(';')
  diff=psql("WITH g AS ("+g['sql']+"), m AS ("+m+") SELECT json_build_object('generated_minus_manual',(SELECT count(*) FROM (SELECT * FROM g EXCEPT ALL SELECT * FROM m)d),'manual_minus_generated',(SELECT count(*) FROM (SELECT * FROM m EXCEPT ALL SELECT * FROM g)d))",case+'-bag-check',True)
  count=next(r['pair_count'] for r in observed if r['city']=='Paris')
  support_count=len({tuple(sorted({r['p1_rid'],r['p2_rid']})) for r in ev})
  out[case]={'source_rows':observed,'generated_evidence':ev,'manual_evidence':base,'bag_difference':diff,'count_star':count,'evidence_tuple_count':len(ev),'unordered_base_support_set_count':support_count,'count_matches_evidence_tuples':count==len(ev),'manual_bag_equal':all(v==0 for v in diff.values()),'explanation_ru':f"Для Paris COUNT(*)={count}: найдено {len(ev)} входных пар с отдельными идентификаторами p1/p2. Множества базовых строк дают {support_count} разных supports и не подменяют число derivations. Это зависимости результата, а не подтверждение ошибки или намерения пользователя."}
 save('generated-mapping.json',generated)
 guards=[]
 for label,q in [('left_join',queries['pairs'].replace(' JOIN ',' LEFT JOIN ')),('sum_measure',queries['pairs'].replace('COUNT(*)','SUM(p1.id)'))]:
  try:generate(q,identity,'Paris');guards.append({'case':label,'status':'UNEXPECTED_ADMIT'})
  except Unsupported as e:guards.append({'case':label,'status':'UNSUPPORTED','reason':str(e)})
 save('results.json',{'server_version':'18.6 (see server-context capture)','sqlglot_version':sqlglot.__version__,'origin':'AUTHORED mechanistic adaptation; not ProvSQL run','cases':out,'scope_guards':guards,'not_measured':['human effort/repair','warning accuracy','minimal causal supports','general query equivalence'],'baseline':'Separately authored manual SQL, executed on same fixed fixture. No human baseline trial.'})
 assert all(r['count_matches_evidence_tuples'] and r['manual_bag_equal'] for r in out.values())
 assert out['pairs']['count_star']==3 and out['ordered-control']['count_star']==9 and out['ordered-control']['unordered_base_support_set_count']==6
 assert all(r['status']=='UNSUPPORTED' for r in guards)
except Exception as e:
 save('error.json',{'type':type(e).__name__,'message':str(e)});raise
finally:
 cleanup={'scratch':str(scratch),'pid':pid,'started':started,'Unix_socket_only':True,'listen_addresses':''}
 if started:
  cleanup['stop_exit']=command([PG/'pg_ctl','-D',data,'-m','fast','-w','stop'],'stop')['exit']
  cleanup['poststop_status_exit']=command([PG/'pg_ctl','-D',data,'status'],'stopped-status')['exit']
 if (scratch/'server.log').exists():shutil.copyfile(scratch/'server.log',O/'server.log')
 cleanup['pid_exists']=Path('/proc/'+str(pid)).exists() if pid else None
 if not started or cleanup.get('stop_exit')==0:shutil.rmtree(scratch)
 cleanup['scratch_exists']=scratch.exists();cleanup['socket_exists']=(sock/('.s.PGSQL.'+port)).exists();save('cleanup.json',cleanup)
 print(json.dumps({'cases':list(captures),'cleanup':cleanup},ensure_ascii=False))
