# Static review: PostgreSQL integration test scope

Source: `7924e9dbd3fd9c8572492f7208144d6aec8e822d`, `demo/src/test/java/io/github/vaneshik/sqlantipatterns/PostgresIntegrationTest.java`; read 2026-11-22. Tests were not executed in this review.

- Lines 14–20: entire class requires `VKR_TEST_JDBC_URL`; existence is not evidence of execution.
- Lines 42–74: ten SQL cases compare bidirectional `EXCEPT ALL` and output column count/labels. This is meaningful bag comparison on one fixed dataset, not general equivalence proof.
- The ORDER BY/LIMIT/OFFSET case compares the resulting bag, not the sequence of rows. LIMIT may expose changes in selected rows; preserving output order itself needs an ordered result comparator and deterministic tie assumptions.
- Lines 76–92: four negative metadata fixtures cover nullable UNIQUE, partial unique index, deferred uniqueness, and inheritance. They check absence of optimized changes and FOUND diagnostics.
- Lines 94–113: quoted-name/dropped-column fixture asserts rows arrive as 1 then 2 without ORDER BY. That expectation is stronger than the query promises; a robust correctness test should compare a bag or add explicit ordering to both queries.
- Lines 115–133: search_path test checks loading only referenced tables, while nested join case checks that outer rewrite is refused. These are specific guards, not exhaustive name-resolution/scope coverage.
- Lines 135–144: declared decimal/timestamp precision checked in analysis tree; does not compare rewritten JDBC types or all output values.

Inputs to RQ-003: distinguish bag, sequence, label, type, error and volatility obligations; record tests as present/unexecuted until their actual isolated run is captured. No production change proposed automatically.

## Primary documentation checked

PostgreSQL18 [Sorting Rows](https://www.postgresql.org/docs/18/queries-order.html), section7.5, and [LIMIT/OFFSET](https://www.postgresql.org/docs/18/queries-limit.html), section7.6, opened2026-11-22. Without explicit sorting, result order is unspecified. Deterministic pagination requires ordering that uniquely orders rows. Thus an unordered fixture should not assert an incidental sequence; a bag comparison alone does not test a promised output sequence.
