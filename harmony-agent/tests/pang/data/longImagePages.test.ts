import test from 'node:test';
import assert from 'node:assert/strict';
import { boundedBitmapDimensions,layoutLongImageMemory,layoutLongImagePages,LONG_IMAGE_MAX_CHARS } from '../../../entry/src/main/ets/core/pang/data/longImageMemoryLayout';

const measure=(text:string)=>text.length*10;
test('long selections keep every original line and speaker in order while respecting device pixel bounds',()=>{
  const user='中文问题'.repeat(330),answer=Array.from({length:350},(_,i)=>'reply '+String(i));
  const blocks=[{speaker:'user' as const,text:user},{speaker:'assistant' as const,text:answer.join('\n')}];
  assert.equal(layoutLongImageMemory(blocks,measure),null);
  for(const density of [1,1.5,2,2.625,3,4]){
    const pages=layoutLongImagePages(blocks,measure,density)!;
    assert.ok(pages.length>1);
    for(const page of pages){
      assert.ok(page.height*density<=8192);
      assert.ok(boundedBitmapDimensions(Math.ceil(page.width*density),Math.ceil(page.height*density)));
      for(const block of page.blocks)for(const line of block.lines){
        assert.ok(line.y>=block.top&&line.y+line.height<=block.bottom&&block.bottom<page.height);
      }
    }
    const slices=pages.flatMap(p=>p.blocks);
    assert.equal(slices.filter(b=>b.speaker==='user').flatMap(b=>b.lines).map(l=>l.text).join(''),user);
    assert.deepEqual(slices.filter(b=>b.speaker==='assistant').flatMap(b=>b.lines).map(l=>l.text),answer);
  }
});
test('small pages stay identical, excessive selection or native failure refuses the complete article',()=>{
  const blocks=[{speaker:'assistant' as const,text:'small\n\nreply'}];
  assert.deepEqual(layoutLongImagePages(blocks,measure,2),[layoutLongImageMemory(blocks,measure)]);
  assert.equal(layoutLongImagePages(blocks,measure,0),null);
  assert.equal(layoutLongImagePages(blocks,measure,3,80),null);
  assert.equal(layoutLongImagePages(blocks,()=>NaN,2),null);
  assert.equal(layoutLongImagePages([{speaker:'user',text:'a'.repeat(LONG_IMAGE_MAX_CHARS+1)}],measure,2),null);
  assert.equal(layoutLongImagePages([{speaker:'user',text:'one\n'.repeat(1100)}],measure,3,110),null);
});
