"""Narrow static adapter; no database, native MetricFlow or solver."""
import json,pathlib,sqlglot
from sqlglot import exp
P=pathlib.Path(__file__).resolve().parent
x=json.loads((P/'inputs.json').read_text())
b=x['catalog_binding'];contract=x['adapter_contract']
def table_name(t):return '.'.join(z for z in [t.catalog,t.db,t.name] if z)
def direct_column(e,alias,name):return isinstance(e,exp.Column) and e.table==alias and e.name==name
def only_args(node, allowed):
 return all(k in allowed or v is None or v is False or v == [] for k,v in node.args.items())
def plain_select(node, allow_where):
 return isinstance(node,exp.Select) and only_args(node,{'expressions','from_'}|({'where'} if allow_where else set())) and not any(isinstance(n,exp.Window) for n in node.walk())
def plain_table(t):
 return isinstance(t,exp.Table) and only_args(t,{'this','db','catalog','alias'}) and (t.args.get('alias') is None or only_args(t.args['alias'],{'this'}))
def projection(node,aggregate):
 if len(node.expressions)!=1:return None
 e=node.expressions[0]
 if isinstance(e,exp.Alias):e=e.this
 return e if type(e) is aggregate and only_args(e,{'this'}) else None
out=[]
for c in x['cases']:
 q=sqlglot.parse_one(c['sql'],read='postgres');r={'id':c['id'],'sql':c['sql'],'sqlglot':sqlglot.__version__,'business_intent':'UNKNOWN','key_facts_imported':[]}
 t=q.args.get('from_');t=t.this if t else None
 sums=[n for e in q.expressions for n in e.find_all(exp.Sum)]
 alias=t.alias_or_name if isinstance(t,exp.Table)else None
 features={'root_class':type(q).__name__,'table':table_name(t)if isinstance(t,exp.Table)else None,'sum_count':len(sums),'group_present':q.args.get('group')is not None,'join_count':len(q.args.get('joins')or[]),'where_present':q.args.get('where')is not None}
 r['actual_ast_features']=features
 if not c['bound']:r['disposition']='UNKNOWN_UNBOUND'
 elif not plain_select(q,True) or not plain_table(t) or table_name(t)!=b['table'] or projection(q,exp.Sum) is None or not direct_column(projection(q,exp.Sum).this,alias,b['measure_column']):
  r['disposition']='UNKNOWN_OUTSIDE_NARROW_FRAME'
 else:
  w=q.args.get('where')
  if w is None:r['disposition']='DECLARED_CONTRACT_CONFLICT_IN_SUPPORTED_FRAME'
  else:
   e=w.this;valid=False
   if isinstance(e,exp.EQ)and direct_column(e.this,alias,b['dimension_column'])and isinstance(e.expression,exp.Subquery):
    sub=e.expression.this;st=sub.args.get('from_');st=st.this if st else None
    if plain_select(sub,False) and plain_table(st) and table_name(st)==b['table'] and projection(sub,exp.Min) is not None and direct_column(projection(sub,exp.Min).this,st.alias_or_name,b['dimension_column']) and only_args(e.expression,{'this'}):valid=True
   r['disposition']='MATCHES_SUPPORTED_BOUNDARY_PATTERN'if valid else'UNKNOWN_BOUNDARY_NOT_RECOGNIZED'
  r['declared_contract_used']=contract;r['catalog_binding_origin']=b['origin']
 r['not_a_proof']='Static recognized-pattern result only; not numeric/empty/NULL/nativeplanner/crossfilter semantic validation.';out.append(r)
(P/'output.json').write_text(json.dumps(out,indent=2)+'\n')
