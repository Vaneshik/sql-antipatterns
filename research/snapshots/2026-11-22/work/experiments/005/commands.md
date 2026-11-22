# Executed preparation and run

Run date:2026-11-22 local time. Exact Java setup, catalog queries, original/candidate queries, oracle and EXPLAIN are in `NotNullValidationProbe.java`. Process/cluster lifecycle is in the executed `run.sh`.

```sh
mkdir -p vkr-research/work/experiments/005/dependencies
cp -a sql-antipatterns-source/demo vkr-research/work/experiments/005/demo-copy
curl --fail --location --silent --show-error \
  https://repo.maven.apache.org/maven2/org/postgresql/postgresql/42.7.8/postgresql-42.7.8.jar \
  -o vkr-research/work/experiments/005/dependencies/postgresql-42.7.8.jar
sha256sum vkr-research/work/experiments/005/dependencies/postgresql-42.7.8.jar
bash vkr-research/work/experiments/005/run.sh \
  > vkr-research/work/experiments/005/runner.stdout \
  2> vkr-research/work/experiments/005/runner.stderr
```

A fresh isolated cluster was initialized under `/tmp/vkr005-pg.DvYpis`, listening only on127.0.0.1:36789 and its private Unix socket. A new disposable Docker container used host networking solely to reach that loopback PostgreSQL endpoint; there was no Docker port publication. The probe checked the server's data_directory against the generated scratch path before creating any fixtures.

The tables were created and analyzed inside one transaction; rollback is recorded in result.json. The cluster was stopped and its directory removed by the EXIT trap. Cleanup then independently checked container removal and closed port; cleanup.json records those results. No user database or running application was used.

Files are retained as an immutable record of this run. Reproduction should use a new experiment/run directory; the saved container.id already exists, so blindly rerunning this exact directory is intentionally not the documented reproduction procedure. No second runtime execution was performed for audit checks.
