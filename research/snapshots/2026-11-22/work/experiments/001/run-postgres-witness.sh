#!/usr/bin/env bash
set -euo pipefail
experiment_dir=$(cd -- "$(dirname -- "$0")" && pwd)
scratch_dir=$(mktemp -d /tmp/vkr001-pg.XXXXXX)
cleanup() {
  pg_ctl -D "$scratch_dir/data" -m immediate -w stop >/dev/null 2>&1 || true
  cp -- "$scratch_dir/server.log" "$experiment_dir/postgres-server.log" 2>/dev/null || true
  rm -rf -- "$scratch_dir"
}
trap cleanup EXIT
mkdir "$scratch_dir/socket"
initdb -D "$scratch_dir/data" --no-locale --encoding=UTF8 -A trust >"$experiment_dir/postgres-init.log"
pg_ctl -D "$scratch_dir/data" -l "$scratch_dir/server.log" -o "-k $scratch_dir/socket -p 55481 -c listen_addresses=''" -w start >"$experiment_dir/postgres-start.log"
psql -X -h "$scratch_dir/socket" -p 55481 -d postgres -f "$experiment_dir/witness.sql"
