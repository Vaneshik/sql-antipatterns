import base64, hashlib, json, pathlib, urllib.request
ROOT=pathlib.Path(__file__).parent
PIN='1907b3695584ad5a70b8f9814a24217712d2af82'
records=[]
items=[('RQ1/studied bug issues.xlsx','studied-bug-issues.xlsx','d2fbfdefbbd89172daa5a764ffcd3242ef3bff48',1211783),('RQ2&RQ3/taxonomy of database access bugs.xlsx','taxonomy-of-database-access-bugs.xlsx','0f8cfc4fe963a59b148c052201eb318ccb85dcfa',24144)]
for src,dst,expected,size in items:
    url='https://raw.githubusercontent.com/SPEAR-SE/empirical-db-issue-data/'+PIN+'/'+urllib.parse.quote(src,safe='/')
    if src.startswith('RQ2'):
        data=base64.b64decode((ROOT/'taxonomy-download.base64').read_text())
        method='GitHub connector fetch_file encoding=base64'
    else:
        # Connector returned empty content for the 1.2MB workbook; bounded raw HTTP fallback.
        with urllib.request.urlopen(url,timeout=45) as response:
            data=response.read(4*1024*1024+1)
        method='raw HTTPS fallback after connector content was empty'
    assert len(data)==size,(dst,len(data),size)
    blob=hashlib.sha1(b'blob '+str(len(data)).encode()+b'\0'+data).hexdigest()
    assert blob==expected,(dst,blob,expected)
    (ROOT/dst).write_bytes(data)
    records.append(dict(repository_path=src,local_file=dst,url=url,method=method,bytes=len(data),git_blob_sha1=blob,sha256=hashlib.sha256(data).hexdigest()))
(ROOT/'acquisition.json').write_text(json.dumps(dict(pin=PIN,originals_unchanged=True,files=records),indent=2)+'\n')
print(json.dumps(records,indent=2))
