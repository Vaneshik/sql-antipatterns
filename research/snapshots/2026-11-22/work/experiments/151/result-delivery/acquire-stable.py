import subprocess,json,datetime
from pathlib import Path
p=Path(__file__).resolve().parent
p.joinpath('raw').mkdir(exist_ok=True)
args=['docker','pull','quay.io/debezium/server:3.6']
start=datetime.datetime.now(datetime.timezone.utc).isoformat()
with (p/'raw/pull-server-stable.log').open('w') as out:
 proc=subprocess.Popen(args,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True)
 for line in proc.stdout:
  out.write(line);out.flush();print(line,end='',flush=True)
 rc=proc.wait()
(p/'pull-stable.json').write_text(json.dumps({'argv':args,'start_utc':start,'finish_utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'exit_code':rc,'raw':'raw/pull-server-stable.log'},indent=2)+'\n')
raise SystemExit(rc)
