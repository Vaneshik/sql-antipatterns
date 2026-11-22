from pathlib import Path
from html.parser import HTMLParser
import urllib.request,json,hashlib,datetime
w=Path('/home/vnshk/Documents/Codex/2026-11-22/new-chat/vkr-research/work');o=w/'experiments/037/review';url='https://sqlmesh.readthedocs.io/en/stable/concepts/tests/'
class Codes(HTMLParser):
 def __init__(self):super().__init__();self.pre=0;self.code=0;self.s='';self.blocks=[]
 def handle_starttag(self,t,a):
  if t=='pre':self.pre+=1
  if t=='code' and self.pre:self.code+=1;self.s=''
 def handle_data(self,d):
  if self.code:self.s+=d
 def handle_endtag(self,t):
  if t=='code' and self.code:self.blocks.append(self.s);self.code-=1
  if t=='pre':self.pre-=1
raw=(o/'source-code-blocks.json').read_bytes();capture=json.loads(raw);query=capture['query'];yaml=capture['yaml']
(o/'source-query.sql').write_text(query);(o/'source-test.yaml').write_text(yaml)
# Explicit native-dialect adapter: remove the single documented trailing SELECT-list comma.
assert query.count('COUNT(DISTINCT id) AS num_orders,')==1
native=query.replace('COUNT(DISTINCT id) AS num_orders,','COUNT(DISTINCT id) AS num_orders')
(o/'native-source-query.sql').write_text(native)
assert native.count('item_id = 1')==1
(o/'authored-variant.sql').write_text(native.replace('item_id = 1','item_id IN (1, 2)'))
(o/'setup.sql').write_text('CREATE SCHEMA sqlmesh_example;\nCREATE TABLE sqlmesh_example.incremental_model(id integer, item_id integer);\nINSERT INTO sqlmesh_example.incremental_model VALUES(1,1),(2,1),(3,2);\n')
fixture={'id':'SQLMESH-DOC-TESTING-CTE','source':{'url':url,'section':'Testing CTEs','retrieved_at':datetime.datetime.now(datetime.timezone.utc).isoformat(),'retained_capture_sha256':hashlib.sha256(raw).hexdigest(),'retained_capture_bytes':len(raw),'retained':'Exact selected SQL/YAML blocks fetched through official GitHub connector docs/concepts/tests.md lines55-137, blob8bf0fe0cbf0190cc089948243c1ca34166500383; defaultbranch not releasepin. Direct documentationurllib403, webread succeeded.','source_query_sha256':hashlib.sha256(query.encode()).hexdigest(),'source_yaml_sha256':hashlib.sha256(yaml.encode()).hexdigest()},'model':'sqlmesh_example.full_model','inputs':{'sqlmesh_example.incremental_model':{'rows':[{'id':1,'item_id':1},{'id':2,'item_id':1},{'id':3,'item_id':2}]}},'outputs':{'ctes':{'filtered_orders_cte':{'rows':[{'id':1,'item_id':1},{'id':2,'item_id':1}]}},'query':{'rows':[{'item_id':1,'num_orders':2}]}},'expected_provenance':'Transcribed source YAML expectations, fixed before runtime; not derived from observed afterSQL.','native_setup_provenance':'Authored complete replay DDL with builtin nullableint4, exact source rows and relation spelling. Source did not specify types/constraints; no keys/FKs invented.','native_adapter':'Remove exactly one trailing SELECT-list comma before FROM for PG syntax. Raw source preserved and will be attempted separately. No SQLMesh transpiler used or compatibility claim.'}
(o/'fixture.json').write_text(json.dumps(fixture,ensure_ascii=False,indent=2)+'\n')
side={'execution':'NativePG18.6 replay, not SQLMesh test execution. SQLMesh unavailable; not installed.','oracle':{'primary':'Bag multiplicity via bidirectional EXCEPT ALL and actual rows; no declared nonnulluniquegrain, so no keyed join diff.','order':'UNJUDGED; noORDERBY in queries, compare bags only.','errors':'IndependentpsqlSQLSTATE pervariant','labels_types':'Record labels and pg_typeof context separately; no fullJDBCmetadata claim.'},'authored_variant':{'kind':'Exactly one explicitly AUTHORED variant, notexternalbug','change':'Extend item_id=1 membership to item_id IN(1,2); count definition unchanged.','declared_before_runtime':True,'intended_expected':{'ctes':{'filtered_orders_cte':{'rows':[{'id':1,'item_id':1},{'id':2,'item_id':1},{'id':3,'item_id':2}]}},'query':{'rows':[{'item_id':1,'num_orders':2},{'item_id':2,'num_orders':1}]}},'expected_provenance':'Authored declared requirement and manually reasoned expectation on source rows, before runtime. Not independenthumantruth.'},'policies':[{'mode':'PRESERVE_BEHAVIOR','expected':'Original source bag/CTE expectations','expected_disposition_for_variant':'REGRESSION_ON_THIS_FIXTURE ifobservedbagdiff; notuniversalbugproof.'},{'mode':'INTENDED_MEMBERSHIP_DELTA','expected':'Predeclared authoredexpected; sourceitem1count retained, item2rowadded','expected_disposition_for_variant':'EXPECTED_CHANGE_ON_THIS_FIXTURE ifallchecksmeet; notgeneralcorrectness.'},{'mode':'UNKNOWN_INTENT','expected':'Noindependentnewbehaviorassertion','expected_disposition_for_variant':'DIFFERENCE_REQUIRES_INTENT, notPASSorautomaticbug'}],'baseline':'Ordinarysourceunitfixture plussamebidirectionalEXCEPTALL andexplicitintentchecklist. Noalgorithmadvantageclaimed.'}
(o/'context-sidecar.json').write_text(json.dumps(side,ensure_ascii=False,indent=2)+'\n')
print(json.dumps({'source_query':query,'source_YAML':yaml,'adapter':'one trailingcomma removal','sourcebytes':len(raw)}))
