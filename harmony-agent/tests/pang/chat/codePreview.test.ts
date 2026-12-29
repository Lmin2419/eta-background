// Ported available original CodePreview38Test boundaries, preserving source text.
// The RaTeX engine and syntax paint are separate and are not claimed here.
import test from 'node:test';
import assert from 'node:assert/strict';
import { codePreviewEnd, ordinaryCodePreview } from '../../../entry/src/main/ets/core/pang/chat/codePreview';
import { StreamingGfmParserSession } from '../../../entry/src/main/ets/core/eta/markdown/streamingGfmParser';

test('ordinary code previews at exactly twenty lines, expansion and full-source copy retain literal whitespace',()=>{
  const twenty=Array.from({length:20},(_,i)=>'    val n = '+(i+1)+' // count').join('\n');
  assert.equal(codePreviewEnd(twenty),twenty.length);
  const raw=twenty+'\n    println("// quoted")\n';
  assert.equal(codePreviewEnd(raw),twenty.length);
  assert.equal(ordinaryCodePreview(raw,false),twenty);
  assert.equal(ordinaryCodePreview(raw,true),raw);
  assert.equal(ordinaryCodePreview('',false),'');
  const huge='def f(): pass\n'.repeat(3000);
  assert.equal(ordinaryCodePreview(huge,false).split('\n').length,20);
  assert.equal(ordinaryCodePreview(huge,true),huge);
});
test('actual completed Markdown code block is literal and immutable across fold/expand; math source remains distinguishable',()=>{
  const source=Array.from({length:21},(_,i)=>'  literal *markdown* '+String(i)).join('\n');
  const document=new StreamingGfmParserSession().parse('```text\n'+source+'\n```\n\n$$x^2$$',true).document;
  const blocks=document.blocks;
  assert.equal(blocks[0].kind,'code');
  if(blocks[0].kind!=='code')throw Error('expected ordinary code');
  const code=blocks[0];
  assert.equal(code.isMath,false);assert.equal(code.text.text,source);
  const before=JSON.stringify(code);
  assert.equal(ordinaryCodePreview(code.text.text,false),source.split('\n').slice(0,20).join('\n'));
  assert.equal(ordinaryCodePreview(code.text.text,true),source);
  assert.equal(JSON.stringify(code),before);
  assert.equal(blocks[1].kind,'code');
  if(blocks[1].kind!=='code')throw Error('expected source math');
  assert.equal(blocks[1].isMath,true);assert.equal(blocks[1].text.text,'x^2');
});

import { codeReadingPosition } from '../../../entry/src/main/ets/core/pang/chat/codePreview';
test('code reading position distinguishes two middle sections even if both ends are clipped',()=>{
  assert.equal(codeReadingPosition(0,560,560),-1);
  assert.equal(codeReadingPosition(100,2050,0),-1);
  assert.equal(codeReadingPosition(Number.NaN,2050,560),-1);
  assert.equal(codeReadingPosition(0,2060,560),0);
  assert.equal(codeReadingPosition(750,2060,560),50);
  assert.equal(codeReadingPosition(180,2060,560),12);
  assert.equal(codeReadingPosition(-300,2060,560),20);
  assert.equal(codeReadingPosition(1590,2060,560),100);
});
