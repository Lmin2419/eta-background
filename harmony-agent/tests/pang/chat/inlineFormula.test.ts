import test from 'node:test';
import assert from 'node:assert/strict';
import { MarkdownDocumentBuilder } from '../../../entry/src/main/ets/core/eta/markdown/markdownDocumentBuilder';
import { inlineFormulaSpans,formulaSelection } from '../../../entry/src/main/ets/core/pang/chat/inlineFormula';

function render(source:string,original=source){
  const p=new MarkdownDocumentBuilder().build(source,true,undefined,original).blocks[0];
  assert.ok(p.kind==='paragraph');
  const ranges=p.inlineMathSources||[];
  const spans=inlineFormulaSpans(p.text,p.text.text.length,ranges);
  const text=spans.map(s=>s.text).join('');
  assert.equal(inlineFormulaSpans(p.text,1,ranges).map(s=>s.text).join(''),p.text.text);
  return {spans,text,copy:(a:number,b:number)=>formulaSelection(spans,a,b,text.slice(a,b))};
}
test('A4 inline math and adjacent styles stay in one paragraph, source units round trip',()=>{
  const r=render('**能量** $E=mc^2$，$x_1$。');
  assert.equal(r.text,'能量 E=mc²，x₁。');assert.ok(r.spans[0].bold);
  assert.equal(r.copy(0,r.text.length),'能量 $E=mc^2$，$x_1$。');
  assert.equal(r.copy(7,8),'$E=mc^2$');
  assert.equal(r.copy(1,3),'量 ');
  assert.equal(formulaSelection(r.spans,7,8,'stale'),'stale');
});
test('A4 paren delimiters survive normalized input, unsupported commands and code are literal',()=>{
  const src='前 \\(\\frac{1}{2}\\) 后';
  const r=render('前 $$\\frac{1}{2}$$ 后',src);
  assert.equal(r.text,'前 1⁄2 后');assert.equal(r.copy(0,r.text.length),src);
  assert.equal(render('前 $\\unknown{x}$ 后').text,'前 $\\unknown{x}$ 后');
  assert.equal(render('前 `$x^2$` 后').spans.some(s=>s.source),false);
});
