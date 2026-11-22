import subprocess,sys,os,json,time,datetime
from pathlib import Path
p=Path(__file__).resolve().parent
name=sys.argv[1]; cmd=sys.argv[2:]
env=os.environ.copy()
for k in ["GH_TOKEN","GITHUB_TOKEN","GH_ENTERPRISE_TOKEN","GITHUB_ENTERPRISE_TOKEN"]: env.pop(k,None)
env["GH_HOST"]="github.com"
env.pop("GH_DEBUG",None)
env["GH_CONFIG_DIR"]=str(p/"gh-config"); env["GH_PROMPT_DISABLED"]="1"; env["GH_NO_UPDATE_NOTIFIER"]="1"
start=time.monotonic(); ts=datetime.datetime.now(datetime.timezone.utc).isoformat()
with (p/(name+".stdout")).open("wb") as out,(p/(name+".stderr")).open("wb") as err:
 try:
  result=subprocess.run(cmd,cwd=p,env=env,stdout=out,stderr=err,timeout=300); status={"exit_code":result.returncode,"terminal":True}
 except subprocess.TimeoutExpired:
  status={"exit_code":None,"terminal":True,"subprocess_timeout_seconds":300}
record={"name":name,"started_utc":ts,"duration_seconds":round(time.monotonic()-start,3),"command":cmd,"cwd":str(p),**status}
(p/(name+".command.json")).write_text(json.dumps(record,indent=2)+"\n")
print(json.dumps(record)); print("stdout",(p/(name+".stdout")).stat().st_size,"stderr",(p/(name+".stderr")).stat().st_size)
