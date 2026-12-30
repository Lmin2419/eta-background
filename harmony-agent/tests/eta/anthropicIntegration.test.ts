// Additional Harmony boundary tests for AnthropicMessagesProvider.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';import assert from 'node:assert/strict';
import {OpenAIClient,HttpTransport,fetchModels,ModelSettings} from '../../entry/src/main/ets/core/model';
import {AnthropicMessagesStream} from '../../entry/src/main/ets/core/eta/protocol/anthropicMessagesProvider';
import {RunControl} from '../../entry/src/main/ets/core/types';
import {ConversationRepository} from '../../entry/src/main/ets/core/conversations';
import {ProfileRepository} from '../../entry/src/main/ets/core/profiles';
import {DraftRepository} from '../../entry/src/main/ets/core/drafts';
import {ProviderEditor} from '../../entry/src/main/ets/core/foundation/providerEditor';
import {FoundationChatRuntime} from '../../entry/src/main/ets/core/foundation/chatRuntime';
import {event,latch} from './support/providerHttpFixture';
const frame=(text:string)=>event('content_block_start',{index:0,content_block:{type:'text',text}})+event('content_block_stop',{index:0})+event('message_delta',{delta:{stop_reason:'end_turn'}})+event('message_stop',{});
const settings:ModelSettings={baseUrl:'https://fixture.example',protocol:'anthropic',model:'claude-sonnet-5',apiKey:'private-key',screenshots:false,anthropicVersion:'2023-06-01'};
class Storage {raw='';fail=false;async read(){return this.raw;}async write(raw:string){if(this.fail)throw Error('disk failure');this.raw=raw;}}
async function fixture(io:()=>HttpTransport){let seq=0;const chat=new Storage(),meta=new Storage(),keys=new Map<string,string>();const profiles=new ProfileRepository(meta,{async put(k,v){keys.set(k,v);},async get(k){return keys.get(k)||'';},async remove(k){keys.delete(k);}},()=>String(++seq));const profile=await profiles.save({...settings,id:'',name:'Anthropic',models:['claude-sonnet-5'],allowInsecureHttp:false},settings.apiKey,true);const chats=new ConversationRepository(chat,()=>String(++seq));await chats.load();const id=await chats.create(profile.id);const runtime=new FoundationChatRuntime(chats,profiles,io,()=>String(++seq),()=>{});return {chat,meta,profiles,profile,chats,id,runtime};}
test('Anthropic parser handles every Unicode/CRLF transport split and ignores bytes after terminal',()=>{const wire=frame('你好🌻').replace(/\n/g,'\r\n');for(let cut=0;cut<=wire.length;cut++){const p=new AnthropicMessagesStream(new RunControl(),()=>{});p.feed(wire.slice(0,cut));p.feed(wire.slice(cut));assert.equal(p.feed('data: invalid\n\n'),false);assert.equal(p.finish().content,'你好🌻');}});
test('Anthropic root, v1 and full messages addresses use canonical paths, version headers and explicit output limit',async()=>{for(const baseUrl of ['https://fixture.example','https://fixture.example/v1','https://fixture.example/v1/messages']){let calls=0;const io:HttpTransport={async post(){throw Error('must stream');},async stream(url,headers,body,chunk){calls++;assert.equal(url,'https://fixture.example/v1/messages');assert.equal(headers['x-api-key'],'private-key');assert.equal(headers['anthropic-version'],'2023-06-01');assert.equal(headers.Authorization,undefined);assert.equal(JSON.parse(body).max_tokens,8192);chunk(frame('ok'));},async get(url,headers){assert.equal(url,'https://fixture.example/v1/models');assert.equal(headers['anthropic-version'],'2023-06-01');return '{"data":[{"id":"claude-sonnet-5"}]}';},cancel(){}};const request={...settings,baseUrl,maxOutputTokens:8192,reasoningEffort:'xhigh',thinkingEnabled:true};const reply=await new OpenAIClient(request,io,[]).complete([{role:'user',content:'hi'}],new RunControl());assert.equal(reply.finishReason,'stop');assert.equal(reply.message.content,'ok');assert.equal(calls,1);assert.deepEqual((await fetchModels(request,io)).ids,['claude-sonnet-5']);}});
test('Anthropic runtime saves user before sending, persists streamed answer and restart does not replay',async()=>{let count=0;const f=await fixture(()=>({async post(){throw Error('SSE');},async stream(_u,_h,_b,chunk){count++;assert.ok(f.chat.raw.includes('用户问题'));chunk(frame('已完成'));},cancel(){}}));f.runtime.start(f.id,'用户问题',f.profile.id,'claude-sonnet-5');await f.runtime.idle();const turn=f.chats.get(f.id)!.turns[0];assert.equal(turn.status,'completed');assert.equal(turn.reply,'已完成');assert.ok(!f.meta.raw.includes('private-key'));const restarted=new ConversationRepository(f.chat,()=> 'restored');await restarted.load();assert.equal(restarted.get(f.id)!.turns[0].reply,'已完成');assert.equal(count,1);});
test('Anthropic stop retains received text without retry and rejects early EOF without claiming completion',async()=>{for(const stopEarly of [true,false]){const entered=latch();let reject:(e:Error)=>void=()=>{},calls=0;const f=await fixture(()=>({async post(){throw Error('SSE');},async stream(_u,_h,_b,chunk){calls++;chunk(event('content_block_start',{index:0,content_block:{type:'text',text:'部分文字'}}));if(stopEarly){entered.done();await new Promise<void>((_r,j)=>{reject=j;});}},cancel(){reject(Error('CANCELLED'));}}));f.runtime.start(f.id,'问题',f.profile.id,'claude-sonnet-5');if(stopEarly){await entered.wait();f.runtime.stop(f.id);}await f.runtime.idle();const turn=f.chats.get(f.id)!.turns[0];assert.equal(turn.reply,'部分文字');assert.notEqual(turn.status,'completed');assert.equal(calls,1);}});
test('Anthropic editor preserves its draft through test and model import, saves version and exposes native protocol',async()=>{const f=await fixture(()=>{throw Error('unused');}),draftStorage=new Storage(),drafts=new DraftRepository(draftStorage);await drafts.load();const editor=new ProviderEditor(f.profiles,drafts,()=>({async post(){throw Error('must stream');},async stream(_u,_h,_b,chunk){chunk(frame('OK'));},async get(){return '{"data":[{"id":"claude-sonnet-5"}]}';},cancel(){}}),()=>{});await editor.open('','anthropic');assert.equal(editor.state.draft.protocol,'anthropic');editor.text('name','自己的服务');editor.text('apiKey','transient');editor.text('anthropicVersion','2023-06-01');const before=editor.snapshot().draft;assert.equal(await editor.probe(true),true);assert.equal(editor.state.draft.name,before.name);assert.equal(editor.state.draft.apiKey,before.apiKey);editor.toggle('claude-sonnet-5');editor.importCatalog();assert.equal(await editor.save(),true);assert.equal(f.profiles.document.profiles.find(p=>p.name==='自己的服务')!.anthropicVersion,'2023-06-01');await editor.flush();editor.close();assert.ok(!draftStorage.raw.includes('transient'));});
test('Anthropic refuses missing streaming transport and invalid credential headers before network',async()=>{let calls=0;const io:HttpTransport={async post(){calls++;return '';},cancel(){}};await assert.rejects(new OpenAIClient(settings,io,[]).complete([{role:'user',content:'hi'}],new RunControl()),/流式/);io.stream=async()=>{calls++;};for(const patch of [{apiKey:'bad\r\nheader'},{anthropicVersion:'bad\r\nheader'}])await assert.rejects(new OpenAIClient({...settings,...patch},io,[]).complete([{role:'user',content:'hi'}],new RunControl()),/无效/);assert.equal(calls,0);});

test('long provider routes and version tokens survive save, startup, discovery and a streamed response',async()=>{
 const path='group/'.repeat(379)+'tenant',root='https://fixture.example/'+path;
 const version='2023-06-01-'+('preview-'.repeat(11))+'1';
 const data=new Storage(),keys=new Map<string,string>();
 let n=0;
 const make=()=>new ProfileRepository(data,{async put(k,v){keys.set(k,v);},async get(k){return keys.get(k)||'';},async remove(k){keys.delete(k);}},()=>String(++n));
 const profile={...settings,id:'',name:'Long',allowInsecureHttp:false,baseUrl:root+'/v1/',anthropicVersion:version};
 await make().save(profile,settings.apiKey,true);
 const repo=make();await repo.load();
 const saved=repo.document.profiles[0];
 assert.equal(saved.anthropicVersion,version);assert.equal(saved.baseUrl,root+'/v1/');
 const request={...saved,apiKey:await repo.key(saved)};
 const calls:string[]=[];
 const io:HttpTransport={
  async post(){throw Error('must stream');},cancel(){},
  async get(url,headers){calls.push(url);assert.equal(headers['anthropic-version'],version);return JSON.stringify({data:[{id:settings.model}]});},
  async stream(url,headers,body,chunk){calls.push(url);assert.equal(headers['anthropic-version'],version);chunk(frame('ok'));}
 };
 assert.deepEqual((await fetchModels(request,io)).ids,[settings.model]);
 const reply=await new OpenAIClient(request,io,[]).complete([{role:'user',content:'hi'}],new RunControl());
 assert.equal(reply.message.content,'ok');
 assert.deepEqual(calls,[root+'/v1/models',root+'/v1/messages']);
 const invalid={...request,anthropicVersion:version+'\r\ninvalid'};
 await assert.rejects(fetchModels(invalid,io),/anthropic-version/);
 await assert.rejects(repo.save(invalid,settings.apiKey,true),/anthropic-version/);
 assert.equal(calls.length,2);assert.equal(repo.document.profiles[0].anthropicVersion,version);
});
