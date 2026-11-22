#!/usr/bin/env bash
set -euo pipefail
array_dir=$(cd -- "$(dirname -- "$0")" && pwd)
baseline_dir=$(cd -- "$array_dir/../../034" && pwd)
docker run --rm --network none --entrypoint sh -v "$array_dir:/experiment" -v "$baseline_dir:/baseline:ro" -w /experiment sql-antipatterns-demo:build -c '
set -eu
jars=$(find /root/.m2/repository -name "*.jar" -printf "%p:")
/opt/java/openjdk/bin/javac -d . -cp "/baseline/demo-copy/target/classes:$jars" ArrayProbe.java
/opt/java/openjdk/bin/java -cp "/baseline/demo-copy/target/classes:$jars:." io.github.vaneshik.sqlantipatterns.ArrayProbe
' > "$array_dir/output.json" 2> "$array_dir/run.stderr"
