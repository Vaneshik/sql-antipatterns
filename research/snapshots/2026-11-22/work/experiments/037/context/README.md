Run from work:

    python experiments/037/context/run.py

Uses cached native PostgreSQL18.6 binaries, a unique private `/tmp/vkr037-context-*` cluster/socket, TCP disabled. All argv, SQL, stdout/stderr, source excerpt/hash, settings, rollback/recovery and cleanup are retained. No analyzer/solver/container needed.

One CODDTest Listing4 fixture: t0=0, t1=1. The LEFT JOIN observation is `(NULL,true)`; observing t1 alone is `(1,false)`. Source O returns `(0,NULL)`. Exact source F has integer CASE in WHERE and actually errors42804 on PostgreSQL. The explicitly authored boolean CASE replay returns the same bag as O, while the authored incorrect isolated FALSE propagation loses one row. EXCEPT ALL counts are0/0/1 for this snapshot only.

This demonstrates context-preserving observation, with no general rewrite claim. The ordinary manual subexpression+same-JOIN baseline produces the same correct observation; no incremental localization or human utility established. Cluster stopped, status reports no running server, unique scratch directory removed; see cleanup.json.
