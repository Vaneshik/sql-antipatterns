from pathlib import Path
import json,hashlib
w=Path(__file__).resolve().parents[2];m=json.loads((w/'experiments/external-corpus-preflight/manifest.json').read_text());selected={r['app']+':'+r['case_id']:r for r in m['rows'] if r['selected_for_future_preflight']};cases=[]
assert set(selected)=={'solidus:79','redmine:64','redmine:65','diaspora:57'}
for line in (w/'evidence/scout001/corpus-wtune_data_issues_issues').read_text().splitlines():
 f=line.split('\t',5)
 if len(f)!=6:continue
 key=f[1]+':'+f[0]
 if key not in selected:continue
 row=selected[key]
 assert hashlib.sha256(f[4].encode()).hexdigest()==row['before_sql_sha256'] and hashlib.sha256(f[5].encode()).hexdigest()==row['after_sql_sha256']
 cases.append({'id':key,'app':f[1],'split':row['split'],'source_description':f[2],'commit_url':f[3],'before_sql':f[4],'after_sql':f[5],'before_sha256':row['before_sql_sha256'],'after_sha256':row['after_sql_sha256'],'semantic_label_origin':'sourcepairprovenanceonly;agent/rawcontextadjudicationseparate'})
cases.sort(key=lambda c:m['selected_case_keys'].index(c['id']))
(w/'corpus/024/cases.json').write_text(json.dumps({'source_repo_sha':m['repo_sha'],'source_tsv_sha':m['source_sha256'],'selection_unchanged':True,'cases':cases},ensure_ascii=False,indent=2)+'\n')
print('materialized4fixedcasesafterpolicyfreeze')
