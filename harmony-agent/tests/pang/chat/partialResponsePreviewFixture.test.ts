import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createPartialResponsePreviewFixture,A3_PRIOR_REQUEST,A3_PRIOR_REPLY,A3_PARTIAL_REQUEST,A3_PARTIAL_REPLY } from '../../../entry/src/main/ets/core/pang/chat/partialResponsePreviewFixture';

test('exact synthetic own-app fixture yields a visible live partial and an explicit disconnect leaves history, no replay',{timeout:10000},async()=>{
  const f=createPartialResponsePreviewFixture(),c=f.controller;
  await c.initialize();
  assert.equal(f.requestCount(),0);assert.equal(f.disconnectReady(),false);
  f.disconnect();assert.equal(f.requestCount(),0);
  try{
    c.draft(A3_PRIOR_REQUEST);await c.send();await c.runtime.idle();await c.flush();
    const prior=c.snapshot().chat.rows[0],id=c.snapshot().chat.id;
    assert.equal(prior.resultStatus,'completed');assert.equal(prior.reply,A3_PRIOR_REPLY);
    c.draft(A3_PARTIAL_REQUEST);await c.send();
    for(let i=0;i<100&&c.snapshot().chat.rows[1]?.reply!==A3_PARTIAL_REPLY;i++){
      await new Promise(resolve=>setTimeout(resolve,20));
    }
    const live=c.snapshot().chat;
    assert.equal(live.id,id);assert.equal(live.active,true);assert.equal(live.rows[1]?.reply,A3_PARTIAL_REPLY);
    assert.equal(f.requestCount(),2);assert.equal(f.disconnectReady(),true);
    f.disconnect();await c.runtime.idle();await c.flush();
    const ended=c.snapshot().chat;
    assert.equal(ended.active,false);assert.equal(ended.id,id);assert.equal(ended.rows.length,2);
    assert.deepEqual(ended.rows[0],prior);assert.equal(ended.rows[1].reply,A3_PARTIAL_REPLY);
    assert.equal(ended.rows[1].resultStatus,'failed');assert.match(ended.rows[1].notice,/已保留收到的部分内容，不代表任务已完成/);
    assert.match(ended.rows[1].notice,/不会自动重复执行/);
    assert.equal(c.ports.chats.get(id)?.turns[1].reply,A3_PARTIAL_REPLY);
    assert.equal(c.ports.chats.get(id)?.turns[1].status,'failed');
    // The actual sidebar consumes paneGroups, not the selected title alone.
    // The fixture must provide a date context for its persisted records.
    const stored=c.ports.chats.get(id)!;
    assert.equal(stored.title,A3_PRIOR_REQUEST);
    assert.ok(Number.isFinite(stored.updatedAt)&&stored.updatedAt>=stored.createdAt);
    const sidebar=ended.id===id?c.snapshot().paneGroups.flatMap(group=>group.items):[];
    assert.deepEqual(sidebar.map(row=>[row.id,row.title,row.updatedAtMillis]),[[id,A3_PRIOR_REQUEST,stored.updatedAt]]);
    assert.equal(f.disconnectReady(),false);f.disconnect();assert.equal(f.requestCount(),2);
  }finally{f.disconnect();await c.runtime.idle();await c.flush();}
});
test('out-of-sequence explicit synthetic text is refused instead of generating a fake successful reply', {timeout:5000},async()=>{
  const f=createPartialResponsePreviewFixture(),c=f.controller;await c.initialize();
  c.draft(A3_PARTIAL_REQUEST);await c.send();await c.runtime.idle();
  assert.equal(f.requestCount(),1);assert.equal(c.snapshot().chat.rows[0].resultStatus,'failed');assert.equal(f.disconnectReady(),false);
  assert.equal(c.snapshot().chat.rows[0].reply,'');
});
test('only the dedicated fixture renders the actual app shell; no production registration',()=>{
  const root=new URL('../../../entry/src/main/',import.meta.url);
  const routes=JSON.parse(readFileSync(new URL('resources/base/profile/main_pages.json',root),'utf8')) as {src:string[]};
  assert.ok(!routes.src.includes('pages/PangPartialResponsePreview'));
  for(const name of ['Index.ets','FoundationPreview.ets','PangContextRingPreview.ets','PangThinkingPreview.ets','PangCodeViewportPreview.ets']){
    const source=readFileSync(new URL('ets/pages/'+name,root),'utf8');
    assert.ok(!source.includes('partialResponsePreviewFixture'));
  }
  const wrapper=readFileSync(new URL('ets/pages/PangPartialResponsePreview.ets',root),'utf8');
  assert.ok(wrapper.includes('AgentAppShell({state:this.state'));
});
