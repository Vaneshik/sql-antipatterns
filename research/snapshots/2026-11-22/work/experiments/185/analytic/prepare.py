import json
from pathlib import Path
p=Path(__file__).resolve().parent
contract={'id':'185-ANALYTIC-CONTRACT-V1','fixed_before_outputs':True,'scope':'AUTHORED finite package; native GNU Make, no human benefit/performance claim','base_rows':[{'region':'N','units':2,'price':10},{'region':'S','units':3,'price':5},{'region':'N','units':-1,'price':10}], 'dependencies':{'eligible':['sales.csv','policy.json','stage.py'],'units':['eligible.json','stage.py'],'revenue':['eligible.json','rates.json','stage.py'],'figure':['units.json','stage.py'],'table':['units.json','revenue.json','stage.py'],'report':['table.csv','figure.svg','claim.txt','stage.py']},'scenarios':[{'id':'base','change':'none','expected':{'N':{'units':2,'revenue':20},'S':{'units':3,'revenue':15}},'rebuilt':['eligible','units','revenue','figure','table','report']},{'id':'rates','change':'S multiplier=2','expected':{'N':{'units':2,'revenue':20},'S':{'units':3,'revenue':30}},'rebuilt':['revenue','table','report'],'claim_N_revenue_gt_S':False},{'id':'units','change':'S units=4','expected':{'N':{'units':2,'revenue':20},'S':{'units':4,'revenue':20}},'rebuilt':['eligible','units','revenue','figure','table','report'],'claim_N_revenue_gt_S':False},{'id':'policy','change':'include_returns=true','expected':{'N':{'units':1,'revenue':10},'S':{'units':3,'revenue':15}},'rebuilt':['eligible','units','revenue','figure','table','report'],'claim_N_revenue_gt_S':False}], 'negative_missing_dependency':{'change':'S multiplier=2 but rates.json deliberately omitted from revenue prerequisite','expected_native':'No rebuild; stale S revenue15 remains','expected_independent':'S revenue30; verification must FAIL, retained as negative, no oracle correction'},'negative_semantic_change':{'change':'Requirement changes from booked signed units to gross sold units while supplied bytes/build inputs remain unchanged','expected_native':'No rebuild; outputs remain computationally unchanged','expected_independent':'Current declared meaning cannot be inferred from old rule. Required human change/review; no automatic semantic completion claim'},'editorial':'Report is DRAFT and retains independently authored claim North revenue exceeds South. Base true; rates/units/policy false. Successful make never certifies this claim. Independently supplied predicate checks its truth; no LLM inference.'}
(p/'contract-v1.json').write_text(json.dumps(contract,indent=2)+'\n')
q=p/'template';q.mkdir(exist_ok=True)
(q/'sales.csv').write_text('region,units,price\nN,2,10\nS,3,5\nN,-1,10\n');(q/'rates.json').write_text('{"N":1,"S":1}\n');(q/'policy.json').write_text('{"include_returns":false}\n');(q/'claim.txt').write_text('North revenue exceeds South.\n')
(q/'Makefile').write_text('''PYTHON ?= python
.PHONY: all clean
all: report.md
eligible.json: sales.csv policy.json stage.py
\t$(PYTHON) stage.py eligible
units.json: eligible.json stage.py
\t$(PYTHON) stage.py units
revenue.json: eligible.json rates.json stage.py
\t$(PYTHON) stage.py revenue
figure.svg: units.json stage.py
\t$(PYTHON) stage.py figure
table.csv: units.json revenue.json stage.py
\t$(PYTHON) stage.py table
report.md: table.csv figure.svg claim.txt stage.py
\t$(PYTHON) stage.py report
clean:
\trm -f eligible.json units.json revenue.json figure.svg table.csv report.md
''')
(q/'stage.py').write_text('''import csv,json,sys
from pathlib import Path
s=sys.argv[1]
def read(n):return json.loads(Path(n).read_text())
def save(n,d):Path(n).write_text(json.dumps(d,sort_keys=True)+"\\n")
if s=="eligible":
 rows=[dict(region=r["region"],units=int(r["units"]),price=int(r["price"])) for r in csv.DictReader(open("sales.csv"))];save("eligible.json",[r for r in rows if read("policy.json")["include_returns"] or r["units"]>=0])
elif s in ("units","revenue"):
 out={"N":0,"S":0}
 for r in read("eligible.json"):out[r["region"]]+=r["units"]*(r["price"]*read("rates.json")[r["region"]] if s=="revenue" else 1)
 save(s+".json",out)
elif s=="figure":
 u=read("units.json");Path("figure.svg").write_text('<svg xmlns="http://www.w3.org/2000/svg" width="300" height="100">'+''.join('<rect x="0" y="%d" width="%d" height="20"/><text x="200" y="%d">%s: %d</text>'%(i*40,u[k]*30,i*40+15,k,u[k]) for i,k in enumerate(sorted(u)))+'</svg>\\n')
elif s=="table":
 with open("table.csv","w") as f:
  w=csv.writer(f);w.writerow(["region","units","revenue"])
  for k in ("N","S"):w.writerow([k,read("units.json")[k],read("revenue.json")[k]])
elif s=="report":Path("report.md").write_text("# DRAFT — editorial review required\\n\\n"+Path("claim.txt").read_text()+"\\n"+Path("table.csv").read_text()+"\\n![Units](figure.svg)\\n")
''')
print('Contract and template fixed; no runner output produced.')
