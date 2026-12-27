import test from 'node:test';
import assert from 'node:assert/strict';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { WEB_TOOLS } from '../../../entry/src/main/ets/core/webTools';

const storage=()=>{let data='';return {read:async()=>data,write:async(raw:string)=>{data=raw;}};};
async function fixture(){
  const history=storage(),draft=storage(),requests:string[]=[];
  let serial=0,started=()=>{},release=()=>{};
  const uuid=()=>String(++serial);
  const running=new Promise<void>(resolve=>{started=resolve;}),wait=new Promise<void>(resolve=>{release=resolve;});
  const profiles=new ProfileRepository(storage(),{put:async()=>{},get:async()=>'',remove:async()=>{}},uuid);
  await profiles.load();
  await profiles.save({id:'',name:'Example',baseUrl:'https://model.example/v1',model:'sample',models:['sample'],streaming:false,screenshots:false,allowInsecureHttp:false},'',false);
  async function open(){
    const chats=new ConversationRepository(history,uuid),drafts=new DraftRepository(draft);
    const c=new FoundationController({chats,drafts,profiles,uuid,
      load:async()=>{await chats.load();await drafts.load();},
      chatTools:()=>({definitions:WEB_TOOLS,device:{invalidate(){},async execute(){started();await wait;return {ok:true,message:'ok'};}}}),
      transport:()=>({cancel(){},post:async(_url,_headers,body)=>{
        requests.push(body);
        if(requests.length===1)return JSON.stringify({choices:[{message:{role:'assistant',content:null,tool_calls:[{id:'a',type:'function',function:{name:'web_search',arguments:'{"query":"example"}'}}]},finish_reason:'tool_calls'}]});
        return JSON.stringify({choices:[{message:{role:'assistant',content:'done'},finish_reason:'stop'}]});
      }})});
    await c.initialize();return c;
  }
  const c=await open();
  c.draft('initial');await c.send();await running;
  return {c,open,release,requests};
}
test('steer during a tool keeps the same active run and consumes the supplement exactly once',async()=>{
  const f=await fixture();
  f.c.draft('clarify');await f.c.send(true);
  assert.equal(f.c.snapshot().chat.queuedMessages[0].immediateInterrupt,true);
  f.release();await f.c.runtime.idle();
  assert.equal(f.requests.length,2);
  assert.match(f.requests[1],/clarify/);
  const c=await f.open();
  assert.equal(c.snapshot().chat.rows.length,1);
  assert.deepEqual(c.snapshot().chat.messages.filter(m=>m.kind==='user').map(m=>m.content),['initial','clarify']);
  assert.equal(c.snapshot().chat.queuedMessages.length,0);
  assert.equal(f.requests.length,2);
});
test('stop and restart retain an explicit queue and never replay pending text automatically',async()=>{
  const f=await fixture();
  f.c.draft('waiting');await f.c.send();
  f.c.stop();f.release();await f.c.runtime.idle();await f.c.flush();
  const c=await f.open();
  assert.deepEqual(c.snapshot().chat.queuedMessages.map(item=>item.content),['waiting']);
  assert.equal(f.requests.length,1);
  c.draft('other');await c.send();await c.runtime.idle();
  assert.equal(f.requests.length,2);
  assert.doesNotMatch(f.requests[1],/waiting/);
  await c.steerQueued(c.snapshot().chat.queuedMessages[0].id);await c.runtime.idle();
  assert.equal(f.requests.length,3);assert.match(f.requests[2],/waiting/);
  assert.equal((await f.open()).snapshot().chat.queuedMessages.length,0);
});
