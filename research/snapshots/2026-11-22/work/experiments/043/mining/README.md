# 043: fix → AST motif, bounded executable extraction

```sh
/nix/store/vx6v2gs8a35vwcp86syxrr4sqp2wx523-python3-3.13.15-env/bin/python vkr-research/work/experiments/043/mining/mine.py
```

Installed SQLGlot28.9.0 only; no package install, DB/ORM/compiler/test execution by this miner. Native control execution belongs to the separate sibling `controls-pg` track.

`source-capture.json` retains freshly fetched official issue SQL and accepted commit patches/parents. `inputs.json` records exact pair origin and source-unit type. SQLAlchemy psql prompts/trailing explanation comments were stripped, SQL bytes before semicolon retained. PostgREST expressions were taken directly from the changed SQL in the Haskell patch; no invented SELECT wrapper is called source. DuckDB has no SQL before/after edit: accepted implementation changes C++ JSON path production. Its literal issue query is parsed as one probe and the episode is UNREPRESENTABLE_AS_SQL_EDIT_PAIR.

`mine.py` mechanically parses pair units, records metadata-free AST signatures, ordinary text differences and structural paths, then detects a wrapper around an unchanged subtree. It separately compares a deliberately explicit normalization that drops Paren nodes. This is a tiny motif extractor, not anti-unification, general rule learning, repair or bug classification. Source behavior and manually supplied context are kept separate from extracted structure.

Results: both SQLAlchemy source statements are accepted by SQLGlot; source-reported PostgreSQL syntax rejection is a different fact, not locally rerun here. Raw AST preserves Paren wrapping a JSONB function at Bracket.this; Paren-dropping normalization erases that repair. The PostgREST quote_ident wrapper remains after normalization at the REGROLE cast consumer. Three patched role sites are one episode, only one exact expression pair is used. DuckDB engine fix yields no learned SQL transformation; quoting a user's dotted path would be fabricated ground truth.

Four controls were authored by a parallel researcher before seeing mined motifs. Actual local-shape search finds no two extracted patterns on their ASTs; C3 has no DuckDB SQL-edit motif to test. These are applicability probes, not semantic true-negative labels or independent held-out defects. The matcher keeps exact donor function/type consumer context; it does not learn missing semantic premises or assert universal safe edits. See independent control declarations and separate actual PG captures.

Ordinary exact upstream diff plus expert receiver/consumer/dialect checklist retains this evidence too. No human effort, mining precision/recall, generalized applicability or superiority was measured. Exact source syntax, parser representation, normalized signature and donor language/layer must remain distinct.
