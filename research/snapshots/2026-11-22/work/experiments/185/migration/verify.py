from pathlib import Path
import json, csv, hashlib
B=Path(__file__).resolve().parent
load=lambda p:json.loads((B/p).read_text())
expected=load('declared/expected-before-transform.json')
actual={'v1':load('v1-actual-analysis.json'),'v2':load('version-v2/actual-analysis.json'),'v3':load('version-v3-pending/actual-analysis.json')}
checks={k:actual[k]==expected[k] for k in expected}
manifest=load('declared/pre-transform-manifest.json')
checks['all_frozen_inputs_unchanged']=all(hashlib.sha256((B/p).read_bytes()).hexdigest()==v['sha256'] and (B/p).stat().st_size==v['bytes'] for p,v in manifest['files'].items())
read=lambda p:list(csv.DictReader((B/p).open(newline='')))
src=read('source-v1/annotations.csv'); v2=read('version-v2/annotations.csv')
checks['v2_preserves_every_annotation_item_rater']=sorted((x['annotation_id'],x['item_id'],x['rater_id']) for x in src)==sorted((x['annotation_id'],x['item_id'],x['rater_id']) for x in v2)
checks['v2_preserves_original_categories']=dict((x['annotation_id'],x['category']) for x in src)==dict((x['annotation_id'],x['original_category']) for x in v2)
v3=read('version-v3-pending/resolved-annotations.csv')+read('version-v3-pending/pending-relabeling.csv')
checks['v3_resolved_and_pending_partition_original_ids']=sorted(x['annotation_id'] for x in src)==sorted(x['annotation_id'] for x in v3)
checks['v3_not_published_complete']=load('version-v3-pending/status.json')['release_complete_dataset'] is False
result={'checks':checks,'all_passed':all(checks.values()),'oracle_sha256':hashlib.sha256((B/'declared/expected-before-transform.json').read_bytes()).hexdigest(),'scope':'finite authored meanings/mapping/counts and expected refusal; not general semantic validity or human benefit'}
(B/'logs/verification.json').write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
print(json.dumps(result,ensure_ascii=False,indent=2))
assert result['all_passed']
