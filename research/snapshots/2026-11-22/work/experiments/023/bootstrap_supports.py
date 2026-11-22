from pathlib import Path
import json,sys,subprocess
p=Path(__file__).parent;cid='E0';rd=p/'requests'/cid;first=sorted(rd.glob('request-*.json'))[0];r=json.loads(first.read_text());assert first.name=='request-000.json'
assert r['schema']['samples']['nullable_unique']==[] and sorted(r['schema']['samples']['strict'])==[[0],[0],[1],[1]]
root=r['analysis']['root'];assert r['analysis']['nodes'][str(root)]['kind'].endswith('Aggregate')
put=lambda f,d:f.write_text(json.dumps(d,indent=2)+'\n')
put(rd/'keys.json',{'table':'samples','keys':[{'id':'Ua','positions':[0],'category':'strict'},{'id':'Ub','positions':[1],'category':'strict'}]})
put(rd/'target.json',{'kind':'distinct','node':root,'scope':root,'relative_path':[]})
def run(script,args,log):
 with (p/(log+'.stdout')).open('w') as out,(p/(log+'.stderr')).open('w') as err:res=subprocess.run([sys.executable,'-I','-B',str(p/script),*args],stdout=out,stderr=err,timeout=80)
 put(p/(log+'.exit.json'),{'exit':res.returncode});assert res.returncode==0,(script,res.returncode)
run('actual_profile_parity.py',['E0'],'bootstrap-parity')
assert json.loads((p/'actual-profile-parity/E0/summary.json').read_text())['status']=='VERIFIED'
run('replay_supports.py',['--request',str(first),'--target',str(rd/'target.json'),'--keys',str(rd/'keys.json'),'--analysis-dir',str(p/'stock/src/main/resources/analysis'),'--source-hashes',str(p/'analysis-source-hashes.json'),'--budget-ms','10000','--out',str(p/'bootstrap/E0')],'bootstrap-replay')
d=json.loads((p/'bootstrap/E0/summary.json').read_text());assert all(s['parity']=='VERIFIED' and s['nonvacuity']['status']=='SAT' for s in d['subsets'])
put(p/'checker-manifest.json',{'cases':[{'case_id':'E0','facts':['Ua','Ub'],'obligations':['0'],'expected_minimal_supports':[['Ua'],['Ub']]}]})
put(p/'checker-input.json',{'cases':{'E0':d}})
run('independent_check.py',[str(p/'checker-manifest.json'),str(p/'checker-input.json'),'--output',str(p/'support-checker-output.json')],'bootstrap-checker')
ch=json.loads((p/'support-checker-output.json').read_text());assert ch['all_complete'] and ch['valid']
put(p/'stored-supports.json',{'source':'actualE0 freshrequest finiteallsubsetproof;notcopied022OID/certificate','supports':ch['results'][0]['certified_inclusion_minimal_supports'],'universe':['Ua','Ub'],'subset_count':4,'partition_checks':4,'nonvacuity_checks':4,'actual_profile_parity_checks':1,'interpretation':'conditionalproof over frozenplan/frame only;serialfuturecatalogstates mustmatchhardframe','expected_labels_used_for_computation':False})
print('freshE0bootstrapcomplete')
