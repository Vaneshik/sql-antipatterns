Standalone typed frontend prototype. Run from work:

    bash experiments/035/array/run.sh

Uses the cached `sql-antipatterns-demo:build` image with network disabled, JDK21.0.12.1, cached Calcite1.42.0 jars, and read-only034 stock classes. No Maven/network, DB, Python worker, solver, production changes, SQL rewrite or type override. Output is `output.json`; compiler/runtime stderr is retained.

Frontend config matches034/stock Analyzer: quoted/unquoted casing, case sensitivity, stock DemoSchema, TIMESTAMP precision6 and aggregateUnique(true)/simplify(false). It invokes only parse/validate/typedRel conversion, then traverses actual Java `Uncollect` and its input `Project`/`RexCall` objects. Counts/types/nullability/array-constructor operand lengths come from objects, never parsed plan strings. Unknown/nonconstructor lengths stay UNKNOWN. This narrow visitor assumes scalar one-dimensional literal constructors for its two demonstrations; complex shapes need a separate applicability check before broader use.

External PG example lengths2/3 yields one advisory; the sole authored equal-length2/2 control yields none. The backend zip/padding interpretation is explicitly supplied by PostgreSQL documentation, not proven by Calcite class identity. PostgreSQL033 already observed `(NULL,baz)`; Calcite frontend reports both output fields NOT NULL here. This discrepancy is recorded without overriding types or alleging a general Calcite runtime bug. Business intent remains UNKNOWN.

Plain SQL AST constructor counting plus native PostgreSQL UNNEST checklist reaches the same advisory/control decision on identical facts. The implemented local gain is typed extraction and explicit provenance, not extra decision power, global novelty, human utility, or semantic proof. No claims about arbitrary arrays, NULL grids, DBMS portability, performance or rewrite safety follow.
