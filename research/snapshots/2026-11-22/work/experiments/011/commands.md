# Executed011

Agent-authored8-case SQL/DDL/data/semantic labels/reference and mutation expectations were written and frozen before Analyzer. Corpus hash27b08e077b2304b4dd9e90a7aedc75d7a4641dd92d7dd8e96cd3cfef406534ec. Original16 main source/resource files were copied and compared; no production or006patch changes.

```sh
bash -n vkr-research/work/experiments/011/run.sh
bash vkr-research/work/experiments/011/run.sh
```

run.sh reuses008 isolation: fresh PG18.6 cluster listening only127.0.0.1/private socket, new disposable JDK21 container, actual JDBC42.7.8 PostgresSchema loader and Analyzer,8 JVMs with45s+5s kill timeout and SQL15s. Corpus mounted read-only; each case has independent transaction/rollback and immediate raw JSON/stderr/exit. Data-directory guard precedes fixture writes. No user DB/service used.

The raw probe reads only SQL/setup/table descriptors and authored mutant SQL, not expected bags/semantic labels. Besides actual Analyzer output it executes the separately identified authored dedup-removed reference/mutation. These are not attributed to Analyzer. Catalog CHECK evidence is captured by probe but not added to the product loader/profile.

After all raw capture was hashed, frozen labels were scored:

```sh
python3 vkr-research/work/experiments/011/score.py > vkr-research/work/experiments/011/score.stdout
```

No labels/queries/data were changed. Cleanup verification used pg_ctl stopped status, absence of scratch directory, refused socket connect_ex, removed container and original git/source hashes. These checks are not second runtime executions. No new Calcite comparison or corrective profile change was run in011.
