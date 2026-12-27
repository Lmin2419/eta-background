// User-like explicit operations on the actual application controller, no real services.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createQueuePreviewFixture, QUEUE_PREVIEW_PARTIAL, QUEUE_PREVIEW_TRIGGER } from '../../../entry/src/main/ets/core/pang/chat/queuePreviewFixture';
import { maskPangQueuePreview } from '../../../entry/src/main/ets/core/pang/chat/queuePreview';

async function until(check:()=>boolean):Promise<void>{
  for(let i=0;i<100;i++){
    if(check())return;
    await new Promise(resolve=>setTimeout(resolve,10));
  }
  assert.fail('expected actual pending fixture response');
}

test('exact isolated queue scene keeps two real pending items, removes one and recalls the original masked item after explicit Stop',{timeout:10000},async()=>{
  const f=createQueuePreviewFixture(),c=f.controller;
  await c.initialize();
  const raw='sk-'+'fixture1'.repeat(4), masked=raw.slice(0,8)+'•'.repeat(raw.length-8);
  try{
    assert.equal(f.requestCount(),0);
    c.draft(QUEUE_PREVIEW_TRIGGER);await c.send();
    await until(()=>c.snapshot().chat.rows[0]?.reply===QUEUE_PREVIEW_PARTIAL);
    assert.equal(c.snapshot().chat.active,true);assert.equal(f.requestCount(),1);
    c.draft(raw);await c.send();
    c.draft('second queued fixture');await c.send();
    let chat=c.snapshot().chat;
    assert.equal(chat.active,true);assert.equal(chat.rows.length,1);assert.equal(f.requestCount(),1);
    assert.deepEqual(chat.queuedMessages.map(value=>value.content),[raw,'second queued fixture']);
    assert.equal(maskPangQueuePreview(chat.queuedMessages[0].content),masked);
    assert.ok(!maskPangQueuePreview(chat.queuedMessages[0].content).includes(raw));
    c.removeQueued(chat.queuedMessages[1].id);
    chat=c.snapshot().chat;
    assert.deepEqual(chat.queuedMessages.map(value=>value.content),[raw]);
    assert.equal(chat.active,true);assert.equal(f.requestCount(),1);
    c.stop();await c.runtime.idle();
    chat=c.snapshot().chat;
    assert.equal(chat.active,false);assert.equal(chat.rows[0].resultStatus,'stopped');
    assert.equal(chat.rows[0].reply,QUEUE_PREVIEW_PARTIAL);assert.equal(f.requestCount(),1);
    assert.deepEqual(chat.queuedMessages.map(value=>value.content),[raw]);
    c.recallQueued(chat.queuedMessages[0].id,'');await c.flush();
    chat=c.snapshot().chat;
    assert.equal(chat.input,raw);assert.equal(chat.queuedMessages.length,0);
    assert.equal(chat.rows.length,1);assert.equal(f.requestCount(),1);
  }finally{c.foreground(false);await c.runtime.idle();await c.flush();}
});

test('the isolated fixture does not treat arbitrary or near-match text as a queue hold',{timeout:5000},async()=>{
  const f=createQueuePreviewFixture(),c=f.controller;
  await c.initialize();
  c.draft(QUEUE_PREVIEW_TRIGGER+' is not the fixture');await c.send();await c.runtime.idle();
  const chat=c.snapshot().chat;
  assert.equal(chat.active,false);assert.equal(chat.rows.length,1);
  assert.equal(chat.rows[0].resultStatus,'failed');assert.equal(chat.rows[0].reply,'');
  assert.equal(f.requestCount(),1);
});

test('dedicated queue wrapper is absent from production route and ordinary preview remains independent',()=>{
  const root=new URL('../../../entry/src/main/',import.meta.url);
  const routes=JSON.parse(readFileSync(new URL('resources/base/profile/main_pages.json',root),'utf8')) as {src:string[]};
  assert.ok(!routes.src.includes('pages/PangQueuePreview'));
  for(const name of ['Index.ets','FoundationPreview.ets']){
    const entry=readFileSync(new URL('ets/pages/'+name,root),'utf8');
    assert.ok(!entry.includes('PangQueuePreview'));
    assert.ok(!entry.includes('queuePreviewFixture'));
  }
  const dedicated=readFileSync(new URL('ets/pages/PangQueuePreview.ets',root),'utf8');
  assert.ok(dedicated.includes('createQueuePreviewFixture()'));
  assert.ok(dedicated.includes('AgentAppShell({'));
});
