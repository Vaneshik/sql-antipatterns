"""Process launch/capture only; never schedules workflow nodes."""
import subprocess,os,json,time,platform
from pathlib import Path
b=Path(__file__).resolve().parent
v=json.loads((b/'versions.json').read_text());env=os.environ.copy();env['UV_CACHE_DIR']=str(b/'uv-cache');env['LANGCHAIN_TRACING_V2']='false';env['LANGSMITH_TRACING']='false'
cmd=['uv','run','--offline','--isolated','--no-project','--python','/run/current-system/sw/bin/python3','--with','langgraph=='+v['langgraph'],'--with','langgraph-checkpoint-sqlite=='+v['langgraph-checkpoint-sqlite'],'python','workflow.py']
rows=[]
for case,mode in [('control','start'),('crash','start'),('crash','inspect'),('crash','resume')]:
    t=time.perf_counter();r=subprocess.run(cmd+[case,mode],cwd=b,env=env,text=True,capture_output=True,timeout=90);elapsed=time.perf_counter()-t
    name=case+'-'+mode;(b/(name+'.stdout')).write_text(r.stdout);(b/(name+'.stderr')).write_text(r.stderr)
    rows.append({'case':case,'mode':mode,'command':cmd+[case,mode],'exit_code':r.returncode,'elapsed_seconds':elapsed})
    print(name,r.returncode,elapsed)
(b/'process-results.json').write_text(json.dumps({'processes':rows,'platform':platform.platform()},indent=2)+'\n')
