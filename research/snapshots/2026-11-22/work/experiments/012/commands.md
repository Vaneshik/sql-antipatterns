# Commands and execution boundary

From workspace root, pre-runtime preparation:

```sh
python3 vkr-research/work/experiments/012/patch_prototype.py
bash vkr-research/work/experiments/012/run.sh
```

`run.sh` records native PG18.6 lifecycle stdout/stderr, exact disposable Docker compile/JVM commands, driver and offline Maven classpath, loopback-only JDBC URL, per-case45s/kill5s and SQL15s timeouts. The scratch data_directory is checked before any fixture. Input corpus is read-only; no user DB/services or published ports. Core011 cases unchanged; D09–D11 authored before Analyzer. One runtime lifecycle,11 case JVMs. No baseline011 rerun.

Post-runtime artifact-only access adjustment (Files.createTempFile created root-owned mode600 files):

```sh
docker run --rm --network none --entrypoint sh -v /home/vnshk/Documents/Codex/2026-11-22/new-chat/vkr-research/work/experiments/012/profiles:/profiles sql-antipatterns-demo:build -c 'chmod -R a+rX /profiles'
python3 vkr-research/work/experiments/012/score.py
python3 vkr-research/work/experiments/012/check_causal.py
```

Raw capture hashes were saved before scoring. Cleanup augmented by socket connect_ex and Docker inspect; stderr retained. Source SHA comparison covered all16 main files and untouched worker, original git status saved. No SQL experiments beyond declared11 cases; source guard/catalog scope not expanded after outcomes.
