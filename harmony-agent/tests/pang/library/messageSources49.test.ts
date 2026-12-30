import test from 'node:test';
import assert from 'node:assert/strict';
import { OpenAIClient } from "../../../entry/src/main/ets/core/model";
import { RunControl } from "../../../entry/src/main/ets/core/types";
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { parseConversationDocument } from '../../../entry/src/main/ets/core/conversations';
import { normalizedSources,providerSources,toolSources,sourceDisplayHost } from '../../../entry/src/main/ets/core/pang/chat/messageSources';
import { prepareAndroidBackup,writeAndroidBackup } from '../../../entry/src/main/ets/core/pang/data/androidBackup';

test('Android source order, title backfill, exact limits, and user-initiated HTTP(S) only',()=>{
  const url='https://www.example.com/a?x=42';
  const sources=normalizedSources([{url,title:''},{url,title:' one \t more '},{url:'http://news.example/today',title:'n'.repeat(246)}]);
  assert.equal(sources[0].title,'one more');assert.equal(sources[1].title.length,240);
  assert.equal(sourceDisplayHost(url),'example.com');
  assert.equal(normalizedSources(Array.from({length:81},(_,i)=>({url:url+i}))).length,64);
  for(const url of ['https://user:password@example.org','javascript:alert(1)','file:///tmp/site','https://','https://%40a/','https://example.com/'+'x'.repeat(2040)])
    assert.deepEqual(normalizedSources([{url}]),[]);
});
test('only actual provider annotations and successful web tool results become numbered sources',()=>{
  const a={url:'https://a.example/1',title:'A'},b={url:'http://b.example',title:'B'};
  assert.deepEqual(providerSources([{type:'message',content:[{annotations:[{type:'url_citation',...a}]}]},
    {type:'model_output',content:[{annotations:[{url_citation:b}]}]},
    {type:'function_call',content:[{annotations:[{url_citation:{url:'https://args.example'}}]}]}]),[a,b]);
  assert.deepEqual(toolSources('web_fetch',{ok:true,data:{requested_url:a.url,final_url:b.url,title:b.title}}),[b]);
  assert.deepEqual(toolSources('web_search',{ok:true,data:{results:[b,a]}}),[b,a]);
  assert.deepEqual(toolSources('web_search',{ok:false,data:{results:[b,a]}}),[]);
  assert.deepEqual(toolSources('subagent',{ok:true,data:{sources:[a]}}),[a]);
  assert.deepEqual(toolSources('other',{ok:true,data:{results:[b]}}),[]);
});
test('the home web search exposes sources, restores them in the turn journal and does not leak mutable rows',async()=>{
  let saved='';
  const c=previewController(false,'zh-Hans',{beforeChatWrite:text=>{saved=text;}});
  await c.initialize();c.draft('sources-49');await c.send();await c.runtime.idle();await c.flush();
  const owner=c.ports.chats.selectedId;
  const reply=c.snapshot().chat.messages.find(m=>m.kind==='assistant');
  assert.ok(reply&&reply.kind==='assistant');assert.match(reply.content,/\[1\]/);
  assert.equal(reply.sources?.length,2);
  const restored=parseConversationDocument(saved).conversations.find(item=>item.id===owner);
  assert.deepEqual(restored?.turns[0].sources,reply.sources);
  const view=c.ports.chats.get(owner)!.turns[0];view.sources![0].title='tampered';
  assert.equal(c.ports.chats.get(owner)!.turns[0].sources![0].title,'今日天气');
});
test('Android sourcesJson round-trips and malformed source metadata cannot erase an answer',async()=>{
  const sources=[{title:'Page',url:'https://example.com/topic'}];
  const doc={format:'eta-backup',schemaVersion:6,exportedAt:123,providers:[],
    conversationState:{id:'main',selectedConversationId:'a'},conversations:[{id:'a',title:'Test',createdAt:1,updatedAt:2}],
    messages:[{id:'question',conversationId:'a',type:'user',sortIndex:0,content:'question'},
      {id:'reply',conversationId:'a',type:'assistant',sortIndex:1,content:'answer',sourcesJson:JSON.stringify(sources)}],
    conversationGroups:[],memoryMd:''};
  let i=0;
  const parse=(raw:string)=>prepareAndroidBackup(raw,()=>String(++i));
  const first=parse(JSON.stringify(doc));
  assert.deepEqual(first.chats.conversations[0].turns[0].sources,sources);
  const exported=await writeAndroidBackup(first.chats,first.profiles,'',[],{get:async()=>'',put:async()=>{},remove:async()=>{}});
  assert.deepEqual(parse(exported).chats.conversations[0].turns[0].sources,sources);
  doc.messages[1].sourcesJson='{invalid';
  const restored=parse(JSON.stringify(doc)).chats.conversations[0].turns[0];
  assert.equal(restored.reply,'answer');assert.equal(restored.sources,undefined);
});

test('chat completions keep only structured URL citations across chunks, also for a non-streamed response',async()=>{
  const a={url:'https://www.weather.example/today',title:'今日天气'};
  const b={url:'https://wind.example/preview',title:'明日风力'};
  const markers=[{type:'url_citation',url_citation:{url:a.url}},{type:'url_citation',url_citation:a},
    {type:'url_citation',url_citation:{url:'file:///tmp/invalid'}},{type:'url_citation',...b}];
  const content='天气晴朗 [1]。明天有风 [2]。 https://ignored.example/link';
  for(const streaming of [true,false]){
    const client=new OpenAIClient({baseUrl:'https://example.invalid/v1',model:'test',apiKey:'fixture',screenshots:false,streaming},{
      async post(){return JSON.stringify({choices:[{message:{role:'assistant',content,annotations:markers}}]});},
      async stream(_url,_headers,_body,chunk){
        const send=(delta:object)=>chunk('data: '+JSON.stringify({choices:[{delta}]})+'\n\n');
        send({content,annotations:markers.slice(0,1)});
        send({annotations:markers.slice(1)});
        chunk('data: '+JSON.stringify({choices:[{delta:{},finish_reason:'stop'}]})+'\n\ndata: [DONE]\n\n');
      },
      cancel(){}
    },[]);
    const reply=await client.complete([{role:'user',content:'sources-49'}],new RunControl());
    assert.equal(reply.message.content,content);
    assert.deepEqual(reply.sources,[a,b]);
  }
});
