import test from 'node:test';
import assert from 'node:assert/strict';
import { retryAfterMs,modelHttpFailure,ModelHttpStream,modelNetworkFailure } from '../../../entry/src/main/ets/core/pang/model/networkFailure';
import { ChatRetryTransport,RetryTick } from '../../../entry/src/main/ets/core/pang/chat/retryCountdown';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { AgentModelFailure } from '../../../entry/src/main/ets/core/eta/protocol/agentModelFailure';

test('transport accepts explicit delta-seconds or RFC 1123 Retry-After and never server body hints',()=>{
 const date='Sun, 06 Nov 1994 08:49:37 GMT',now=Date.parse(date);
 assert.equal(retryAfterMs({'Retry-After':date},now-1200),1200);
 assert.equal(retryAfterMs({'Retry-After':date},now+100),0);
 assert.equal(retryAfterMs({'rEtRY-aFter':' 60 '}),60000);
 for(const header of ['bogus',undefined,'0.5','  ','1s',['0'],'-5','2024-01-01','12, 2',{},'9'.repeat(21)]){
   assert.equal(retryAfterMs({'retry-after':header}),undefined);
 }
 assert.equal(retryAfterMs({'retry-after':'1','Retry-After':'1'}),undefined);
 const parser=new ModelHttpStream(()=>assert.fail('HTTP failure reached SSE consumer'));
 parser.headers({'retry-after':'10'});parser.push('{"error":{"message":"not shown"}}');parser.end('');
 assert.throws(()=>parser.status(429),e=>e instanceof AgentModelFailure&&e.retryAfterMs===10000&&!e.message.includes('not shown'));
 assert.equal(modelHttpFailure(429,'{"retry_after":4}').retryAfterMs,undefined);
});
test('single live wait is scoped to its run and round, no retry of any completed action',async()=>{
 let calls=0,current:RetryTick|undefined;
 const retry=new ChatRetryTransport({cancel(){},async post(){if(++calls===1)throw modelHttpFailure(503,'',30000);return 'ok';}},
   'mine',()=>true,tick=>{current=tick;});
 const answer=retry.post('url',{},'once');
 await new Promise(resolve=>setImmediate(resolve));
 assert.ok(current?.seconds);assert.equal(calls,1);assert.equal(retry.now('assistant-other-retry-1'),false);
 assert.equal(retry.now('assistant-mine-retry-1'),true);assert.equal(retry.now('assistant-mine-retry-1'),false);
 assert.equal(await answer,'ok');assert.equal(calls,2);assert.equal(current,undefined);
});
test('expiry retries only the same call, stops at Android eight retries and honours maximum delay',async()=>{
 for(const [error,max] of [[modelHttpFailure(503,'',2),9],[modelHttpFailure(429,'',0),9],[modelHttpFailure(429,'',60001),1],
   [modelHttpFailure(401,'',10),1],[modelHttpFailure(429,'{"error":{"code":"insufficient_quota"}}',10),1],
   [modelHttpFailure(429,''),1],[modelNetworkFailure(2300028),1],[new AgentModelFailure('STREAM_INCOMPLETE',true,'',10),1]] as const){
   let count=0;
   const retry=new ChatRetryTransport({cancel(){},async post(){count++;throw error;}},'r',()=>true,()=>{});
   await assert.rejects(retry.post('url',{},'body'),e=>e===error);
   assert.equal(count,max);
 }
});
test('partial reply, tool bytes or provider status callback failure prevent replay even with a retry header',async()=>{
 for(const body of ['partial','tool','']){
   let count=0;
   const error=modelHttpFailure(429,'',10);
   const retry=new ChatRetryTransport({cancel(){},async post(){return '';},async stream(_url,_h,_b,chunk,status){
     count++;if(body)chunk(body);else status?.(429);throw error;
   }},'r',()=>true,()=>{});
   await assert.rejects(retry.stream!('url',{},'body',()=>{},()=>{throw error;}));
   assert.equal(count,1);
 }
});
test('home countdown dispatches once on now, cancellation and background never rearm a historical wait',async()=>{
 for(const route of ['now','cancel','background']){
   const c=previewController(false);await c.initialize();
   c.ports.profiles.document.profiles[0].streaming=false;
   let calls=0;
   c.ports.transport=()=>({cancel(){},async post(){
     if(++calls===1)throw modelHttpFailure(429,'',30000);
     return JSON.stringify({choices:[{message:{role:'assistant',content:'recovered'},finish_reason:'stop'}]});
   }});
   c.draft('question');await c.send();
   await new Promise(resolve=>setImmediate(resolve));
   const chat=c.snapshot().chat,wait=chat.messages.find(row=>row.kind==='notice'&&row.code==='ModelRetry');
   assert.ok(wait?.kind==='notice'&&wait.retrySeconds);
   assert.equal(c.runtime.retryNow('wrong',wait.id),false);
   if(route==='now')assert.equal(c.runtime.retryNow(chat.id,wait.id),true);
   if(route==='cancel')c.runtime.stop(chat.id);
   if(route==='background')c.runtime.setForeground(false,true);
   assert.equal(c.runtime.retryNow(chat.id,wait.id),false);
   await c.runtime.idle();c.runtime.setForeground(true);
   assert.equal(calls,route==='now'?2:1);
   const past=c.snapshot().chat.messages.find(m=>m.kind==='notice'&&m.code==='ModelRetry');
   assert.ok(past?.kind==='notice'&&past.retrySeconds===undefined);
   assert.equal(c.ports.chats.get(chat.id)?.turns.length,1);
   assert.equal(c.runtime.retryNow(chat.id,wait.id),false);
 }
});

import { mkdtempSync,rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { RuntimeConversations } from '../../../entry/src/main/ets/core/eta/storage/runtimeConversations';
import { SqliteConversationConnection } from '../../eta/support/sqliteConversationConnection';
import { prepareAndroidBackup,writeAndroidBackup } from '../../../entry/src/main/ets/core/pang/data/androidBackup';
test('SQLite and Android restore retain historical retry notices alongside a distinct terminal failure',async t=>{
 const folder=mkdtempSync(join(tmpdir(),'pang-retry-'));t.after(()=>rmSync(folder,{recursive:true,force:true}));
 const c=previewController(false);await c.initialize();c.ports.profiles.document.profiles[0].streaming=false;
 let calls=0;
 c.ports.transport=()=>({cancel(){},async post(){throw ++calls<3?modelHttpFailure(503,'',0):modelHttpFailure(401,'');}});
 c.draft('question');await c.send();await c.runtime.idle();
 const source=c.ports.chats.snapshot(),id=c.snapshot().chat.id;
 const path=join(folder,'assistant.db');
 let sql=new SqliteConversationConnection(path);
 try{
   sql.native.exec('CREATE TABLE documents(id TEXT PRIMARY KEY,payload TEXT NOT NULL); CREATE TABLE conversations(id TEXT PRIMARY KEY,payload TEXT NOT NULL)');
   await new RuntimeConversations(sql).open(async()=>JSON.stringify(source));
   sql.close();sql=new SqliteConversationConnection(path);
   const reopened=await new RuntimeConversations(sql).open(async()=>{throw Error('unexpected fallback');});
   const turn=reopened.conversations.find(x=>x.id===id)!.turns[0];
   assert.deepEqual(turn.retryRounds,[1,2]);assert.match(turn.notice,/401/);
   const raw=await writeAndroidBackup(reopened,c.ports.profiles.document,'',[],{get:async()=>'',put:async()=>{},remove:async()=>{}});
   const imported=prepareAndroidBackup(raw,()=> 'new').chats.conversations[0].turns[0];
   assert.deepEqual(imported.retryRounds,[1,2]);assert.match(imported.notice,/401/);
   assert.equal(calls,3);
 }finally{sql.close();}
});

test('263f2bc56 successive waits share a row but only the latest retry window can fire',async()=>{
 const c=previewController(false);await c.initialize();c.ports.profiles.document.profiles[0].streaming=false;
 let calls=0;
 c.ports.transport=()=>({cancel(){},async post(){
   if(++calls<=2)throw modelHttpFailure(429,'',30000);
   return JSON.stringify({choices:[{message:{role:'assistant',content:'recovered'},finish_reason:'stop'}]});
 }});
 c.draft('two delays');await c.send();
 let key='';
 for(let i=1;i<=2;i++){
   await new Promise(resolve=>setImmediate(resolve));
   const chat=c.snapshot().chat,rows=chat.messages.filter(m=>m.kind==='notice'&&m.code==='ModelRetry');
   assert.equal(rows.length,1);
   const row=rows[0];assert.ok(row.kind==='notice'&&row.retryWindowId);
   key=key||row.id;
   assert.equal(row.id,key);assert.equal(row.retryProgress,i+'/8');
   if(i===2)assert.equal(c.runtime.retryNow(chat.id,key),false);
   assert.ok(c.runtime.retryNow(chat.id,row.retryWindowId));
 }
 await c.runtime.idle();
 const past=c.snapshot().chat.messages.filter(m=>m.kind==='notice'&&m.code==='ModelRetry');
 assert.equal(calls,3);assert.equal(past.length,1);
 assert.ok(past[0].kind==='notice'&&past[0].retryProgress==='2/8'&&!past[0].retrySeconds);
});
test('263f2bc56 capacity, exhausted accounts, context overflow and SSE interruptions stay distinct',()=>{
 const body=JSON.stringify({error:{code:'context_length_exceeded',message:'private detail'}});
 assert.equal(modelHttpFailure(429,body).code,'HTTP_429');
 for(const status of [400,413,422])assert.equal(modelHttpFailure(status,body).rejectedBeforeGeneration,true);
 for(const status of [401,403,502,503])assert.equal(modelHttpFailure(status,body).rejectedBeforeGeneration,false);
 for(const code of ['GoUsageLimitError','freeusagelimiterror',' SUBSCRIPTION_SHARING_USAGE_LIMIT_EXCEEDED ']){
   assert.equal(modelHttpFailure(429,JSON.stringify({error:{code}})).code,'MODEL_BILLING');
   assert.equal(AgentModelFailure.stream({code,message:'overloaded'}).retryable,false);
 }
 for(const message of ['rate limit: too many tokens','Stream disconnected before completion','Connection reset','upstream SSE stream failed']){
   const failure=AgentModelFailure.stream({message});
   assert.equal(failure.code,'PROVIDER_STREAM_ERROR');assert.equal(failure.retryable,true);
   assert.ok(!failure.message.includes(message));
 }
 assert.ok(AgentModelFailure.stream({status:503}).retryable);
 assert.ok(AgentModelFailure.stream({metadata:{error_type:' Service_Unavailable_Error '}}).retryable);
 assert.equal(AgentModelFailure.stream({message:'prompt exceeds max length'}).code,'CONTEXT_OVERFLOW');
});
