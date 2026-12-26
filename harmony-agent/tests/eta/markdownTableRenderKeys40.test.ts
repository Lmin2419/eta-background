// PANG 40, native ArkUI table cell identity regression. Synthetic markdown only.
import test from 'node:test';
import assert from 'node:assert/strict';
import { StreamingGfmParserSession } from '../../entry/src/main/ets/core/eta/markdown/streamingGfmParser';
import { tableCellRenderKey } from '../../entry/src/main/ets/core/eta/markdown/markdownRendering';
import { renderKey } from '../../entry/src/main/ets/core/eta/renderKey';
import { MarkdownTable } from '../../entry/src/main/ets/core/eta/markdown/markdownModel';
const source='| left | middle | right | fourth |\n|---|:---:|---:|---|\n| first |\n| a | b | c | d |';
const parsed=(input:string):MarkdownTable=>{
  const block=new StreamingGfmParserSession().parse(input,true).document.blocks[0];
  assert.equal(block.kind,'table');
  return block as MarkdownTable;
};
test('padded missing cells keep separate visual columns despite identical source offsets',()=>{
  const table=parsed(source),row=table.rows[0];
  assert.deepEqual(row.map(cell=>cell.text.text),['first','','','']);
  assert.equal(row[1].offset,row[2].offset);
  assert.equal(renderKey(row[1].offset,row[1]),renderKey(row[2].offset,row[2]),'previous ForEach key collision reproduced');
  assert.equal(new Set(row.map(tableCellRenderKey)).size,4);
  assert.deepEqual(table.alignments,['Start','Center','End','Start']);
  assert.equal(new Set(table.header.map(tableCellRenderKey)).size,4);
  assert.equal(new Set(table.rows[1].map(tableCellRenderKey)).size,4);
});
test('cell render identity is deterministic and changes when the same column content changes',()=>{
  const row=parsed(source).rows[0];
  const again=parsed(source).rows[0];
  assert.deepEqual(row.map(tableCellRenderKey),again.map(tableCellRenderKey));
  const modified={...row[0],text:{...row[0].text,text:'updated'}};
  assert.notEqual(tableCellRenderKey(row[0],0),tableCellRenderKey(modified,0));
  assert.notEqual(tableCellRenderKey(row[1],1),tableCellRenderKey(row[1],2));
});
