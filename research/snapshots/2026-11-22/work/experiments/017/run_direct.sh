#!/usr/bin/env bash
set -euo pipefail
experiment_dir=$(cd -- "$(dirname -- "$0")" && pwd)
mkdir -p "$experiment_dir/direct"
docker run --rm --network none --cidfile "$experiment_dir/direct-container.id" --entrypoint sh \
 -v "$experiment_dir:/experiment" -v /nix/store:/nix/store:ro \
 -e PYTHONDONTWRITEBYTECODE=1 -e PATH=/nix/store/vx6v2gs8a35vwcp86syxrr4sqp2wx523-python3-3.13.15-env/bin:/usr/bin:/bin:/opt/java/openjdk/bin \
 -w /experiment sql-antipatterns-demo:build -c '
 set -eu
 for arm in stock patched; do
  while read -r case_id; do
   for mode in enumeration mux; do
    if timeout --kill-after=2s 20s python3 direct_replay.py "$arm" "$case_id" "$mode" none >"direct/$arm-$case_id-$mode.json" 2>"direct/$arm-$case_id-$mode.stderr"; then code=0; else code=$?; fi
    echo "$code" >"direct/$arm-$case_id-$mode.exit"
   done
  done <case-order.txt
 done
 for mutation in missingrelation_id conflictingresolvedtuple changedfieldshape; do
  for mode in enumeration mux; do
   if timeout --kill-after=2s 20s python3 direct_replay.py patched R15 "$mode" "$mutation" >"direct/fault-$mutation-$mode.json" 2>"direct/fault-$mutation-$mode.stderr"; then code=0; else code=$?; fi
   echo "$code" >"direct/fault-$mutation-$mode.exit"
  done
 done
 ' >"$experiment_dir/direct-run.stdout" 2>"$experiment_dir/direct-run.stderr"
