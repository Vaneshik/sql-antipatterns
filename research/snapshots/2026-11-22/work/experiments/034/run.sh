#!/usr/bin/env bash
set -euo pipefail
experiment_dir=$(cd -- "$(dirname -- "$0")" && pwd)
docker run --rm --network none --cidfile "$experiment_dir/container.id" --entrypoint sh \
 -v "$experiment_dir:/experiment" -v /nix/store:/nix/store:ro \
 -e PATH=/nix/store/vx6v2gs8a35vwcp86syxrr4sqp2wx523-python3-3.13.15-env/bin:/usr/bin:/bin:/opt/java/openjdk/bin -w /experiment sql-antipatterns-demo:build -c '
 set -eu
 java -version >&2
 command -v python3 >&2
 python3 -c "import sys,z3,sqlglot; print(sys.executable, z3.get_version_string(), sqlglot.__version__)" >&2
 mvn -o -q -f demo-copy/pom.xml compile >&2
 jars="$(find /root/.m2/repository -name "*.jar" -printf "%p:")"
 /opt/java/openjdk/bin/javac -d . -cp "demo-copy/target/classes:$jars" AdmissionProbe.java >&2
 /opt/java/openjdk/bin/java -cp "demo-copy/target/classes:$jars:." -version >&2
 for case_id in WP31-01 WP31-02 WP31-03 EXT31-JSON-TOPLEVEL-EXPANSION EXT31-ARRAY-ZIP-PADDING TEMP31-DST-DAY-HOURS TEMP31-DST-DAY-HOURS-SELECT1 TEMP31-DST-DAY-HOURS-SELECT2 TEMP31-DST-DAY-HOURS-SELECT3 TEMP31-DST-DAY-HOURS-SELECT4; do
  if /usr/bin/timeout --kill-after=5s 30s /opt/java/openjdk/bin/java -cp "demo-copy/target/classes:$jars:." io.github.vaneshik.sqlantipatterns.AdmissionProbe inputs.json "$case_id" >"raw/$case_id.json" 2>"raw/$case_id.stderr";then code=0;else code=$?;fi
  echo "$code" >"raw/$case_id.exit"
 done
 ' >"$experiment_dir/run.stdout" 2>"$experiment_dir/run.stderr"
