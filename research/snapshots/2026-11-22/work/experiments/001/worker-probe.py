"""Exercise the unmodified repository worker with the Java export's known map shape.
This is a worker-level probe, not a substitute for an Analyzer end-to-end probe.
"""
import copy, json, pathlib, sys
repo = pathlib.Path(sys.argv[1]).resolve()
sys.path.insert(0, str(repo / 'demo/src/main/resources/analysis'))
from worker import analyze
field = {'name':'id','nullable':False,'type':'INTEGER'}
def ref(i): return {'ref':i,'type':'INTEGER'}
nodes = {
 '1':{'id':1,'kind':'LogicalTableScan','inputs':[],'fields':[field], 'table':['a','t']},
 '2':{'id':2,'kind':'LogicalTableScan','inputs':[],'fields':[field], 'table':['b','t']},
 '3':{'id':3,'kind':'LogicalJoin','inputs':[1,2],'fields':[field,dict(field,nullable=True)],'join_type':'LEFT',
      'condition':{'op':'EQUALS','name':'=','args':[ref(0),ref(1)],'type':'BOOLEAN'}},
 '4':{'id':4,'kind':'LogicalProject','inputs':[3],'fields':[field],'projects':[ref(0)]},
 '5':{'id':5,'kind':'LogicalAggregate','inputs':[4],'fields':[field],'group':[0],'aggs':[],'simple':True},
}
request = {'sql':'SELECT DISTINCT l.id FROM a.t l LEFT JOIN b.t r ON l.id=r.id',
           'analysis':{'root':5,'nodes':nodes}, 'schema':{'t':{'strict':[[0]],'nullable_unique':[]}}}
control = copy.deepcopy(request)
control['analysis']['nodes']['2']['table'] = ['b','u']
control['sql'] = control['sql'].replace('b.t','b.u')
control['schema'] = {'t':{'strict':[],'nullable_unique':[]},'u':{'strict':[[0]],'nullable_unique':[]}}
result = {name:{'request':data,'results':analyze(data)} for name,data in [('same_basename',request),('different_basename_control',control)]}
print(json.dumps(result,indent=2))
