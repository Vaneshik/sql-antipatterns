from pathlib import Path
import json,hashlib,datetime
P=Path(__file__).parent
read=lambda p:json.loads(p.read_text())
c=read(P/'cleanup.json');(P/'cleanup-before-container-string-correction.json').write_text(json.dumps(c,indent=2)+'\n');c['container_absent']=c['container_inspect_exit']==1 and 'no such object' in (P/'container-final-inspect.stderr').read_text().lower();c['container_check_note']='case-insensitive inspection of preserved Docker stderr; earlier string check used uppercase No';(P/'cleanup.json').write_text(json.dumps(c,indent=2)+'\n');assert c['container_absent'] and c['port_connect_ex']==111 and not c['scratch_exists'] and c['pg_ctl_after_stop_exit']==3
cases=[]
for f in sorted((P/'raw').glob('*.json')):
 cid=f.stem;r=read(f);m=r['loadedMetadata'][0];ext=m['experimentalConditionalMetadata'];requests=[]
 for pf in sorted((P/'profiles'/cid).glob('*.json')):
  q=read(pf);profile=next(iter(q['schema'].values()));scan=[n for n in q['analysis']['nodes'].values() if n['kind']=='LogicalTableScan'];assert len(scan)==1
  assert profile['strict']==m['keys'];assert profile['nullable_unique']==[[k['compactPosition']] for k in ext['keys']];assert scan[0]['table']==ext['qualifiedName'];assert profile['experimental_provenance']==ext
  requests.append({'file':str(pf.relative_to(P)),'root_kind':q['analysis']['nodes'][str(q['analysis']['root'])]['kind'],'strict':profile['strict'],'nullable_unique':profile['nullable_unique'],'scan_fields':scan[0]['fields']})
 assert requests and any(x['root_kind']=='LogicalAggregate' for x in requests)
 x={'case':cid,'actual_requests':requests,'conditional_keys':ext['keys'],'gate_audit':ext['audit'],'baseline':'not run for new controls'}
 if cid.startswith('A'):
  b=read(P/'../011/raw'/f'{cid}.json');bm=b['loadedMetadata'][0];assert m['fields']==bm['fields'] and m['keys']==bm['keys'];assert r['initialPlan']==b['initialPlan'];x.update(metadata_fields_keys_parity011=True,initial_plan_parity011=True,baseline_distinct=[p['status'] for p in b['initialProperties'] if p['kind']=='distinct'],experimental_distinct=[p['status'] for p in r['initialProperties'] if p['kind']=='distinct'],baseline_changed=b['changed'],experimental_changed=r['changed']);
 cases.append(x)
summary=read(P/'summary.json');assert all(x['captured_bags_equal'] and x['labels_equal'] and x['value_types_equal'] and x['jdbc_nullable_equal'] and x['original_matches_frozen'] and x['authored_mutation_matches_frozen'] and x['bag_oracles_agree'] for x in summary['cases']);assert summary['summary']['requests_completed']['numerator']==11
checks={'all11_actual_requests_match_loaded_catalog_sidecar':True,'core8_fields_keys_initial_plan_parity011':True,'worker_unchanged':read(P/'source-manifest.json')['worker_files_unchanged'],'all11_frozen_bags_and_emitted_bags_labels_types_nullable_match':True,'cleanup_passed':True,'cases':cases,'limitation':'single catalog-import intervention, with extension/exporter/debug provenance together; not independent code review or general correctness proof'}
(P/'causal-evidence.json').write_text(json.dumps(checks,indent=2)+'\n');print('causal assertions passed11; strict/nullability/initialplan parity8; cleanup passed')
