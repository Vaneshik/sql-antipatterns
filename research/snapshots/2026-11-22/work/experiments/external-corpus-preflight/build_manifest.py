"""Metadata-only split; never parses SQL or calls an analyzer/DB."""
import hashlib
import json
import re
from pathlib import Path

HERE = Path(__file__).resolve().parent
WORK = HERE.parents[1]
protocol_path = HERE / 'protocol.json'
protocol = json.loads(protocol_path.read_text())
source = WORK / 'evidence/scout001/corpus-wtune_data_issues_issues'
tree = json.loads((WORK / 'evidence/scout001/WeTune-WeTune-code-tree.json').read_text())
assert tree['sha'] == protocol['source_sha']
seed = protocol['seed']
def digest(text):
    return hashlib.sha256(text.encode()).hexdigest()
paths = set(tree['paths'])
rows = []
for line in source.read_text().splitlines():
    case_id, app, _category, commit, before, after = line.split('\t')
    assert re.fullmatch(r'https://(?:github\.com/[^/]+/[^/]+|gitlab\.com/[^/]+/[^/]+/-)/commit/[0-9a-f]{40}(?:\?[^ ]*)?', commit)
    schemas = []
    for variant in ['base', 'opt']:
        path = f'wtune_data/schemas/{app}.{variant}.schema.sql'
        schemas.append({'variant': variant, 'path': path, 'present': path in paths,
                        'url': f'https://github.com/WeTune/WeTune-code/blob/{tree["sha"]}/{path}'})
    rows.append({'case_id': case_id, 'app': app, 'commit_url': commit,
                 'before_sql_sha256': digest(before), 'after_sql_sha256': digest(after),
                 'pair_sha256': digest(before + '\n---PAIR---\n' + after),
                 'commit_template_group': app + '|' + commit,
                 'template_group_scope': 'commit-conservative; SQL not parsed',
                 'declared_schemas': schemas, 'schema_variant': 'UNRESOLVED_BASE_VS_OPT',
                 'case_rank': digest(seed + '\n' + app + '\n' + commit + '\n' + case_id)})
assert len({(r['app'], r['case_id']) for r in rows}) == len(rows)
apps = sorted({r['app'] for r in rows})
quarantined = set(protocol['exposure_policy']['exclude_apps'])
eligible = sorted((a for a in apps if a not in quarantined), key=lambda a: (digest(seed+'\n'+a), a))
app_split = {a: ('development' if i == 0 else 'heldout' if i < 3 else 'reserve') for i,a in enumerate(eligible)}
app_split.update({a:'quarantined_exposure' for a in quarantined})
for r in rows:
    r['split'] = app_split[r['app']]
    if r['case_id'] in protocol['exposure_policy']['exclude_case_ids']:
        r['split'] = 'quarantined_exposure'
    if not all(s['present'] for s in r['declared_schemas']):
        r['inclusion_status'] = 'MISSING_DECLARED_SCHEMA'
    else:
        r['inclusion_status'] = 'METADATA_ELIGIBLE_ONLY'
# Equal exact pairs cannot be spread across train/heldout or exposure groups.
for pair in {r['pair_sha256'] for r in rows}:
    group = [r for r in rows if r['pair_sha256'] == pair]
    if len({r['split'] for r in group}) > 1:
        for r in group:
            r['split'] = 'quarantined_duplicate'
selected = []
heldout_apps = [a for a in eligible if app_split[a] == 'heldout']
queues = [[r for r in sorted(rows,key=lambda r:r['case_rank'])
           if r['app']==a and r['split']=='heldout' and r['inclusion_status']=='METADATA_ELIGIBLE_ONLY']
          for a in heldout_apps]
while any(queues) and len(selected) < protocol['cap']:
    for q in queues:
        if q and len(selected) < protocol['cap']:
            selected.append(q.pop(0))
for r in sorted(rows,key=lambda r:r['case_rank']):
    if len(selected) >= protocol['cap']:
        break
    if r['split']=='development' and r['inclusion_status']=='METADATA_ELIGIBLE_ONLY':
        selected.append(r)
for r in rows:
    r['selected_for_future_preflight'] = r in selected
manifest = {'protocol_sha256': hashlib.sha256(protocol_path.read_bytes()).hexdigest(),
            'source_sha256': hashlib.sha256(source.read_bytes()).hexdigest(),
            'repo_sha': tree['sha'], 'license': {'top_level':'Apache-2.0','embedded_upstream':'not audited'},
            'app_split': app_split,
            'app_ranks': {a:digest(seed+'\n'+a) for a in apps},
            'selection_count': len(selected),
            'selected_case_keys': [r['app']+':'+r['case_id'] for r in selected],
            'inventory_count': len(rows), 'rows': rows,
            'scope':'Only author case/app/commit metadata and exact field hashes. SQL unparsed/unexecuted; no labels.'}
(HERE/'manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+'\n')
print(json.dumps({'inventory_count':len(rows),'app_split':app_split,
                  'selection_count':len(selected),'selected_case_keys':manifest['selected_case_keys']}))
