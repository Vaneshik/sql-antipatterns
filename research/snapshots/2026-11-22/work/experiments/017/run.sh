#!/usr/bin/env bash
set -euo pipefail
experiment_dir=$(cd -- "$(dirname -- "$0")" && pwd)
pg_bin=/nix/store/flrwlz8saddhrcqy03csrxi28a3aa4bj-postgresql-18.6/bin
scratch_dir=$(mktemp -d /tmp/vkr017-pg.XXXXXX)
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
"$pg_bin/initdb" -D "$scratch_dir/data" --no-locale --encoding=UTF8 -U vkr017 --auth-local=trust --auth-host=trust >"$experiment_dir/postgres-init.log" 2>&1
"$pg_bin/pg_ctl" -D "$scratch_dir/data" -l "$scratch_dir/server.log" -o "-k $scratch_dir/socket -p $port -c listen_addresses=127.0.0.1" -w start >"$experiment_dir/postgres-start.log" 2>&1
"$pg_bin/psql" -X -h "$scratch_dir/socket" -p "$port" -U vkr017 -d postgres -c "SHOW listen_addresses" >"$experiment_dir/loopback-check.txt"
corpus_dir=$(cd -- "$experiment_dir/../../corpus/017" && pwd)
docker run --rm --network host --cidfile "$experiment_dir/container.id" --entrypoint sh \
  -v "$experiment_dir:/experiment" -v "$corpus_dir:/corpus:ro" -v /nix/store:/nix/store:ro \
  -e PATH=/nix/store/vx6v2gs8a35vwcp86syxrr4sqp2wx523-python3-3.13.15-env/bin:/usr/bin:/bin:/opt/java/openjdk/bin \
  -w /experiment sql-antipatterns-demo:build -c '
    set -eu
    java -version >&2
    python3 -c "import sqlglot,z3; print(sqlglot.__version__,z3.get_version_string())" >&2
    for arm in stock patched; do
      mvn -o -q -f "$arm/pom.xml" compile >&2
    done
    cp_jars="dependencies/postgresql-42.7.8.jar:$(find /root/.m2/repository -name "*.jar" -printf "%p:")"
    javac -cp "stock/target/classes:$cp_jars" CorpusAnalyzerProbe.java >&2
    while read -r case_id; do
      for arm in stock patched; do
        cp_probe="$arm/target/classes:$cp_jars"
        if timeout --kill-after=5s 60s java -Dvkr017.arm="$arm" -Dvkr017.requestDir="requests/$arm/$case_id" -cp "$cp_probe:." CorpusAnalyzerProbe /corpus/corpus.json "$case_id" "$1" "$2" >"raw/$arm/$case_id.json" 2>"raw/$arm/$case_id.stderr"; then code=0; else code=$?; fi
        echo "$code" >"raw/$arm/$case_id.exit"
      done
    done < case-order.txt
  ' probe "jdbc:postgresql://127.0.0.1:$port/postgres?user=vkr017" "$scratch_dir/data" \
  >"$experiment_dir/run.stdout" 2>"$experiment_dir/run.stderr"
