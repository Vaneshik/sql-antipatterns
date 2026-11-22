from pathlib import Path
import csv, json, sqlite3, shutil, hashlib, sys, time
from datetime import datetime, timezone
B = Path(__file__).resolve().parent

def save(path, value):
    (B / path).write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n')

def export(path, query):
    cur = db.execute(query)
    with (B / path).open('w', newline='') as f:
        out = csv.writer(f); out.writerow([x[0] for x in cur.description]); out.writerows(cur)

def analysis(recipe):
    queries = [x.strip() for x in (B / recipe).read_text().split(';') if x.strip()]
    rows = [[dict(x) for x in db.execute(q)] for q in queries]
    return {
        'annotation_total': db.execute('SELECT COUNT(*) FROM annotations').fetchone()[0],
        'item_total': db.execute('SELECT COUNT(DISTINCT item_id) FROM annotations').fetchone()[0],
        'category_counts': rows[0], 'rater_category_counts': rows[1],
        'disagreement_items': [x['item_id'] for x in rows[2]],
        'infrastructure_any_rater_items': [x['item_id'] for x in rows[3]]}

start = time.perf_counter()
meta = {'started_utc': datetime.now(timezone.utc).isoformat(), 'python': sys.version,
        'sqlite': sqlite3.sqlite_version, 'method': 'one-off standard-library CSV import, SQL projection/join/grouping; no synthesis or new migration framework'}
manifest = json.loads((B / 'declared/pre-transform-manifest.json').read_text())
for p, v in manifest['files'].items():
    assert hashlib.sha256((B / p).read_bytes()).hexdigest() == v['sha256'], p
raw = list(csv.DictReader((B / 'source-v1/annotations.csv').open(newline='')))
mapping = list(csv.DictReader((B / 'declared/v1-to-v2-map.csv').open(newline='')))
db = sqlite3.connect(B / 'native.sqlite'); db.row_factory = sqlite3.Row
db.execute('CREATE TABLE source_annotations(annotation_id TEXT PRIMARY KEY,item_id TEXT NOT NULL,rater_id TEXT NOT NULL,category TEXT NOT NULL,instruction_version TEXT NOT NULL)')
db.executemany('INSERT INTO source_annotations VALUES(:annotation_id,:item_id,:rater_id,:category,:instruction_version)',raw)
db.execute('CREATE TABLE category_map(source_category TEXT PRIMARY KEY,target_category TEXT NOT NULL)')
db.executemany('INSERT INTO category_map VALUES(:source_category,:target_category)',mapping)
assert db.execute('SELECT COUNT(*) FROM source_annotations s LEFT JOIN category_map m ON s.category=m.source_category WHERE m.source_category IS NULL').fetchone()[0] == 0
db.execute('CREATE VIEW annotations AS SELECT * FROM source_annotations')
save('v1-actual-analysis.json',analysis('source-v1/analysis.sql'))
transforms = '''CREATE TABLE v2_annotations AS
SELECT s.annotation_id,s.item_id,s.rater_id,m.target_category AS category,
       'v2' AS instruction_version,s.category AS original_category,
       s.instruction_version AS original_instruction_version
FROM source_annotations s JOIN category_map m ON s.category=m.source_category;
CREATE TABLE v3_resolved AS
SELECT annotation_id,item_id,rater_id,category,'v3' AS instruction_version,
       original_category,original_instruction_version
FROM v2_annotations WHERE category='application';
CREATE TABLE v3_pending AS
SELECT annotation_id,item_id,rater_id,category AS source_category,
       original_category,original_instruction_version,
       'hardware_vs_configuration_cause' AS required_new_fact,
       'NEEDS_RELABELING' AS status
FROM v2_annotations WHERE category='infrastructure';
'''
(B / 'transforms.sql').write_text(transforms)
db.executescript(transforms)
db.execute('DROP VIEW annotations'); db.execute('CREATE VIEW annotations AS SELECT * FROM v2_annotations')
export('version-v2/annotations.csv','SELECT * FROM v2_annotations ORDER BY annotation_id')
shutil.copyfile(B/'declared/v2-codebook.json',B/'version-v2/codebook.json')
shutil.copyfile(B/'declared/v2-analysis.sql',B/'version-v2/analysis.sql')
save('version-v2/actual-analysis.json',analysis('version-v2/analysis.sql'))
save('version-v2/status.json',{'status':'COMPLETE_UNDER_DECLARED_UNION','scope':'authored finite task, not true incident classification or general semantic proof','annotation_unit_preserved':True})
export('version-v3-pending/resolved-annotations.csv','SELECT * FROM v3_resolved ORDER BY annotation_id')
export('version-v3-pending/pending-relabeling.csv','SELECT * FROM v3_pending ORDER BY annotation_id')
shutil.copyfile(B/'declared/v3-codebook.json',B/'version-v3-pending/codebook.json')
ids=lambda q:[x[0] for x in db.execute(q)]
v3={'complete':False,'status':'NEEDS_RELABELING',
    'resolved_annotation_ids':ids('SELECT annotation_id FROM v3_resolved ORDER BY annotation_id'),
    'pending_annotation_ids':ids('SELECT annotation_id FROM v3_pending ORDER BY annotation_id'),
    'pending_item_ids':ids('SELECT DISTINCT item_id FROM v3_pending ORDER BY item_id'),
    'fully_resolved_item_ids':ids('SELECT DISTINCT item_id FROM v3_resolved EXCEPT SELECT DISTINCT item_id FROM v3_pending ORDER BY item_id'),
    'known_application_votes':db.execute('SELECT COUNT(*) FROM v3_resolved').fetchone()[0],
    'infra_hardware_votes':None,'infra_configuration_votes':None}
save('version-v3-pending/actual-analysis.json',v3)
save('version-v3-pending/status.json',{'status':'NEEDS_RELABELING','release_complete_dataset':False,'reason':'No recorded cause fact distinguishes hardware from configuration; original network/disk labels are insufficient, including retained source-v1.'})
db.commit(); db.close()
meta.update({'ended_utc':datetime.now(timezone.utc).isoformat(),'elapsed_seconds':time.perf_counter()-start,'expected_oracle_read_by_transform':False})
save('logs/native-metadata.json',meta)
print('Native SQL transformation and analysis complete; v2 derived copy produced, v3 partial only (5 pending annotations).')
