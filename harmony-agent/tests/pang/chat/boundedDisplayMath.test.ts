import test from 'node:test';
import assert from 'node:assert/strict';
import { layoutBoundedDisplayMath,parseBoundedDisplayMath,NativeMathLayout,NativeMathMeasurer } from '../../../entry/src/main/ets/core/pang/chat/boundedDisplayMath';
const measure:NativeMathMeasurer=(text,font)=>({width:text.length*font*0.56,height:font*1.22});
function bounded(layout:NativeMathLayout):void{
  for(const item of layout.items){assert.ok(item.x>=-0.01&&item.y>=-0.01);assert.ok(item.x+item.width<=layout.width+0.01);assert.ok(item.y+item.height<=layout.height+0.01);}
}
test('closed fraction and scripts parse structurally; TeX single-token script and known math symbols stay distinct',()=>{
  const value=parseBoundedDisplayMath('\\frac{a+b}{c_d}');assert.equal(value?.kind,'fraction');
  if(value?.kind==='fraction'){
    assert.deepEqual(value.numerator,{kind:'sequence',children:[{kind:'glyph',text:'a'},{kind:'glyph',text:'+'},{kind:'glyph',text:'b'}]});
    assert.deepEqual(value.denominator,{kind:'scripts',base:{kind:'glyph',text:'c'},superscript:null,subscript:{kind:'glyph',text:'d'}});
  }
  assert.deepEqual(parseBoundedDisplayMath('x^2_1'),{kind:'scripts',base:{kind:'glyph',text:'x'},superscript:{kind:'glyph',text:'2'},subscript:{kind:'glyph',text:'1'}});
  assert.deepEqual(parseBoundedDisplayMath('\\alpha-\\beta'),{kind:'sequence',children:[{kind:'glyph',text:'α'},{kind:'glyph',text:'−'},{kind:'glyph',text:'β'}]});
  assert.deepEqual(parseBoundedDisplayMath('x^12'),{kind:'sequence',children:[{kind:'scripts',base:{kind:'glyph',text:'x'},superscript:{kind:'glyph',text:'1'},subscript:null},{kind:'glyph',text:'2'}]});
});
test('fraction emits a genuine horizontal rule, with measured numerator above and denominator below without overlap',()=>{
  const layout=layoutBoundedDisplayMath('\\frac{a+b}{c}',16,1,measure)!;assert.ok(layout);
  const rule=layout.items.find(item=>item.kind==='rule')!;assert.ok(rule.width>0&&rule.height>0);
  const numerator=layout.items.filter(item=>['a','+','b'].includes(item.text));const den=layout.items.find(item=>item.text==='c')!;
  assert.equal(numerator.length,3);for(const glyph of numerator)assert.ok(glyph.y+glyph.height<rule.y);
  assert.ok(den.y>rule.y+rule.height);assert.ok(den.x>rule.x);assert.equal(rule.width,layout.width);
  bounded(layout);
});
test('super- and subscript use smaller distinct native text boxes positioned right of base without collision',()=>{
  const layout=layoutBoundedDisplayMath('x_1^2',16,1,measure)!;assert.ok(layout);
  const x=layout.items.find(i=>i.text==='x')!,sup=layout.items.find(i=>i.text==='2')!,sub=layout.items.find(i=>i.text==='1')!;
  assert.ok(sup.fontSize<x.fontSize&&sub.fontSize<x.fontSize);assert.ok(sup.x>=x.x+x.width&&sub.x>=x.x+x.width);
  assert.ok(sup.y<x.y&&sub.y>x.y);assert.ok(sup.y+sup.height<sub.y);bounded(layout);
});
test('nested supported fractions preserve all measured ink; 200% host scale keeps every box inside the canvas',()=>{
  const source='\\frac{x^2}{\\frac{1}{2}}';
  const normal=layoutBoundedDisplayMath(source,16,1,measure)!;assert.ok(normal);bounded(normal);
  const double=layoutBoundedDisplayMath(source,16,2,(text,font)=>({width:2*measure(text,font).width,height:2*measure(text,font).height}))!;
  assert.ok(double);bounded(double);assert.equal(double.items.filter(item=>item.kind==='rule').length,2);assert.ok(double.width>normal.width&&double.height>normal.height);
});
test('unsupported or malformed formulas fail closed before measurement, retaining the caller full-source fallback',()=>{
  let calls=0;const m:NativeMathMeasurer=()=>{calls++;return {width:10,height:10};};
  for(const raw of ['','x^^2','x^2^3','x_','\\frac{}{b}','\\frac{a}{b','x}','x^{}','\\sqrt{x}','\\sum_{i=0}^{n}','\\begin{matrix}a&b\\end{matrix}','\\text{raw}','\\href{example}{x}','\\includegraphics{x}','\\def\\x{1}','x'.repeat(257),'{{{{{{{x}}}}}}}']){
    assert.equal(parseBoundedDisplayMath(raw),null,raw);assert.equal(layoutBoundedDisplayMath(raw,16,1,m),null,raw);
  }
  assert.equal(calls,0);
});
test('unusable host measurements or layout bounds fail closed, rather than approximate missing glyph layouts',()=>{
  assert.equal(layoutBoundedDisplayMath('x^2',16,1,()=>({width:NaN,height:1})),null);
  assert.equal(layoutBoundedDisplayMath('x',16,1,()=>({width:0,height:2})),null);
  assert.equal(layoutBoundedDisplayMath('abc',16,1,()=>({width:4000,height:1})),null);
  assert.equal(layoutBoundedDisplayMath('x',16,1,()=>{throw Error('measure unavailable');}),null);
  assert.equal(layoutBoundedDisplayMath('x',16,0,measure),null);
});

test('approved static preview host supplies the actual Markdown parser two separate display blocks and full source fallback',async()=>{
  const {displayMathFixtureBlocks,codeViewportFixtureBlocks}=await import('../../../entry/src/main/ets/core/pang/chat/codeViewportFixture');
  const blocks=displayMathFixtureBlocks();assert.equal(blocks.length,2);
  const [supported,unsupported]=blocks;assert.equal(supported.kind,'code');assert.equal(unsupported.kind,'code');
  if(supported.kind==='code'&&unsupported.kind==='code'){
    assert.equal(supported.offset,0);assert.equal(unsupported.offset,21);
    assert.equal(supported.rawSource,'$$\\frac{x^2}{y_1}$$');assert.equal(unsupported.rawSource,'$$\\sqrt{z}$$');
    const layout=layoutBoundedDisplayMath(supported.text.text,16,1,measure)!;assert.deepEqual(layout.items.map(i=>i.kind==='rule'?'rule':i.text),['x','2','rule','y','1']);
    assert.equal(layoutBoundedDisplayMath(unsupported.text.text,16,1,measure),null);
  }else assert.fail('expected exact closed math blocks');
  const old=codeViewportFixtureBlocks();assert.equal(old.length,1);assert.equal(old[0].kind,'code');
});
