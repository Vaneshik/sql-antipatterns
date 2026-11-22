#!/usr/bin/env bash
set -euo pipefail
here=$(cd -- "$(dirname -- "$0")" && pwd)
base=$(cd -- "$here/../../034" && pwd)
docker run --rm --network none --cidfile "$here/container.id" --entrypoint sh -v "$here:/experiment" -v "$base:/baseline:ro" -w /experiment sql-antipatterns-demo:build -c '
set -eu
java -version >&2
jars="$(find /root/.m2/repository -name "*.jar" -printf "%p:")"
javac -d . -cp "/baseline/demo-copy/target/classes:$jars" WindowProbe.java >&2
timeout --kill-after=5s 40s java -cp "/baseline/demo-copy/target/classes:$jars:." io.github.vaneshik.sqlantipatterns.WindowProbe inputs.json > results.json
' >"$here/run.stdout" 2>"$here/run.stderr"
