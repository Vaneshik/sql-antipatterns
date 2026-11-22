from pathlib import Path
import json,hashlib,datetime
w=Path(__file__).resolve().parents[2]
now=datetime.datetime.now(datetime.timezone.utc).isoformat()
def put(p,d):
 (w/p).parent.mkdir(parents=True,exist_ok=True)
 (w/p).write_text(json.dumps(d,ensure_ascii=False,indent=2)+'\n')
def sha(p):return hashlib.sha256((w/p).read_bytes()).hexdigest()
proposal={
 'id':'EXP-022-TWO-LEVEL-SUPPORT-IDENTIFIABILITY','status':'proposal_only_requires_review_before_runtime','question_id':'RQ-008','at':now,
 'hypothesis':'A PostgreSQL-backed DISTINCT recommendation can represent a family of sufficient semantic premise sets separately from alternative eligible catalog objects witnessing each premise. This may avoid unnecessary reproof after loss of one redundant evidence object; stage0 tests identifiability and sound support extraction only, not that reuse or utility benefit.',
 'own_candidate_delta':'Translate solver premise supports into actual catalog evidence alternatives with explicit hard frame and proof-only dependencies. Enumeration, alternative sufficient constraint sets, certificates and dependency invalidation are established prior art. Novelty remains unresolved; no claim existing systems lack this combination without further implementation comparison.',
 'closest_work':[
  {'work':'WeTune','url':'https://ipads.se.sjtu.edu.cn/_media/publications/wetune_final.pdf','scope':'4.3 SearchRelaxed finds all most-relaxed constraint sets; this is direct prior art for semantic support enumeration.'},
  {'work':'Z3 MARCO','url':'https://microsoft.github.io/z3guide/programming/Example%20Programs/prev/marco/','scope':'MUS/MSS enumeration is prior art; no MARCO implementation needed for <=4 facts.'},
  {'work':'EquiTrace','url':'https://arxiv.org/html/2610.30100v1','scope':'3.2–3.5 assumptions/side conditions/replay already explicit; inspected sections do not establish live catalog evidence alternatives.'},
  {'work':'PostgreSQL','url':'https://raw.githubusercontent.com/postgres/postgres/REL_18_6/src/backend/utils/cache/plancache.c','scope':'dependency invalidation already implemented; future comparison must track ORIGINAL proof dependencies, not strawman emitted-SQL-only dependencies.'},
  {'work':'Boogie','url':'https://www.microsoft.com/en-us/research/wp-content/uploads/2016/12/krml245.pdf','scope':'2–3 dependency checksums/fine-grained verification reuse; generic selective caching is not new.'}
 ],
 'scope':{'stage':'0 finite identifiability/causal support replay; no live DDL, cache API, new lock protocol or performance superiority claim','runtime_authorization':'not started in021; protocol review required before022','engine':'existing enum, alternative bound<=4; mux outside this pilot','fact_universe_cap':4,'source':'pinned7924e9d stock capture-only for S1; isolated012 conditional loader/exporter arm solely for S0; never combined with006/016/017','query_shape':'single qualified ordinary base table, DISTINCT direct int4 columns, no joins/subqueries/window/limit/order; S0 has fixed NULL-rejecting predicate','hard_frame':'resolved relation/columns/types, validated NOT NULL where declared, source SQL and query predicates fixed. Do not toggle NULL flags or treat query predicates as removable catalog premises.'},
 'fixtures_predeclare_before_runtime':[
  {'id':'S0-SINGLETON-DISCONFIRMER','origin':'adapt preserved A07 conditional nullable UNIQUE+sign-filter case from011/012; freeze exact DDL/SQL/data before022run','query':'SELECT DISTINCT ABS(k) AS magnitude FROM qualified_t WHERE k >= 0','catalog':'nullable ordinary eligible UNIQUE(k), bounded int4 CHECK excluding minint; conditional fact obtained from real012 catalog sidecar; strictkeys remain[] and nullable=true','selectable_facts':['U_k'],'expected_inclusion_minimal_supports':[['U_k']],'disconfirmer':'Fixed WHERE rejects NULL and restricts ABS injectivity. {U_k,globalNN} is not an alternative minimal support; globalNN is not true here. This case intentionally rejects the earlier attractive but invalid two-support story.'},
  {'id':'S1-INDEPENDENT-KEYS','query':'SELECT DISTINCT a, b FROM qualified_t','catalog':'both a,b int4 validated NOT NULL fixed; independent ordinary immediate valid ready unique indexes on a and b, two physical index objects per column; no inheritance/partial/expression index','data':'small distinct pairs including unequal a,b; exact rows/DDL frozen before run','selectable_facts':['U_a','U_b'],'expected_inclusion_minimal_supports':[['U_a'],['U_b']],'expected_transport':'stock loader/exporter may preserve four strictkey entries [[0],[0],[1],[1]] in catalog-dependent order; normalize into two semantic facts while preserving four distinct physical evidence records','counterfactuals':'four subsets {},{Ua},{Ub},{Ua,Ub}; actual catalog all enabled, subset deletion is labelled hypothetical profile ablation, not actual catalog change'},
  {'id':'N1-NO-KEY-WITNESS','query':'same DISTINCT a,b shape in separately named table','catalog':'same fixed NOT NULL/type shape but no UNIQUE indexes','data':'two identical (a,b) rows','purpose':'actual PG original DISTINCT vs authored no-DISTINCT mutant must differ; materialize a collision independently of support representation. This is separate fixture, not data allowed under S1 full catalog.'}
 ],
 'two_levels':{
  'semantic_fact_id':'analysis-local resolved relation identity + ordered column positions/attnums + uniqueness semantics; excludes indexOID/constraintOID. Ua and Ub incomparable; repeated index-derived Ua entries collapse to one semantic fact.',
  'evidence_id':'actual connection-local relationOID/indexOID/constraintOID when present, attnum mapping and observed eligibility flags, catalog snapshot/context provenance. OIDs are not global identities.',
  'evidence_boolean_structure':'OR across distinct eligible objects realizing the same U; AND across required gates and hard-frame facts; OR across sufficient semantic support sets, AND within each support.',
  'eligibility':'reuse012 narrow index gates as research contract/reference where appropriate; prove actual source mapping before asserting eligible evidence. Missing/conflicting relation or column mapping is UNSUPPORTED, never basename fallback.',
  'not_implemented_in_stage0':'No claim this data structure is a reusable production certificate or valid after catalog/session/type changes.'
 },
 'frozen_method_before_results':[
  'Freeze fixture SQL/DDL/data, implementation diff, source hashes, deterministic subset order by cardinality then fact ID, solver bound/budget and expected oracles before actual execution.',
  'Capture initial actual JDBC Analyzer request before worker dispatch. Initial PropertyAnalysis occurs before named rewrite; named redundant-distinct may emit candidate first. Do not call actual emission solver-driven without trace.',
  'Capture catalog rows with indexOID and constraint linkage before stock loader discards OID, plus loaded fields/keys, initial RelNode, original/emitted SQL and full PostgreSQL bag/JDBC metadata/SQLSTATE.',
  'Check actual imported S1 keys contain both Ua and Ub, and all physical evidence object mappings. Duplicate key entries are evidence duplication, not extra semantic premises.',
  'For every subset regenerate fresh terms/engine from a copied actual request with whole selected uniqueness bundles only. Keep field nullability, source predicates, same-rid semantics and all other hard-frame facts fixed; no hidden duplicate key entry left enabled.',
  'Factor proof into B query/type/row-validity background, A selectable uniqueness facts, C collision goal. Validate all-enabled formula parity against stock obligation formula; preserve all collision obligations, not one convenient core.',
  'Check SAT(B AND A) without collision separately for nonvacuity, then UNSAT(B AND A AND C_i) for EVERY obligation. Save SMT2, solver status/model where SAT and all timeouts/errors. Nonvacuity UNKNOWN/UNSAT or any proof UNKNOWN leaves support unresolved.',
  'Use exhaustive independent regeneration for m<=4 as reference. Any guarded-selector convenience encoding requires parity crosscheck and cannot serve as its own oracle.',
  'Check re-conversion/export under fact subsets for initial plan/row type parity, or explicitly restrict proof to frozen plan and refuse transport to altered catalog. Metadata-dependent Calcite transformation cannot be undone just by deleting an axiom.',
  'Call a support inclusion-minimal only if sufficient and every proper subset is determinately insufficient. Report finite declared-universe completeness only if all subsets resolved; no global minimum or general completeness claim.',
  'Separate actual JDBC observations, direct hypothetical replay, SAT model and actual PG witness. Candidate correctness is bag/fullmetadata/SQLSTATE checked on actual fixture; finite execution does not prove universal equivalence.'
 ],
 'baselines':[
  'All catalog facts as one conjunction (safe but no alternative support representation).',
  'One deterministic first sufficient inclusion-minimal support in prefrozen order (no best-case cherry-picking).',
  'Exhaustive semantic support antichain, WeTune-style established mechanism; semantic enumeration alone is not own delta.',
  'Two-level semantic antichain plus actual eligible evidence OR; evaluate representation correctness/object coverage, not future invalidation performance.',
  'Analytical closest engineering baseline: PG dependency invalidation over ORIGINAL proof dependencies; no PG cache runtime comparison claimed in stage0.'
 ],
 'falsifiers_and_stop_rules':[
  'Actual S1 exporter lacks both logical keys, or source conversion removes/restructures target inconsistently: record setup/unsupported, do not invent profile facts.',
  'S0 has singleton support only: expected disconfirmation of NN/local-predicate alternative story, not failure to hide.',
  'S1 does not yield {Ua} and {Ub} under determinate nonvacuous all-obligation checks: mechanism hypothesis not supported; retain negative result.',
  'Semantic/evidence mapping cannot distinguish duplicate indexes or actual eligibility: stop before claiming catalog-bound supports.',
  'Parity mismatch, inconsistent facts, UNKNOWN, unsupported fragments or timeout: unresolved status; never prune as false or prove via contradiction.',
  'Even correct stage0 result does not establish novel enumeration, safe live reuse, improved latency, or independent workload accuracy. Initial enumeration/catalog overhead must be included in later utility work.'
 ],
 'outputs':['frozen corpus/contract/source hashes','actual requests/catalog object map','subset statuses+SMT2+models','semantic antichain and evidence mapping','actual SQL/results/metadata','summary with stage0 falsification decision','cleanup/report/state'],
 'followup_boundary':'Only if stage0 establishes identifiable nonvacuous supports, separately propose live-evidence loss with fixed type/source frame and matched eager-refresh/full-proof baselines. No automatic next-stage execution.'
}
put('evidence/next-experiment022-proposal.json',proposal)
steering={'at':now,'origin':'explicit user steering delivered by parent during021','instructions':['Continue active research of competitors, papers and materials; adapt promising mechanisms.','Ideal outcome is a new testable idea based on existing evidence and research, not only repairs or measurement.','Use parallel subagents for speed; their independent audits/scouts are incorporated with source/read-scope boundaries.'],'scope':'Framework-neutral artifacts; no personal profile copying or memory update; novelty remains a hypothesis.'}
put('evidence/research-steering-021.json',steering)
print('WROTE',w/'evidence/next-experiment022-proposal.json',sha('evidence/next-experiment022-proposal.json'))
