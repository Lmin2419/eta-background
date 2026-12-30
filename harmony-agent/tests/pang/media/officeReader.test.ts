// Ported cases from app/src/test/kotlin/io/github/mangi/eta/agent/document/DocumentReader38Test.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import { codec,zip } from '../../eta/support/skillFixture';
import {tablePreviewQuery,tableRows,followingTableAddress} from '../../../entry/src/main/ets/core/pang/media/tablePreview';
import {readOffice} from '../../../entry/src/main/ets/core/pang/media/officeReader';
import {readDelimited,readTextLines,cell,cellWindow,checkedQuery} from '../../../entry/src/main/ets/core/pang/media/tableReader';
import {prepareAttachments} from '../../../entry/src/main/ets/core/pang/media/chatAttachments';
import {attachmentKey,attachmentAlias} from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';
import {RunControl} from '../../../entry/src/main/ets/core/types';

const office={decode:(data:Uint8Array)=>new TextDecoder('utf-8',{fatal:true}).decode(data),inflateRaw:codec.inflateRaw};
test('Word paragraphs keep runs, entities, line breaks, headings and stable page position',async()=>{
  const source='<w:document><w:body><w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>A &amp; &#x4e2d;</w:t><w:br/><w:t>one</w:t></w:r></w:p>'+
    Array.from({length:21},(_,i)=>'<w:p><w:r><w:t>Item '+(i+2)+'</w:t></w:r></w:p>').join('')+'</w:body></w:document>';
  for(const compressed of [false,true]){
    const input=zip([['word/document.xml',source]],compressed);
    const first=await readOffice(input,'docx',{},0,10000,office);
    assert.equal(first.unit,'Paragraph');assert.equal(first.count,22);assert.equal(first.through,20);
    assert.deepEqual(first.outline,['1 A & 中\none']);assert.match(first.text,/¶1 A & 中\none/);
    assert.doesNotMatch(first.text,/Item 21/);
    const last=await readOffice(input,'docx',{page:21},0,10000,office);
    assert.equal(last.text,'¶21 Item 21\n¶22 Item 22');
  }
});
test('slides follow presentation relationship order, not archive filenames',async()=>{
  const slide=(text:string)=>'<p:sld><a:p><a:r><a:t>'+text+'</a:t></a:r></a:p></p:sld>';
  const bytes=zip([
    ['ppt/presentation.xml','<p:presentation><p:sldId id="1" r:id="b"/><p:sldId id="2" r:id="a"/></p:presentation>'],
    ['ppt/_rels/presentation.xml.rels','<Relationships><Relationship Id="a" Target="slides/slide1.xml"/><Relationship Id="b" Target="/ppt/slides/slide2.xml"/></Relationships>'],
    ['ppt/slides/slide1.xml',slide('End')],['ppt/slides/slide2.xml',slide('Start')]]);
  const first=await readOffice(bytes,'pptx',{},0,1000,office);
  assert.equal(first.text,'P1\nStart\n');assert.equal(first.count,2);assert.deepEqual(first.outline,['1 Start','2 End']);
  assert.equal((await readOffice(bytes,'pptx',{page:2},0,1000,office)).text,'P2\nEnd\n');
});
test('XLSX selects named sheets, bounded cells and shared strings without evaluating formulas',async()=>{
  const bytes=zip([
    ['xl/workbook.xml','<workbook><sheets><sheet name="Main"/><sheet name="Sales" r:id="rId8"/></sheets></workbook>'],
    ['xl/_rels/workbook.xml.rels','<Relationships><Relationship Id="rId8" Target="worksheets/sheet8.xml"/></Relationships>'],
    ['xl/sharedStrings.xml','<sst><si><r><t>Sa</t></r><r><t>les</t></r></si></sst>'],
    ['xl/worksheets/sheet8.xml','<worksheet><row r="2"><c r="A2" t="s"><v>0</v></c><c r="B2" t="b"><v>1</v></c><c r="C2"><f>SUM(D2:D4)</f></c><c r="D2"><v>900</v></c></row><mergeCell ref="A2:A4"/></worksheet>']]);
  const result=await readOffice(bytes,'xlsx',{sheet:'Sales',range:'A2:C2'},0,1000,office);
  assert.equal(result.text,'A2=Sales\nB2=TRUE\nC2=[no cached value]\n');
  assert.deepEqual(result.merged,['A2:A4']);assert.deepEqual(result.outline,['Main','Sales']);assert.equal(result.columns,4);
  await assert.rejects(readOffice(bytes,'xlsx',{sheet:'Unknown'},0,1000,office));
});
test('unsafe metadata in unrelated parts, bad CRC and unsupported archives fail before displaying text',async()=>{
  const main:[string,string]=['word/document.xml','<d><p><t>Okay</t></p></d>'];
  for(const extra of [['other.xml','<!DOCTYPE doc>'],['custom.rels','<!ENTITY doc>'],['../outside','x'],['wide:entry','x']]){
    await assert.rejects(readOffice(zip([main,extra as [string,string]]),'docx',{},0,100,office));
  }
  const damaged=zip([main],false);damaged[49]^=2;
  await assert.rejects(readOffice(damaged,'docx',{},0,100,office));
  await assert.rejects(readOffice(new Uint8Array([0xd0,0xcf]),'docx',{},0,100,office));
});
test('CSV/TSV cells handle quoted newlines, escaped quotes and split surrogate continuations',()=>{
  const csv='a,b\r\n"one, two","three\nfour"\r\nX,"say ""hi"""';
  assert.equal(readDelimited(csv,'csv',{range:'B2:B3'},0,90).text,'B2=three\nfour\nB3=say "hi"\n');
  assert.equal(readDelimited('A\tB\nC\tD','tsv',{range:'B2'},0,90).text,'B2=D\n');
  const before=readTextLines('xx😀yy',{},0,3);
  assert.equal(before.text,'xx');assert.equal(before.next,2);
  assert.equal(readTextLines('xx😀yy',{},2,4).text,'😀yy');
  assert.throws(()=>checkedQuery({page:1,through:11}));assert.throws(()=>cellWindow({range:'E4:B2'}));assert.throws(()=>cell('XFE1'));
});
test('read_file sends bounded ranges only to the selected attachment and supports a later turn',async()=>{
  const key=attachmentKey('00000000-0000-0000-0000-000000000001','file.csv');
  const bundle=await prepareAttachments({select:async()=>[],thumbnail:()=>'',remove:async()=>{},
    read:async(_owner,ref,offset,budget,_limit,q)=>{assert.equal(ref,key);return readDelimited('X,Y\nCount,10','csv',q||{},offset,budget);}},
    'example',[],false,false,[key]);
  const read=(range:string)=>bundle.tools!.device.execute('read_file',{path:'/attachments/'+attachmentAlias(key),range},new RunControl());
  const result=await read('B2');
  assert.match(String(result.data?.document),/B2=10/);assert.doesNotMatch(String(result.data?.document),/Count/);
  await assert.rejects(read('A0'));
});
function workbook(body:string):Uint8Array {
  return zip([['xl/workbook.xml','<workbook><sheets><sheet name="Main"/></sheets></workbook>'],
    ['xl/worksheets/sheet1.xml','<worksheet>'+body+'</worksheet>']]);
}
test('a large XLSX selection returns a bounded slice, scans later metadata and permits a narrower read',async()=>{
  const body=Array.from({length:2051},(_,i)=>'<row r="'+(i+1)+'"><c r="A'+(i+1)+'"><v>x</v></c></row>').join('');
  const input=workbook(body+'<mergeCell ref="A2050:B2050"/>');
  const start=await readOffice(input,'xlsx',{range:'A1:A2051'},0,16000,office);
  assert.equal(start.count,2051);assert.equal(start.more,true);assert.equal(start.next,undefined);
  assert.match(start.text,/A2048=x\n$/);assert.deepEqual(start.merged,['A2050:B2050']);
  const end=await readOffice(input,'xlsx',{range:'A2049:A2051'},0,16000,office);
  assert.equal(end.text,'A2049=x\nA2050=x\nA2051=x\n');assert.equal(end.more,false);
  await assert.rejects(readOffice(workbook(body+'<row><c r="XFE2052"/></row>'),'xlsx',{range:'A1:A2051'},0,16000,office));
});
test('XLSX aggregate text limit keeps valid cells and never permits an oversized single cell',async()=>{
  const value='x'.repeat(64001);
  const bytes=workbook('<row><c r="A1"><v>'+value+'</v></c><c r="B1"><v>'+value+'</v></c><c r="C1"><v>tail</v></c></row>');
  const first=await readOffice(bytes,'xlsx',{},0,16000,office);
  assert.equal(first.more,true);assert.equal(first.next,16000);
  const end=await readOffice(bytes,'xlsx',{},128000,16000,office);
  assert.equal(end.more,true);assert.equal(end.next,undefined);assert.doesNotMatch(end.text,/tail/);
  assert.equal((await readOffice(bytes,'xlsx',{range:'C1'},0,16000,office)).text,'C1=tail\n');
  const oversized=workbook('<row><c r="A1"><v>'+'x'.repeat(65537)+'</v></c></row>');
  await assert.rejects(readOffice(oversized,'xlsx',{},0,16000,office));
});
test('the attachment tool reports unselected columns without advertising a false offset, and rejects out-of-table CSV',async()=>{
  const key=attachmentKey('00000000-0000-0000-0000-000000000001','file.csv');
  const bundle=await prepareAttachments({select:async()=>[],thumbnail:()=>'',remove:async()=>{},
    read:async(_owner,_ref,offset,budget,_limit,q)=>readDelimited('X,Y\nCount,10','csv',q||{},offset,budget)},'example',[],false,false,[key]);
  const read=(range:string)=>bundle.tools!.device.execute('read_file',{path:'/attachments/'+attachmentAlias(key),range},new RunControl());
  const part=await read('A1:A2');
  assert.match(String(part.data?.document),/"more":true/);assert.doesNotMatch(String(part.data?.document),/next_offset/);
  assert.match(String((await read('A1:B2')).data?.document),/"more":false/);
  await assert.rejects(read('C1'),/文档位置越界/);await assert.rejects(read('A3'),/文档位置越界/);
});

test('table previews show a scrollable Android viewport and preserve the selected sheet and column when advancing',()=>{
  assert.deepEqual(tablePreviewQuery({page:1}),{page:1});
  assert.deepEqual(tablePreviewQuery({sheet:'销售',range:'C40'}),{sheet:'销售',range:'C40:N69'});
  assert.equal(tablePreviewQuery({range:'XFC1048574:XFD1048576'}).range,'XFC1048574:XFD1048576');
  assert.equal(followingTableAddress(undefined,8),'A9');
  assert.equal(followingTableAddress('AA20:AD23',49),'AA50');
  assert.throws(()=>tablePreviewQuery({range:'XFE1'}));
  assert.throws(()=>tablePreviewQuery({range:'C1:B1'}));
});
test('CSV table keeps real cell boundaries even with quoted fake coordinates and split text',()=>{
  const source='Name,Count\n"One=two\nB2=not a separate cell",😀\n,3';
  const page=readDelimited(source,'csv',{},0,16000);
  const grid=tableRows(page);
  assert.deepEqual(grid.map(row=>row.cells.map(item=>item.text)),[
    ['','A','B'],['1','Name','Count'],['2','One=two\nB2=not a separate cell','😀'],['3','','3']]);
  assert.equal(grid[2].cells[2].address,'B2');
  assert.equal(grid[2].cells[2].target,false);
  const split=readDelimited('😀,other','csv',{},0,4);
  assert.equal(split.next,3);assert.equal(tableRows(split)[1].cells[1].text,'');
  assert.equal(tableRows(readDelimited('😀,other','csv',{},3,16000))[1].cells[1].text,'😀');
  const partial=readDelimited('12345678,other','csv',{},5,4);
  assert.equal(partial.text,'3456');assert.equal(tableRows(partial)[1].cells[1].text,'3456');
  assert.equal(tableRows(readDelimited('12345678,other','csv',{},12,16000))[1].cells[2].text,'other');
});
test('XLSX grids order sparse columns, show the citation target and do not reinterpret formulas',async()=>{
  const bytes=workbook('<row r="3"><c r="AA3"><f>1+1</f></c><c r="C3"><v>7</v></c></row><row r="6"><c r="AA6"><v>8</v></c></row>');
  const query=tablePreviewQuery({range:'Z2'});
  const page=await readOffice(bytes,'xlsx',query,0,16000,office);
  const grid=tableRows(page,'Z2');
  assert.deepEqual(grid.map(row=>row.cells.map(item=>item.text)),[
    ['','Z','AA'],['2','',''],['3','','[no cached value]'],['6','','8']]);
  assert.equal(grid[1].cells[1].target,true);
  assert.equal(grid[2].cells[2].target,false);
  assert.equal(grid[0].cells[2].address,'AA');
});
test('password, unsafe archive and missing worksheet are separate from malformed data',async()=>{
  await assert.rejects(readOffice(new Uint8Array([0xd0,0xcf]),'docx',{},0,100,office),{reason:'encrypted'});
  await assert.rejects(readOffice(workbook('<!ENTITY foo>'),'xlsx',{},0,100,office),{reason:'unsafe'});
  await assert.rejects(readOffice(workbook('<row/>'),'xlsx',{sheet:'Missing'},0,100,office),{reason:'range'});
  assert.throws(()=>readDelimited('a,b','csv',{range:'C1'},0,100),{reason:'range'});
});
