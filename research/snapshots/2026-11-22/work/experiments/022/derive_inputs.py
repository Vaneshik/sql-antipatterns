from pathlib import Path
import json,hashlib,datetime
p=Path(__file__).parent
j=lambda f:json.loads(f.read_text())
def put(f,d):f.write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n')
records={}
for cid in ['S0','S1','N1']:
 raw=j(p/'raw'/f'{cid}.json');request=j(p/'requests'/cid/'request-000.json');m=raw['loadedMetadata'][0];scan=next(n for n in request['analysis']['nodes'].values() if n['kind'].endswith('TableScan'));attrs=m['attributes'];oid=m['binding'][0]['oid'];qname=[m['schema'],m['table']]
 assert raw['captureStatus']=='completed' and scan['table']==qname
 assert len(scan['fields'])==len(attrs)==len(m['fields'])
 mapping={}
 for pos,(a,f,loaded) in enumerate(zip(attrs,scan['fields'],m['fields'])):
  assert a['attname']==f['name']==loaded['name'] and a['type_oid']==23 and f['type']=='INTEGER'
  assert a['attnotnull']==(not f['nullable'])==(not loaded['nullable'])
  mapping[a['attnum']]=pos
  if a['attnotnull']:
   nn=[x for x in m['constraints'] if x['contype']=='n' and x['conkey']=='{'+str(a['attnum'])+'}']
   assert nn and all(x['convalidated'] and x['conenforced']=='true' and not x['condeferrable'] for x in nn)
 groups={}
 for row in m['indexEvidence']:
  reasons=[]
  for flag in ['indisunique','indisvalid','indisready','indimmediate','full_index','simple_columns','indislive','opcdefault']:
   if row[flag] is not True:reasons.append(flag)
  for flag in ['indnullsnotdistinct','indcheckxmin','inherited','attisdropped']:
   if row[flag] is not False:reasons.append(flag)
  expected={'relation_oid':oid,'relkind':'r','indnkeyatts':1,'indnatts':1,'key_position':1,'type_oid':23,'typname':'int4','amname':'btree','opcnamespace':'pg_catalog','opcname':'int4_ops','collation_oid':0,'index_option':0,'server_version':'180006'}
  for k,v in expected.items():
   if row[k]!=v:reasons.append(k)
  if row['attnum'] not in mapping or attrs[mapping.get(row['attnum'],0)]['attname']!=row['attname']:reasons.append('attnum_position_name')
  if row['constraint_oid'] is not None and (row['constraint_type'] not in ['u','p'] or row['convalidated'] is not True or row['condeferrable'] is not False or row['condeferred'] is not False):reasons.append('constraint_gate')
  assert not reasons,(cid,row['index_oid'],reasons)
  pos=mapping[row['attnum']];fid='U_k' if cid=='S0' else ['U_a','U_b'][pos]
  ev={'evidence_id':f'{cid}:index:{row["index_oid"]}','index_oid':row['index_oid'],'constraint_oid':row['constraint_oid'],'eligible':not reasons,'rejections':reasons,'catalog_row':row}
  groups.setdefault(fid,{'id':fid,'positions':[pos],'attnums':[row['attnum']],'category':'nullable_unique' if cid=='S0' else 'strict','semantic_identity':{'analysis_local_relation':qname,'relation_oid_provenance_only':oid,'positions':[pos],'attnums':[row['attnum']],'semantics':'nonnull_equal_key_implies_same_base_row'},'evidence_alternatives':[]})['evidence_alternatives'].append(ev)
 imported={tuple(k) for cat in ['strict','nullable_unique'] for k in request['schema']['samples'][cat]}
 assert imported=={tuple(f['positions']) for f in groups.values()}
 if cid=='S0':assert m['keys']==[] and scan['fields'][0]['nullable'] and len(groups['U_k']['evidence_alternatives'])==1
 if cid=='S1':assert len(m['keys'])==4 and set(groups)=={'U_a','U_b'} and all(len(g['evidence_alternatives'])==2 for g in groups.values())
 if cid=='N1':assert not groups and m['keys']==[]
 records[cid]={'request_sha256':hashlib.sha256((p/'requests'/cid/'request-000.json').read_bytes()).hexdigest(),'qualified_tuple':qname,'relation_oid_connection_local':oid,'field_shape':scan['fields'],'loaded_keys':m['keys'],'semantic_facts':list(groups.values()),'scope':'actualcapturedcatalog andfrozenplan only;notcertificateafterchange','gate_status':'eligible_recorded_facts' if groups else 'no_unique_evidence'}
 if cid!='N1':
  root=request['analysis']['root'];assert request['analysis']['nodes'][str(root)]['kind'].endswith('Aggregate')
  put(p/'requests'/cid/'target.json',{'kind':'distinct','node':root,'scope':root,'relative_path':[]})
  put(p/'requests'/cid/'keys.json',{'table':'samples','keys':[{'id':f['id'],'positions':f['positions'],'category':f['category']} for f in groups.values()]})
put(p/'catalog-evidence-map.json',{'at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'actual_catalog_not_handcrafted_profile':True,'gate_enforcement':'thisofflinecheckerassertsrequiredactualrows before subsetreplay;doesnot alterAnalyzer','records':records})
put(p/'analysis-source-hashes.json',{f:hashlib.sha256((p/'stock/src/main/resources/analysis'/f).read_bytes()).hexdigest() for f in ['worker.py','symbolic.py','symbolic_mux.py','bridge.py']})
put(p/'checker-manifest.json',{'cases':[{'case_id':'S0','facts':['U_k'],'obligations':['0'],'expected_minimal_supports':[['U_k']]},{'case_id':'S1','facts':['U_a','U_b'],'obligations':['0'],'expected_minimal_supports':[['U_a'],['U_b']]}],'obligation_universe_origin':'predeclaredsinglebaseenumsource givesonealternative perrow,one productpair;actualhelpermustmatch,not inferredfromsuccessfulresults'})
print('actualevidencegates passed;S0 1fact/1object;S1 2facts/4objects;N1 0')
