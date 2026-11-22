# Static rewrite dispatch review

Pinned source `7924e9dbd3fd9c8572492f7208144d6aec8e822d`; read 2026-11-22. No execution in this review.

`Analyzer.java:96–112` applies named rules first using short-circuit OR, then property-based rewrites only if that call returned false. After each successful iteration it formats, reparses, validates and reconstructs the plan, named results and properties. Initial results therefore are not a step-by-step trace of every transformation that produces the final SQL.

`SqlRewrite.java:33–95` property path has a separate UNION-to-UNION-ALL branch, followed by SELECT guards rejecting fetch/offset/order/window/having and restricted FROM forms. It can remove DISTINCT or pure GROUP BY, remove an outer JOIN or turn it into INNER.

`SqlRewrite.java:98–174` named path unwraps SqlOrderBy and has different guards. Redundant-distinct handling traverses Project/Sort. Do not transfer property-path ordering rejection to all rewrite paths.

For evaluation, record each dispatched rule, revision of its target plan and before/after SQL. Existing revalidation is a positive guard, but does not itself prove semantic equivalence. Proposed trace is research instrumentation, not an implemented feature.
