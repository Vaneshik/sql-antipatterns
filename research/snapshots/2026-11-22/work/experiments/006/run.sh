#!/usr/bin/env bash
set -euo pipefail
experiment_dir=$(cd -- "$(dirname -- "$0")" && pwd)
pg_bin=/nix/store/flrwlz8saddhrcqy03csrxi28a3aa4bj-postgresql-18.6/bin
scratch_dir=$(mktemp -d /tmp/vkr006-pg.XXXXXX)
port=$(python3 -c 'import socket; s=socket.socket(); s.bind(("127.0.0.1",0)); print(s.getsockname()[1]); s.close()')
cleanup() {
  task_exit=$?
  set +e
  "$pg_bin/pg_ctl" -D "$scratch_dir/data" -m immediate -w stop >"$experiment_dir/postgres-stop.log" 2>&1
  "$pg_bin/pg_ctl" -D "$scratch_dir/data" status >"$experiment_dir/postgres-final-status.log" 2>&1
  status_exit=$?
  cp -- "$scratch_dir/server.log" "$experiment_dir/postgres-server.log" 2>/dev/null
  rm -rf -- "$scratch_dir"
  python3 - "$experiment_dir" "$scratch_dir" "$port" "$task_exit" "$status_exit" <<'PY'
import json,pathlib,sys
out,scratch,port,exit_code,status=sys.argv[1:]
p=pathlib.Path(out)
p.joinpath('cleanup.json').write_text(json.dumps({'scratch_dir':scratch,'scratch_exists':pathlib.Path(scratch).exists(),'listen_address':'127.0.0.1','port':int(port),'task_exit_code':int(exit_code),'pg_ctl_after_stop_exit':int(status),'expected_stopped_exit':3},indent=2)+'\n')
PY
  exit "$task_exit"
}
trap cleanup EXIT
mkdir "$scratch_dir/socket"
"$pg_bin/initdb" -D "$scratch_dir/data" --no-locale --encoding=UTF8 -U vkr005 --auth-local=trust --auth-host=trust >"$experiment_dir/postgres-init.log" 2>&1
"$pg_bin/pg_ctl" -D "$scratch_dir/data" -l "$scratch_dir/server.log" -o "-k $scratch_dir/socket -p $port -c listen_addresses=127.0.0.1" -w start >"$experiment_dir/postgres-start.log" 2>&1
"$pg_bin/psql" -X -h "$scratch_dir/socket" -p "$port" -U vkr005 -d postgres -c "SHOW listen_addresses" >"$experiment_dir/loopback-check.txt"
for arm in A-rowtype-only B-key-only C-both-consistent; do
  docker run --rm --network host --cidfile "$experiment_dir/$arm/container.id" --entrypoint sh \
    -v "$experiment_dir:/experiment" -v /nix/store:/nix/store:ro \
    -e PATH=/nix/store/vx6v2gs8a35vwcp86syxrr4sqp2wx523-python3-3.13.15-env/bin:/usr/bin:/bin:/opt/java/openjdk/bin \
    -w /experiment sql-antipatterns-demo:build -c '
      set -eu
      java -version >&2
      python3 -c "import sqlglot,z3; print(sqlglot.__version__,z3.get_version_string())" >&2
      arm="$3"
      mvn -o -q -f "$arm/demo-copy/pom.xml" compile >&2
      probe_classpath="dependencies/postgresql-42.7.8.jar:$arm/demo-copy/target/classes:$(find /root/.m2/repository -name "*.jar" -printf "%p:")"
      javac -cp "$probe_classpath" -d "$arm" NotNullValidationProbe.java >&2
      java -cp "$probe_classpath:$arm" NotNullValidationProbe "$1" "$2"
    ' probe "jdbc:postgresql://127.0.0.1:$port/postgres?user=vkr005" "$scratch_dir/data" "$arm" \
    >"$experiment_dir/$arm/result.json" 2>"$experiment_dir/$arm/probe.stderr"
done
