import subprocess,time,json,hashlib,re,os
from pathlib import Path
p=Path(__file__).resolve().parent
exe=os.environ['LUA_EXE'];c=json.loads((p/'contract-v1.json').read_text());assert hashlib.sha256((p/'compose-post.lua').read_bytes()).hexdigest()==c['source_sha256'];logs=[]
for name,args in [('version',['-v']),('run1',['harness.lua']),('run2',['harness.lua'])]:
 env=dict(os.environ,max_user_index='8');t=time.monotonic();r=subprocess.run([exe]+args,cwd=p,env=env,capture_output=True);(p/(name+'.stdout')).write_bytes(r.stdout);(p/(name+'.stderr')).write_bytes(r.stderr);logs.append({'argv':[exe]+args,'env_override':{'max_user_index':'8'},'exit':r.returncode,'elapsed_seconds':time.monotonic()-t});assert r.returncode==0
assert (p/'run1.stdout').read_bytes()==(p/'run2.stdout').read_bytes()
checks=[]
for line in (p/'run1.stdout').read_text().splitlines():
 method,path,typ,body=line.split('\t');f=dict(x.split('=',1) for x in body.split('&'));assert method=='POST';assert path=='http://localhost:8080/wrk2-api/post/compose';assert typ=='application/x-www-form-urlencoded';assert set(f)=={'username','user_id','text','media_ids','media_types','post_type'}
 uid=int(f['user_id']);assert 0<=uid<8;assert f['username']==f'username_{uid}';assert f['post_type']=='0';assert re.fullmatch('[A-Za-z0-9]{256}',f['text'][:256]);mentions=[int(x) for x in re.findall('@username_(\d+)',f['text'])];assert all(0<=x<8 and x!=uid for x in mentions)
 ids=json.loads(f['media_ids']);types=json.loads(f['media_types']);assert len(ids)==len(types) and 1<=len(ids)<=5;assert all(t=='png' for t in types);assert all(re.fullmatch('[0-9]{18}',x) for x in ids)
 checks.append({'user_id':uid,'mentions':len(mentions),'media':len(ids)})
assert len(checks)==20
out={'status':'PASS_SCOPED_NATIVE_GENERATOR','requests_per_process':len(checks),'same_clock_env_interpreter_reproducible':True,'source_hash_unchanged':True,'checks':checks,'boundaries':c['not_expected']};(p/'checks.json').write_text(json.dumps(out,indent=2)+'\n');(p/'commands.json').write_text(json.dumps(logs,indent=2)+'\n');print(json.dumps(out))
