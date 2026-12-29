import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';
import {conversationContext,parseConversationDocument} from '../../../entry/src/main/ets/core/conversations';
import {waitingMarker,waitingHost,WaitingLookup} from '../../../entry/src/main/ets/core/pang/chat/network';
import {modelNetworkFailure} from '../../../entry/src/main/ets/core/pang/model/networkFailure';

test('chat does not require a network info grant or inspect the default bearer',()=>{
  assert.doesNotMatch(readFileSync('entry/src/main/module.json5','utf8'),/ohos\.permission\.GET_NETWORK_INFO/);
  assert.doesNotMatch(readFileSync('entry/src/main/ets/platform/pang/ChatNetwork.ets','utf8'),/hasDefaultNet|getDefaultNet|createNetConnection|setInterval|\.request\(/);
});
test('only a bare configured provider hostname may reach the resolver, never loopback, paths or credentials',()=>{
  for(const value of ['','http://localhost','https://127.0.0.1','http://[::1]','https://name:password@provider.example/path','file://host/a'])assert.equal(waitingHost(value),'');
  assert.equal(waitingHost('https://Provider.example:8080/v1?private=a'),'provider.example');
  assert.equal(waitingHost('http://[2001:db8::2]:81/v1'),'2001:db8::2');
});
test('empty result, denied, resolver failures and recovery coalesce without caching a successful check',async()=>{
  let calls=0;
  const lookup=new WaitingLookup(async()=>{
    calls++;
    if(calls===2)throw Object.assign(Error('permission denied'),{code:201});
    if(calls===3)throw Error('resolver unavailable');
    return calls===4;
  });
  assert.equal(await lookup.check(''),false);
  assert.deepEqual(await Promise.all([lookup.check('provider.example'),lookup.check('provider.example')]),[false,false]);
  assert.equal(calls,1);
  for(const result of [false,false,true,false])assert.equal(await lookup.check('provider.example'),result);
});
async function failure(code:number){
  const c=previewController(false);
  const queries:string[]=[],attempts:string[][]=[];
  let available=false,resumes=0;
  c.ports.network={check:async host=>{queries.push(host);return available;},observe:()=>()=>{},resume(){resumes++;}};
  await c.initialize();
  c.ports.profiles.document.profiles[0].streaming=false;
  c.ports.transport=()=>({cancel(){},async post(_url,_headers,body){
    attempts.push(JSON.parse(body).messages.map((m:{content:string})=>m.content));
    if(attempts.length===1)throw modelNetworkFailure(code);
    return JSON.stringify({choices:[{message:{role:'assistant',content:'delivered'},finish_reason:'stop'}]});
  }});
  const id=c.snapshot().chat.id;
  c.draft('never resolved');await c.send();await c.runtime.idle();
  return {c,id,queries,attempts,connect:()=>{available=true;},resumes:()=>resumes};
}
for(const code of [2300005,2300006,2300007])test('first connect failure '+code+' survives reopening, checks only an active waiting row, and still requires confirmation',async()=>{
  const {c,id,queries,attempts,connect,resumes}=await failure(code);
  const chat=parseConversationDocument(JSON.stringify(c.ports.chats.snapshot())).conversations.find(row=>row.id===id)!;
  assert.equal(chat.turns.length,1);
  assert.equal(chat.turns[0].waitingNetwork,true);
  assert.deepEqual(conversationContext(chat).messages,[]);
  const marker=waitingMarker(chat.turns[0].id);
  assert.deepEqual(queries,[]);
  assert.equal(await c.checkWaiting(id,'stale'),false);
  c.foreground(false);
  assert.equal(await c.checkWaiting(id,marker),false);
  await c.confirmWaiting(id,marker);
  assert.deepEqual(queries,[]);
  c.foreground(true);
  assert.equal(resumes(),1);
  assert.equal(await c.checkWaiting(id,marker),false);
  assert.deepEqual(queries,['preview.example']);
  await c.confirmWaiting(id,marker);
  assert.equal(attempts.length,1);
  connect();
  assert.equal(await c.checkWaiting(id,marker),true);
  assert.equal(attempts.length,1);
  c.draft('draft preserved');
  await c.confirmWaiting(id,marker);await c.runtime.idle();
  assert.equal(c.snapshot().chat.input,'draft preserved');
  assert.equal(attempts.length,2);
  assert.equal(attempts[1].filter(text=>text==='never resolved').length,1);
  const saved=c.ports.chats.get(id)!;
  assert.equal(saved.turns.length,1);assert.equal(saved.turns[0].reply,'delivered');
  const count=queries.length;
  assert.equal(await c.checkWaiting(id,marker),false);
  await c.confirmWaiting(id,marker);
  assert.equal(queries.length,count);assert.equal(attempts.length,2);
});
for(const code of [2300028,2300055,2300056,2300060])test('an ambiguous failure remains a failed request, never an unsent turn '+code,async()=>{
  const {c,id,queries,attempts}=await failure(code);
  assert.equal(c.ports.chats.get(id)!.turns[0].status,'failed');
  assert.equal(c.ports.chats.get(id)!.turns[0].waitingNetwork,undefined);
  assert.deepEqual(queries,[]);assert.equal(attempts.length,1);
});
test('a response header or a partial stream precludes automatic classification as unsent',async()=>{
  for(const stream of [true,false]){
    const c=previewController(false);
    c.ports.network={check:async()=>true,observe:()=>()=>{}};
    await c.initialize();
    c.ports.transport=()=>({cancel(){},async post(){throw modelNetworkFailure(2300007,true);},
      async stream(_url,_headers,_body,chunk,status){
        if(stream){status?.(200);chunk('data: {"choices":[{"delta":{"content":"retained"},"finish_reason":null}]}\n\n');}
        throw modelNetworkFailure(2300007,!stream);
      }});
    const id=c.snapshot().chat.id;
    c.draft('partial');await c.send();await c.runtime.idle();
    const row=c.ports.chats.get(id)!.turns[0];
    assert.equal(row.status,'failed');
    assert.equal(row.waitingNetwork,undefined);
    if(stream)assert.equal(row.reply,'retained');
  }
});
test('a foreground DNS result delivered after the app is hidden cannot send',async()=>{
  const {c,id,attempts}=await failure(2300006);
  const marker=waitingMarker(c.ports.chats.get(id)!.turns[0].id);
  let finish:(value:boolean)=>void=()=>{};
  c.ports.network!.check=()=>new Promise(resolve=>{finish=resolve;});
  const pending=c.confirmWaiting(id,marker);
  c.foreground(false);finish(true);await pending;
  assert.equal(attempts.length,1);assert.equal(c.ports.chats.get(id)!.turns[0].waitingNetwork,true);
});
