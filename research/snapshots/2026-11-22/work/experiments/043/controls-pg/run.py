import json, pathlib, shutil, subprocess, tempfile

P = pathlib.Path(__file__).resolve().parent
PG = pathlib.Path('/nix/store/flrwlz8saddhrcqy03csrxi28a3aa4bj-postgresql-18.6/bin')
scratch = pathlib.Path(tempfile.mkdtemp(prefix='vkr043-controls-'))
data, sock = scratch / 'data', scratch / 'socket'
sock.mkdir(mode=0o700)
commands, started = [], False
role = 'Vkr043MixedCase'
expected = {'C1-column-subscript': 1, 'C2-function-no-subscript': {'key': 1},
            'C4-current-user-value': role, 'C4-quoted-text': '"' + role + '"',
            'C4-value-changed': True, 'C5-lowercase-lookup-agrees': True}
(P / 'expected.json').write_text(json.dumps({'origin': 'C1/C2/C4 from independently declared controls. C5 is an additional AUTHORED post-extraction counterexample, declared before this expanded run; not a blind or held-out control.', 'expected': expected}, indent=2))
sql = """SELECT json_build_object('case','C1-column-subscript','value',j['key']) FROM (VALUES ('{"key": 1}'::jsonb)) AS t(j);
SELECT json_build_object('case','C2-function-no-subscript','value',jsonb_build_object('key', 1));
SELECT json_build_object('case','C4-current-user-value','value',CURRENT_USER::text);
SELECT json_build_object('case','C4-quoted-text','value',quote_ident(CURRENT_USER)::text);
SELECT json_build_object('case','C4-value-changed','value',CURRENT_USER::text <> quote_ident(CURRENT_USER)::text);
BEGIN;
CREATE ROLE vkr043lower;
SET LOCAL ROLE vkr043lower;
SELECT json_build_object('case','C5-lowercase-lookup-agrees','value',CURRENT_USER::regrole::oid = quote_ident(CURRENT_USER)::regrole::oid);
ROLLBACK;
"""
(P / 'controls.sql').write_text(sql)

def run(argv, name):
    args = list(map(str, argv))
    r = subprocess.run(args, text=True, capture_output=True, timeout=30)
    (P / (name + '.stdout')).write_text(r.stdout)
    (P / (name + '.stderr')).write_text(r.stderr)
    commands.append({'argv': args, 'exit': r.returncode, 'capture': name})
    (P / 'commands.json').write_text(json.dumps(commands, indent=2))
    return r

try:
    assert run([PG / 'initdb', '-D', data, '-U', role, '-A', 'trust', '--no-locale', '--encoding=UTF8'], 'initdb').returncode == 0
    conf = f"\nlisten_addresses=''\nunix_socket_directories='{sock}'\nport=56443\nunix_socket_permissions=0700\nshared_buffers='16MB'\nmax_connections=5\nstatement_timeout='5s'\n"
    with (data / 'postgresql.conf').open('a') as f:
        f.write(conf)
    (P / 'settings.conf').write_text(conf)
    assert run([PG / 'pg_ctl', '-D', data, '-l', P / 'server.log', '-w', 'start'], 'start').returncode == 0
    started = True
    args = [PG / 'psql', '-X', '-A', '-t', '-v', 'ON_ERROR_STOP=1', '-h', sock, '-p', '56443', '-U', role, '-d', 'postgres']
    assert run(args + ['-c', "SELECT version(),current_setting('listen_addresses');"], 'version').returncode == 0
    r = run(args + ['-f', P / 'controls.sql'], 'controls')
    assert r.returncode == 0
    observed = {x['case']: x['value'] for line in r.stdout.splitlines() if line.startswith('{') for x in [json.loads(line)]}
    result = {'observed': observed, 'matches_predeclared': observed == expected,
              'scope': 'Native PostgreSQL18.6 authored control validation only; not ORM/source bug reproduction, motif matcher, warning accuracy or holdout generalization.',
              'C3': 'DuckDB control not executed or silently ported.',
              'C5': 'Post-extraction authored context counterexample: the source regrole expression works unchanged for a lowercase role and agrees with the quoted version. Same SQL shape is not proof of an active defect. Role exists only within a rolled-back transaction in the disposable cluster.'}
    (P / 'results.json').write_text(json.dumps(result, indent=2))
    assert result['matches_predeclared']
finally:
    stop = run([PG / 'pg_ctl', '-D', data, '-m', 'fast', '-w', 'stop'], 'stop') if started else None
    status = run([PG / 'pg_ctl', '-D', data, 'status'], 'stopped-status')
    if status.returncode == 3:
        shutil.rmtree(scratch)
    (P / 'cleanup.json').write_text(json.dumps({'scratch': str(scratch), 'started': started,
        'stop_exit': stop.returncode if stop else None, 'status_exit': status.returncode,
        'scratch_exists': scratch.exists(), 'TCP_disabled': True}, indent=2))
