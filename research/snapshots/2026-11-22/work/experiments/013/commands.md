# Commands and lifecycle ledger

Pre-runtime:

```sh
python3 vkr-research/work/experiments/013/prepare.py
python3 vkr-research/work/experiments/013/prepare_harness.py
bash vkr-research/work/experiments/013/run.sh
```

Fixtures, initial harness/source config and paired timing protocol were hashed before execution. prepare.py copies stock pinned source and012experimental source, with no production edits. Native PG18.6 private data/socket directory, listen127.0.0.1 only. Disposable JDK container host networking reaches only scratch JDBC; no published ports. Probe verifies data_directory before fixtures; each transaction rolls back. All fixture setup SQL and deterministic generation are in corpus/013/fixtures.json. SQL timeout15s; case process90s/kill5s. No VACUUM, cache flushing, global tuning or parallel case JVMs.

First lifecycle:8ABS measured;2controls failed naive structural gate before any timing. Source/config/logs/raw failures/cleanup archived attempt1-control-gate. Fix only JOIN/DISTINCT token check; diff+control-rerun-freeze saved. Only2control ids in case-order-controls.txt.

```sh
bash vkr-research/work/experiments/013/run-controls.sh
```

First control rerun attempt failed during Docker setup due stale cidfile;0JVMs,0timings. Full logs/nativePGcleanup archived attempt2-stale-cid-setup. Archived stale container.id removed, same run-controls.sh executed again, both controls completed. Final outputs raw/; no ABS retiming. All240EXPLAIN JSON plans written incrementally to timings/; checkpoint captures/ before/during timing and final raw JSON after rollback.

Post-runtime profile permission-only operation:

```sh
docker run --rm --network none --entrypoint sh -v /home/vnshk/Documents/Codex/2026-11-22/new-chat/vkr-research/work/experiments/013/profiles:/profiles sql-antipatterns-demo:build -c 'chmod -R a+rX /profiles'
python3 vkr-research/work/experiments/013/score.py
```

finalize_cleanup.py verifies own cluster cleanup, socket refused111 and removed container by actual Docker stderr. Three lifecycle cleanup files retained. Raw hashes saved before scoring. Settings snapshot precedes sole SET LOCAL statement_timeout15s; known override explicit in protocol/report. Times are PostgreSQL executor, not Java/client wall time or Analyzer latency. Hardware context is a shared-host snapshot, not a controlled machine allocation.
