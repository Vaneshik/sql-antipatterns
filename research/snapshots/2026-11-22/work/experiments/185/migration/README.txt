Controlled authored research-artifact migration, cycle 185.

source-v1/ contains immutable original codebook, eight per-rater answers and analysis SQL.
declared/ contains meanings, mappings, expected outputs and hashes fixed before transforms.
version-v2/ is a complete derived version under the declared category union; originals are retained.
version-v3-pending/ is NOT a complete publishable dataset: cause-based split requires new facts.
native.sqlite retains actual imported and derived SQL tables.
run_native.py is a one-off native data-operation script, not a migration framework.
verify.py compares stored outputs to the independent predeclared expected JSON and hashes.
Exact executed commands, versions and stdout/stderr are in logs/.
The script intentionally does not overwrite an existing native.sqlite on rerun.
For a separate rerun, copy the source/declarations/scripts to a fresh experiment directory.
No human participant, external data, provider/API call, network service, installed package,
performance comparison or general semantic proof is involved.
