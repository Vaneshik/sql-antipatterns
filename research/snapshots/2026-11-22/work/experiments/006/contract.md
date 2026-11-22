# Experimental contract, PostgreSQL18 only

Scope: PostgreSQL18 catalog semantics, ordinary base-table fixtures used by experiment005. No claim for older versions, partitions/inheritance, arbitrary collation/opclasses or concurrent DDL. Experimental source copies reject database major versions other than18.

For this experiment a base column has a universal NOT NULL assumption only if:

- pg_attribute.attnotnull is true;
- a pg_constraint row belongs to the exact relation via conrelid;
- contype is n and conkey equals the one column's attnum array;
- convalidated and conenforced are true.

One shared SQL predicate supplies the two consumers: Calcite row-type nullability and strict-key eligibility. Existing unique/index validity/readiness/immediacy/partial/expression/inheritance guards are retained. An ordinary nullable UNIQUE is still not a strict key. A failed NOT NULL eligibility test imports nullable=true and must not contribute an all-NOT-NULL strict key.

A-rowtype-only and B-key-only are deliberate incomplete ablations. C-both-consistent is the candidate contract. Their result must be measured, not inferred from source changes. Validated positive must retain key/nonnull metadata and safe DISTINCT removal; ordinary nullable and NOT VALID fixtures must preserve their result bag. For invalid metadata, bag equality alone is insufficient: the imported nullable flag and key list must also be conservative.

Primary sources: PostgreSQL18 pg_attribute (attnotnull possibly invalid), pg_constraint (contype/conrelid/conkey/convalidated/conenforced), ALTER TABLE ADD/VALIDATE constraint semantics:
- https://www.postgresql.org/docs/18/catalog-pg-attribute.html
- https://www.postgresql.org/docs/18/catalog-pg-constraint.html
- https://www.postgresql.org/docs/18/sql-altertable.html

Opened again in cycle006. Runtime conkey is captured by the probe. This is an isolated research contract, not a complete product patch or global soundness proof.
