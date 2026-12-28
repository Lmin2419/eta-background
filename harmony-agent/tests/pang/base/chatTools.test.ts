import test from 'node:test';
import assert from 'node:assert/strict';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ChatTools, combineChatTools } from '../../../entry/src/main/ets/core/foundation/chatTools';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { WEB_TOOLS } from '../../../entry/src/main/ets/core/webTools';

const memory=()=>{let raw='';return {read:async()=>raw,write:async(value:string)=>{raw=value;}};};
const reply=(message:object,finish_reason='stop')=>JSON.stringify({choices:[{message:{role:'assistant',content:null,...message},finish_reason}]});
const search=WEB_TOOLS.filter(item=>(item.function as {name:string}).name==='web_search');
async function shell(replies:string[],tools?:ChatTools){
  const bodies:string[]=[];let counter=0;const keys=new Map<string,string>();
  const profiles=new ProfileRepository(memory(),{put:async(id,key)=>{keys.set(id,key);},get:async id=>keys.get(id)||'',remove:async id=>{keys.delete(id);}},()=>'p'+ ++counter);
  await profiles.load();
  await profiles.save({id:'',name:'Example',baseUrl:'https://model.example/v1',model:'example',models:['example'],streaming:false,screenshots:false,allowInsecureHttp:false},'example-key',true);
  const chats=new ConversationRepository(memory(),()=>'c'+ ++counter),drafts=new DraftRepository(memory());
  const controller=new FoundationController({chats,drafts,profiles,uuid:()=>'r'+ ++counter,load:async()=>{await chats.load();await drafts.load();},chatTools:()=>tools,
    transport:()=>({get:async()=>'{}',post:async(_url,_headers,body)=>{bodies.push(body);const next=replies.shift();if(!next)throw new Error('没有更多回复');return next;},cancel(){}})});
  await controller.initialize();
  const id=controller.snapshot().chat.id,profile=profiles.document.selectedId;
  controller.runtime.start(id,'今天的天气',profile,'example');await controller.runtime.idle();
  return {turn:chats.get(id)!.turns[0],bodies:bodies.map(body=>JSON.parse(body))};
}
test('a chat with tools lets the model call one, sends the result back and keeps the step with the reply',async()=>{
  const seen:unknown[]=[];
  const tools=combineChatTools([{definitions:search,device:{invalidate(){},execute:async(name,args)=>{seen.push([name,args]);return {ok:true,message:'晴，18 度'};}}}]);
  const f=await shell([reply({tool_calls:[{id:'call-1',type:'function',function:{name:'web_search',arguments:'{"query":"天气"}'}}]},'tool_calls'),reply({content:'今天晴。'})],tools);
  assert.equal(f.turn.notice,'');
  assert.deepEqual(seen,[['web_search',{query:'天气'}]]);assert.equal(f.turn.status,'completed');assert.equal(f.turn.reply,'今天晴。');
  assert.deepEqual(f.turn.steps.map(step=>[step.tool,step.status]),[['web_search','completed']]);
  assert.equal(f.bodies[0].tools[0].function.name,'web_search');assert.match(JSON.stringify(f.bodies[1].messages),/晴，18 度/);
});
test('without tools it stays a plain text chat and refuses a tool the model makes up',async()=>{
  const plain=await shell([reply({content:'你好'})]);assert.equal(plain.turn.reply,'你好');assert.ok(!plain.bodies[0].tools?.length);
  const invented=await shell([reply({tool_calls:[{id:'call-1',type:'function',function:{name:'web_search',arguments:'{"query":"天气"}'}}]},'tool_calls')]);
  assert.equal(invented.turn.status,'failed');assert.equal(invented.turn.steps.length,0);
});
test('two lines cannot claim the same tool name and an unknown name never reaches a device',async()=>{
  const part:ChatTools={definitions:search,device:{invalidate(){},execute:async()=>{throw new Error('不该执行');}}};
  assert.throws(()=>combineChatTools([part,part]),/工具重名/);assert.equal(combineChatTools([]),undefined);
  const result=await combineChatTools([part])!.device.execute('unknown',{},undefined as never);assert.equal(result.code,'UNKNOWN_TOOL');
});

function searchCalls(round:number,query:string,count=1):string{
  const tool_calls=Array.from({length:count},(_,n)=>({
    id:'call_'+round+'_'+n,type:'function',function:{name:'web_search',arguments:JSON.stringify({query})}
  }));
  return reply({tool_calls},'tool_calls');
}
test('a chat can do more than 30 distinct rounds with more than eight authorized calls in a batch',async()=>{
  let calls=0;
  const tools=combineChatTools([{definitions:search,device:{invalidate(){},execute:async()=>{calls++;return {ok:true};}}}]);
  const replies=Array.from({length:31},(_,n)=>searchCalls(n,'city '+n,n===0?9:1));
  const f=await shell([...replies,reply({content:'完成'})],tools);
  assert.equal(calls,39);assert.equal(f.turn.status,'completed');assert.equal(f.turn.reply,'完成');
});
test('provider request IDs do not hide a repeated batch and a seventh retry cannot execute',async()=>{
  let calls=0;
  const tools=combineChatTools([{definitions:search,device:{invalidate(){},execute:async()=>{calls++;return {ok:true};}}}]);
  const f=await shell(Array.from({length:7},(_,n)=>searchCalls(n,'same')),tools);
  assert.equal(calls,6);assert.equal(f.turn.status,'failed');
  assert.match(JSON.stringify(f.bodies[3].messages),/请勿原样重试/);
  assert.match(JSON.stringify(f.bodies[6].messages),/纯文本总结/);
});
