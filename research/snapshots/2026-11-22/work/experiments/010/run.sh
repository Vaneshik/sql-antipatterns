#!/usr/bin/env bash
set -euo pipefail
experiment_dir=$(cd -- "$(dirname -- "$0")" && pwd)
baseline_dir=$(cd -- "$experiment_dir/../008/raw" && pwd)
docker run --rm --network none --cidfile "$experiment_dir/container.id" --entrypoint sh \
  -v "$experiment_dir:/experiment" -v "$baseline_dir:/baseline:ro" -w /experiment sql-antipatterns-demo:build -c '
    set -eu
    java -version >&2
    cp_probe="$(find /root/.m2/repository -name "*.jar" -printf "%p:")"
    javac -cp "$cp_probe" CalciteProgramsProbe.java >&2
    for case_id in O01 O03 O13 O14; do
      for program in P0-conversion-only P1-aggregate-removal P2-source-derived-preparation; do
        if timeout --kill-after=5s 45s java -cp "$cp_probe:." CalciteProgramsProbe "$case_id" "$program" >"raw/$case_id--$program.json" 2>"raw/$case_id--$program.stderr"; then code=0; else code=$?; fi
        echo "$code" >"raw/$case_id--$program.exit"
      done
    done
  ' >"$experiment_dir/run.stdout" 2>"$experiment_dir/run.stderr"
