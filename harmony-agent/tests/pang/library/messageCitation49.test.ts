import test from 'node:test';
import assert from 'node:assert/strict';
import { currentCitation,inlineCitationSpans } from '../../../entry/src/main/ets/core/pang/chat/messageCitation';
import { formulaSelection,FormulaSpan } from '../../../entry/src/main/ets/core/pang/chat/inlineFormula';

const [a,b]=[{url:'https://weather.example',title:'forecast'},{url:'https://wind.example',title:'wind'}];
const plain=(text:string,url=''):FormulaSpan=>({text,url,key:JSON.stringify([text,url]),code:false,strike:false,italic:false,bold:false,visible:true});
test('the actual source determines marker order, and copy reconstructs the original bracketed text',()=>{
  const original='News [2][1], skip [3] [0] [01] [10000] [1]';
  const spans=inlineCitationSpans([plain(original)],[a,b]);
  assert.deepEqual(spans.filter(s=>s.number).map(s=>s.destination),[b.url,a.url,a.url]);
  assert.equal(new Set(spans.map(s=>s.key)).size,spans.length);
  const rendered=spans.map(s=>s.text).join('');
  assert.equal(formulaSelection(spans,0,rendered.length,rendered),original);
  assert.ok(rendered.includes('skip [3] [0] [01] [10000]'));
});
test('bare links and provider annotations require the exact URL, leave code, formulas, descriptive links and hidden text alone',()=>{
  const untouched=[plain('weather [1]',a.url),plain('[1]','https://else.example'),plain('[2]',a.url),
    {...plain('[1]'),code:true},{...plain('[1]'),visible:false},{...plain('[1]'),source:'$[1]$'},plain('https://weather.example')];
  assert.deepEqual(inlineCitationSpans(untouched,[a,b]),untouched);
  assert.deepEqual(inlineCitationSpans([plain(b.url,b.url),plain('[1]',a.url)],[a,b]).map(s=>s.number),[2,1]);
  assert.deepEqual(inlineCitationSpans([plain('[1]')],[]),[plain('[1]')]);
});
test('a visible source menu becomes inert if its message, source order or URL was replaced',()=>{
  const spans=inlineCitationSpans([plain('[2]')],[a,b]);
  assert.deepEqual(currentCitation(spans[0],spans,[a,b]),b);
  assert.equal(currentCitation(spans[0],[],[a,b]),undefined);
  assert.equal(currentCitation(spans[0],spans,[b,a]),undefined);
  assert.equal(currentCitation(spans[0],spans,[a]),undefined);
  assert.equal(inlineCitationSpans([plain('[1]')],[{url:'javascript:bad',title:'bad'}])[0].number,undefined);
});
