# Executed experiment006 commands and inputs

The runner was executed once from `/home/vnshk/Documents/Codex/2026-11-22/new-chat`:

```sh
bash -n vkr-research/work/experiments/006/run.sh
bash vkr-research/work/experiments/006/run.sh > vkr-research/work/experiments/006/run.stdout 2> vkr-research/work/experiments/006/run.stderr
```

Before execution, three separate `demo-copy` directories were copied from pinned original `sql-antipatterns-source/demo`; only `PostgresSchema.java` was changed per the saved unified diffs. `source-manifest.json` records all16 source hashes per arm and proves the single changed file. No original file was edited. The Java probe was copied from005, changing only experiment ID and adding `conkey` capture; driver42.7.8 was copied from005 with unchanged hash.

`run.sh` is the exact lifecycle/build/JDBC invocation. It starts one new PG18.6 scratch cluster and executes A, B, C sequentially in three new disposable containers. Each Java process checks the scratch data directory before setup, executes three fixtures in a transaction, and rolls back. Same scratch role name `vkr005` is retained from the established probe; it exists only inside this new cluster.

Build: cached image `sql-antipatterns-demo:build`, offline Maven compile, JDK21; Nix read-only Python/sqlglot/Z3 environment. JDBC jar is the official Maven dependency preserved from005; no dependency download was needed in006. Containers use host networking to reach only loopback PG, with no port publication. PG listen address and expected data_directory are recorded in each result.

Post-run checks: docker inspect on each saved container ID (absent), TCP connect_ex to the just-stopped loopback port (refused), `git --no-optional-locks -C sql-antipatterns-source status --short` (empty). They are recorded in cleanup.json and artifact-audit.json. These checks are not additional query executions. Preserved005 results are the unchanged baseline, not a fourth new runtime arm.
