import pathlib,subprocess,tempfile,time,json,shutil,datetime,csv,decimal,collections,hashlib,difflib
P=pathlib.Path(__file__).resolve().parent;PG=pathlib.Path('/nix/store/flrwlz8saddhrcqy03csrxi28a3aa4bj-postgresql-18.6/bin');root=pathlib.Path(tempfile.mkdtemp(prefix='vkr196-pg-'));data=root/'data';sock=root/'socket';sock.mkdir();commands=[];started=False;start=time.monotonic()
def run(args,name):
 args=list(map(str,args));t=time.monotonic();p=subprocess.run(args,capture_output=True,text=True);(P/(name+'.stdout')).write_text(p.stdout);(P/(name+'.stderr')).write_text(p.stderr);commands.append({'argv':args,'name':name,'exit':p.returncode,'elapsed_s':time.monotonic()-t});return p
summary={}
try:
 assert run([PG/'postgres','--version'],'version').returncode==0
 assert run([PG/'initdb','-D',data,'-U','vkr196','-A','trust','--no-locale','--encoding=UTF8'],'initdb').returncode==0
 assert run([PG/'pg_ctl','-D',data,'-l',P/'server.log','-o',f"-k {sock} -h '' -p 5196",'-w','start'],'start').returncode==0;started=True
 base=[PG/'psql','-X','-h',sock,'-p','5196','-U','vkr196','-v','ON_ERROR_STOP=1']
 raw=run(base+['-d','postgres','-f',P/'clubdata.sql'],'raw-load')
 summary['raw_load_exit']=raw.returncode
 if raw.returncode:
  assert 'unrecognized configuration parameter "default_with_oids"' in raw.stderr
  src=(P/'clubdata.sql').read_text();assert src.count('SET default_with_oids = false;')==1
  adjusted=src.replace('SET default_with_oids = false;','-- PG18 compatibility: obsolete default_with_oids=false removed; table/data/constraints unchanged.')
  (P/'clubdata-pg18.sql').write_text(adjusted);(P/'compatibility.diff').write_text(''.join(difflib.unified_diff(src.splitlines(True),adjusted.splitlines(True),fromfile='clubdata.sql',tofile='clubdata-pg18.sql')))
  (P/'compatibility-amendment.json').write_text(json.dumps({'utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'before_query_outputs':True,'reason':'PG9.2dump obsolete session GUC rejected by PG18; remove only default_with_oids=false, never data/DDL/task/oracle','oracle_unchanged':True},indent=2))
  assert run(base+['-d','postgres','-c','DROP DATABASE exercises;'],'reset-after-raw-failure').returncode==0
  assert run(base+['-d','postgres','-f',P/'clubdata-pg18.sql'],'adapted-load').returncode==0
 assert run(base+['-d','exercises','--csv','-c',"SELECT (SELECT count(*) FROM cd.members) members,(SELECT count(*) FROM cd.facilities) facilities,(SELECT count(*) FROM cd.bookings) bookings;"],'source-counts').returncode==0
 q=run(base+['-d','exercises','--csv','-f',P/'reference.sql'],'reference');assert q.returncode==0
 contract=json.loads((P/'contract-v1.json').read_text());actual=list(csv.reader(q.stdout.splitlines()))[1:];expected=contract['expected_rows'];norm=lambda r:(r[0],r[1],decimal.Decimal(r[2]));aa=list(map(norm,actual));ee=list(map(norm,expected));summary.update({'actual_rows':len(aa),'expected_rows':len(ee),'multiset_equal':collections.Counter(aa)==collections.Counter(ee),'descending_cost':all(aa[i][2]>=aa[i+1][2] for i in range(len(aa)-1)),'exact_sequence_equal_after_numeric_normalization':aa==ee,'contract_sha256':hashlib.sha256((P/'contract-v1.json').read_bytes()).hexdigest(),'oracle_amendments':[],'no_subqueries_manual_source_check':'ReferenceSQL has one SELECT, joins and CASE; no subquery. No parser/fullSQLgeneralclaim.'})
 summary['task_pass']=summary['multiset_equal'] and summary['descending_cost'] and len(aa)==18
finally:
 if started:summary['shutdown_exit']=run([PG/'pg_ctl','-D',data,'-m','fast','-w','stop'],'stop').returncode
 summary['cluster_path_removed']=str(root);shutil.rmtree(root);summary['cluster_exists_after_cleanup']=root.exists();summary['elapsed_total_s']=time.monotonic()-start
 (P/'commands.json').write_text(json.dumps(commands,indent=2)+'\n');(P/'summary.json').write_text(json.dumps(summary,indent=2)+'\n')
print(json.dumps(summary))
