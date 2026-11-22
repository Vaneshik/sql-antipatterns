from pathlib import Path
import json,re,hashlib,sys,sqlglot
from sqlglot import exp
w=Path(__file__).resolve().parents[2];p=w/'experiments/024';cases=json.loads((w/'corpus/024/cases.json').read_text())['cases'];out={'parser':'sqlglot','version':sqlglot.__version__,'operation':'read-onlysyntax/featureinventory,notbinding/PG/Calcite/equivalence','cases':[]}
for case in cases:
 row={'id':case['id'],'split':case['split'],'source_description':case['source_description'],'variants':{}};refs=set()
 for variant in ['before_sql','after_sql']:
  v={'sha256':hashlib.sha256(case[variant].encode()).hexdigest(),'dialects':{}}
  for dialect in ['mysql','postgres']:
   try:
    trees=sqlglot.parse(case[variant],read=dialect)
    info={'status':'parsed','statement_count':len(trees),'root_types':[type(t).__name__ for t in trees],'readonly_query':len(trees)==1 and isinstance(trees[0],exp.Query),'tables':[{'name':t.name,'db':t.db,'alias':t.alias} for t in trees[0].find_all(exp.Table)],'columns':[{'table':x.table,'name':x.name,'star':x.is_star} for x in trees[0].find_all(exp.Column)],'placeholders':[x.sql() for cls in [exp.Placeholder,exp.Parameter] for x in trees[0].find_all(cls)],'node_kinds':sorted({type(x).__name__ for x in trees[0].walk()}),'features':{'distinct':bool(trees[0].args.get('distinct')),'joins':[{'kind':x.args.get('kind'),'side':x.args.get('side'),'condition':x.args.get('on').sql() if x.args.get('on') else None} for x in trees[0].find_all(exp.Join)],'group_count':len(list(trees[0].find_all(exp.Group))),'order_count':len(list(trees[0].find_all(exp.Order))),'limit_count':len(list(trees[0].find_all(exp.Limit))),'cte_count':len(list(trees[0].find_all(exp.CTE))),'subquery_count':len(list(trees[0].find_all(exp.Subquery))),'functions':sorted({x.sql_name() for x in trees[0].find_all(exp.Func)})}}
    if dialect=='mysql':refs.update(t.name for t in trees[0].find_all(exp.Table))
    v['dialects'][dialect]=info
   except Exception as e:v['dialects'][dialect]={'status':'parse_error','class':type(e).__name__,'message':str(e)}
  row['variants'][variant]=v
 schema=w/'evidence/external-schema-provenance-sources'/('WeTune-WeTune-code-wtune_data_schemas_'+case['app']+'.base.schema.sql');text=schema.read_text();closure=[]
 for name in sorted(refs):
  regex=r'^CREATE TABLE `'+re.escape(name)+r'` \([\s\S]*?^\)[^;\n]*;';blocks=re.findall(regex,text,re.MULTILINE)
  item={'table':name,'block_count':len(blocks),'extraction':'boundedlexicalCREATEblock;notSQLresolution','schema_sha256':hashlib.sha256(schema.read_bytes()).hexdigest()}
  if len(blocks)==1:
   block=blocks[0];dest=p/'ddl-closures'/case['id'].replace(':','-');dest.mkdir(parents=True,exist_ok=True);f=dest/(name+'.sql');f.write_text(block+'\n');item['path']=str(f.relative_to(w));item['block_sha256']=hashlib.sha256(block.encode()).hexdigest();item['lexical_foreign_key_mentions']=len(re.findall(r'FOREIGN KEY',block,re.I));item['mysql_engine_or_charset']=bool(re.search(r'ENGINE=|CHARSET=',block,re.I))
   try:
    tree=sqlglot.parse_one(block,read='mysql');item['ddl_parse']={'status':'parsed','root':type(tree).__name__,'column_definitions':[{'name':x.name,'definition':x.sql(dialect='mysql')} for x in tree.find_all(exp.ColumnDef)]}
   except Exception as e:item['ddl_parse']={'status':'parse_error','class':type(e).__name__,'message':str(e)}
  closure.append(item)
 row['raw_schema_closure']=closure;row['PG_runtime_admission']='BLOCKED_historical_context_and_cross_dialect_mapping_unverified';row['WeTune_patched_context']='separate_pinnedpatchchannel;mustreadfilteredpatchartifact,notinferfromBASEbytes';row['named_rule_truth_labels']='UNJUDGED_in_historical_and_patched_context_unlessseparateexplicitargument';out['cases'].append(row)
(p/'case-static-feasibility.json').write_text(json.dumps(out,ensure_ascii=False,indent=2)+'\n');print('staticparser4cases;noDB/Analyzer/solver')
