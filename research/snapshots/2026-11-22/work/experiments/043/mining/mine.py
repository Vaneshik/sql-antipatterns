"""Small executable source-pair -> AST wrapper motif extractor, not a rule learner."""
from pathlib import Path
import json,difflib,enum,hashlib
import sqlglot
from sqlglot import exp,ErrorLevel
O=Path(__file__).resolve().parent
def canon(x,drop_parens=False):
    if isinstance(x,exp.Paren) and drop_parens:return canon(x.this,True)
    if isinstance(x,exp.Expression):
        return {'node':x.key,'args':{k:canon(v,drop_parens) for k,v in sorted(x.args.items()) if v is not None}}
    if isinstance(x,list):return [canon(v,drop_parens) for v in x]
    if isinstance(x,enum.Enum):return x.value
    return x
def shape(x):
    if isinstance(x,exp.Expression):
        d={'node':x.key}
        if isinstance(x,exp.Anonymous):d['function']=x.name.lower()
        if isinstance(x,(exp.DataType,exp.ObjectIdentifier)):d['type']=x.sql(dialect='postgres').upper()
        return d
    return {'value_type':type(x).__name__}
def paths(a,b,path='$'):
    if a==b:return []
    if isinstance(a,dict) and isinstance(b,dict) and a.keys()==b.keys():
        out=[]
        for k in a:out+=paths(a[k],b[k],path+'.'+k)
        return out
    if isinstance(a,list) and isinstance(b,list) and len(a)==len(b):
        out=[]
        for i,(l,r) in enumerate(zip(a,b)):out+=paths(l,r,path+f'[{i}]')
        return out
    return [{'path':path,'before':a,'after':b}]
def wrappers(before,after,path='$',parent=None,arg=None):
    if canon(before)==canon(after):return []
    if isinstance(before,exp.Expression) and isinstance(after,exp.Expression):
        children=list(after.iter_expressions())
        if len(children)==1 and canon(children[0])==canon(before):
            return [{'path':path,'operation':'WRAP_SUBTREE','before_shape':shape(before),
                     'wrapper_shape':shape(after),'parent_shape':shape(parent) if parent else None,
                     'parent_argument':arg,'observed_before_subtree':canon(before),
                     'parent_cast_target':parent.args['to'].sql(dialect='postgres').upper() if isinstance(parent,exp.Cast) else None}]
        if type(before) is type(after):
            found=[]
            for k in set(before.args)|set(after.args):
                a,b=before.args.get(k),after.args.get(k)
                if isinstance(a,list) and isinstance(b,list) and len(a)==len(b):
                    for i,(l,r) in enumerate(zip(a,b)):found+=wrappers(l,r,path+f'.{k}[{i}]',before,k)
                else:found+=wrappers(a,b,path+'.'+k,before,k)
            return found
    return []
def parse(sql,dialect):
    try:
        q=sqlglot.parse(sql,read=dialect,error_level=ErrorLevel.RAISE)
        if len(q)!=1 or q[0] is None:raise ValueError('one parsed unit required')
        return q[0],{'status':'ACCEPTED_BY_SQLGLOT','root':q[0].key,'not_DB_validation':True}
    except Exception as e:return None,{'status':'PARSE_ERROR','class':type(e).__name__,'message':str(e)}
def locate_motif(tree,motif):
    # Shape-only lookup, mechanically derived local parent/type context. No learned semantic guards.
    found=[]
    for n in tree.walk():
        if shape(n)!=motif['before_shape']:continue
        if n.parent is None or shape(n.parent)!=motif['parent_shape'] or n.arg_key!=motif['parent_argument']:continue
        if motif['parent_cast_target'] is not None:
            if not isinstance(n.parent,exp.Cast) or n.parent.args['to'].sql(dialect='postgres').upper()!=motif['parent_cast_target']:continue
        found.append({'node_sql':n.sql(dialect='postgres'),'parent':shape(n.parent)})
    return found
def main():
    inputs=json.loads((O/'inputs.json').read_text());out=[];motifs={}
    for c in inputs['cases']:
        row={'id':c['id'],'source':c['episode'],'pair_origin':c['pair_origin'],'source_unit':c['source_unit'],'pin':c['pin']}
        if 'before_sql' not in c:
            tree,p=parse(c['sql'],c['dialect']);row.update(status='UNREPRESENTABLE_AS_SQL_EDIT_PAIR',reason='Accepted fix changes engine path-production implementation, not user SQL. No fabricated before/after SQL.',single_input_parser=p)
            if tree is not None:row['single_ast_signature']=canon(tree)
            out.append(row);continue
        b,bp=parse(c['before_sql'],c['dialect']);a,ap=parse(c['after_sql'],c['dialect']);row.update(before_parser=bp,after_parser=ap)
        row['ordinary_text_diff']=list(difflib.ndiff([c['before_sql']],[c['after_sql']]))
        if b is None or a is None:row['status']='UNREPRESENTABLE_PARSE_FAILURE';out.append(row);continue
        raw_b,raw_a=canon(b),canon(a);norm_b,norm_a=canon(b,True),canon(a,True)
        row.update(status='SOURCE_PAIR_PARSED',before_signature=raw_b,after_signature=raw_a,
                   raw_ast_equal=raw_b==raw_a,parenthesis_normalized_equal=norm_b==norm_a,
                   structural_edits=paths(raw_b,raw_a),wrapper_motifs=wrappers(b,a),
                   normalized_before_sql=b.sql(dialect=c['dialect']),normalized_after_sql=a.sql(dialect=c['dialect']))
        motifs[c['id']]=row['wrapper_motifs']
        row['candidate_status']='SYNTACTIC_CANDIDATE_REQUIRES_SOURCE_CONTEXT_NOT_A_DIAGNOSTIC_RULE'
        row['source_context_not_inferred_from_diff']=c.get('required_context',c.get('source_reported_behavior'))
        row['normalization_limit']='Removing Paren nodes for canonical matching erases source grouping repair' if norm_b==norm_a and raw_b!=raw_a else 'Wrapper edit survives this specific normalization; applicability and safety not learned'
        row['source_before_local_shape_hits']=[len(locate_motif(b,m)) for m in row['wrapper_motifs']]
        out.append(row)
    controls=json.loads((O.parents[2]/'evidence/043-mining-controls.json').read_text())
    checks=[]
    for c in controls['controls']:
        dialect='duckdb' if c['id'].startswith('C3') else 'postgres'
        t,p=parse(c['sql'],dialect)
        checks.append({'id':c['id'],'origin':c['origin'],'parser':p,
                       'derived_local_shape_hits':{k:sum(len(locate_motif(t,m)) for m in v) if t is not None else None for k,v in motifs.items()},
                       'interpretation':'Only syntactic local-shape application measured. No DB correctness, intent, true-negative classification or repair recommendation.'})
    result={'sqlglot':sqlglot.__version__,'execution':'Local AST/diff/signature execution only; no PG/DuckDB/ORM/source tests',
            'cases':out,'authored_control_shape_probes':checks,'summary':{'external_episodes':len(out),'literal_SQL_edit_pairs':sum('before_sql' in c for c in inputs['cases']),
             'paired_units_parsed':sum(r['status']=='SOURCE_PAIR_PARSED' for r in out),'engine_fix_without_SQL_edit':sum(r['status']=='UNREPRESENTABLE_AS_SQL_EDIT_PAIR' for r in out),
             'parenthesis_normalization_erases_pair':sum(r.get('parenthesis_normalized_equal',False) and not r.get('raw_ast_equal',True) for r in out)},
            'baseline':'Ordinary exact upstream diff + expert receiver/consumer/context checklist retains all observed evidence. No effort or superiority experiment.',
            'not_claimed':['Full rule learning','Repair precision/recall','Independent training wins from patch sites','SQLGlot acceptance implies DB grammar/semantics','AST diff identifies intent or semantic cause','Generalizable safe rewrite']}
    (O/'output.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
    print(json.dumps(result['summary']))
if __name__=='__main__':main()
