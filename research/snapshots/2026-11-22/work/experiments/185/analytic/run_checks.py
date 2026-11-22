import csv,json,subprocess,time,hashlib,shutil,os,re
from decimal import Decimal
from pathlib import Path
p=Path(__file__).resolve().parent;make='/nix/store/71c91xjkcj07khl9imgmgji5wzrxwy65-gnumake-4.4.1/bin/make';contract=json.loads((p/'contract-v1.json').read_text());logs=[];outputs=['eligible.json','units.json','revenue.json','figure.svg','table.csv','report.md']
def digest(f):return hashlib.sha256(f.read_bytes()).hexdigest()
def native(q,label,args=[]):
 t=time.monotonic();r=subprocess.run([make,'--trace']+args,cwd=q,capture_output=True);(p/'logs').mkdir(exist_ok=True);(p/'logs'/f'{label}.stdout').write_bytes(r.stdout);(p/'logs'/f'{label}.stderr').write_bytes(r.stderr);logs.append({'label':label,'cwd':str(q.relative_to(p)),'argv':[make,'--trace']+args,'exit':r.returncode,'elapsed_seconds':time.monotonic()-t});assert r.returncode==0
 return re.findall(r'stage.py (\w+)',r.stdout.decode())
def mutate(q,s):
 if s=='rates':(q/'rates.json').write_text('{"N":1,"S":2}\n');f=q/'rates.json'
 elif s=='units':(q/'sales.csv').write_text('region,units,price\nN,2,10\nS,4,5\nN,-1,10\n');f=q/'sales.csv'
 elif s=='policy':(q/'policy.json').write_text('{"include_returns":true}\n');f=q/'policy.json'
 else:return
 # Make uses mtimes. Explicit input timestamp ordering avoids filesystem-resolution race; no timing benchmark.
 target=max(time.time_ns(),max((q/o).stat().st_mtime_ns for o in outputs)+1);os.utime(f,ns=(target,target))
def oracle(q):
 rates=json.loads((q/'rates.json').read_text());inc=json.loads((q/'policy.json').read_text())['include_returns'];ans={r:{'units':0,'revenue':0} for r in ['N','S']}
 for row in csv.DictReader((q/'sales.csv').open()):
  u=Decimal(row['units']);k=row['region']
  if inc or u>=0:ans[k]['units']+=u;ans[k]['revenue']+=u*Decimal(row['price'])*Decimal(rates[k])
 return {k:{a:int(v) for a,v in d.items()} for k,d in ans.items()}
def actual(q):return {r['region']:{'units':int(r['units']),'revenue':int(r['revenue'])} for r in csv.DictReader((q/'table.csv').open())}
res=[]
for sc in contract['scenarios']:
 q=p/'cases'/sc['id'];q.parent.mkdir(exist_ok=True);shutil.copytree(p/'template',q)
 initial=native(q,sc['id']+'-initial');mutate(q,sc['id'])
 if sc['id']=='base':stages=initial
 else:stages=native(q,sc['id']+'-incremental')
 got=actual(q);ind=oracle(q);expect=sc['expected'];assert got==ind==expect,(sc['id'],got,ind,expect)
 assert set(stages)==set(sc['rebuilt']),(stages,sc['rebuilt'])
 inc_hash={o:digest(q/o) for o in outputs};native(q,sc['id']+'-clean',['clean']);native(q,sc['id']+'-full');full_hash={o:digest(q/o) for o in outputs};assert inc_hash==full_hash
 noop=native(q,sc['id']+'-noop');assert not noop
 # independent fixed predicate from contract, not model-generated editorial judgment
 claim=got['N']['revenue']>got['S']['revenue'];assert claim==sc.get('claim_N_revenue_gt_S',True)
 res.append({'id':sc['id'],'actual':got,'independent_decimal_recalculation':ind,'predeclared_expected':expect,'executed_stages':stages,'incremental_full_hashes_equal':inc_hash==full_hash,'hashes':inc_hash,'noop_executed_stages':noop,'editorial_claim_true':claim,'editorial_complete':False})
q=p/'cases'/'missing-dependency';shutil.copytree(p/'template',q);(q/'Makefile').write_text((q/'Makefile').read_text().replace('revenue.json: eligible.json rates.json stage.py','revenue.json: eligible.json stage.py'));native(q,'missing-initial');mutate(q,'rates');stages=native(q,'missing-incremental');got=actual(q);expected=oracle(q);assert not stages and got!=expected
res.append({'id':'negative-missing-dependency','observed_stages':stages,'stale_actual':got,'independent_expected':expected,'verification':'EXPECTED_FAIL','purpose':'Shows Make cannot recover an undeclared dependency.'})
q=p/'cases'/'semantic-change';shutil.copytree(p/'template',q);(q/'policy.json').write_text('{"include_returns":true}\n');native(q,'semantic-initial');before={o:digest(q/o) for o in outputs};(q/'new-business-requirement.txt').write_text('Gross sold units: exclude returns. Human must change current signed-units policy if necessary.\n');stages=native(q,'semantic-incremental');after={o:digest(q/o) for o in outputs};assert not stages and before==after
semantic_got=actual(q);semantic_expected={'N':{'units':2,'revenue':20},'S':{'units':3,'revenue':15}}
assert semantic_got!=semantic_expected
res.append({'id':'negative-semantic-change','observed_stages':stages,'outputs_unchanged':before==after,'actual_signed_result':semantic_got,'independent_gross_requirement':semantic_expected,'semantic_completion':'REQUIRED_CHANGE_NOT_APPLIED','boundary':'New business requirement is not a declared computational input; no semantic inference. Predeclared booked-signed→gross change requires excluding returns; current rule still includes them. Native dependency engine cannot infer business requirement.'})
(p/'results.json').write_text(json.dumps(res,indent=2)+'\n');(p/'commands.json').write_text(json.dumps(logs,indent=2)+'\n');print(json.dumps({'scenarios':len(res),'native_calls':len(logs),'native_seconds':sum(x['elapsed_seconds'] for x in logs),'status':'computational checks PASS; negative dependency EXPECTED_FAIL; editorial not certified'}))
