# EXP022 stage0 contract

Actual JDBC imports S0 via preserved012conditional loader/exporter, S1/N1 via stock analytical logic plus capture-only hook. These are separate arms; no006/016/017 changes. Main source untouched. PostgreSQL18.6 scratch only, loopback, per-case rollback. No postcapture DDL, live certificate reuse or UI.

S1 keeps int4/validated NOT NULL and source/typed plan fixed. Its four physical unique indexes represent two incomparable semantic facts Ua/Ub. Actual evidence queried per index key attnum; eligibility is not a one-column-table restriction. Semantic IDs exclude physicalOID. Duplicate stock entries removed as a whole fact bundle in hypothetical subset copies; metadata nullability stays unchanged.

S0 is intentional singleton disconfirmation: fixed query-local sign predicate is background, not selectable catalog evidence. No globalNN support asserted. N1 independently executes duplicate counterexample.

Before solver, capture full actual request, metadata/catalog object rows and source hashes. Freeze helper after review and before ANY replay. Fresh-term exhaustive subsets: separate SAT nonvacuity B+A, then all collision formulas UNSAT. B includes valid row/query/type/same-row consistency; collision consists of equal observed outputs and different provenance. All-enabled full formula must match original obligations. UNKNOWN/unsupported/error cannot prove minimality. Frozen-plan-only scope is explicit: no transport to any changed catalog or regenerated Calcite plan. Independent regeneration does not prove correctness of B/A/C partition. Save SMT2/status/models. Actual JDBC observations are separate from hypothetical counterfactual profile replays.

Expected S1 supports {{Ua},{Ub}}, S0 {{U}} only; physical alternatives beneath facts are not semantic alternatives. Enumerating supports is WeTune/MARCO prior art. Two-level mapping candidate, novelty and usefulness unresolved. No cache API/framework, no performance superiority.
