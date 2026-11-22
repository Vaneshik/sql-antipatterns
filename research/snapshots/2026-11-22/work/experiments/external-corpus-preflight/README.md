# Metadata-only external corpus split

Protocol was written before the manifest builder ran. Source: official WeTune
commit f99ee9ea0a1a4aa37d2a6f29f120fdaa92809bd4, issues TSV already downloaded
in the earlier scout. The builder reads SQL fields solely to hash exact bytes;
it never parses, prints, executes or analyzes heldout SQL.

Conservative exposure quarantine removes whole Discourse and GitLab apps,
including the inspected Discourse case3 and previously read running examples.
The fixed SHA256 seed ranks remaining apps: Solidus development, Redmine and
Diaspora heldout, Lobsters and Spree reserve. Cap12 yields only four selected
pairs: three heldout plus one development. No backfilling from reserve to
increase sample size. This is a tiny future feasibility lead, not a benchmark.

Inventory contains all50 IDs/apps/commitURLs/hash pairs and both schema variants
with existence flags. Base/opt choice remains unresolved; schemas are not read
or rewritten here. Commit-level grouping conservatively stands in for template
clustering; no AST template grouping or broad deduplication claim is made.
GitLab URLs exist in source and are retained in quarantined inventory. Initial
builder validation incorrectly assumed all URLs GitHub; corrected to accept
GitLab commit URLs without changing eligible apps or selection seed/protocol.

Run `python experiments/external-corpus-preflight/build_manifest.py` from work
for deterministic regeneration. Mainstate and experiments023 are unaffected.
No semantics/anti-pattern labels are assigned; no independent human labeling.
Upstream embedded app-license audit and future fixed parser/schema preflight
remain prerequisites. Do not inspect all heldout SQL to tune this selection.
