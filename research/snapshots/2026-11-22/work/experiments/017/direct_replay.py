"""Separate direct-worker replay/invariants, not an Analyzer execution or new SQL evidence."""
import sys,json,time,copy,hashlib,traceback
from pathlib import Path
arm,cid,mode,mutation=sys.argv[1:5]
P=Path('/experiment');resource=P/arm/'src/main/resources/analysis';sys.path.insert(0,str(resource))
import z3,symbolic,worker
from symbolic_mux import SymbolicMux
source=P/'requests'/arm/cid/'request-000.json';raw=source.read_bytes();request=json.loads(raw)
result={'kind':'direct_worker_replay','arm':arm,'case':cid,'forced_representation':mode,'request_source':str(source.relative_to(P)),'request_sha256':hashlib.sha256(raw).hexdigest(),'mutation':mutation,'not_actual_analyzer_dispatch':True,'sql_runtime_performed':False}
# Override dispatch in this helper only: both worker reporting and obligations' engine choice.
forced=5 if mode=='mux' else 0
worker.alternative_bound=lambda *a,**k:forced
symbolic.alternative_bound=lambda *a,**k:forced
if mutation!='none':
 result['kind']='direct_fault_injection_validation_control'
 scan=next(n for n in request['analysis']['nodes'].values() if n['kind'].endswith('TableScan'))
 if mutation=='missingrelation_id':del scan['relation_id']
 elif mutation=='conflictingresolvedtuple':scan['resolved_table']=['deliberately_conflicting','tuple']
 elif mutation=='changedfieldshape':scan['fields'][0]['name']='deliberately_changed_field'
 else:raise ValueError(mutation)
 result['mutated_request']=request
try:
 result['results']=worker.analyze(copy.deepcopy(request))
 if cid in ['S03','U04'] and mutation=='none':
  engine=(SymbolicMux if mode=='mux' else symbolic.Symbolic)(request['analysis'],request['schema'],time.perf_counter_ns()+10_000_000_000)
  occurrences=[]
  def visit(nid,path):
   node=engine.nodes[str(nid)]
   if node['kind'].endswith('TableScan'):occurrences.append((nid,path))
   for i,ch in enumerate(node['inputs']):visit(ch,path+(i,))
  visit(engine.root,())
  if len(occurrences)!=2:raise ValueError('not two scan occurrences')
  rows=[engine.build(nid,'identity_invariant',path)[0] for nid,path in occurrences]
  bases=[r.bases[0] for r in rows]
  invariants={'kind':'direct_symbolic_constraint_check_not_sql_oracle','engine':type(engine).__name__,'occurrences':[{'node':nid,'path':list(path),'tableID':base['table'],'rid':str(base['rid']),'role':list(base['role'])} for (nid,path),base in zip(occurrences,bases)],'checks':[]}
  for label,left_values,right_values,expected in [('distinct_fixture_keys',[3,2],[2,1],'sat'),('equal_nonnull_strict_key',[1,1],[1,1],'unsat')]:
   solver=z3.Solver();solver.set(timeout=5000)
   solver.add(*engine.consistency(rows));solver.add(bases[0]['rid']!=bases[1]['rid'])
   for row,values in zip(rows,[left_values,right_values]):
    solver.add(row.valid)
    for i,value in enumerate(values):solver.add(z3.Not(row.cells[i].null),row.cells[i].value==value)
   answer=solver.check();check={'name':label,'left_values':left_values,'right_values':right_values,'condition':'rid_left != rid_right','expected':expected,'actual':str(answer),'smt2':solver.to_smt2()}
   if answer==z3.sat:check['model']=str(solver.model())
   if answer==z3.unknown:check['reason_unknown']=solver.reason_unknown()
   invariants['checks'].append(check)
  result['invariants']=invariants
 result['capture_status']='completed'
except Exception as e:
 result['capture_status']='error';result['error']={'class':type(e).__name__,'message':str(e),'trace':traceback.format_exc()}
print(json.dumps(result,indent=2))
