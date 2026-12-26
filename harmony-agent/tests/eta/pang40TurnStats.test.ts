import test from 'node:test';
import assert from 'node:assert/strict';
import { FoundationController } from '../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../entry/src/main/ets/core/conversations';
import { ProfileRepository } from '../../entry/src/main/ets/core/profiles';
import { DraftRepository } from '../../entry/src/main/ets/core/drafts';
import { HttpTransport } from '../../entry/src/main/ets/core/model';
import { AgentMessageUi } from '../../entry/src/main/ets/core/eta/model/conversation';

class Storage { raw='';async read(){return this.raw;}async write(raw:string){this.raw=raw;} }
async function fixture(chat=new Storage(), transport?:()=>HttpTransport) {
  let clock=1000, seq=0;
  const profiles=new ProfileRepository(new Storage(),{async get(){return '';},async put(){},async remove(){}},()=> 'p'+ ++seq);
  await profiles.load();
  const profile=await profiles.save({id:'',name:'Fixture',baseUrl:'https://fixture.invalid/v1',model:'fixture',models:['fixture'],streaming:false,screenshots:false,allowInsecureHttp:false},'',false);
  const chats=new ConversationRepository(chat,()=> 'c'+ ++seq,()=>clock);
  const drafts=new DraftRepository(new Storage());
  const controller=new FoundationController({chats,profiles,drafts,uuid:()=> 'run'+ ++seq,transport:transport||(()=>({async post(){throw Error('no network in fixture');},cancel(){}})),load:async()=>{await chats.load();await drafts.load();}});
  await controller.initialize();
  const id=controller.snapshot().chat.id;
  return {chat,chats,controller,profile,id,clock:(value:number)=>{clock=value;}};
}
function response(controller:FoundationController,id:string):AgentMessageUi {
  const message=controller.snapshot().chat.messages.find(m=>m.id===id+'-assistant');
  assert.equal(message?.kind,'assistant');
  return message as AgentMessageUi;
}
test('committed input/output usage and elapsed wall time project without inventing unknown counters',async()=>{
  const f=await fixture();
  const first=await f.chats.begin(f.id,'Synthetic first','fixture',f.profile.id,'chat');
  await f.chats.annotate(f.id,first.turnId,{usage:{input:21,output:9,total:30}});
  f.clock(1450);await f.chats.finish(f.id,first.turnId,'completed','First answer');
  f.clock(2000);const second=await f.chats.begin(f.id,'Synthetic second','fixture',f.profile.id,'chat');
  f.clock(2050);await f.chats.finish(f.id,second.turnId,'stopped','Partial second');
  const rows=f.controller.snapshot().chat.rows;
  assert.equal(rows[0].elapsedMs,450);assert.equal(rows[1].elapsedMs,50);
  assert.deepEqual(response(f.controller,first.turnId).usage,{contextTokens:null,inputTokens:21,outputTokens:9,reasoningTokens:null,cachedTokens:null});
  assert.equal(response(f.controller,second.turnId).usage,null);
  await f.controller.flush();
});
test('a recovered interrupted reply retains text but recovery time is not reported as run duration', async()=>{
  const f=await fixture();
  const begun=await f.chats.begin(f.id,'Synthetic pending','fixture',f.profile.id,'chat');
  await f.chats.progress(f.id,begun.turnId,'Partial answer');
  assert.equal(f.controller.snapshot().chat.rows[0].elapsedMs,null);
  const copy=new Storage();copy.raw=f.chat.raw;
  const reopened=await fixture(copy);
  const row=reopened.controller.snapshot().chat.rows[0];
  assert.equal(row.resultStatus,'interrupted');
  assert.equal(row.reply,'Partial answer');
  assert.equal(row.elapsedMs,null);
  assert.equal(response(reopened.controller,begun.turnId).usage,null);
});
test('completed live projection preserves committed counters and the independent cold snapshot agrees',async()=>{
  let requests=0;
  const f=await fixture(new Storage(),()=>({async post(){requests++;return JSON.stringify({choices:[{message:{role:'assistant',content:'Synthetic answer'},finish_reason:'stop'}],usage:{prompt_tokens:12,completion_tokens:3,total_tokens:15}});},cancel(){}}));
  f.controller.draft('Synthetic question');await f.controller.send();await f.controller.runtime.idle();
  const row=f.controller.snapshot().chat.rows[0];
  const usage=response(f.controller,row.id).usage;
  assert.deepEqual(usage,{contextTokens:null,inputTokens:12,outputTokens:3,reasoningTokens:null,cachedTokens:null});
  assert.equal(requests,1);
  const copy=new Storage();copy.raw=f.chat.raw;
  const reopened=await fixture(copy);
  assert.deepEqual(response(reopened.controller,row.id).usage,usage);
  assert.equal(reopened.controller.snapshot().chat.rows[0].elapsedMs,row.elapsedMs);
  assert.equal(requests,1);
  await f.controller.flush();
});
