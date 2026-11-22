"""Read-only OOXML supplement: literal storage, formula caches and hyperlink relationships.
No workbook edits, formula evaluation or repository code execution.
"""
import json, pathlib, posixpath, zipfile, xml.etree.ElementTree as ET, collections
ROOT=pathlib.Path(__file__).parent
N={'s':'http://schemas.openxmlformats.org/spreadsheetml/2006/main','r':'http://schemas.openxmlformats.org/officeDocument/2006/relationships'}
REL='http://schemas.openxmlformats.org/package/2006/relationships'
def xml(z,p): return ET.fromstring(z.read(p))
def texts(x): return ''.join(x.itertext())
def extract(filename):
    result={'file':filename,'method':'read-only stdlib ZIP/XML supplement to Artifact Tool import; preserves literal storage and links','sheets':[]}
    with zipfile.ZipFile(ROOT/filename) as z:
        strings=[]
        if 'xl/sharedStrings.xml' in z.namelist():
            strings=[''.join(si.itertext()) for si in xml(z,'xl/sharedStrings.xml').findall('s:si',N)]
        rels={r.attrib['Id']:r.attrib for r in xml(z,'xl/_rels/workbook.xml.rels')}
        for sh in xml(z,'xl/workbook.xml').findall('s:sheets/s:sheet',N):
            target=rels[sh.attrib['{'+N['r']+'}id']]['Target']
            p=posixpath.normpath(posixpath.join('xl',target)) if not target.startswith('/') else target.lstrip('/')
            root=xml(z,p)
            rr=posixpath.dirname(p)+'/_rels/'+posixpath.basename(p)+'.rels'
            sr={r.attrib['Id']:r.attrib for r in xml(z,rr)} if rr in z.namelist() else {}
            hyperlinks=[]
            for h in root.findall('s:hyperlinks/s:hyperlink',N):
                data=dict(h.attrib)
                rid=data.pop('{'+N['r']+'}id',None)
                if rid: data['relationship_id']=rid;data['relationship']=sr.get(rid)
                hyperlinks.append(data)
            rows=[]
            for row in root.findall('s:sheetData/s:row',N):
                cells=[]
                for c in row.findall('s:c',N):
                    value=c.find('s:v',N);formula=c.find('s:f',N);inline=c.find('s:is',N)
                    raw=value.text if value is not None else None
                    typ=c.attrib.get('t','n')
                    if typ=='s' and raw is not None: literal=strings[int(raw)]
                    elif typ=='inlineStr' and inline is not None: literal=''.join(inline.itertext())
                    else: literal=raw
                    if value is None and formula is None and inline is None: continue
                    cell={'coordinate':c.attrib['r'],'type':typ,'literal':literal}
                    if formula is not None:
                        cell['formula']=formula.text;cell['formula_attributes']=dict(formula.attrib);cell['cached_value']=raw
                        cell['literal']=None
                    cells.append(cell)
                if cells: rows.append({'row':int(row.attrib['r']),'cells':cells})
            result['sheets'].append({'name':sh.attrib['name'],'sheet_xml':p,'state':sh.attrib.get('state','visible'),'declared_dimension':root.find('s:dimension',N).attrib if root.find('s:dimension',N) is not None else None,'merged_ranges':[m.attrib['ref'] for m in root.findall('s:mergeCells/s:mergeCell',N)],'hyperlinks':hyperlinks,'rows':rows})
    return result
for file in ['studied-bug-issues.xlsx','taxonomy-of-database-access-bugs.xlsx']:
    result=extract(file)
    out=ROOT/(file.removesuffix('.xlsx')+'-cells.json')
    out.write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n')
    print(file)
    for sheet in result['sheets']:
        print(sheet['name'],sheet['declared_dimension'],'rows',len(sheet['rows']),'hyperlinks',len(sheet['hyperlinks']))
        for row in sheet['rows'][:6]:
            print(row['row'],[(c['coordinate'],str(c['literal'])[:180],c.get('formula')) for c in row['cells'][:12]])
