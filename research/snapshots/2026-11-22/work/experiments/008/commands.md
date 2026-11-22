# Cycle008 execution

Original pinned demo was copied once to experiments/008/demo-copy. source-manifest.json records16 identical source/resource hashes against commit7924e9dbd3fd9c8572492f7208144d6aec8e822d; no006 experimental loader changes. The saved JDBC42.7.8 jar was reused unchanged.

Executed from /home/vnshk/Documents/Codex/2026-11-22/new-chat:

```sh
bash -n vkr-research/work/experiments/008/run.sh
bash vkr-research/work/experiments/008/run.sh
```

run.sh is the exact cluster/container/build lifecycle. One fresh loopback-only PG18.6 cluster, one disposable JDK21 build container,16 separate JVM case processes. Per-case45s timeout with5s kill grace; SQL statements15s timeout. Every case saves raw JSON/stderr/exit immediately and uses transaction rollback. An error/timeout does not stop subsequent cases. Corpus is mounted read-only. Data-directory guard precedes fixture setup.

CorpusAnalyzerProbe.java reads only corpus case ID/query/setup/table descriptors, not expected rows, diagnostic labels or reference candidates. It captures original result, actual PostgresSchema metadata, full Analyzer initial/final state, emitted result and separate bag oracle. All raw files were hashed in raw-capture-manifest.json before scoring.

After capture completed, actual final SQL was manually inspected into structural-review.json; then frozen labels were compared:

```sh
python3 vkr-research/work/experiments/008/score.py > vkr-research/work/experiments/008/score.stdout
```

score.py verifies corpus/protocol/raw hashes and computes metrics without invoking Analyzer. Cleanup checks used docker inspect on the saved container ID, loopback socket connect_ex on the stopped port, source-file hashes and original git status. Those are artifact checks, not additional experiment executions.

run exit0 means lifecycle completed. Regression R15/R16 have actual wrong-result outputs; this is not an overall correctness pass.
