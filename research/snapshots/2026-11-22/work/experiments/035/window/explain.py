"""Group actual typed extraction by output; no SQL parsing or authored semantic IR."""
from pathlib import Path
import json,hashlib,subprocess
p=Path(__file__).resolve().parent
actual=json.loads((p/'results.json').read_text())
texts={
 'PEER_GROUP':'Рамка RANGE включает строки с равными значениями оконного ORDER BY. CURRENT ROW здесь не означает ровно одну физическую строку.',
 'RUNNING_ROWS':'Рамка ROWS включает префикс в оконном порядке до текущей физической строки.',
 'RUNNING_PEER_PREFIX':'Рамка RANGE включает префикс до конца текущей группы равных значений ORDER BY.',
 'WHOLE_PARTITION':'Неограниченная с обеих сторон рамка включает весь раздел окна.',
}
rows=[]
for case in actual:
 assert case['status']=='COMPLETE'
 expected=case['input']['manual_checklist_oracle']
 ast={x['output_name']:x['frame_class'] for x in case['plain_ast_frame_checklist']}
 outputs=[]
 for out in case['typed_output_mapping']:
  classes=sorted({x['frame_class'] for x in out['unique_typed_overs']})
  cls=classes[0] if len(classes)==1 else 'MIXED_OR_UNKNOWN'
  alias=out['output_name'];comparison={'typed':cls,'implemented_plain_ast_checklist':ast.get(alias,'UNKNOWN'),'predeclared_manual_oracle':expected.get(alias,'UNJUDGED')}
  comparison['all_equal']=len(set(comparison.values()))==1
  outputs.append({'output_name':alias,'output_ordinal':out['output_ordinal'],'frame_class':cls,'internal_distinct_RexOver_calls':len(out['unique_typed_overs']),'explanation_ru':f"{alias}: "+texts.get(cls,'Извлечены границы, но в этом прототипе их смысл не классифицирован.')+' Намерение пользователя неизвестно; замена SQL не предлагается.','intent':'UNKNOWN','autorepair':False,'same_input_comparison':comparison})
 rows.append({'id':case['input']['id'],'kind':case['input']['kind'],'user_window_outputs':len(outputs),'internal_distinct_RexOver_calls':sum(x['internal_distinct_RexOver_calls'] for x in outputs),'outputs':outputs,'scope':'Generated from actual Java-object extraction; internal COUNT/SUM calls are not separate user metrics. No SQL execution or human utility test.'})
assert all(y['same_input_comparison']['all_equal'] for x in rows for y in x['outputs'])
(p/'developer-output.json').write_text(json.dumps(rows,ensure_ascii=False,indent=2)+'\n')
cid=(p/'container.id').read_text().strip();r=subprocess.run(['docker','inspect',cid],text=True,capture_output=True)
assert r.returncode==1 and 'no such object' in r.stderr.lower()
summary={'status':'ACTUAL_FRONTEND_TYPED_VISITOR_EXECUTED','cases':2,'external_cases':1,'authored_legal_controls':1,'user_window_outputs':sum(x['user_window_outputs'] for x in rows),'internal_unique_RexOver_calls':sum(x['internal_distinct_RexOver_calls'] for x in rows),'WP31_01_user_outputs':3,'WP31_01_internal_unique_RexOver_calls':5,'typed_vs_implemented_plain_AST_vs_manual_oracle_agree_outputs':5,'same_input_limit':'Plain AST/frame checklist has identical classifications on the two inputs; no extra decision power or human benefit demonstrated. Implemented extraction and manual oracle are separate.','scope':'Actual Java frontend only, cached Calcite1.42.0/JDK21, no worker/solver/DB/network/autorepair.','container_cleanup':{'id':cid,'inspect_exit':r.returncode,'stderr':r.stderr,'absent':True},'files':[{'path':x.name,'sha256':hashlib.sha256(x.read_bytes()).hexdigest()} for x in [p/'WindowProbe.java',p/'inputs.json',p/'results.json',p/'developer-output.json',p/'run.sh',p/'explain.py']]}
(p/'summary.json').write_text(json.dumps(summary,ensure_ascii=False,indent=2)+'\n')
print(json.dumps({k:v for k,v in summary.items() if k not in ['files','container_cleanup']},ensure_ascii=False))
