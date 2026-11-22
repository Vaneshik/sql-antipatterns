#!/usr/bin/env bash
set -euo pipefail
experiment_dir=$(cd -- "$(dirname -- "$0")" && pwd)
docker run --rm --network none --entrypoint sh \
  -v "$experiment_dir:/experiment" \
  -v /nix/store:/nix/store:ro \
  -e PATH=/nix/store/vx6v2gs8a35vwcp86syxrr4sqp2wx523-python3-3.13.15-env/bin:/usr/bin:/bin:/opt/java/openjdk/bin \
  -w /experiment sql-antipatterns-demo:build -c '
    set -eu
    python3 -c "import sqlglot,z3; print(sqlglot.__version__,z3.get_version_string())" >&2
    mvn -o -q -f demo-copy/pom.xml compile
    probe_classpath="demo-copy/target/classes:$(find /root/.m2/repository -name "*.jar" -printf "%p:")"
    javac -cp "$probe_classpath" SchemaIdentityProbe.java
    java -cp "$probe_classpath:." SchemaIdentityProbe
  '
