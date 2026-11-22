import json, pathlib, subprocess, tempfile, shutil
P=pathlib.Path(__file__).resolve().parent
PG=pathlib.Path('/nix/store/flrwlz8saddhrcqy03csrxi28a3aa4bj-postgresql-18.6/bin')
QUERIES={
 'independent_exists':"SELECT s.id FROM students s WHERE EXISTS(SELECT 1 FROM takes t WHERE t.student_id=s.id AND t.area='Systems') AND EXISTS(SELECT 1 FROM takes t WHERE t.student_id=s.id AND t.grade='A') ORDER BY s.id",
 'some_systems_A':"SELECT s.id FROM students s WHERE EXISTS(SELECT 1 FROM takes t WHERE t.student_id=s.id AND t.area='Systems' AND t.grade='A') ORDER BY s.id",
 'all_systems_A':"SELECT s.id FROM students s WHERE EXISTS(SELECT 1 FROM takes t WHERE t.student_id=s.id AND t.area='Systems') AND NOT EXISTS(SELECT 1 FROM takes t WHERE t.student_id=s.id AND t.area='Systems' AND t.grade<>'A') ORDER BY s.id"
}
# Authored fixtures, not sampled user data. Every student is in CS; types/NN close this example's NULL ambiguity.
FIXTURES={
 'F1_mixed_and_cross':[(1,'Systems','A'),(1,'Systems','B'),(2,'Systems','B'),(2,'Arts','A')],
 'F2_all_A':[(1,'Systems','A'),(1,'Arts','B')],
 'F3_mixed_only':[(1,'Systems','A'),(1,'Systems','B')]
}
# Declared before execution, based on explicit intended contract: include only students with
# at least one Systems course and A in every Systems course; Arts grades are irrelevant.
ORACLE={'contract':'Nonempty Systems enrollment and all Systems grades A; ignore Arts.',
        'expected_by_fixture':{'F1_mixed_and_cross':[], 'F2_all_A':[1], 'F3_mixed_only':[]},
        'provenance':'Authored membership assertions, not copied from native query outputs.'}
(P/'oracle.json').write_text(json.dumps(ORACLE,indent=2))
(P/'inputs.json').write_text(json.dumps({'queries':QUERIES,'fixtures':FIXTURES,'anchor':'DataPlay PVLDB2012 sections4.3–4.4; adapted authored SQL, no claim literal paper SQL.'},indent=2))
scratch=pathlib.Path(tempfile.mkdtemp(prefix='vkr041-intent-'));data=scratch/'data';sock=scratch/'socket';sock.mkdir(mode=0o700)
commands=[];started=False
def run(argv,stem):
 r=subprocess.run(list(map(str,argv)),text=True,capture_output=True,timeout=30)
 (P/(stem+'.stdout')).write_text(r.stdout);(P/(stem+'.stderr')).write_text(r.stderr)
 commands.append({'argv':list(map(str,argv)),'exit_code':r.returncode,'stem':stem});(P/'commands.json').write_text(json.dumps(commands,indent=2));return r
try:
 assert run([PG/'initdb','-D',data,'-U','vkr041intent','-A','trust','--no-locale','--encoding=UTF8'],'initdb').returncode==0
 conf=f"\nlisten_addresses=''\nunix_socket_directories='{sock}'\nport=56441\nunix_socket_permissions=0700\nshared_buffers='16MB'\nmax_connections=5\nstatement_timeout='5s'\n"
 with open(data/'postgresql.conf','a') as f:f.write(conf)
 (P/'settings.conf').write_text(conf)
 assert run([PG/'pg_ctl','-D',data,'-l',P/'server.log','-w','start'],'start').returncode==0;started=True
 args=[PG/'psql','-X','-A','-t','-v','ON_ERROR_STOP=1','-h',sock,'-p','56441','-U','vkr041intent','-d','postgres']
 assert run(args+['-c','SELECT version();'],'version').returncode==0
 observed={}
 for fid,rows in FIXTURES.items():
  sql="BEGIN; CREATE TEMP TABLE students(id integer PRIMARY KEY); CREATE TEMP TABLE takes(student_id integer NOT NULL REFERENCES students(id),area text NOT NULL,grade text NOT NULL);\n"
  sql+='INSERT INTO students VALUES '+','.join(f'({i})' for i in sorted({r[0] for r in rows}))+';\n'
  sql+='INSERT INTO takes VALUES '+','.join("(%d,'%s','%s')"%r for r in rows)+';\n'
  for cid,q in QUERIES.items():sql+=f"SELECT json_build_object('candidate','{cid}','output',COALESCE((SELECT json_agg(id ORDER BY id) FROM ({q}) q),'[]'::json));\n"
  sql+='ROLLBACK;\n';(P/(fid+'.sql')).write_text(sql)
  r=run(args+['-f',P/(fid+'.sql')],fid);assert r.returncode==0
  observed[fid]={x['candidate']:x['output'] for line in r.stdout.splitlines() if line.startswith('{') for x in [json.loads(line)]}
 partitions={fid:{} for fid in observed}
 for fid,outs in observed.items():
  for cid,out in outs.items():partitions[fid].setdefault(json.dumps(out),[]).append(cid)
 # Simple split count, stable lexical tie break. No optimal-information-gain claim.
 selected=sorted(partitions,key=lambda f:(-len(partitions[f]),f))[0]
 answer=ORACLE['expected_by_fixture'][selected]
 remaining=[c for c,o in observed[selected].items() if o==answer]
 manual=[c for c in QUERIES if observed[selected][c]==answer]
 results={'observed_outputs':observed,'partitions':partitions,'selection_score':{f:len(v) for f,v in partitions.items()},'selected_case':selected,'declared_answer':answer,'remaining_candidates':remaining,'manual_same_input_preview_remaining':manual,'same_input_agreement':set(remaining)==set(manual),'neither_remaining':list(QUERIES),'UNKNOWN_remaining':list(QUERIES),'oracle_all_fixtures_matches':{c:all(observed[f][c]==ORACLE['expected_by_fixture'][f] for f in FIXTURES) for c in QUERIES},'limits':'Finite authored candidate universe, no real-user intent inferred. Neither/UNKNOWN do not eliminate candidates and do not authorize a rewrite. No latency or superiority claim.'}
 (P/'results.json').write_text(json.dumps(results,indent=2));assert results['same_input_agreement']
finally:
 stop=run([PG/'pg_ctl','-D',data,'-m','fast','-w','stop'],'stop') if started else None
 status=run([PG/'pg_ctl','-D',data,'status'],'stopped-status')
 if status.returncode!=0:shutil.rmtree(scratch)
 (P/'cleanup.json').write_text(json.dumps({'stop_exit':stop.returncode if stop else None,'status_exit':status.returncode,'scratch_exists':scratch.exists(),'TCP_disabled':True},indent=2))
