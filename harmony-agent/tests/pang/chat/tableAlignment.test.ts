// Literal numeric table alignment from fixed Android TableColumns.kt and MarkdownContent.kt.
// Neither parser content nor table geometry is changed by this presentation helper.
import test from 'node:test';
import assert from 'node:assert/strict';
import { numericTableCell, tableCellAlignment, tableCellRenderKey } from '../../../entry/src/main/ets/core/eta/markdown/markdownRendering';
import { MarkdownTable } from '../../../entry/src/main/ets/core/eta/markdown/markdownModel';
import { StreamingGfmParserSession } from '../../../entry/src/main/ets/core/eta/markdown/streamingGfmParser';

function parsed(source:string):MarkdownTable {
  const block=new StreamingGfmParserSession().parse(source,true).document.blocks[0];
  assert.equal(block.kind,'table');
  return block as MarkdownTable;
}
test('numeric table classification uses the exact whole trimmed Android literal grammar',()=>{
  // The fixed Android Table38Test examples, plus its accepted signs, currency and unit syntax.
  for(const value of ['123','¥89','7.5%','-42.9','120kg','2,100元','+￥ 3','−$4.5','€ 12','£2','12％',
    '8万','8亿','6个','5分钟','2小时','4天','3秒','10公里',' 12\tkg ','\u00a012\u3000',
    '1,,,','2.4.5']) assert.equal(numericTableCell(value),true,JSON.stringify(value));
  for(const value of ['',' ','6 号线','08:30','12 apples and pears','1e3','+','−¥','12元整','8万元','12 km/h',
    '12\u00a0kg','￥\u300012','１２','\ufeff12','12\u0085','x12','12€','12_000','12\n余']) assert.equal(numericTableCell(value),false,JSON.stringify(value));
});
test('numeric body cells override declared Start and Center, while other body and mixed headers retain them',()=>{
  const table=parsed('| A | B | C | D |\n| --- | :---: | ---: | --- |\n| 120元 | **7.5%** | time | -42.9 |\n| 95元 | words | 08:30 |  |');
  const before=JSON.stringify(table);
  assert.deepEqual(table.alignments,['Start','Center','End','Start']);
  const headers=table.header.map((cell,i)=>tableCellAlignment(table,cell,i,true));
  assert.deepEqual(headers,['End','Center','End','Start']);
  assert.deepEqual(table.rows[0].map((cell,i)=>tableCellAlignment(table,cell,i,false)),['End','End','End','End']);
  assert.deepEqual(table.rows[1].map((cell,i)=>tableCellAlignment(table,cell,i,false)),['End','Center','End','Start']);
  assert.equal(table.rows[0][1].text.text,'7.5%');
  assert.ok(table.rows[0][1].text.spans.some(span=>span.kind==='bold'));
  const keys=table.rows.flatMap(row=>row.map(tableCellRenderKey));
  assert.equal(JSON.stringify(table),before);
  assert.deepEqual(table.rows.flatMap(row=>row.map(tableCellRenderKey)),keys);
});
test('header requires at least one row and all values in that column numeric; blanks and missing cells are false',()=>{
  const table=parsed('| A | B | C |\n| :---: | --- | ---: |\n| 12 | 9 | 5 |\n| 13 |');
  assert.deepEqual(table.rows[1].map(cell=>cell.text.text),['13','','']);
  assert.deepEqual(table.header.map((cell,i)=>tableCellAlignment(table,cell,i,true)),['End','Start','End']);
  const empty={...table,rows:[]};
  assert.deepEqual(empty.header.map((cell,i)=>tableCellAlignment(empty,cell,i,true)),['Center','Start','End']);
  const missing={...table,rows:[[table.rows[0][0]]]};
  assert.deepEqual(missing.header.map((cell,i)=>tableCellAlignment(missing,cell,i,true)),['End','Start','End']);
});
