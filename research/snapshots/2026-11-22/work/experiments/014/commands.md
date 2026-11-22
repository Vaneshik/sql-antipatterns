#014 execution ledger

From workspace root:

```sh
python3 vkr-research/work/experiments/014/prepare.py
python3 vkr-research/work/experiments/014/prepare_harness.py
bash vkr-research/work/experiments/014/run.sh
python3 vkr-research/work/experiments/014/finalize_cleanup.py vkr-research/work/experiments/014
python3 vkr-research/work/experiments/014/score.py
```

Frozen10cases, one lifecycle/10sequentialJVMs. Stock pinned source copied without target; no012conditional or006validity patches. CachedJDK/Maven/Calcite1.42.0 image plus JDBC42.7.8, actual PostgreSQL18.6. Exact Docker/nativePG/JDBC commands inrun.sh; image versions inrun.stderr. No compile/setup failures or scope adjustments.

New temporary data/socket directory; PostgreSQL listen127.0.0.1 only, no publishedports. Hostnetwork disposable Java container solely for scratch loopbackJDBC. Data_directory verified before anyfixture. SQLtimeout15s,case60s/kill5s. Each setup transaction finallyrollback.

CorpusAnalyzerProbe neverconsults expected outcomes/labels. PlainEXPLAIN FORMATJSON VERBOSE and SELECT each ownsavepoint,rollback/release+SELECT1alive; allvariants independently attempted. Original errors cannotabort emitted/reference captures. ActualJDBCload/Analyzer saved separately; reference explicitlyauthored. Success-only bidirectionalEXCEPTALL has ownsavepoint. Everyphase raw SQL/result/error SQLSTATE and observedphase retained; captures checkpointaftereachvariant.

Rawmanifest frozenbefore score. Source/harness hashes matched executionfreeze. NativePGstop/status,removedscratch,closedport andabsentDocker verification preserved cleanup.json. No runtimecandidate beyondfrozen10;LIMITcandidate explicitlynotrun014.
