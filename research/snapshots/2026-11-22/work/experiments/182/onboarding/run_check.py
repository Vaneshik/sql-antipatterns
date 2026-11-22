import subprocess, time, json, sys, os
from pathlib import Path
b=Path(__file__).resolve().parent
env=os.environ.copy();env['UV_CACHE_DIR']=str(b/'uv-cache')
cmd=['uv','run','--isolated','--no-project','--python','/run/current-system/sw/bin/python3','--with','pytest==9.0.2','python','-m','pytest','-q','lasagna_test.py','-p','no:cacheprovider']
t=time.perf_counter();r=subprocess.run(cmd,cwd=b,env=env,text=True,capture_output=True,timeout=120)
phase=sys.argv[1];(b/(phase+'.log')).write_text(r.stdout+r.stderr)
(b/(phase+'.json')).write_text(json.dumps({'command':cmd,'exit_code':r.returncode,'elapsed_seconds':time.perf_counter()-t},indent=2)+'\n')
print(phase,r.returncode,r.stdout,r.stderr)
