Actual commands (no run yet at creation):

1. `python experiments/022/prepare.py` freezes threefixturecorpus and separate copies.
2. `python experiments/022/make_probe.py` writes fixed JDBC capture/oracle harness.
3. Freeze source/harness/runfiles and helper before their execution.
4. `bash experiments/022/run.sh` creates native PG18.6 scratch on127.0.0.1 only, compiles offline in disposable cached JDKcontainer and executes one JVM percase; transaction rollback after each.
5. Finalize cleanup and inspect original git status.
6. Direct enum subset replay of actual request is separately frozen/executed and labelled hypothetical profile ablation; no additional database lifecycle.

No live service, published port, externaldatabase, production edit or postcaptureDDL.

Executed direct phase after direct-execution-freeze.json:

```sh
TASK_PY=/nix/store/vx6v2gs8a35vwcp86syxrr4sqp2wx523-python3-3.13.15-env/bin/python3
TASK_EXP=vkr-research/work/experiments/022
$TASK_PY -I -B "$TASK_EXP/actual_profile_parity.py" S0
$TASK_PY -I -B "$TASK_EXP/actual_profile_parity.py" S1
for task_case in S0 S1; do
  $TASK_PY -I -B "$TASK_EXP/replay_supports.py" --request "$TASK_EXP/requests/$task_case/request-000.json" --target "$TASK_EXP/requests/$task_case/target.json" --keys "$TASK_EXP/requests/$task_case/keys.json" --analysis-dir "$TASK_EXP/stock/src/main/resources/analysis" --source-hashes "$TASK_EXP/analysis-source-hashes.json" --budget-ms 10000 --out "$TASK_EXP/direct/$task_case"
done
python -B "$TASK_EXP/independent_check.py" "$TASK_EXP/checker-manifest.json" "$TASK_EXP/checker-input.json" --output "$TASK_EXP/support-checker-output.json"
```

Individual parity/direct stdout/stderr saved under parity-S0/S1 and direct-S0/S1. All capture summaries completed,checkerexit0; original shell grouping had combinedexit0. No rerun to manufacture separateexitfiles.
