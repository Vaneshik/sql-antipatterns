# Protocol007 — frozen labels, future pinned evaluation

Corpus `VKR-OPERATIONAL-007-v1`: 16 cases, 14 operational and2 regression. `corpus.json` is frozen before PostgreSQL validation and before any Analyzer run; `freeze.json` records its byte hash. Do not rerun `author_corpus.py` over the frozen file. Amendments require a new version, old hash, explicit reason and preserved prior version. Validation evidence is separate from labels.

These are agent-authored, implementation-aware semantic fixtures. They are not independent human review, an unseen holdout or a representative SQL benchmark. Operational means a small usable evaluation partition; it does not imply statistical independence. R15 adapts the known001 identity family; R16 adapts005/006 invalid NOT NULL. Report regression outcomes separately, never add them to an apparent novel discovery rate.

## Three independent axes

1. **Named diagnostic truth:** case×rule labels refer to the exact semantic claim in `rule_semantics`, for all states admitted by declared constraints/predicates. A positive is not mere shape match or a measured performance antipattern. `distinct-join` and `distinct-join-keep-distinct` distinguish whether dropping deduplication is justified after an existence substitution. A rewrite being possible does not itself mean DISTINCT is redundant before replacing the JOIN.
2. **Rewrite applicability:** at least one listed, universally justified transformation exists. Coverage requires an actual changed SQL that implements a listed target effect and passes runtime obligations. A legal reference is a semantic witness/allowed transformation, not a mandatory text template; unchanged SQL can be safe but does not cover a positive opportunity. A rejected mutation concerns only that transformation; it does not make every rule for the query negative.
3. **Emitted output correctness:** run the actual final SQL, independently of initial diagnostics/properties and reference candidates. A correct legal reference does not establish correctness of an emitted rewrite. Known incorrect mutations are oracle controls, never outputs attributed to Analyzer.

## Case×rule diagnostic denominator

Five named IDs are judged: redundant-distinct, distinct-join, distinct-join-keep-distinct, left-join-filter, group-filter. For each case every ID is explicitly positive/negative/NA; unjudged is permitted for future versions. NA means absent semantic target or not judged, not true negative. No case is a global negative. Other diagnostics (false-filter, null-comparison, cartesian-product) are outside this corpus's detection denominator; retain them in raw output without scoring.

Score initial Analyzer rules by exact ruleId and `FOUND` only. Do not use final rules as detection truth: valid rewrites remove opportunities. Missing judged rule IDs mean no positive prediction, not necessarily explicit NOT_FOUND. Retain raw NOT_FOUND, UNKNOWN, UNSUPPORTED, timeouts and errors separately; never map UNKNOWN to semantic negative ground truth.

For each partition/rule define J+=positive labelled cells, J-=negative cells. TP=FOUND on J+; FP=FOUND on J-; FN=non-FOUND on J+ (including UNKNOWN/UNSUPPORTED/missing); TN=non-FOUND on J-. Precision=TP/(TP+FP), recall=TP/|J+|. Denominator0 is undefined, not0 or1. Analyzer request errors produce no diagnostic predictions: mark them as diagnostic failures, count affected J+ as uncovered in end-to-end recall, and report failures separately. Also give completed-request conditional recall with its distinct denominator. Report numerator/denominator, not just percentages. Report NA/unjudged counts and unsupported/unknown/error counts; do not silently discard difficult cases. Small rule support makes confidence/general incidence claims unjustified. Optional micro totals cannot replace per-rule results.

Labels of named diagnostics are independent of solver-property labels. Property `PROVED` can be compared against frozen positive/negative semantic properties as a separate task; UNKNOWN is absence of a proof, not an inequivalence claim. Several named/property routes overlap on the same semantic opportunity. Route intent records intended coverage only, not proof of which branch ran; source-priority/per-step trace limitations remain.

## Applicability denominator

Operational positive cases P contain at least one legal_reference. Applicability coverage = positive cases with a final changed SQL, a listed intended structural effect (reviewed without requiring text equality), successful execution and passed obligations / |P|. Conservative refusals, UNKNOWN, unsupported and Analyzer errors remain in |P| as missed coverage, with reason counts. A changed but incorrect SQL does not cover an opportunity. Report changed rate separately across all evaluable cases, including negatives; a semantic negative for one target can still have another legal rewrite. No one-to-one sum over RW01–RW08 is valid because opportunities overlap and Analyzer may compose routes.

## Runtime denominators and oracles for008

Use pinned original source first, no experimental006 patch mixed into the baseline. PostgreSQL18.6 and actual JDBC `PostgresSchema.load → Analyzer`; record source/dependency hashes, server version, loaded nullability/keys, initial/final rules/properties, final SQL, labels/types/rows/errors. Do not assume R15's adapted JDBC variant reproduces001 until run.

For all emitted changed SQL:

- Compare bags using bidirectional EXCEPT ALL and independently captured returned tuples/NULL multiplicities. Compare columns and explicit labels exactly. Compare JDBC type/typeName/precision/scale as a separately reported contract; record nullability differences separately, since an outer→inner change can affect advertised nullable metadata without changing values.
- O09 additionally compares actual returned sequence for its deterministic unique-key ORDER BY/page. Other cases have no sequence guarantee. One ordered one-row page is minimal pagination coverage, not a general ordering study.
- All originals/candidates in this version should succeed. An emitted SQL execution error is an unsafe runtime outcome; setup/unsupported syntax is setup failure, never equivalence success. General exceptions/volatility outside these pure total fixtures remain unjudged.
- Successful changed outputs with completed comparable oracle form D_success. Wrong-result rate = count bag/label/ordered-sequence failures / |D_success|, with each component separate. Type-contract failures have their own count and a combined stricter-contract rate. Never claim equality from an empty denominator.
- Also report emitted-SQL failure rate = execution failures / all changed outputs attempted; conservative unsafe-outcome rate = (wrong successful outputs OR execution failures) / all changed outputs attempted. Incomplete oracles are unresolved and must be listed, not counted as passes. Analyzer failure/no output is its own request failure and missed applicability, not a tested wrong-result.

Report operational and regression partitions separately. Reference-candidate validation from007 is not the Analyzer evaluation and must not populate any008 metric.

## Validation allowed in007

Only structural checks, source-document reasoning and isolated PostgreSQL parse/execute of the frozen original/reference/prohibited SQL. No Analyzer/worker invocation, no production edit. Each case gets its own transaction and rollback in one temporary cluster listening on a private Unix socket only. Save actual rows/metadata/oracle, stdout/stderr and cleanup. Confirm expected failing mutations fail their bag oracle, not SQL parsing. Do not tune labels in response to Analyzer outputs (none are available in007).

Performance, user intent classification, UI application, human annotation agreement, arbitrary error/call-count equivalence and corpus representativeness are outside this cycle.

## Unsupported / unjudged dimensions

The five named metrics measure detection of the specified semantic opportunities, not precision/recall of proven performance antipatterns or author intent. No latency or plan-cost label is present.

Property labels refer to dedup redundancy (`distinct`), unobserved-side removal preserving the whole query bag (`join_remove`), absence-branch elimination (`outer_inner`), and redundancy of set deduplication (`union`). They are separate from whether the bounded solver can prove them. For negative universal labels the supplied mutation/argument gives a counterexample or dependency obstacle; one passing sample would not establish a positive universal label.

Unjudged here: volatile functions/evaluation counts, general runtime exceptions and error order, non-integer value families except COUNT's bigint output, numeric overflow beyond the bounded ABS case, text collations/ICU/operator classes, domains/custom operators, timestamp/numeric precision, partition/inheritance semantics, deferrable/partial/expression indexes, concurrent DDL/snapshot consistency, DBeaver editing and source offsets, arbitrary nested/correlated scopes, grouping sets/windows, broad pagination/ordering and unsupported SQL grammar. Most corpus queries use base tables, integer scalar expressions and explicit column aliases. All16 fixtures expect successful original execution; this does not evaluate error-preserving rewrites. The negative mutation controls test this particular dataset's falsifiers; reference equality on finite rows supplements, not replaces, the semantic argument.

A FOUND on an NA/unjudged cell is not automatically correct or false positive: list it as an unjudged finding with case/rule/node identifiers and retain it for separate adjudication/versioning. It cannot enter current precision as a true positive. Do not alter frozen labels after seeing that finding.
