# Independent subset-status checker

`check.py` reads captured statuses only. It does not import the replay driver,
invoke Z3, execute SQL, or verify formula construction. Its trust boundary is
that the captured statuses genuinely describe the frozen obligations and
separate nonvacuity checks.

Run `python check.py manifest.json capture.json --output checked.json`.
Exit codes: 0 complete and consistent (expected checks, if present, match),
1 contradiction or expected mismatch, 2 incomplete/unresolved. Malformed input
raises an error. Missing subsets cannot become implicit successes.

Manifest example (the obligation universe must come from the frozen contract,
not from whichever obligation the driver happened to produce):

```json
{"cases":[{"case_id":"S0","facts":["Uk"],"obligations":["0"],
"expected_minimal_supports":[["Uk"]]},
{"case_id":"S1","facts":["Ua","Ub"],"obligations":["0"],
"expected_minimal_supports":[["Ua"],["Ub"]]}]}
```

Canonical capture example, deliberately incomplete:

```json
{"cases":{"S0":[{"facts":[],"nonvacuity":"SAT",
"obligations":{"0":"SAT"}},
{"facts":["Uk"],"nonvacuity":"SAT","obligations":{"0":"UNSAT"}}]}}
```

Also accepts `cases: {caseId: driverSummary}` from `022-support-lab`.
Each driver subset supplies `selected`, `generationStatus`, `obligationCount`
and `obligations: [{index,status}]`. Supply separate nonvacuity as
`subset.nonvacuity` (a status string or `{status:...}`), or
`driverSummary.nonvacuity.bySubset[subset.id]`. A single summary-wide status
is not applied to all subsets; absent per-subset evidence remains UNKNOWN.
Driver indices map to string manifest IDs. Upstream sufficiency/minimality
labels and expected labels never participate in computation.

A subset is sufficient only with separately recorded nonvacuity SAT and ALL
declared collision obligations UNSAT. It is determinately insufficient with
nonvacuity SAT and at least one SAT collision. Other statuses stay unresolved;
nonvacuity UNSAT is invalid, never a vacuous success. The sufficient frontier
omits sets containing a known smaller sufficient set. A frontier member is
certified inclusion-minimal only if EVERY proper subset is determinately
insufficient. Unknown/missing proper subsets are recorded as minimality
blockers. Full declared-universe completeness requires every subset resolved.
These are inclusion-minimal sets, not minimum-cardinality sets or globally
weakest SQL premises. Empty obligation lists are rejected.

Expected S0/S1 antichains are checked only after all results are computed.
Changing or deleting expected labels cannot change computed supports. The
checker cannot establish catalog provenance, parity, SMT correctness, SQL
semantics, or nonvacuity by itself. Run `python test_check.py` for synthetic
postprocessing checks; these never run a solver/database.
