import csv,json,sys
from pathlib import Path
s=sys.argv[1]
def read(n):return json.loads(Path(n).read_text())
def save(n,d):Path(n).write_text(json.dumps(d,sort_keys=True)+"\n")
if s=="eligible":
 rows=[dict(region=r["region"],units=int(r["units"]),price=int(r["price"])) for r in csv.DictReader(open("sales.csv"))];save("eligible.json",[r for r in rows if read("policy.json")["include_returns"] or r["units"]>=0])
elif s in ("units","revenue"):
 out={"N":0,"S":0}
 for r in read("eligible.json"):out[r["region"]]+=r["units"]*(r["price"]*read("rates.json")[r["region"]] if s=="revenue" else 1)
 save(s+".json",out)
elif s=="figure":
 u=read("units.json");Path("figure.svg").write_text('<svg xmlns="http://www.w3.org/2000/svg" width="300" height="100">'+''.join('<rect x="0" y="%d" width="%d" height="20"/><text x="200" y="%d">%s: %d</text>'%(i*40,u[k]*30,i*40+15,k,u[k]) for i,k in enumerate(sorted(u)))+'</svg>\n')
elif s=="table":
 with open("table.csv","w") as f:
  w=csv.writer(f);w.writerow(["region","units","revenue"])
  for k in ("N","S"):w.writerow([k,read("units.json")[k],read("revenue.json")[k]])
elif s=="report":Path("report.md").write_text("# DRAFT — editorial review required\n\n"+Path("claim.txt").read_text()+"\n"+Path("table.csv").read_text()+"\n![Units](figure.svg)\n")
