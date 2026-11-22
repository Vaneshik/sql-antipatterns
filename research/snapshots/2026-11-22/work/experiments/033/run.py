"""Finite native-PG probe of six preserved source examples; no analyzer/ORM."""
import datetime
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile

WORK = Path(__file__).resolve().parents[2]
OUT = Path(__file__).resolve().parent
PG = Path('/nix/store/flrwlz8saddhrcqy03csrxi28a3aa4bj-postgresql-18.6/bin')
SRC = json.loads((WORK / 'corpus/031/source-examples.json').read_text())
CASES = [c for c in SRC['examples'] if c['literal_input_and_source_expected']]
COMMANDS = []
RESULTS = []
scratch = Path(tempfile.mkdtemp(prefix='vkr033-'))
data, sock = scratch / 'data', scratch / 'socket'
sock.mkdir(mode=0o700)
port = '56333'  # Unix-socket filename only; TCP explicitly disabled.
started = False
pid = None


def save(name, value):
    (OUT / name).write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n')


def command(args, stem, timeout=20):
    record = {'argv': [str(x) for x in args], 'timeout_seconds': timeout}
    try:
        p = subprocess.run(record['argv'], text=True, capture_output=True, timeout=timeout)
        record.update(exit_code=p.returncode, stdout=p.stdout, stderr=p.stderr)
    except subprocess.TimeoutExpired as e:
        record.update(exit_code=None, timed_out=True,
                      stdout=(e.stdout or b'').decode() if isinstance(e.stdout, bytes) else (e.stdout or ''),
                      stderr=(e.stderr or b'').decode() if isinstance(e.stderr, bytes) else (e.stderr or ''))
    (OUT / (stem + '.stdout')).write_text(record['stdout'])
    (OUT / (stem + '.stderr')).write_text(record['stderr'])
    COMMANDS.append(record)
    save('commands.json', COMMANDS)
    return record


def psql(extra, stem):
    return command([PG / 'psql', '-X', '--csv', '-h', sock, '-p', port,
                    '-U', 'vkr033', '-d', 'postgres', *extra], stem)


save('scratch-location.json', {'path': str(scratch), 'port_socket_suffix': port,
                              'listen_addresses': '', 'source_cases': [c['id'] for c in CASES]})
try:
    init = command([PG / 'initdb', '-D', data, '-U', 'vkr033', '-A', 'trust',
                    '--no-locale', '--encoding=UTF8'], 'initdb')
    if init['exit_code'] != 0:
        raise RuntimeError('initdb failed; see preserved logs')
    config = ("\nlisten_addresses = ''\n"
              f"unix_socket_directories = '{sock}'\nport = {port}\n"
              "unix_socket_permissions = 0700\nmax_connections = 5\n"
              "shared_buffers = '16MB'\nstatement_timeout = '5s'\nlock_timeout = '2s'\n"
              "DateStyle = 'Postgres, MDY'\nTimeZone = 'UTC'\n")
    with (data / 'postgresql.conf').open('a') as f:
        f.write(config)
    (OUT / 'scratch-settings.conf').write_text(config)
    start = command([PG / 'pg_ctl', '-D', data, '-l', scratch / 'server.log', '-w', 'start'], 'start')
    if start['exit_code'] != 0:
        raise RuntimeError('pg_ctl start failed; see preserved logs')
    started = True
    pid = int((data / 'postmaster.pid').read_text().splitlines()[0])
    metadata = psql(['-v', 'ON_ERROR_STOP=1', '-c',
                     "SELECT version(); SHOW listen_addresses; SHOW unix_socket_directories; "
                     "SHOW DateStyle; SHOW TimeZone; SHOW server_encoding; "
                     "SHOW statement_timeout; SELECT current_user, inet_server_addr(), inet_server_port();"],
                    'server-metadata')
    save('server.json', {'exit_code': metadata['exit_code'], 'pid': pid,
                         'metadata_stdout': metadata['stdout'], 'metadata_stderr': metadata['stderr'],
                         'datestyle_reason': 'Explicit Postgres,MDY for temporal source display; source SQL unchanged.'})
    sql_dir = OUT / 'sql'
    sql_dir.mkdir(exist_ok=True)
    for c in CASES:
        case_id = c['id']
        sql = c['literal_sql']
        sql_path = sql_dir / (case_id + '.sql')
        sql_path.write_text(sql)
        wrapper = OUT / (case_id + '.psql')
        wrapper.write_text("\\set ON_ERROR_STOP on\n\\set VERBOSITY verbose\n"
                           + "\\i '" + str(sql_path) + "'\n\\echo __CASE_SQLSTATE__ :SQLSTATE\n")
        raw = psql(['-f', wrapper], case_id)
        failures = re.findall(r'(?:ERROR|FATAL):\s+([0-9A-Z]{5}):', raw['stderr'])
        final = re.search(r'__CASE_SQLSTATE__\s+([0-9A-Z]{5})', raw['stdout'])
        result = {'id': case_id, 'broad_family': c['broad_family'],
                  'origin': c['origin'], 'source': c['source'],
                  'source_expected': c.get('expected_outcome', c.get('external_expected_result', c.get('source_expected_values'))),
                  'cross_engine_probe': 'duckdb' in str(c['source']).lower(),
                  'exact_source_sql_file': str(sql_path.relative_to(WORK)),
                  'psql_exit_code': raw['exit_code'], 'timed_out': raw.get('timed_out', False),
                  'sqlstate': failures[-1] if failures else (final.group(1) if final else None),
                  'error_sqlstates': failures, 'stdout': raw['stdout'], 'stderr': raw['stderr'],
                  'execution_status': 'ERROR' if failures or raw['exit_code'] not in (0,) else 'SUCCESS',
                  'scope': 'Actual scratch PG18.6 outcome; not Analyzer/ORM/app run or rewrite equivalence proof.'}
        RESULTS.append(result)
        save('results.json', RESULTS)
        save(case_id + '.json', result)
except Exception as e:
    save('setup-error.json', {'type': type(e).__name__, 'message': str(e),
                              'completed_cases': [r['id'] for r in RESULTS]})
    raise
finally:
    cleanup = {'scratch': str(scratch), 'pid': pid, 'started': started,
               'TCP_policy': 'listen_addresses empty; Unix socket only', 'case_results_saved': len(RESULTS)}
    if started:
        stop = command([PG / 'pg_ctl', '-D', data, '-m', 'fast', '-w', 'stop'], 'stop')
        cleanup['stop_exit_code'] = stop['exit_code']
        status = command([PG / 'pg_ctl', '-D', data, 'status'], 'stopped-status')
        cleanup['status_after_stop_exit_code'] = status['exit_code']
    if (scratch / 'server.log').exists():
        shutil.copyfile(scratch / 'server.log', OUT / 'server.log')
    cleanup['pid_proc_exists_after_stop'] = Path('/proc/' + str(pid)).exists() if pid else None
    # Delete only the private directory created by this invocation after server stopped.
    if not started or cleanup.get('stop_exit_code') == 0:
        shutil.rmtree(scratch)
    cleanup['scratch_exists_after_cleanup'] = scratch.exists()
    cleanup['socket_exists_after_cleanup'] = (sock / ('.s.PGSQL.' + port)).exists()
    save('cleanup.json', cleanup)
    print(json.dumps({'completed': len(RESULTS), 'outcomes': [(r['id'], r['sqlstate']) for r in RESULTS],
                      'cleanup': cleanup}, ensure_ascii=False))
