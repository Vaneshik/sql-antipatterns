import json,sqlite3,sys,time,hashlib,datetime
from pathlib import Path
from collections import Counter
b=Path(__file__).resolve().parent
contract_bytes=(b/'contract-v1.json').read_bytes()
c=json.loads(contract_bytes)
start=time.perf_counter()
r={'contract_sha256':hashlib.sha256(contract_bytes).hexdigest(),'python':sys.version,'sqlite':sqlite3.sqlite_version,'started_utc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'cases':[],'failures':[]}
def bag(rows):return Counter(tuple(x) for x in rows)
for case in c['cases']:
 con=sqlite3.connect(':memory:');con.execute('PRAGMA foreign_keys=ON')
 con.executescript('CREATE TABLE orders(order_id INTEGER PRIMARY KEY, customer_id INTEGER NOT NULL,total_cents INTEGER NOT NULL,order_date TEXT NOT NULL); CREATE TABLE items(order_id INTEGER NOT NULL REFERENCES orders(order_id),item_id INTEGER NOT NULL,quantity INTEGER NOT NULL,unit_price_cents INTEGER NOT NULL,PRIMARY KEY(order_id,item_id));')
 con.executemany('INSERT INTO orders VALUES(?,?,?,?)',case['orders']);con.executemany('INSERT INTO items VALUES(?,?,?,?)',case['items'])
 outputs={}
 for name in ['preaggregate','per-order','independent-base','fanout-bad','distinct-amount-bad']:
  outputs[name]=[list(row) for row in con.execute((b/(name+'.sql')).read_text()).fetchall()]
 e=case['expected']
 checks={'preaggregate_summary':outputs['preaggregate']==e['summary'],'independent_base_summary':outputs['independent-base']==e['summary'],'per_order_bag':bag(outputs['per-order'])==bag(e['per_order_bag']),'fanout_expected_bad':outputs['fanout-bad']==[[e['fanout_bad_total']]],'distinct_expected_bad':outputs['distinct-amount-bad']==[[e['distinct_amount_bad_total']]],'fanout_rejected_for_order_total':outputs['fanout-bad'][0][0]!=e['summary'][0][2],'distinct_rejected_for_order_total':outputs['distinct-amount-bad'][0][0]!=e['summary'][0][2]}
 r['cases'].append({'id':case['id'],'outputs':outputs,'checks':checks})
 for name,ok in checks.items():
  if not ok:r['failures'].append({'case':case['id'],'check':name})
 con.close()
r['elapsed_seconds']=time.perf_counter()-start
r['finished_utc']=datetime.datetime.now(datetime.timezone.utc).isoformat()
r['all_checks_passed']=not r['failures']
(b/'results.json').write_text(json.dumps(r,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(r,ensure_ascii=False,indent=2))
raise SystemExit(0 if r['all_checks_passed'] else 1)
