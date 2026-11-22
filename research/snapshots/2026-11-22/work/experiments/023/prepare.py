from pathlib import Path
import json,shutil,hashlib,datetime
w=Path('vkr-research/work');e=w/'experiments/023';c=w/'corpus/023';s1=next(x for x in json.loads((w/'corpus/022/corpus.json').read_text())['cases'] if x['id']=='S1')
corpus={'id':'EXP-023-SERIAL-SUPPORT-NULL-v1','query':s1['query'],'setup_sql':s1['setup_sql'],'tables':s1['tables'],'authored_mutant_sql':s1['mutant_sql'],'expected_original_rows_by_epoch':{x:[[1,10],[2,20],[3,30]] for x in ['E0','E1','E2','E3']},'epochs':[{'id':'E0','mutation_sql':[],'expected_facts':['Ua','Ub'],'expected_index_counts':{'Ua':2,'Ub':2}},{'id':'E1','mutation_sql':['DROP INDEX vkr022_s1.s1_a_one'],'expected_facts':['Ua','Ub'],'expected_index_counts':{'Ua':1,'Ub':2}},{'id':'E2','mutation_sql':['DROP INDEX vkr022_s1.s1_a_two'],'expected_facts':['Ub'],'expected_index_counts':{'Ub':2}},{'id':'E3','mutation_sql':['DROP INDEX vkr022_s1.s1_b_one','DROP INDEX vkr022_s1.s1_b_two','INSERT INTO vkr022_s1.samples VALUES(1,10)'],'expected_facts':[],'expected_index_counts':{}}],'policy_order':['cheap_current_metadata','eager_semantic_digest','one_fixed_support','all_original_conjunction','two_level_evidence'],'expected_admit':{'E0':[True]*5,'E1':[True]*5,'E2':[True,True,False,False,True],'E3':[False]*5},'metadata_contract':'20JDBCattributes as022;bagsunordered','source_binding':'exact022S1 SQL/DDL reused in fresh cluster;freshE0 actualsupportbootstrap,no reuseof022connectionlocalOIDs','solver_budget_ms':10000,'stop':'structuralnoadvantage→no timingstudy/newfixtures'}
(c/'corpus.json').write_text(json.dumps(corpus,indent=2)+'\n')
(e/'contract.md').write_text('''# EXP023 finite serial comparison

Four exact epochs ordinary DROP INDEX, then final duplicate insertion, committed by connectionB before A refreshes. A autocommit analysis and explicit per-epoch oracle transaction; every oracle phase savepoint rollback/release, outer rollback endsbefore nextBmutation. No concurrent changes, guard/token/API/UI/lifetimeclaim.

Fresh stock analytical source plus request capture only. Exact022S1 SQL/DDL in fresh cluster, new connection-local binding: freshE0 actualrequest support enumeration is mandatory, no blind crossconnection certificate reuse. Existing022 helper/checker/code frozen before any023run. E0 actual/canonical parity and four subset nonvacuity/partition/collision checks derive antichain, not copied expectedlabels. Source/typedplan/fieldshape and validatedNN hardframe compared all epochs; currentkeys/evidence intentionally change. Failure/UNKNOWN stops reuse comparison.

Shared current hardframe read:3explicit catalog SQL (binding/context/relkind/inheritance,attributes,NNconstraints). Each eagerdigest and twolevel policy independently performs one SAME extended index-evidence SQL; no sharedindexrows/cachedhint advantage. Strongpolicy currentfactset must exactlymatch eligibleevidence-derived facts. Pure evaluator helper independently checks decisions, not formula/source validity. Onefixed support is Ua in prefrozenorder; conjunction requiresUaANDUb.

Cheap baseline: actualstock PostgresSchema.load(current connection, fixedSQL), then currentCalcite Statistic.isKey({0,1}); crosscheck actualfresh Analyzer namedredundant-distinct. Its loader performs3explicit SQL; additionally same per-index eligibility view is read/gated for this researchcontract. Allsharedframe reads are accounted separately (and attributable to everypolicy), no optimisticzero-costhardframe. Thisfamilyalreadymetadata-decidable: no solver-needed utility claim. FreshAnalyzer runs separately each epoch with actualmetadata, initial/finalproperties/plans and capturedworkerrequests; fullanalysis-only is not strongestbaseline.

Reads counted at explicitJDBC Statement.execute*/PreparedStatement.execute* proxy boundary withSQL+params;driver-internalmetadata traffic notinstrumented. No latency study. Count freshAnalyzer workerdispatch requests separately fromsubsetproof and policyrefresh calls. UpfrontE0 support enumeration/parity/capture is real work, notfreecache. Digest/twolevel use same indexreadshape; identical decisions/reads/proofcalls means no additionalvalue inthisimplementedpilot. Do not infer early-stoplatency fromhelperexplanation attempts.

Every admittedpolicy SELECT/EXPLAIN/bag-oracle dispatch has counters; rejectedpolicy counters must remain0. Authoredunsafe mutant is independentlyexecuted andnevercounted aspolicyoutput. Original/admitted/fresh actualSQL fullbags/20recordedJDBCattributes andSQLSTATE observedsamepoststate; E3authoredmutantdiff1 expected. Preserveallerrors/timeouts, noresults-dependentextension.
''')
shutil.copytree(w/'experiments/022/stock',e/'stock',ignore=shutil.ignore_patterns('target'),dirs_exist_ok=True)
shutil.copytree(w/'experiments/022/dependencies',e/'dependencies',dirs_exist_ok=True)
for f in ['SupportProbe.java','replay_supports.py','independent_check.py','actual_profile_parity.py']:
 shutil.copy2(w/'experiments/022'/f,e/f)
shutil.copy2(w/'experiments/023-policy-lab/policy.py',e/'policy.py')
assert hashlib.sha256((e/'policy.py').read_bytes()).hexdigest()=='91e846828ece2ee8f9c8959ce64abd69d68bd608789efced0c16dbbd02c3315e'
# actual_profile_parity supports generic caseE0 and expected directorylayout unchanged.
for sub in ['raw','requests/E0','requests/E1','requests/E2','requests/E3']:(e/sub).mkdir(parents=True,exist_ok=True)
(e/'analysis-source-hashes.json').write_text((w/'experiments/022/analysis-source-hashes.json').read_text())
(c/'initial-freeze.json').write_text(json.dumps({'at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'pre_runtime':True,'corpus_sha256':hashlib.sha256((c/'corpus.json').read_bytes()).hexdigest(),'contract_sha256':hashlib.sha256((e/'contract.md').read_bytes()).hexdigest()},indent=2)+'\n')
print('023four exactepochs/contract/sourcecopy persisted before runtime')
