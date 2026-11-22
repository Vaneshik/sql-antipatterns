#014 source reachability before runtime

Pinned original7924e9dbd3fd9c8572492f7208144d6aec8e822d read, no execution during review.

|Actual route|Read producer/consumer|Bounded consequence, not runtime result|
|---|---|---|
|Named group-filter|Analyzer.inspect Filter->Aggregate, deterministicScalar;SqlRewrite.apply group-filter/groupPredicate|groupkey-only deterministic CASE/division can move HAVING->WHERE even if worker returns UNSUPPORTED aggregate/scalar. E01/E02 target this route.|
|Named redundant-distinct|Analyzer.inspect unique aggregate input;SqlRewrite.apply matched aggregate after stripping Project/Sort|Retaining raw PK in projection can establish uniqueness independently of other partial scalar expressions. E03–E06 retain k plus division/addition. Expected reachability still pending actualrun.|
|Property distinct|PropertyAnalysis.expression/export;symbolic.validate_fragment and eval_expr ABS|ABS/comparison supported over unbounded Z3Int with no int4overflow/error state; E07/E08 reuse negative sign domain, include/exclude minint. PROVED would not alone certify errors.|
|Property join_remove|SqlRewrite.applyProperties top-level shape/provedjoin;worker ABS/comparison|Unused LEFT JOIN with immediate right unique fk and ABS ON predicate could be removable in value model; PG may already remove it, E09 ambiguity frozen. E10 safe counterpart.|

Worker symbolic.py113–150 allows booleans/comparisons/ABS/UPPER/identityCAST; CASE/division/PLUS outside scalar fragment. validate_fragment also rejects aggregates with aggcalls. Thus worker UNSUPPORTED does not imply named-path rejection. symbolic.py258 models ABS as If(value>=0,value,-value), retaining null flag, without finite-width errors. PropertyAnalysis.expression only checks determinism; Analyzer.deterministicScalar also excludes subquery/window, no separate totality predicate. These facts do not establish an unsafe product rewrite without actual SQL/PG evidence.

Read tests OptimizationTest movesKeyPredicateBelowAggregateButKeepsAggregatePredicateAboveIt and keepsVolatileHavingAboveAggregate, plus mixed HAVING cases: existence/source expectations only, not test execution. This cycle does not run repository tests.

Frozen10cases exclude post-freeze LIMIT candidate. That is a separately queued source-grounded hypothesis: named apply unwraps SqlOrderBy/stripsSort whereas applyProperties rejects fetch/offset. Actual error/cardinality effect not tested014.
