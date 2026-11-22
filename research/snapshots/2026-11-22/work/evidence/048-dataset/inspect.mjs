import fs from 'node:fs/promises';
import {FileBlob,SpreadsheetFile} from '@oai/artifact-tool';
const root=new URL('.',import.meta.url);
const outputs=[];
for(const file of ['studied-bug-issues.xlsx','taxonomy-of-database-access-bugs.xlsx']){
  const workbook=await SpreadsheetFile.importXlsx(await FileBlob.load(new URL(file,root).pathname));
  const summary=await workbook.inspect({kind:'workbook,sheet,table',maxChars:10000,tableMaxRows:4,tableMaxCols:12,tableMaxCellChars:160});
  const cells=JSON.parse(await fs.readFile(new URL(file.replace('.xlsx','-cells.json'),root),'utf8'));
  const checks=[];
  for(const s of cells.sheets){
    const sheet=workbook.worksheets.getItem(s.name);
    const range=sheet.getRange('A1:L8');
    checks.push({sheet:s.name,range:'A1:L8',values:range.values,formulas:range.formulas});
  }
  outputs.push({file,summary:summary.ndjson,checks});
}
await fs.writeFile(new URL('artifact-tool-inspection.json',root),JSON.stringify(outputs,null,2)+'\n');
console.log(JSON.stringify(outputs.map(x=>({file:x.file,summary:x.summary})),null,2));
