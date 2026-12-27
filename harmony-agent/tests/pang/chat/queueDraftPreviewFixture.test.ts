import test from 'node:test';
import assert from 'node:assert/strict';
import { existsSync, readFileSync } from 'node:fs';
import { createQueuePreviewFixture, QUEUE_PREVIEW_PARTIAL, QUEUE_PREVIEW_TRIGGER } from '../../../entry/src/main/ets/core/pang/chat/queuePreviewFixture';
import { canFillSecondQueueFixture, fillSecondQueueFixtureDraft, QUEUE_SECOND_FIXTURE_DRAFT } from '../../../entry/src/main/ets/core/pang/chat/queueDraftPreviewFixture';
import { maskPangQueuePreview } from '../../../entry/src/main/ets/core/pang/chat/queuePreview';
import { ShellState } from '../../../entry/src/main/ets/core/foundation/controller';

async function until(check:()=>boolean):Promise<void>{
  for(let i=0;i<100;i++){if(check())return;await new Promise(resolve=>setTimeout(resolve,10));}
  assert.fail('expected actual pending synthetic response');
}
const raw='sk-'+'fixture1'.repeat(4);

test('test-only button fails closed until genuine one-request/one-queue state, then fills draft without send; real Send remains required',{timeout:10000},async()=>{
  const f=createQueuePreviewFixture(),c=f.controller;
  await c.initialize();
  try{
    assert.equal(fillSecondQueueFixtureDraft(f),false);
    assert.equal(f.requestCount(),0);assert.equal(c.snapshot().chat.input,'');
    c.draft(QUEUE_PREVIEW_TRIGGER);await c.send();
    await until(()=>c.snapshot().chat.rows[0]?.reply===QUEUE_PREVIEW_PARTIAL);
    assert.equal(fillSecondQueueFixtureDraft(f),false);
    c.draft(raw);await c.send();
    const before=c.snapshot();
    assert.equal(before.chat.active,true);assert.equal(f.requestCount(),1);
    assert.equal(before.chat.input,'');
    assert.deepEqual(before.chat.queuedMessages.map(item=>item.content),[raw]);
    assert.equal(canFillSecondQueueFixture(before,1),true);
    const variations:ShellState[]=[
      {...before,ready:false},{...before,busy:true},{...before,drawer:true},{...before,sheet:'models'},
      {...before,chat:{...before.chat,active:false}},
      {...before,chat:{...before.chat,profileId:'not-fixture'}},
      {...before,chat:{...before.chat,input:'original draft must stay'}},
      {...before,chat:{...before.chat,queuedMessages:[]}},
      {...before,chat:{...before.chat,queuedMessages:[...before.chat.queuedMessages,...before.chat.queuedMessages]}},
      {...before,chat:{...before.chat,queuedMessages:[{...before.chat.queuedMessages[0],content:'other'}]}},
      {...before,chat:{...before.chat,queuedMessages:[{...before.chat.queuedMessages[0],immediateInterrupt:true}]}},
      {...before,chat:{...before.chat,rows:[{...before.chat.rows[0],request:'different input'}]}}
    ];
    for(const state of variations)assert.equal(canFillSecondQueueFixture(state,1),false);
    assert.equal(canFillSecondQueueFixture(before,0),false);assert.equal(canFillSecondQueueFixture(before,2),false);
    c.draft('original draft must stay');
    assert.equal(fillSecondQueueFixtureDraft(f),false);assert.equal(c.snapshot().chat.input,'original draft must stay');
    c.draft('');
    const ready=c.snapshot();
    assert.equal(fillSecondQueueFixtureDraft(f),true);
    let state=c.snapshot().chat;
    assert.equal(state.input,QUEUE_SECOND_FIXTURE_DRAFT);assert.ok(state.inputVersion>ready.chat.inputVersion);
    assert.deepEqual(state.queuedMessages,ready.chat.queuedMessages);assert.equal(state.rows.length,1);
    assert.equal(f.requestCount(),1);assert.equal(fillSecondQueueFixtureDraft(f),false);
    // Actual user's manual Send is a separate action.
    await c.send();state=c.snapshot().chat;
    assert.deepEqual(state.queuedMessages.map(item=>item.content),[raw,QUEUE_SECOND_FIXTURE_DRAFT]);
    assert.equal(f.requestCount(),1);assert.equal(state.rows.length,1);
    assert.equal(maskPangQueuePreview(state.queuedMessages[0].content),raw.slice(0,8)+'•'.repeat(raw.length-8));
    c.removeQueued(state.queuedMessages[1].id);c.stop();await c.runtime.idle();
    state=c.snapshot().chat;
    assert.equal(state.active,false);assert.equal(state.rows[0].resultStatus,'stopped');assert.equal(f.requestCount(),1);
    assert.equal(fillSecondQueueFixtureDraft(f),false);
    c.recallQueued(state.queuedMessages[0].id,'');await c.flush();
    state=c.snapshot().chat;
    assert.equal(state.input,raw);assert.equal(state.rows.length,1);
    assert.equal(state.queuedMessages.length,0);assert.equal(f.requestCount(),1);
  }finally{c.foreground(false);await c.runtime.idle();await c.flush();}
});
test('alternate fixture is not a production, ordinary or original queue-preview route',()=>{
  const root=new URL('../../../entry/src/main/',import.meta.url);
  const routes=JSON.parse(readFileSync(new URL('resources/base/profile/main_pages.json',root),'utf8')) as {src:string[]};
  assert.ok(!routes.src.includes('pages/PangQueueDraftPreview'));
  // All three shared/original pages must exist. Other dedicated chat-line
  // wrappers may not be present on the independent shell test branch.
  for(const name of ['Index.ets','FoundationPreview.ets','PangQueuePreview.ets']){
    const entry=readFileSync(new URL('ets/pages/'+name,root),'utf8');
    assert.ok(!entry.includes('PangQueueDraftPreview'));
    assert.ok(!entry.includes('queueDraftPreviewFixture'));
  }
  for(const name of ['PangThinkingPreview.ets','PangCodeViewportPreview.ets']){
    const page=new URL('ets/pages/'+name,root);
    if(existsSync(page)){
      const entry=readFileSync(page,'utf8');
      assert.ok(!entry.includes('PangQueueDraftPreview'));
      assert.ok(!entry.includes('queueDraftPreviewFixture'));
    }
  }
  const own=readFileSync(new URL('ets/pages/PangQueueDraftPreview.ets',root),'utf8');
  assert.ok(own.includes('AgentAppShell({'));
  assert.ok(own.includes('fillSecondQueueFixtureDraft(this.fixture)'));
  assert.ok(!own.includes('.send('));
});
