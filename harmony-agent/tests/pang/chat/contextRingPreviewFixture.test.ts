import test from 'node:test';
import assert from 'node:assert/strict';
import { existsSync,readFileSync,readdirSync } from 'node:fs';
import { createContextRingPreviewFixture,CONTEXT_LOW_FIXTURE_TRIGGER,CONTEXT_KNOWN_FIXTURE_TRIGGER,CONTEXT_FIXTURE_WINDOW,CONTEXT_LOW_FIXTURE_REPLY,CONTEXT_KNOWN_FIXTURE_REPLY } from '../../../entry/src/main/ets/core/pang/chat/contextRingPreviewFixture';
import { contextNumberFallback,pangContextRing } from '../../../entry/src/main/ets/core/pang/chat/contextRing';
import { formatContextUsage } from '../../../entry/src/main/ets/core/eta/modelPicker';

test('actual explicit two synthetic context measurements preserve identity, 29.99 hidden, 30 visible, no compaction or extra request',{timeout:5000},async()=>{
  const f=createContextRingPreviewFixture(),c=f.controller;
  await c.initialize();
  const initial=c.snapshot();
  assert.equal(initial.runtimePreferences.autoCompactionEnabled,false);
  assert.equal(f.requestCount(),0);
  assert.deepEqual(initial.contextUsage,{contextTokens:null,contextWindow:CONTEXT_FIXTURE_WINDOW});
  assert.equal(pangContextRing(initial.contextUsage),null);
  c.draft(CONTEXT_LOW_FIXTURE_TRIGGER);await c.send();await c.runtime.idle();await c.flush();
  const low=c.snapshot();
  assert.equal(low.runtimePreferences.autoCompactionEnabled,false);
  assert.equal(f.requestCount(),1);
  assert.equal(low.chat.rows.length,1);assert.equal(low.chat.rows[0].resultStatus,'completed');
  assert.equal(low.chat.rows[0].reply,CONTEXT_LOW_FIXTURE_REPLY);
  assert.deepEqual(low.contextUsage,{contextTokens:2999,contextWindow:10000});
  assert.equal(pangContextRing(low.contextUsage),null);
  c.draft(CONTEXT_KNOWN_FIXTURE_TRIGGER);await c.send();await c.runtime.idle();await c.flush();
  const known=c.snapshot();
  assert.equal(known.runtimePreferences.autoCompactionEnabled,false);assert.equal(known.chat.id,initial.chat.id);
  assert.equal(known.chat.rows.length,2);assert.deepEqual(known.chat.rows[0],low.chat.rows[0]);
  assert.equal(known.chat.rows[1].reply,CONTEXT_KNOWN_FIXTURE_REPLY);
  assert.equal(known.chat.rows[1].resultStatus,'completed');
  assert.equal(f.requestCount(),2);
  assert.deepEqual(known.contextUsage,{contextTokens:3000,contextWindow:10000});
  assert.deepEqual(pangContextRing(known.contextUsage),{progress:0.3,percent:30});
  assert.equal(formatContextUsage(known.contextUsage,{format:contextNumberFallback}),'3K / 10K tokens · 30.0%');
  assert.equal(c.ports.chats.get(known.chat.id)?.modelCheckpoint,undefined);
  assert.equal(c.ports.chats.get(known.chat.id)?.turns.length,2);
  assert.equal(f.requestCount(),2);
});
test('wrong input cannot trigger fixed measured context, no real fallback or implicit replay',{timeout:5000},async()=>{
  const f=createContextRingPreviewFixture(),c=f.controller;await c.initialize();
  c.draft(CONTEXT_KNOWN_FIXTURE_TRIGGER);await c.send();await c.runtime.idle();
  assert.equal(f.requestCount(),1);assert.equal(c.snapshot().chat.rows[0].resultStatus,'failed');
  assert.equal(pangContextRing(c.snapshot().contextUsage),null);
});
test('numeric fallback preserves real decimals and integers, not missing data',()=>{
  assert.equal(contextNumberFallback(3,0,2,false),'3');
  assert.equal(contextNumberFallback(30,1,1,true),'30.0');
  assert.equal(contextNumberFallback(31.234,0,2,false),'31.23');
  assert.equal(contextNumberFallback(10000,0,0,true),'10,000');
  assert.equal(contextNumberFallback(NaN,0,0,false),'');
  assert.equal(contextNumberFallback(1,0,3,false),'');
});
interface ResourceEntry{name:string;value:string;}
interface ResourceFile{string?:ResourceEntry[];}
test('canonical context usage accessibility labels unique and dedicated wrapper is not registered in production or old fixtures',()=>{
  const root=new URL('../../../entry/src/main/',import.meta.url);
  const routes=JSON.parse(readFileSync(new URL('resources/base/profile/main_pages.json',root),'utf8')) as {src:string[]};
  assert.ok(!routes.src.includes('pages/PangContextRingPreview'));
  for(const name of ['Index.ets','FoundationPreview.ets']){
    const entry=readFileSync(new URL('ets/pages/'+name,root),'utf8');
    assert.ok(!entry.includes('PangContextRingPreview'));assert.ok(!entry.includes('contextRingPreviewFixture'));
  }
  for(const name of ['PangQueuePreview.ets','PangThinkingPreview.ets','PangCodeViewportPreview.ets','PangQueueDraftPreview.ets']){
    const page=new URL('ets/pages/'+name,root);
    if(existsSync(page)){const entry=readFileSync(page,'utf8');assert.ok(!entry.includes('PangContextRingPreview'));assert.ok(!entry.includes('contextRingPreviewFixture'));}
  }
  const expected:Record<string,string>={base:'上下文已用 %1$d%%',en_US:'Context %1$d%% used',zh_Hant:'上下文已用 %1$d%%'};
  for(const locale of Object.keys(expected)){
    const folder=new URL('resources/'+locale+'/element/',root);
    const all=readdirSync(folder).filter(f=>f.endsWith('.json')).flatMap(f=>(JSON.parse(readFileSync(new URL(f,folder),'utf8')) as ResourceFile).string||[]);
    assert.deepEqual(all.filter(x=>x.name==='context_usage_ring'),[{name:'context_usage_ring',value:expected[locale]}]);
  }
});

// Native ArkUI does not collapse Android's literal percent escape (%%). Keep
// the canonical fixed reference intact; pass the measured percent as one String.
test('native ring label uniquely adapts the canonical Android percent escape without changing wording',()=>{
  const root=new URL('../../../entry/src/main/',import.meta.url);
  for(const locale of ['base','en_US','zh_Hant']){
    const folder=new URL('resources/'+locale+'/element/',root);
    const all=readdirSync(folder).filter(f=>f.endsWith('.json')).flatMap(f=>(JSON.parse(readFileSync(new URL(f,folder),'utf8')) as ResourceFile).string||[]);
    const canonical=all.filter(x=>x.name==='context_usage_ring');
    assert.equal(canonical.length,1);
    const native=all.filter(x=>x.name==='pang_context_usage_ring_label');
    assert.deepEqual(native,[{name:'pang_context_usage_ring_label',value:canonical[0].value.replace('%1$d%%','%1$s')}]);
    for(const percent of [30,95,100]){
      assert.equal(native[0].value.replace('%1$s',String(percent)+'%'),canonical[0].value.replace('%1$d%%',String(percent)+'%'));
    }
  }
  const component=readFileSync(new URL('ets/ui/eta/components/AgentChatModelControls.ets',root),'utf8');
  assert.ok(component.includes(".accessibilityText($r('app.string.pang_context_usage_ring_label',String(this.percent())+'%'))"));
});
