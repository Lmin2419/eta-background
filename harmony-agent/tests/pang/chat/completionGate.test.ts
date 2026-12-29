// Agent/model/CompletionGateTest.kt @ bc970716, plus Harmony request and durable setting checks.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { WEB_TOOLS } from '../../../entry/src/main/ets/core/webTools';
import { summarizeTool,reviewCompletion,completionPrompt } from '../../../entry/src/main/ets/core/pang/chat/completionGate';
import { AgentLoop } from '../../../entry/src/main/ets/core/loop';
import { AppearanceSettingsRepository } from '../../../entry/src/main/ets/core/eta/appearanceSettings';
import type { Message,ModelClient,RunEvent } from '../../../entry/src/main/ets/core/types';
const fail=summarizeTool('file_read',{ok:false,code:'FILE_NOT_FOUND',message:'no such file'});
const ok=(name:string)=>summarizeTool(name,{ok:true});
test('last failed tool triggers once and reports the relevant error',()=>{
  const result=reviewCompletion([ok('file_list'),fail],'cannot finish',false)!;
  assert.equal(result.reason,'last_tool_failed');
  assert.match(completionPrompt(result),/FILE_NOT_FOUND.*no such file/);
  assert.equal(reviewCompletion([fail],'cannot finish',true),null);
});
test('later success of the same tool resolves all its previous failures',()=>{
  assert.equal(reviewCompletion([fail,fail,ok('file_read')],'cannot finish',false),null);
});
test('giving up matters only with an outstanding failure and no solved ending',()=>{
  const history=[fail,ok('file_list')];
  assert.equal(reviewCompletion(history,'无法完成',false)?.reason,'gave_up_after_failure');
  assert.equal(reviewCompletion(history,'file failed but fixed',false),null);
  assert.equal(reviewCompletion(history,'here is the file listing',false),null);
});
test('unconfirmed completion requests verification without repeating a submitted action',()=>{
  const outcome=summarizeTool('calendar_draft',{ok:true,data:{outcome:'UNKNOWN'}});
  const request=reviewCompletion([outcome],'已完成',false)!;
  assert.equal(request.reason,'unconfirmed_action');
  assert.match(completionPrompt(request),/不要重复执行/);
  assert.equal(reviewCompletion([outcome],'请核对',false),null);
});
test('no tools, user denial and stop codes do not request additional work',()=>{
  assert.equal(reviewCompletion([],'cannot',false),null);
  for(const code of ['NO_PROGRESS','TOOL_DISABLED','DENIED','USER_DENIED','SUBAGENT_CANCELLED','TOOL_NOT_AVAILABLE'])
    assert.equal(reviewCompletion([{...fail,code}],'failed',false),null);
});
test('summaries retain the last 300 characters, prompt includes at most five failures',()=>{
  const value=summarizeTool('file_read',{ok:false,data:{stderr:'a'.repeat(900)+'!',exit_code:127}});
  assert.equal(value.message,'a'.repeat(299)+'!');
  assert.equal(value.code,'EXIT_127');
  const request=reviewCompletion(Array.from({length:8},(_,i)=>({...fail,message:'failure-'+i})),'failed',false)!;
  assert.equal(request.failures.length,8);
  assert.doesNotMatch(completionPrompt(request),/failure-[012]/);
  assert.match(completionPrompt(request),/failure-7/);
});
test('only the reviewed answer reaches stream, journal and final result, without a second tool execution',async()=>{
  for(const enabled of [true,false]){
    const requests:Message[][]=[],events:RunEvent[]=[],journal:RunEvent[]=[];
    let executed=0;
    const model:ModelClient={cancel(){},async complete(messages,_control,onText){
      requests.push(messages);
      if(requests.length===1)return {finishReason:'tool_calls',message:{role:'assistant',content:null,tool_calls:[{id:'call',type:'function',function:{name:'file_read',arguments:'{}'}}]}};
      const content=requests.length===2?'first draft':'checked answer';
      onText?.(content);
      return {finishReason:'stop',message:{role:'assistant',content}};
    }};
    const loop=new AgentLoop(model,{invalidate(){},async execute(){executed++;return {ok:false,code:'FILE_NOT_FOUND'};}},event=>events.push(event),
      {allowDevice:false,allowedTools:['file_read'],completionReview:enabled,journal:async event=>{journal.push(event);}});
    const expected=enabled?'checked answer':'first draft';
    assert.equal(await loop.run('read'),expected);
    assert.equal(requests.length,enabled?3:2);
    assert.equal(executed,1);
    assert.deepEqual(journal.filter(event=>event.kind==='reply').map(event=>event.text),[expected]);
    assert.deepEqual(events.filter(event=>event.kind==='stream').map(event=>event.text),[expected]);
    assert.doesNotMatch(JSON.stringify([journal,events]),/交卷前复核/);
    if(enabled)assert.match(String(requests.at(-1)!.at(-1)!.content),/交卷前复核/);
  }
});
test('review defaults on for legacy settings, survives reopen and rolls back a failed write',async()=>{
  let raw='{}',failed=false;
  const make=()=>new AppearanceSettingsRepository({async read(){return raw;},async write(value){if(failed)throw Error('disk');raw=value;}},{async apply(){}});
  const prefs=make();await prefs.load();
  assert.equal(prefs.snapshot().completionReviewEnabled,true);
  await prefs.update({completionReviewEnabled:false});
  const reopened=make();await reopened.load();
  assert.equal(reopened.snapshot().completionReviewEnabled,false);
  failed=true;
  await assert.rejects(reopened.update({completionReviewEnabled:true}),/disk/);
  assert.equal(reopened.snapshot().completionReviewEnabled,false);
});

test('the persisted model settings switch governs real controller turns after restart without recording review instructions',async()=>{
  for(const enabled of [true,false]){
    const storage=()=>{let data='';return {read:async()=>data,write:async(raw:string)=>{data=raw;}};};
    const history=storage(),settings=storage(),requests:string[]=[];
    let serial=0,calls=0;
    const uuid=()=>String(++serial);
    const profiles=new ProfileRepository(storage(),{put:async()=>{},get:async()=>'',remove:async()=>{}},uuid);
    await profiles.load();
    await profiles.save({id:'',name:'Fixture',baseUrl:'https://example.invalid/v1',model:'sample',models:['sample'],streaming:false,screenshots:false,allowInsecureHttp:false},'',false);
    async function open(){
      const chats=new ConversationRepository(history,uuid),drafts=new DraftRepository(storage());
      const appearance=new AppearanceSettingsRepository(settings,{apply:async()=>{}});
      const c=new FoundationController({chats,drafts,profiles,uuid,appearance,
        load:async()=>{await chats.load();await drafts.load();await appearance.load();},
        chatTools:()=>({definitions:WEB_TOOLS,device:{invalidate(){},async execute(){calls++;return {ok:false,code:'NETWORK_ERROR'};}}}),
        transport:()=>({cancel(){},post:async(_url,_headers,body)=>{
          requests.push(body);
          if(requests.length===1)return JSON.stringify({choices:[{message:{role:'assistant',content:null,tool_calls:[
            {id:'a',type:'function',function:{name:'web_search',arguments:'{}'}}]},finish_reason:'tool_calls'}]});
          return JSON.stringify({choices:[{message:{role:'assistant',content:requests.length===2?'draft':'final'},finish_reason:'stop'}]});
        }})});
      await c.initialize();return c;
    }
    const initial=await open();
    if(!enabled)await initial.updateAppearance({completionReviewEnabled:false});
    const c=await open();
    assert.equal(c.snapshot().appearance.completionReviewEnabled,enabled);
    c.draft('initial');await c.send();await c.runtime.idle();await c.flush();
    const stored=(await open()).snapshot().chat;
    assert.equal(requests.length,enabled?3:2);
    if(enabled){
      assert.match(requests[2],/交卷前复核/);
      assert.doesNotMatch(await history.read(),/"draft"/);
    }
    assert.equal(calls,1);
    assert.deepEqual(stored.messages.filter(m=>m.kind==='user').map(m=>m.content),['initial']);
    assert.deepEqual(stored.messages.filter(m=>m.kind==='assistant').map(m=>m.content),[enabled?'final':'draft']);
    assert.doesNotMatch(await history.read(),/交卷前复核/);
  }
});
test('cancelled or invalid calendar drafts cannot trigger a new guessed appointment, service errors remain reviewable',()=>{
  for(const code of ['CANCELLED','INVALID_CALENDAR_DRAFT']){
    const failure=summarizeTool('calendar_draft',{ok:false,code});
    assert.equal(reviewCompletion([failure],'未能创建',false),null);
  }
  for(const [tool,code] of [['calendar_draft','TOOL_ERROR'],['file_write','INVALID_CALENDAR_DRAFT']]){
    const failure=summarizeTool(tool,{ok:false,code});
    assert.equal(reviewCompletion([failure],'failed',false)?.reason,'last_tool_failed');
  }
});
