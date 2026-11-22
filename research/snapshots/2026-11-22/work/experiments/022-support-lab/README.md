# Offline support replay helper

`replay_supports.py` is isolated tooling for cycle022's owner. It has not been run with an actual solver or captured request. Freeze/coordinate with the main022 owner before execution. It does not modify the project, connect to PostgreSQL, execute SQL, or apply a rewrite.

Input files:

- `--request`: exact captured initial worker request, including `sql`, `schema`, `analysis`. Capture before the named redundant-distinct rewrite; a later request may have no target.
- `--target`: exact JSON object returned by the pinned worker's `discover`, including `kind`, `node`, `scope`, `relative_path`. Require `distinct`.
- `--keys`: `{"table":"t","keys":[{"id":"Ua","positions":[0]},{"id":"Ub","positions":[1]}]}`. One key also supported. Descriptors must exactly cover the imported semantic key universe. Positions are sorted, unique compact field positions; IDs must be distinct. Physical index witness provenance belongs in a separate owner manifest; it does not create additional semantic facts.
- `--analysis-dir`: directory with pinned `symbolic.py`, `symbolic_mux.py`, `worker.py`, `bridge.py`.
- `--source-hashes`: JSON mapping those four filenames to SHA256. All required and checked before import.
- `--budget-ms`: positive total budget per subset including generation and SMT output; process/import startup is outside this per-subset budget. Overall orchestration/process time must be measured separately if needed.
- `--out`: new directory that must not exist.

The driver admits one base scan and scan/project/filter/aggregate nodes only. The entire nullability frame remains unchanged, including nullable S0 keys and fixed NOT NULL S1 keys. Physical duplicate key arrays are removed within their original profile category. Descriptor `category` may be `strict` or `nullable_unique`; when omitted it is inferred only if the original key occurs in exactly one category. A key present in both categories requires an explicit original category selection. S0 retains strict=[] and nullable_unique=[[0]] for selected U_k; S1 retains strict key categories. Every subset gets a deep copy. It checks every generated obligation, records SAT/UNSAT/UNKNOWN/TIMEOUT and writes SMT2 before each check and a model file for SAT results. Remaining obligations after budget exhaustion are recorded TIMEOUT; they are not silently dropped. Formula generation errors and an empty obligation list never establish sufficiency.

Output `summary.json` includes input/source hashes, descriptor universe, per-subset generation status and obligation records. Each subset also has its regenerated `request.json`, each generated obligation's SMT2, and `result.json`. Summary minimality is **conditional on the frozen encoding and hard nullability frame**, with UNKNOWN/TIMEOUT proper subsets producing unresolved minimality. It is not a database-validity certificate or global minimum. The helper has no expected-label assertions.

**Narrow nonvacuity integration:** `distinct_partition` explicitly reconstructs enumeration DISTINCT row alternatives using the pinned `Symbolic.build` and `consistency`, matching the original prefix/path/observed columns/provenance construction. For each alternative it saves and solves source-validity plus consistency with collision predicates omitted. It separately saves/checks XOR of reconstructed full formula and original obligation for parity. This is a narrowly copied construction, not an independent proof of the partition's semantic correctness; owner review remains required. It does not separate individual A axioms from consistency, because whole uniqueness bundles are ablated by request regeneration.

A subset is sufficient only when all parity checks are UNSAT, all source checks genuinely SAT, and all collision obligations UNSAT. Any unresolved parity/source check leaves support UNPROVED even if collision formulas are UNSAT. This conservatively rejects unreachable branch alternatives. SAT models are symbolic encoding models, never actual PostgreSQL witnesses. Every source/parity/check shares the same total subset budget and is included in elapsed cost. No checks have been executed by the author before freeze.

Descriptors are sorted by fact ID before cardinality/lexicographic subset enumeration. No expected-result labels are used by the driver.

The optional `result.json` files are written before final summary minimality calculation; `summary.json` is authoritative for minimality. Runtime dependencies are the pinned modules' existing Python requirements, including Z3. No solver dependency is added by this directory. Per-subset genuine nonvacuity statuses are available to the independent checker; missing/unresolved source checks must not count as SAT. Aggregate source status uses SAT/UNSAT/UNKNOWN/TIMEOUT/ERROR/UNSUPPORTED, with all per-branch statuses preserved.
