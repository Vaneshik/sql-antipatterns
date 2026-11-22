# Executed010

Programs/config/order were written to programs-frozen.json and byte-hashed in freeze.json before compilation/results. No program changed after outputs; no exploratory arms.

```sh
bash -n vkr-research/work/experiments/010/run.sh
bash vkr-research/work/experiments/010/run.sh
```

First compilation failed due to wildcard-import Path ambiguity (nio.Path versus calcite.schema.Path), before any case program ran. Original source/logs are in setup-attempt1. Only explicit java.nio.file imports were corrected; then the identical frozen programs ran via the same command. Successful runtime session produced12 individual JSON/stderr/exit records; no per-case runtime errors/timeouts. Compile error is setup evidence, not a Calcite capability result.

run.sh uses one new --rm Docker container with network none, JDK21 and cached dependency jars; no Maven/product build, Analyzer/worker/JDBC/SQL/PG invocation. Corpus baseline008 files are mounted read-only. Each case/program is a fresh JVM with45s timeout +5s kill grace. Metadata and initial plan parity are checked before Hep optimization. Unmodified CoreRules instances are reflected from the frozen list; actual stock builder config is read, not changed. Rule attempts and production before/after-registration events are saved separately.

After runtime, the official Maven binary was downloaded solely to verify runtime jar byte identity:

```sh
curl -fL --retry 2 https://repo.maven.apache.org/maven2/org/apache/calcite/calcite-core/1.42.0/calcite-core-1.42.0.jar -o vkr-research/work/experiments/010/calcite-core-1.42.0-official.jar
```

Post-run checks: programs/input hashes, docker inspect absence for both compile/run containers, original source git clean. They are artifact validation, not additional planner/SQL executions. Runtime .class files and raw records remain as experiment artifacts; no running service or DB was created.
