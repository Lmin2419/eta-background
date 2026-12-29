// SubagentActivitySheet.kt / SubagentExecutor.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { Subagents,childDefaults } from '../../../entry/src/main/ets/core/pang/tools/subagents';
import { ChildActivity,ChildActivityFeed,appendStep,loadActivity,viewChild } from '../../../entry/src/main/ets/core/pang/tools/childActivity';
import { RunControl } from '../../../entry/src/main/ets/core/types';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';

function memory(){let data='';return {async read(){return data;},async write(value:string){data=value;}};}
const task={name:'reader',readonly:true,description:'Read',prompt:'Outline'};
async function setup(){
  const profiles=new ProfileRepository(memory(),{put:async()=>{},remove:async()=>{},get:async()=> 'private-model-key'},()=> 'test');
  await profiles.load();
  const model=await profiles.save({id:'',name:'API',baseUrl:'https://api.example/v1',model:'example',models:['example'],
    streaming:false,screenshots:false,allowInsecureHttp:false},'private-model-key',true);
  const storage=memory();
  const agents=new Subagents(storage);
  await agents.save({...childDefaults(),enabled:true,maxConcurrent:1});
  const run=(id:string,description:object,payload:string)=>agents.connect('chat',model,profiles,()=>({cancel(){},post:async()=>JSON.stringify({
    choices:[{message:{role:'assistant',content:payload},finish_reason:'stop'}],
    usage:{prompt_tokens:11,prompt_tokens_details:{cached_tokens:3},completion_tokens:7,total_tokens:18}})}),
    ()=>[],undefined,()=>id,['parent-key'])!.device.execute('subagent',{...description},new RunControl());
  return {agents,storage,run};
}

test('Home → enable subagents → read-only fork → web tool → reopen the exact tool call',async()=>{
  const c=previewController();await c.initialize();
  c.navigateHub('settings');assert.ok(c.openSettingsCategory('Tools'));assert.ok(c.openLinePage('Subagents'));
  const agents=c.ports.subagents!;
  await agents.save({...agents.snapshot(),enabled:true});
  c.back();c.back();c.navigateHub('chat');
  const state=c.snapshot(),chat=state.chat.id;
  c.runtime.start(chat,'child49',state.selectedProviderId,'示例模型');await c.runtime.idle();
  const message=c.snapshot().chat.messages.find(m=>m.kind==='tool');
  assert.ok(message&&message.kind==='tool');assert.equal(message.toolName,'subagent');
  assert.equal(message.status,'Success');
  const activity=agents.activity.get(chat,message.id,true)!;
  assert.equal(activity.status,'completed');assert.equal(activity.prompt,'整理天气预报');
  assert.ok(activity.forked&&activity.readonly);assert.equal(activity.count,1);
  assert.ok(activity.steps.some(s=>s.tool==='web_search'&&s.detail==='Fixture forecast: sunny'));
  assert.equal(activity.output,'天气预报：晴。');
  assert.equal(activity.usage?.input,27);assert.equal(activity.usage?.output,15);assert.equal(activity.usage?.cachedTokens,8);
  await agents.load();assert.deepEqual(agents.activity.get(chat,message.id,true),activity);
  assert.equal(agents.activity.get('another',message.id,true),undefined);
  await c.flush();
});
test('A resumed call does not mutate the previous report; profile and parent secrets stay redacted after reload',async()=>{
  const {agents,storage,run}=await setup();
  assert.ok((await run('first',{...task,prompt:'private-model-key parent-key'},'first answer private-model-key')).ok);
  assert.ok((await run('second',{resume:'reader',description:'Next',prompt:'follow'},'second answer parent-key')).ok);
  assert.doesNotMatch(await storage.read(),/private-model-key|parent-key/);
  const reopened=new Subagents(storage);await reopened.load();
  assert.match(reopened.activity.get('chat','first')!.output,/first answer/);
  assert.match(reopened.activity.get('chat','second')!.output,/second answer/);
  assert.ok(reopened.activity.get('chat','second')!.resumed&&reopened.activity.get('chat','second')!.readonly);
  assert.equal(reopened.activity.get('chat','second')!.usage?.input,11);
  assert.equal(agents.usageForChat('chat').input,22);
  await reopened.forget('chat');assert.doesNotMatch(await storage.read(),/first answer|second answer/);
});
test('Stopping a single child cancels only its transport and the parent still completes',async()=>{
  const c=previewController();await c.initialize();const agents=c.ports.subagents!;
  await agents.save({...childDefaults(),enabled:true});
  const state=c.snapshot(),chat=state.chat.id;
  const events:string[]=[];let detach:()=>void=()=>{};let id='';
  const off=c.subscribe(()=>{
    const message=c.snapshot().chat.messages.find(m=>m.kind==='tool');
    if(id||!message)return;
    id=message.id;
    detach=agents.activity.subscribe(chat,id,item=>{
      if(!item)return;
      events.push(item.status);
      if(item.output&&item.status==='running')agents.activity.stop(chat,id);
    });
  });
  try{
    c.runtime.start(chat,'child49stop',state.selectedProviderId,'示例模型');await c.runtime.idle();
    assert.ok(events.includes('running'));assert.equal(events.at(-1),'cancelled');
    assert.equal(agents.activity.get(chat,id)?.status,'cancelled');
    assert.equal(agents.activity.stop(chat,id),false);
    assert.equal(c.snapshot().chat.rows[0].reply,'分身已返回。');
  }finally{detach();off();await c.flush();}
});
test('Blocked tools are not executed and the per-call error survives reload',async()=>{
  const c=previewController();await c.initialize();const agents=c.ports.subagents!;
  await agents.save({...childDefaults(),enabled:true});
  const state=c.snapshot(),chat=state.chat.id;
  c.runtime.start(chat,'child49error',state.selectedProviderId,'示例模型');await c.runtime.idle();
  const message=c.snapshot().chat.messages.find(m=>m.kind==='tool')!;
  await agents.load();const item=agents.activity.get(chat,message.id,true)!;
  assert.equal(item.status,'failed');assert.equal(item.error,'CHILD_TOOL_DENIED');assert.equal(item.steps.length,0);
  await c.flush();
});
test('FIFO permits survive queued cancellation, dynamic concurrency changes and parent stop',async()=>{
  let limit=1;const gate=new ChildActivityFeed(()=>[],()=>limit);
  const a=new RunControl(),b=new RunControl(),c=new RunControl(),d=new RunControl();
  assert.ok(await gate.acquire(a));
  const queued=gate.acquire(b),third=gate.acquire(c),fourth=gate.acquire(d);
  b.stop();assert.equal(await queued,false);
  limit=2;gate.drain();assert.equal(await third,true);
  gate.release();assert.equal(await fourth,true);gate.release();gate.release();
  const stop=new RunControl();stop.stop();assert.equal(await gate.acquire(stop),false);
});
test('Android 48 live and 256 stored steps preserve omission counts and interrupt stale running snapshots',()=>{
  const row:ChildActivity={chat:'c',id:'t',name:'reader',description:'Check',prompt:'Inspect',status:'running',
    readonly:true,forked:false,resumed:false,error:'',model:'m',steps:[],count:0,omitted:0,started:1,output:'long'.repeat(15000)};
  for(let i=0;i<301;i++)appendStep(row,{id:String(i),tool:'web_search',title:'',detail:'',kind:'tool',status:i===300?'running':'completed'});
  const live=viewChild(row);
  assert.equal(live.steps.length,48);assert.equal(live.omitted,253);assert.equal(live.output.length,12000);
  const full=loadActivity(row);
  assert.equal(full.steps.length,256);assert.equal(full.omitted,45);assert.equal(full.output.length,60000);
  assert.equal(full.status,'cancelled');assert.equal(full.steps.at(-1)?.status,'cancelled');
  assert.throws(()=>loadActivity({...row,steps:[null as never]}));
});
