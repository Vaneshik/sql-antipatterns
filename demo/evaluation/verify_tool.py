"""Acceptance checks on the assembled JAR, Maven reports and the installable DBeaver archive."""
import io
import json
import os
from pathlib import Path
import subprocess
from urllib.error import HTTPError
from urllib.request import Request, urlopen
import xml.etree.ElementTree as ET
import zipfile

from sqlglot import Dialects

DEMO = Path(__file__).resolve().parents[1]
JAR = DEMO / 'target/sql-demo.jar'
PLUGIN = DEMO.parent / 'dbeaver'
errors = []


def check(ok, label):
    print('ok' if ok else 'FAIL', label, flush=True)
    if not ok:
        errors.append(label)


def request(path, sql=None):
    data = sql.encode() if sql is not None else None
    try:
        with urlopen(Request(base + path, data=data), timeout=20) as response:
            return json.load(response)
    except HTTPError as error:
        return {'error': f'{error.code}: {error.read().decode()[:160]}'}


server = subprocess.Popen([Path(os.environ['JAVA_HOME']) / 'bin/java', '-jar', JAR, '0'],
                          stdout=subprocess.PIPE, text=True)
try:
    base = server.stdout.readline().strip().split()[-1]
    profiles = request('/api/dialects')
    expected = {d.value or 'generic' for d in Dialects}
    check(isinstance(profiles, list) and set(profiles) == expected, 'SQLGlot profiles')
    if isinstance(profiles, list):
        for dialect in profiles:
            sql = 'from source_table' if dialect == 'prql' else 'SELECT col FROM source_table WHERE col = NULL'
            result = request('/api/inspect/' + dialect, sql)
            check(not result.get('error') and 'FROM' in result['keywords']
                  and (dialect == 'prql' or any('NULL' in text for text in result['findings'])), dialect)
    for sql in [
        "SELECT id FROM customer WHERE name ILIKE 'a%'",
        'SELECT id::bigint AS n FROM customer WHERE id != 3',
        'WITH t AS (SELECT id FROM orders) SELECT id FROM t',
        'SELECT id FROM orders ORDER BY id LIMIT 2 OFFSET 1',
        'SELECT customer_id, COUNT(*) FILTER (WHERE id > 1) FROM orders GROUP BY customer_id',
    ]:
        answer = request('/api/analyze', sql)
        check('tree' in answer, sql + ' ' + answer.get('error', '')[:110])
    merged = request('/api/analyze', (DEMO / 'examples/membership-union.sql').read_text())
    check('OR status IS NULL' in merged.get('optimized', {}).get('sql', ''), 'membership merge')
    limited = request('/api/analyze', (DEMO / 'examples/membership-limit.sql').read_text())
    check(limited.get('optimized', {}).get('changed') is False, 'LIMIT barrier')
finally:
    server.terminate()
    server.wait(timeout=15)

suites = [ET.parse(file).getroot() for file in (DEMO / 'target/surefire-reports').glob('TEST-*.xml')]
check(any(s.get('name').endswith('PostgresIntegrationTest') for s in suites)
      and all(int(s.get(k)) == 0 for s in suites for k in ('errors', 'failures', 'skipped')),
      'Maven tests including live PostgreSQL')
version = ET.parse(PLUGIN / 'feature.xml').getroot().get('version')
archive = PLUGIN / f'target/sql-antipatterns-{version}.zip'
check(archive.exists(), 'p2 archive ' + version)
if archive.exists():
    with zipfile.ZipFile(archive) as site:
        bundle = site.read(f'plugins/io.github.vaneshik.sqlantipatterns.dbeaver_{version}.jar')
        with zipfile.ZipFile(io.BytesIO(bundle)) as plugin:
            check(plugin.read('lib/sql-analysis.jar') == JAR.read_bytes(), 'embedded engine matches')
if errors:
    raise SystemExit(f'FAIL {len(errors)} checks')
print('PASS')
