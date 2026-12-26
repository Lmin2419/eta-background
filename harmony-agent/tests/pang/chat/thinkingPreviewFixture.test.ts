// Exact fixture-only user-like send, legitimate provider deltas through the actual
// application controller; no network/service, device execution, or tool outcome.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createThinkingPreviewFixture, THINKING_PREVIEW_TRIGGER, THINKING_PREVIEW_FIRST, THINKING_PREVIEW_SECOND, THINKING_PREVIEW_ANSWER } from '../../../entry/src/main/ets/core/pang/chat/thinkingPreviewFixture';
import { recordedThinkingCount } from '../../../entry/src/main/ets/core/pang/chat/recordedThinking';
import { toTimelineEntries } from '../../../entry/src/main/ets/core/eta/agentChatTimelineEntries';
test('one explicit exact fixture send gives a genuine completed thought record and final answer, no fabricated tools or duration',{timeout:5000},async()=>{
  const f=createThinkingPreviewFixture(),c=f.controller;
  await c.initialize();assert.equal(f.requestCount(),0);
  const before=c.snapshot().chat;assert.equal(before.rows.length,0);
  c.draft(THINKING_PREVIEW_TRIGGER);await c.send();await c.runtime.idle();await c.flush();
  const state=c.snapshot().chat;
  assert.equal(state.id,before.id);assert.equal(f.requestCount(),1);assert.equal(state.active,false);
  assert.equal(state.rows.length,1);assert.equal(state.rows[0].request,THINKING_PREVIEW_TRIGGER);
  assert.equal(state.rows[0].resultStatus,'completed');
  assert.equal(state.rows[0].reasoning,THINKING_PREVIEW_FIRST+THINKING_PREVIEW_SECOND);
  assert.equal(state.rows[0].reply,THINKING_PREVIEW_ANSWER);
  const thinking=state.messages.find(m=>m.kind==='thinking');
  assert.equal(thinking?.content,THINKING_PREVIEW_FIRST+THINKING_PREVIEW_SECOND);
  assert.equal(thinking?.isStreaming,false);
  assert.equal(thinking?.id,state.rows[0].id+'-thinking');
  assert.equal(recordedThinkingCount(state.messages),1);
  assert.ok(!((thinking?.elapsedSeconds??0)>0));
  assert.ok(state.messages.every(m=>m.kind!=='tool'&&m.kind!=='toolSummary'));
  const timeline=toTimelineEntries(state.messages);
  const work=timeline.filter(e=>e.kind==='work');
  assert.equal(work.length,1);assert.deepEqual(work[0].messages,[thinking]);
  assert.equal(f.requestCount(),1);
});
test('near-match user input cannot trigger synthetic thinking data, no external fallback',{timeout:5000},async()=>{
  const f=createThinkingPreviewFixture(),c=f.controller;await c.initialize();
  c.draft('not '+THINKING_PREVIEW_TRIGGER);await c.send();await c.runtime.idle();
  const state=c.snapshot().chat;
  assert.equal(state.active,false);assert.equal(state.rows.length,1);
  assert.equal(state.rows[0].resultStatus,'failed');assert.equal(state.rows[0].reply,'');
  assert.equal(recordedThinkingCount(state.messages),0);assert.equal(f.requestCount(),1);
});
test('dedicated thinking wrapper is excluded from production routes and other preview fixtures',()=>{
  const root=new URL('../../../entry/src/main/',import.meta.url);
  const routes=JSON.parse(readFileSync(new URL('resources/base/profile/main_pages.json',root),'utf8')) as {src:string[]};
  assert.ok(!routes.src.includes('pages/PangThinkingPreview'));
  for(const name of ['Index.ets','FoundationPreview.ets','PangQueuePreview.ets']){
    const entry=readFileSync(new URL('ets/pages/'+name,root),'utf8');
    assert.ok(!entry.includes('PangThinkingPreview'));
    assert.ok(!entry.includes('thinkingPreviewFixture'));
  }
  const own=readFileSync(new URL('ets/pages/PangThinkingPreview.ets',root),'utf8');
  assert.ok(own.includes('createThinkingPreviewFixture()'));assert.ok(own.includes('AgentAppShell({'));
  assert.ok(own.includes('this.fixture.requestCount()'));
});
