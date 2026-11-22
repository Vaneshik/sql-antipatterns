# Native snapshot → dataset → consumer, cycle149

Actual native run, not a codec microbenchmark or human-benefit experiment. Eight authored rows include an exact duplicate, nulls in three columns, two partitions, three dates and a three-row dimension. An uncompressed immutable snapshot is rewritten as four Zstd Parquet files partitioned by region. Arrow checks schema and full row bag; DuckDB executes filtered projection, two aggregates, dimension join, null counts and duplicate/count checks.

The expected contract was written before consumer output. Original v0 and pre-output v1 are retained. A pre-output manual recount corrected N count(value)2→3. Attempt2 then exposed a second oracle arithmetic error: S count(value)3→4. That post-output correction is explicitly retained; final contract is **not wholly a blind pre-output oracle**. Six other expected checks and Arrow bag/schema passed before that correction. No method output is treated as independent expected truth. Final run passed all checks.

Runtime: Python3.13.15, DuckDB1.5.2, PyArrow23.0.0. Native docs read in148 describe newer versions; actual supported calls are evidenced by this run.

Nix expression:

```sh
nix shell --impure --expr 'let pkgs = import /nix/store/zbmb7gkhb0qzl2hckz8bqf4nf3kh682d-nixos-26.05.10718.5e2305d577ca/nixos {}; in pkgs.python3.withPackages (ps: [ ps.duckdb ps.pyarrow ])' --command python run.py
```

Run from this directory in a fresh copy with generated `dataset/` removed; script refuses overwrite. Exact local Nix store source is recorded, not guaranteed retained forever. No profile installation or container was used. Nix downloaded store dependencies/cache; they are left in the shared Nix store, no global garbage collection attempted.

`attempt1/` preserves Arrow-success/SQL-view-binding failure. `attempt2/` preserves the oracle-failure output. Current `dataset/`, `snapshot.parquet`, `results.json`, stdout/stderr preserve final execution. No DB server, persistent DuckDB file, background task or connection remains. Generated study artifacts deliberately retained for review; no production destination was written. No atomic publication, live ingestion, signed-zero/NaN contract, scale/performance or superiority claim. Tiny file sizes are controlled-task artifacts, not tuning recommendations.
