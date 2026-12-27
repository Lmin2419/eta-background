import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { parseBoundedDisplayMath,layoutBoundedDisplayMath,NativeMathItem,NativeMathLayout,NativeMathMeasurer } from '../../../entry/src/main/ets/core/pang/chat/boundedDisplayMath';
import { mathOperatorFixtureBlocks,MATH_OPERATOR_SAMPLE } from '../../../entry/src/main/ets/core/pang/chat/mathOperatorPreviewFixture';

const font=16;
const measure:NativeMathMeasurer=(text,size)=>({width:text.length*size*0.56,height:size*1.22});
function layout(source:string):NativeMathLayout{
  const value=layoutBoundedDisplayMath(source,font,1,measure);
  assert.ok(value,source);return value;
}
function gap(a:NativeMathItem,b:NativeMathItem):number{return b.x-a.x-a.width;}
function close(a:number,b:number):void{assert.ok(Math.abs(a-b)<1e-8,`${a} differs from ${b}`);}
function bounds(value:NativeMathLayout):void{
  for(const i of value.items)assert.ok(i.x>=-0.01&&i.y>=-0.01&&i.x+i.width<=value.width+0.01&&i.y+i.height<=value.height+0.01);
}
test('fixed Android n \\ge 10 sample admits actual relation aliases, without inventing a new glyph',()=>{
  assert.deepEqual(parseBoundedDisplayMath('n \\ge 10'),parseBoundedDisplayMath('n \\geq 10'));
  assert.deepEqual(parseBoundedDisplayMath('x \\le y'),parseBoundedDisplayMath('x \\leq y'));
  assert.deepEqual(parseBoundedDisplayMath('x \\ne y'),parseBoundedDisplayMath('x \\neq y'));
  const value=layout('n \\ge 10'),[n,relation,one,zero]=value.items;
  assert.deepEqual(value.items.map(i=>i.text),['n','≥','1','0']);
  const ordinaryGap=gap(one,zero);
  close(gap(n,relation)-ordinaryGap,font*5/18);
  close(gap(relation,one)-ordinaryGap,font*5/18);
  bounds(value);
});
test('binary signs gain medium measured gaps, unary signs and adjacent digits do not',()=>{
  const value=layout('-x+1'),[minus,x,plus,one]=value.items;
  assert.deepEqual(value.items.map(i=>i.text),['−','x','+','1']);
  const normal=gap(...(layout('x1').items as [NativeMathItem,NativeMathItem]));
  close(gap(minus,x),normal);
  close(gap(x,plus)-normal,font*4/18);
  close(gap(plus,one)-normal,font*4/18);
  const afterRelation=layout('x=-1').items;
  close(gap(afterRelation[1],afterRelation[2])-normal,font*5/18);
  close(gap(afterRelation[2],afterRelation[3]),normal);
  const withinDelimiter=layout('(-x)').items;
  close(gap(withinDelimiter[0],withinDelimiter[1]),normal);
  close(gap(withinDelimiter[1],withinDelimiter[2]),normal);
  bounds(value);
});
test('structural operator glue scales with host text size and remains bounded in nested fractions',()=>{
  const source='\\frac{n \\ge 10}{-x+1}';
  const value=layout(source);
  const larger=layoutBoundedDisplayMath(source,font,2,(text,size)=>({width:2*measure(text,size).width,height:2*measure(text,size).height}));
  assert.ok(larger);bounds(value);bounds(larger);
  close(larger.width,value.width*2);
  close(larger.height,value.height*2);
  assert.deepEqual(larger.items.map(i=>i.text),value.items.map(i=>i.text));
  for(let i=0;i<value.items.length;i++){
    close(larger.items[i].x,value.items[i].x*2);close(larger.items[i].y,value.items[i].y*2);
  }
});
test('the actual static Markdown fixture renders two supported native math blocks and exact unsupported source fallback',()=>{
  const blocks=mathOperatorFixtureBlocks();assert.equal(blocks.length,3);
  const sources=['$$n \\ge 10$$','$$-x+1$$','$$\\sqrt{w}$$'];
  for(let i=0;i<3;i++){
    const b=blocks[i];assert.equal(b.kind,'code');if(b.kind!=='code')assert.fail('display math expected');
    assert.equal(b.offset,MATH_OPERATOR_SAMPLE.indexOf(sources[i]));assert.equal(b.rawSource,sources[i]);
    if(i===2){assert.equal(parseBoundedDisplayMath(b.text.text),null);assert.equal(layoutBoundedDisplayMath(b.text.text,font,1,measure),null);}
    else{assert.ok(layoutBoundedDisplayMath(b.text.text,font,1,measure));}
  }
  for(const raw of ['\\sqrt{z}','\\sqrt{w}','\\sum_{i=0}^{n}','\\geqslant','\\nefoo','\\text{raw}','\\href{example}{x}']){
    assert.equal(parseBoundedDisplayMath(raw),null,raw);
  }
  const base=new URL('../../../entry/src/main/',import.meta.url);
  const profile=JSON.parse(readFileSync(new URL('resources/base/profile/main_pages.json',base),'utf8')) as {src:string[]};
  assert.ok(!profile.src.includes('pages/PangMathOperatorPreview'));
  const wrapper=readFileSync(new URL('ets/pages/PangMathOperatorPreview.ets',base),'utf8');
  assert.ok(wrapper.includes('MarkdownBlocks({blocks:this.blocks'));
});
