import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { codeViewportFixtureBlocks, codeViewportFixtureText } from '../../../entry/src/main/ets/core/pang/chat/codeViewportFixture';
import { ordinaryCodePreview } from '../../../entry/src/main/ets/core/pang/chat/codePreview';

test('actual parser fixture is exactly one inert text code card with 22 lines and a real horizontal overflow candidate',()=>{
  const source=codeViewportFixtureText(),blocks=codeViewportFixtureBlocks();
  assert.equal(blocks.length,1);const block=blocks[0];
  assert.equal(block.kind,'code');if(block.kind!=='code')throw Error('expected code');
  assert.equal(block.language,'text');assert.equal(block.isMath,false);
  assert.equal(block.text.text,source);assert.deepEqual(block.text.spans,[]);
  const lines=source.split('\n');assert.equal(lines.length,22);
  assert.ok(lines[2].length>160);assert.ok(lines[2].endsWith('LONG-END-MARKER'));
  for(let i=0;i<lines.length;i++)assert.ok(lines[i].startsWith('Code fixture line '+String(i+1).padStart(2,'0')));
  const collapsed=ordinaryCodePreview(block.text.text,false);
  assert.equal(collapsed.split('\n').length,20);
  assert.ok(collapsed.includes('Code fixture line 20'));assert.ok(!collapsed.includes('Code fixture line 21'));
  assert.equal(ordinaryCodePreview(block.text.text,true),source);
  assert.ok(source.includes('Code fixture line 21')&&source.includes('Code fixture line 22'));
  assert.equal(ordinaryCodePreview(block.text.text,false),collapsed);
  assert.equal(block.text.text,source); // full source remains available for the existing explicit copy action
});
test('the fixture wrapper reuses the real renderer but is not a production or other preview page',()=>{
  const root=new URL('../../../entry/src/main/',import.meta.url);
  const routes=JSON.parse(readFileSync(new URL('resources/base/profile/main_pages.json',root),'utf8')) as {src:string[]};
  assert.ok(!routes.src.includes('pages/PangCodeViewportPreview'));
  for(const name of ['Index.ets','FoundationPreview.ets','PangQueuePreview.ets','PangThinkingPreview.ets']){
    const entry=readFileSync(new URL('ets/pages/'+name,root),'utf8');
    assert.ok(!entry.includes('PangCodeViewportPreview'));
    assert.ok(!entry.includes('codeViewportFixture'));
  }
  const own=readFileSync(new URL('ets/pages/PangCodeViewportPreview.ets',root),'utf8');
  assert.ok(own.includes('MarkdownBlocks({blocks:this.blocks'));
  assert.ok(own.includes('codeViewportFixtureBlocks()'));
});
