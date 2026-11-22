import subprocess,tempfile,pathlib,json,shutil,hashlib,os
P=pathlib.Path(__file__).resolve().parent
PG=pathlib.Path('/nix/store/flrwlz8saddhrcqy03csrxi28a3aa4bj-postgresql-18.6/bin')
scratch=pathlib.Path(tempfile.mkdtemp(prefix='vkr037-context-'));data=scratch/'data';sock=scratch/'socket';sock.mkdir(mode=0o700);commands=[];started=False
(P/'scratch.json').write_text(json.dumps({'path':str(scratch),'socket':str(sock),'TCP':False,'port_unix_suffix':56379},indent=2))
def run(argv,stem):
 r=subprocess.run([str(x)for x in argv],text=True,capture_output=True,timeout=30);(P/(stem+'.stdout')).write_text(r.stdout);(P/(stem+'.stderr')).write_text(r.stderr);commands.append({'argv':[str(x)for x in argv],'exit_code':r.returncode,'stdout':stem+'.stdout','stderr':stem+'.stderr'});(P/'commands.json').write_text(json.dumps(commands,indent=2));return r
try:
 assert run([PG/'initdb','-D',data,'-U','vkr037context','-A','trust','--no-locale','--encoding=UTF8'],'initdb').returncode==0
 conf=f"\nlisten_addresses=''\nunix_socket_directories='{sock}'\nport=56379\nunix_socket_permissions=0700\nshared_buffers='16MB'\nmax_connections=5\nstatement_timeout='5s'\n"
 with open(data/'postgresql.conf','a')as f:f.write(conf)
 (P/'settings.conf').write_text(conf)
 assert run([PG/'pg_ctl','-D',data,'-l',P/'server.log','-w','start'],'start').returncode==0;started=True
 args=[PG/'psql','-X','--csv','-h',sock,'-p','56379','-U','vkr037context','-d','postgres']
 assert run(args+['-c',"SELECT version(),current_setting('listen_addresses'),current_setting('unix_socket_directories');"],'server').returncode==0
 assert run(args+['-f',P/'replay.sql'],'replay').returncode==0
finally:
 stop=run([PG/'pg_ctl','-D',data,'-m','fast','-w','stop'],'stop')if started else None
 status=run([PG/'pg_ctl','-D',data,'status'],'stopped-status')
 removed=False
 if status.returncode!=0:shutil.rmtree(scratch);removed=True
 (P/'cleanup.json').write_text(json.dumps({'stop_exit':stop.returncode if stop else None,'status_exit':status.returncode,'scratch_removed':removed,'scratch_exists':scratch.exists(),'TCP_disabled_by_config':True},indent=2))
