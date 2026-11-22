# Native LangGraph process-crash experiment185

AUTHORED finite workflow, no provider/model calls. Scheduling, thread checkpoints and resume are native LangGraph. `run.py` only launches/captures separate Python processes.

Before workflow outputs: `contract-before-output.json` fixed inputs, expected artifact, one-publication policy, crash point and restart budget. Both cases use task_id report185/v1; separate case directories/checkpoints/effects DBs isolate them. Source and policy unchanged between cases.

`workflow.py`: input → analysis(sum2,3,5) → publish report-v1. Fake publication commits a separate SQLite ledger transaction and writes a local versioned artifact. In crash case os._exit(17) runs after effect and before returning node result. A one-shot fault marker is fault injection state, not checkpoint/recovery implementation.

`run.py`: control start; crash start; inspect in new process; resume in another new process with graph.invoke(None,same thread), sync durability. Exactly one restart of crashed execution. No retry repair/idempotency key was added. There is no own workflow scheduler.

Observed: control native complete/effect count1. After hard crash checkpoint next=publish, effect count1. Resume native complete/effect count2. Artifact bytes represent the same v1 payload. Ledger records two observable publications: artifact identity alone hides duplication. Analysis/input events each occur once; publish attempt occurs twice in crash case.

Commands/setup are in requirements.in, process-results.json and setup.log. Dependencies were resolved with uv isolated/no-project and local UV_CACHE_DIR; actual versions in versions.json. Runtime command uses --offline with exact top-level versions; captured stdout/stderr and per-process elapsed costs are preserved.

To repeat without overwriting evidence, copy sources+fixed contract to a NEW directory with fresh case directories/cache configuration. Do not rerun over the retained case DBs. No active services or child processes remain. Local SQLite/checkpoint files and dependency cache retained.

Result is a bounded demonstration of checkpoint/effect atomicity gap under the supplied policy, not LangGraph bug, unconditional exactly-once claim, distributed/power-failure test, LLM truth check, human benefit, or benchmark. Whole native expert may add idempotency/reconciliation; this experiment does not compare such a repair.
