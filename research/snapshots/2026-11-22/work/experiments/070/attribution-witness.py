"""Authored finite non-identifiability witness, not product/BigQuery execution.
Run: python3 attribution-witness.py > attribution-witness-result.json
"""
import hashlib,json
observation={'job':{'project':'fixture-project','location':'fixture-region','id':'job-17'},'native_principal':'shared-service','query':'SELECT value FROM fixture','client_supplied_label':'request-1'}
worlds=[{'name':'history-A','visible':observation,'withheld_authenticated_issuance':{'job':observation['job'],'account':'account-A','action':'action-A'}},{'name':'history-B','visible':observation,'withheld_authenticated_issuance':{'job':observation['job'],'account':'account-B','action':'action-B'}}]
def digest(value):return hashlib.sha256(json.dumps(value,sort_keys=True,separators=(',',':')).encode()).hexdigest()
hashes=[digest(w['visible']) for w in worlds]
receipt_observations=[dict(w['visible'],authenticated_issuance=w['withheld_authenticated_issuance']) for w in worlds]
result={'origin':'AUTHORED finite histories; not observed logs, independent corpus or runtime identity validation','worlds':worlds,'visible_sha256':hashes,'same_observation':hashes[0]==hashes[1],'different_recorded_accounts':worlds[0]['withheld_authenticated_issuance']['account']!=worlds[1]['withheld_authenticated_issuance']['account'],'with_trusted_receipt_observation_sha256':[digest(x) for x in receipt_observations],'interpretation':'Identical visible records support two different account histories. These records alone cannot uniquely identify the account. A supplied authenticated returned-job binding distinguishes these authored histories; trust is stipulated by the fixture, not verified by hashing.','limits':'Equality of fixture records is not a proof of any actual logging system coverage. Account is not a physical person; attribution is not authorization, access to all rows, or proof of human viewing. No method comparison or measured utility.'}
print(json.dumps(result,ensure_ascii=False,indent=2))
