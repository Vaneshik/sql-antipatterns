"""Authored finite partition-scope witness, not linkage truth or SQL execution.
Run: python3 entity-witness.py > entity-witness-result.json
"""
import json
def canonical(p):return tuple(sorted(tuple(sorted(b)) for b in p))
def partitions(items):
 if not items:yield ();return
 for rest in partitions(items[1:]):
  yield canonical(((items[0],),)+rest)
  for i in range(len(rest)):
   yield canonical(rest[:i]+(rest[i]+(items[0],),)+rest[i+1:])
all_worlds=sorted(set(partitions(('a','b','c'))))
admitted=[canonical(p) for p in [(('a','b'),('c',)),(('a',),('b','c')),(('a',),('b',),('c',))]]
rows=[{'partition':p,'entities':len(p),'count_at_least_3':len(p)>=3,'count_at_least_2':len(p)>=2,'admitted':p in admitted} for p in all_worlds]
print(json.dumps({'origin':'AUTHORED finite partition exercise; not independent identity labels, posterior probabilities, user-study outcomes or SQL runtime','records':['a','b','c'],'all_set_partitions':rows,'admitted_count':len(admitted),'admitted_entity_counts':[len(p) for p in admitted],'admitted_threshold3_stable':len({len(p)>=3 for p in admitted})==1,'admitted_threshold2_stable':len({len(p)>=2 for p in admitted})==1,'all_partitions_threshold2_stable':len({len(p)>=2 for p in all_worlds})==1,'interpretation':'Decision stability depends on the explicitly admitted worlds. Threshold2 is stable over the three admitted options but not over all five partitions: the omitted all-merged world changes the answer. Threshold3 remains unresolved in the admitted set.','limits':'Enumeration cannot establish which partitions are valid in actual data or which reviewer action is cheaper. No calibrated probability, new query-aware review algorithm, optimality or measured utility.'},ensure_ascii=False,indent=2))
