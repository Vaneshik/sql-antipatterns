"""Summarize preserved literal cell exports; no source scripts or workbooks modified."""
import collections, hashlib, json, pathlib
ROOT=pathlib.Path(__file__).parent
def read(name):
    data=json.loads((ROOT/name).read_text()); sheet=data['sheets'][0]
    headers={''.join(filter(str.isalpha,c['coordinate'])):c['literal'] for c in sheet['rows'][0]['cells']}
    records=[]
    for r in sheet['rows'][1:]:
        cells={''.join(filter(str.isalpha,c['coordinate'])):c for c in r['cells']}
        records.append({'sheet':sheet['name'],'row':r['row'],'values':{label:cells.get(col,{}).get('literal') for col,label in headers.items()},'coordinates':{label:col+str(r['row']) for col,label in headers.items()}})
    return data,sheet,headers,records
big,bs,bh,br=read('studied-bug-issues-cells.json')
tax,ts,th,tr=read('taxonomy-of-database-access-bugs-cells.json')
def count(rows,field): return dict(collections.Counter(r['values'][field] for r in rows))
def duplicate_ids(rows,field): return {k:v for k,v in collections.Counter(r['values'][field] for r in rows).items() if v>1}
def availability(rows,headers):
    return [{'name':label,'header_cell':col+'1','data_range':f'{col}2:{col}{rows[-1]["row"]}','present_nonempty':sum(r['values'][label] not in (None,'') for r in rows),'missing_or_empty':sum(r['values'][label] in (None,'') for r in rows)} for col,label in headers.items()]
def group(rows,fields):
    d=collections.defaultdict(list)
    for r in rows: d[tuple(r['values'][f] for f in fields)].append(r)
    return [{'labels':dict(zip(fields,key)),'count':len(rs),'rows':[r['row'] for r in rs],'label_cells':[{f:r['coordinates'][f] for f in fields} for r in rs]} for key,rs in d.items()]
positive=[r for r in br if r['values']['is_db_bug']=='1']
bids={r['values']['issue'] for r in br};pids={r['values']['issue'] for r in positive};tids={r['values']['Issue'] for r in tr}
index={r['values']['issue']:r for r in br}
join=[]
for r in tr:
    b=index.get(r['values']['Issue'])
    join.append({'issue':r['values']['Issue'],'taxonomy_row':r['row'],'taxonomy_issue_cell':r['coordinates']['Issue'],'studied_row':b['row'] if b else None,'studied_issue_cell':b['coordinates']['issue'] if b else None,'is_db_bug':b['values']['is_db_bug'] if b else None,'app_equal':b is not None and b['values']['app']==r['values']['App'],'id_equal':b is not None and b['values']['id']==r['values']['ID']})
artifact_status={'attempt':'bundled Node launch of inspect.mjs','exit_code':127,'error':'Could not start dynamically linked executable on NixOS; generic-linux bundled node','status':'NOT_EXECUTED','resolution':'No toolchain repair per bounded read-only task. ZIP/XML literal extraction used; no native Excel/render/recalculation checks claimed.'}
out={
 'cycle':48,'repository':'https://github.com/SPEAR-SE/empirical-db-issue-data','pin':'1907b3695584ad5a70b8f9814a24217712d2af82','scope':'Public artifact structure, literal labels/counts and field availability only; no issue/patch audit, rule mining, workbook editing, SQL execution, external repository script execution or new bug corpus.',
 'acquisition':json.loads((ROOT/'acquisition.json').read_text()),
 'skill':{'path':'/home/vnshk/.codex/plugins/cache/openai-primary-runtime/spreadsheets/26.1116.12020/skills/spreadsheets/SKILL.md','workflow':'Read-only Q&A, preserve originals. Artifact Tool import attempted, setup failure recorded, stdlib ZIP/XML fallback for exact literals/formulas/hyperlinks; no workbook authored or re-exported.','artifact_tool':artifact_status},
 'workbooks':[
 {'file':'048-dataset/studied-bug-issues.xlsx','export':'048-dataset/studied-bug-issues-cells.json','sheet':bs['name'],'declared_range':bs['declared_dimension']['ref'],'data_rows':len(br),'unique_issue_labels':len(bids),'unique_app_id_pairs':len({(r['values']['app'],r['values']['id']) for r in br}),'unique_nonempty_issue_urls':len({r['values']['issue_url'] for r in br if r['values']['issue_url']}),'duplicate_issue_labels':duplicate_ids(br,'issue'),'apps':count(br,'app'),'is_db_bug_literal_values':count(br,'is_db_bug'),'database_bug_rows':len(positive),'database_bug_unique_issue_labels':len(pids),'database_bug_apps':count(positive,'app'),'fields':availability(br,bh),'formulas':sum('formula' in c for r in bs['rows'] for c in r['cells']),'hyperlink_relationships':len(bs['hyperlinks']),'merged_ranges':bs['merged_ranges']},
 {'file':'048-dataset/taxonomy-of-database-access-bugs.xlsx','export':'048-dataset/taxonomy-of-database-access-bugs-cells.json','sheet':ts['name'],'declared_range':ts['declared_dimension']['ref'],'data_rows':len(tr),'unique_issue_labels':len(tids),'unique_app_id_pairs':len({(r['values']['App'],r['values']['ID']) for r in tr}),'duplicate_issue_labels':duplicate_ids(tr,'Issue'),'apps':count(tr,'App'),'category_count':len(count(tr,'Category')),'root_cause_count':len(count(tr,'Root cause')),'category_root_cause_pair_count':len(group(tr,['Category','Root cause'])),'categories':group(tr,['Category']),'root_causes':group(tr,['Category','Root cause']),'fields':availability(tr,th),'formulas':sum('formula' in c for r in ts['rows'] for c in r['cells']),'hyperlink_relationships':len(ts['hyperlinks']),'merged_ranges':ts['merged_ranges']}
 ],
 'cross_workbook_join':{'key':'studied Sheet1 H(issue) = taxonomy Sheet1 B(Issue); exact literal match, no fuzzy normalization','taxonomy_issues_absent_from_studied':sorted(tids-bids),'taxonomy_issues_not_marked_is_db_bug_1':sorted(tids-pids),'positive_studied_issues_absent_from_taxonomy':sorted(pids-tids),'taxonomy_rows_joined':sum(r['studied_row'] is not None for r in join),'all_joined_apps_equal':all(r['app_equal'] for r in join),'all_joined_ids_equal':all(r['id_equal'] for r in join),'row_mapping_file':'048-dataset/issue-row-join.json'},
 'reported_423_comparison':{'reported_count':423,'observed_taxonomy_data_rows':len(tr),'observed_unique_taxonomy_issues':len(tids),'observed_studied_is_db_bug_1_rows':len(positive),'observed_unique_positive_studied_issues':len(pids),'all_four_equal_423':len(tr)==len(tids)==len(positive)==len(pids)==423,'interpretation':'The checked artifact counts agree with reported 423, but studied workbook contains 5323 sampled issue rows, not 423 total. Author labels are not independently re-adjudicated truth or directly executable SQL anti-pattern labels.'},
 'literal_semantics':{'numeric_values':'OOXML lexical numeric text retained with cell type=n; analysis compares is_db_bug strings 0/1, does not recalculate.','strings':'Shared/inline strings resolved without stripping case/typos/whitespace.','formulas':'Formula text, attributes and cached value separate if present; observed zero formulas in both sheets.','hyperlinks':'OOXML hyperlink relationships separately extracted; observed zero. Issue/commit URL columns are literal string values, not cell hyperlink objects.','merged_cells':'Merge ranges listed, not forward-filled into empty cells.'},
 'field_availability_limits':[
 'RQ1 supplies issue identity, URLs, app, timestamps, classification flag and commit/file metadata. It does not contain literal SQL, schema DDL, fixture rows, expected query outputs, parameter/session context, issue bodies or complete patches as dedicated fields.',
 'RQ2/RQ3 supplies author categories/root-cause labels and issue identities only; join resolves links into RQ1, not SQL/test input closure.',
 'Commit/file metadata can locate candidate source evidence; presence of URL/hash alone does not establish accepted fix, SQL misuse, reproducibility or analyzer applicability.',
 'Category SQL Queries is broad: syntax, logic, DBMS compatibility, UDF and conversions. Its count is not a denominator of optimizer-style or semantics-preserving rewrite opportunities.',
 'Seven-app curated/sample artifact counts describe this dataset only; no population prevalence, causal repair-effort estimate or detector accuracy claimed.'
 ],
 'exports':{'literal_cells':['048-dataset/studied-bug-issues-cells.json','048-dataset/taxonomy-of-database-access-bugs-cells.json'],'named_fields':['048-dataset/studied-rows.json','048-dataset/taxonomy-rows.json'],'join':'048-dataset/issue-row-join.json'}
}
(ROOT/'studied-rows.json').write_text(json.dumps(br,ensure_ascii=False,indent=2)+'\n')
(ROOT/'taxonomy-rows.json').write_text(json.dumps(tr,ensure_ascii=False,indent=2)+'\n')
(ROOT/'issue-row-join.json').write_text(json.dumps(join,ensure_ascii=False,indent=2)+'\n')
(ROOT/'artifact-tool-setup.json').write_text(json.dumps(artifact_status,indent=2)+'\n')
(ROOT.parent/'048-dataset-inventory.json').write_text(json.dumps(out,ensure_ascii=False,indent=2)+'\n')
print(json.dumps({'sampled':len(br),'sampled_unique':len(bids),'positive':len(positive),'taxonomy':len(tr),'taxonomy_unique':len(tids),'category_counts':count(tr,'Category'),'root_causes':len(count(tr,'Root cause')),'join':out['cross_workbook_join'],'fields':out['workbooks'][0]['fields']},ensure_ascii=False,indent=2))
