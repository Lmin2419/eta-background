import test from 'node:test';
import assert from 'node:assert/strict';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { conversationContext,parseConversationDocument,ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { requiresNetwork,waitingMarker } from '../../../entry/src/main/ets/core/pang/chat/network';
import { prepareAndroidBackup,writeAndroidBackup } from '../../../entry/src/main/ets/core/pang/data/androidBackup';
import { mkdtempSync,rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { RuntimeConversations } from '../../../entry/src/main/ets/core/eta/storage/runtimeConversations';
import { SqliteConversationConnection } from '../../eta/support/sqliteConversationConnection';

test('loopback models remain available independently of the default network',()=>{
 for(const url of ['http://localhost:1234/v1','https://127.1.0.2/model','http://[::1]:81','http://0.0.0.0',''])assert.equal(requiresNetwork(url),false,url);
 for(const url of ['https://remote.example:8080','https://localhost.example','http://192.168.1.8','http://[2001:db8::1]'])assert.equal(requiresNetwork(url),true,url);
});
async function fixture(){
 const c=previewController(false),requests:string[][]=[];
 let online=false;
 c.ports.network={online:()=>online,observe:()=>()=>{}};
 await c.initialize();c.ports.profiles.document.profiles[0].streaming=false;
 c.ports.transport=()=>({cancel(){},async post(_url,_headers,body){
   requests.push(JSON.parse(body).messages.map((m:{content:string})=>m.content));
   return JSON.stringify({choices:[{message:{role:'assistant',content:'visible reply'},finish_reason:'stop'}]});
 }});
 return {c,id:c.snapshot().chat.id,requests,connect:(value:boolean)=>{online=value;}};
}
test('offline questions stay out of model history, can be edited or removed independently and require the visible confirmation',async()=>{
 const {c,id,requests,connect}=await fixture();
 for(const text of ['unsent one','unsent two']){c.draft(text);await c.send();}
 assert.equal(c.snapshot().chat.input,'');assert.equal(requests.length,0);
 const [one,two]=c.ports.chats.get(id)!.turns;
 assert.ok(one.waitingNetwork&&two.waitingNetwork);
 assert.deepEqual(conversationContext(c.ports.chats.get(id)!).messages,[]);
 await c.confirmWaiting(id,waitingMarker(two.id));assert.equal(requests.length,0);
 c.editMessage(one.id+'-user');assert.equal(c.snapshot().chat.input,'unsent one');
 c.draft('edited waiting');await c.send();
 assert.equal(c.ports.chats.get(id)?.turns[0].request,'edited waiting');
 connect(true);c.changed();
 assert.equal(requests.length,0);
 c.draft('untouched');
 await c.confirmWaiting('wrong chat',waitingMarker(two.id));
 await c.confirmWaiting(id,waitingMarker('other'));
 assert.equal(requests.length,0);
 await c.confirmWaiting(id,waitingMarker(two.id));await c.runtime.idle();
 assert.equal(requests.length,1);assert.equal(requests[0].at(-1),'unsent two');
 assert.equal(requests[0].includes('edited waiting'),false);
 assert.equal(c.snapshot().chat.input,'untouched');
 await c.confirmWaiting(id,waitingMarker(two.id));assert.equal(requests.length,1);
 await c.requestMessageMutation(one.id+'-user','delete');
 assert.equal(c.snapshot().mutation?.laterTurns,0);await c.confirmMessageMutation();
 const reopened=parseConversationDocument(JSON.stringify(c.ports.chats.snapshot())).conversations.find(row=>row.id===id)!;
 assert.equal(reopened.turns.length,1);assert.equal(reopened.turns[0].reply,'visible reply');
 assert.equal(reopened.turns[0].request,'unsent two');
});
test('SQLite reopen and Android backup round-trip preserve unsent waiting markers without admitting them to a request',async t=>{
 const folder=mkdtempSync(join(tmpdir(),'pang-wait-'));t.after(()=>rmSync(folder,{recursive:true,force:true}));
 const path=join(folder,'assistant.db'),{c,id}=await fixture();
 c.draft('offline');await c.send();
 const source=c.ports.chats.snapshot(),fallback=async():Promise<never>=>{throw Error('unexpected legacy access');};
 let sql=new SqliteConversationConnection(path);
 const read=()=>{
   const runtime=new RuntimeConversations(sql);
   return new ConversationRepository({read:fallback,write:fallback,readDocument:()=>runtime.open(async()=>JSON.stringify(source)),
     writeChanges:(before,after)=>runtime.save(before,after,fallback)},()=> 'new');
 };
 try{
   sql.native.exec('CREATE TABLE documents(id TEXT PRIMARY KEY,payload TEXT NOT NULL); CREATE TABLE conversations(id TEXT PRIMARY KEY,payload TEXT NOT NULL)');
   await read().load();sql.close();sql=new SqliteConversationConnection(path);
   const chats=read();assert.equal(await chats.load(),0);assert.equal(chats.get(id)?.turns[0].waitingNetwork,true);
   assert.equal(chats.completedLocalChatMetadata()?.length,0);
   const encoded=await writeAndroidBackup(chats.snapshot(),c.ports.profiles.document,'',[],{get:async()=>'',put:async()=>{},remove:async()=>{}});
   const rows=JSON.parse(encoded).messages;
   assert.equal(rows[1].content,'marker');assert.equal(rows[1].id,'offline37-'+rows[0].id);
   const restored=prepareAndroidBackup(encoded,()=> 'new').chats.conversations[0];
   assert.equal(restored.turns[0].waitingNetwork,true);assert.deepEqual(conversationContext(restored).messages,[]);
 }finally{sql.close();}
});

import { readAndroidBackup } from '../../../entry/src/main/ets/core/pang/data/streamingRestore';
test('stream restore remaps long Android marker ids as a pair and keeps a stale external checkpoint off wire',async()=>{
 const {c}=await fixture();
 c.draft('private unsent');await c.send();
 const backup=JSON.parse(await writeAndroidBackup(c.ports.chats.snapshot(),c.ports.profiles.document,'',[],{get:async()=>'',put:async()=>{},remove:async()=>{}}));
 backup.messages[0].id='long'.repeat(160);backup.messages[1].id='offline37-'+backup.messages[0].id;
 backup.messages[1].resultSummary='等待网络';
 const chat=backup.messages[0].conversationId;
 backup.contextCheckpoints=[{conversationId:chat,historyJson:JSON.stringify([{role:'user',content:'private unsent'}])}];
 backup.messages.reverse();
 const raw=JSON.stringify(backup),bytes=Buffer.from(raw),decoder=new TextDecoder(),journal:string[]=[];
 const denied=async():Promise<never>=>{throw Error('unexpected protected file operation');};
 const streamed=await readAndroidBackup({
   source:{length:bytes.length,async read(offset,count){return bytes.subarray(offset,offset+count);}},
   journal:{async put(data){return journal.push(data)-1;},async get(slot){return journal[slot];},async close(){journal.length=0;}},
   crypto:{derive:denied,segment:denied,random:denied},files:{stage:denied,publish:denied,installed(){},async discard(){}},
   uuid:()=> 'new',decode:(chunk,stream)=>decoder.decode(chunk,{stream})
 },'');
 assert.ok(streamed.skipped?.some(s=>s.kind==='checkpoint'));
 for(const plan of [streamed,prepareAndroidBackup(raw,()=> 'new')]){
   const restored=plan.chats.conversations.find(c=>c.id===chat)!;
   assert.equal(restored.turns[0].waitingNetwork,true);assert.deepEqual(conversationContext(restored).messages,[]);
 }
});
