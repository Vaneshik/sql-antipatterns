"""Actual captured profile vs all-enabled canonical grouped profile. No JDBC."""
from pathlib import Path
import sys,json,copy,time,hashlib
p=Path(__file__).parent;cid=sys.argv[1];src=p/'stock/src/main/resources/analysis';hs=json.loads((p/'analysis-source-hashes.json').read_text())
assert all(hashlib.sha256((src/n).read_bytes()).hexdigest()==v for n,v in hs.items())
sys.path.insert(0,str(src.resolve()));import z3,symbolic
r=json.loads((p/'requests'/cid/'request-000.json').read_text());k=json.loads((p/'requests'/cid/'keys.json').read_text());t=json.loads((p/'requests'/cid/'target.json').read_text())
canonical=copy.deepcopy(r);profile=canonical['schema'][k['table']];profile['strict']=[];profile['nullable_unique']=[]
for fact in k['keys']:profile[fact['category']].append(fact['positions'])
out=p/'actual-profile-parity'/cid;out.mkdir(parents=True,exist_ok=False)
(out/'canonical-request.json').write_text(json.dumps(canonical,indent=2)+'\n')
start=time.perf_counter_ns();deadline=start+10_000_000_000;scoped=copy.deepcopy(r['analysis']);scoped['root']=t['scope'];f1=symbolic.obligations(copy.deepcopy(t),copy.deepcopy(scoped),copy.deepcopy(r['schema']),deadline);f2=symbolic.obligations(copy.deepcopy(t),copy.deepcopy(scoped),copy.deepcopy(canonical['schema']),deadline)
summary={'case':cid,'actual_profile':r['schema'],'canonical_profile':canonical['schema'],'source_hashes':hs,'deadline_ms':10000,'count_actual':len(f1),'count_canonical':len(f2),'checks':[]}
if len(f1)!=len(f2):summary['status']='COUNT_MISMATCH'
else:
 for i,((a,_),(b,_)) in enumerate(zip(f1,f2)):
  for tag,f in [('actual',a),('canonical',b)]:
   s=z3.Solver();s.add(f);(out/f'{tag}-{i}.smt2').write_text(s.to_smt2())
  s=z3.Solver();s.add(z3.Xor(a,b));(out/f'xor-{i}.smt2').write_text(s.to_smt2());remaining=int((deadline-time.perf_counter_ns())/1_000_000)
  if remaining<=0:row={'index':i,'status':'TIMEOUT'}
  else:
   s.set(timeout=remaining);ans=s.check();row={'index':i,'status':'UNSAT' if ans==z3.unsat else 'SAT' if ans==z3.sat else 'UNKNOWN'}
   if ans==z3.sat:(out/f'xor-{i}.model.smt2').write_text(s.model().sexpr())
   if ans==z3.unknown:row['reason']=s.reason_unknown()
  summary['checks'].append(row)
 summary['status']='VERIFIED' if summary['checks'] and all(x['status']=='UNSAT' for x in summary['checks']) else 'UNRESOLVED'
summary['elapsed_ms']=(time.perf_counter_ns()-start)/1_000_000
(out/'summary.json').write_text(json.dumps(summary,indent=2)+'\n');print(cid,summary['status']);sys.exit(0 if summary['status']=='VERIFIED' else 2)
