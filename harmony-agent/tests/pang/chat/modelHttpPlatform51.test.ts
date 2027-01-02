// Execute the shipped NetworkKit adapter with a controllable system request.
// All responses are local. No system service, account or external host is used.
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import * as errors from '../../../entry/src/main/ets/core/eta/protocol/agentModelFailure';
import * as failures from '../../../entry/src/main/ets/core/pang/model/networkFailure';
import { ChatRetryTransport, type RetryTick } from '../../../entry/src/main/ets/core/pang/chat/retryCountdown';
import type { HttpTransport } from '../../../entry/src/main/ets/core/model';

const text=readFileSync('entry/src/main/ets/platform/ModelHttp.ets','utf8');
const code=transpileModule(text,{compilerOptions:{module:ModuleKind.CommonJS,target:ScriptTarget.ES2022}}).outputText;
const secret='private response detail';
const hidden=(reason:unknown)=>!String(reason).includes(secret)&&!String(reason).includes('TypeError');
const url='https://model.invalid/v1/chat/completions';
type Signal=(value?:unknown)=>void;
function host(){
 const timers=new Set<Signal>();
 const sent:{reuseConnections?:boolean;readTimeout?:number}[]=[];
 const bodies:{present:boolean;body?:string}[]=[];
 const events:Record<string,Signal>={};
 const api={sdkApiVersion:26 as number|undefined};
 const send=(text:string)=>events.dataReceive(new TextEncoder().encode(text).buffer);
 const state={created:0,closed:0,failClose:false,deny:false,decoderFails:false,
   plain:():Promise<unknown>=>Promise.resolve({responseCode:200,result:'{"data":[]}'}),
   stream:():Promise<unknown>=>Promise.resolve(200)};
 const createHttp=()=>{
   if(state.deny)throw {code:201,message:secret};
   state.created++;
   return {
    on:(key:string,signal:Signal)=>{events[key]=signal;},
    destroy:()=>{state.closed++;if(state.failClose)throw Error(secret);},
    request:(_:string,options:{maxRedirects:number,readTimeout:number,reuseConnections?:boolean,maxLimit?:number,extraData?:string})=>{
      sent.push(options);
      bodies.push({present:Object.hasOwn(options,'extraData'),body:options.extraData});
      assert.equal(options.maxRedirects,0);
      // 和真机一样：写了这一项却是空的，等于一个字节都不许收。
      if('maxLimit' in options&&!(options.maxLimit!>0))return Promise.reject({code:2300023});
      return state.plain();
    },
    requestInStream:(_:string,options:{maxRedirects:number,readTimeout:number,reuseConnections?:boolean})=>{sent.push(options);assert.equal(options.maxRedirects,0);return state.stream();}
   };
 };
 const modules:Record<string,object>={
   '@kit.NetworkKit':{http:{createHttp,RequestMethod:{POST:'POST',GET:'GET'},HttpDataType:{STRING:'STRING'}}},
   '@kit.BasicServicesKit':{deviceInfo:api},
   '@kit.ArkTS':{util:{TextDecoder:{create:()=>{
      if(state.decoderFails)throw Error(secret);
      const decoder=new TextDecoder('utf-8',{fatal:true});
      return {decodeToString:(value:Uint8Array,options:{stream:boolean})=>decoder.decode(value,options)};
   }}}},
   './WebHttp':{},'../core/eta/protocol/agentModelFailure':errors,'../core/pang/model/networkFailure':failures
 };
 const output={} as {HarmonyHttpTransport:new()=>Required<HttpTransport>};
 runInNewContext(code,{exports:output,require:(id:string)=>{assert.ok(modules[id],id);return modules[id];},
   setTimeout:(f:Signal)=>{timers.add(f);return f;},clearTimeout:(f:Signal)=>timers.delete(f)});
 return {api,state,timers,events,send,bodies,sent,transport:new output.HarmonyHttpTransport()};
}

test('first fetch, missing or malformed model list and HTTP failure retain their own outcomes even when cleanup fails',async()=>{
 const {state,transport}=host();
 state.failClose=true;
 assert.equal(await transport.get(url,{}),'{"data":[]}');
 for(const bad of [undefined,{}, {result:'{}'}, {responseCode:0,result:'{}'}, {responseCode:200,result:null},
   {responseCode:200,result:{data:[]}}, {responseCode:200,result:'  '}]){
   state.plain=async()=>bad;
   await assert.rejects(transport.get(url,{}),hidden);
   await assert.rejects(transport.post(url,{},'{}'),hidden);
 }
 state.plain=async()=>({responseCode:503,result:undefined,header:{'Retry-After':'12'}});
 await assert.rejects(transport.get(url,{}),/HTTP 503/);
 await assert.rejects(transport.post(url,{},'{}'),err=>err instanceof errors.AgentModelFailure&&
   err.code==='HTTP_503'&&err.retryAfterMs===12000);
 assert.equal(state.closed,state.created);
});
test('API unavailable, denied creation, decoder failure and untyped NetworkKit rejections do not strand timers or leak messages',async()=>{
 const {api,state,timers,transport}=host();
 api.sdkApiVersion=undefined;
 await assert.rejects(transport.get(url,{}),/API 23/);
 await assert.rejects(transport.stream(url,{},'',()=>{}),/API 23/);
 assert.equal(state.created,0);
 api.sdkApiVersion=26;state.deny=true;
 await assert.rejects(transport.get(url,{}),/错误码 201/);
 await assert.rejects(transport.stream(url,{},'',()=>{}),/错误码 201/);
 state.deny=false;state.decoderFails=true;
 await assert.rejects(transport.stream(url,{},'',()=>{}),hidden);
 state.decoderFails=false;
 for(const fail of [()=>{throw {code:201,message:secret};},()=>Promise.reject(undefined),()=>Promise.reject({code:201,message:secret})]){
   state.plain=fail;state.stream=fail;
   await assert.rejects(transport.post(url,{},'{}'),hidden);
   await assert.rejects(transport.get(url,{}),hidden);
   await assert.rejects(transport.stream(url,{},'',()=>{}),hidden);
   assert.equal(timers.size,0);assert.equal(state.created,state.closed);
 }
});
test('body-less success and missing stream status fail promptly; cancellation wins once even if the SDK never settles',async()=>{
 const {state,events,timers,transport}=host();
 for(const code of [200,0,undefined]){
   state.stream=async()=>{events.dataEnd();return code;};
   await assert.rejects(transport.stream(url,{},'',()=>{}),hidden);
   assert.equal(timers.size,0);
 }
 state.stream=async()=>{events.dataReceive(Uint8Array.of(0xff).buffer);return 200;};
 await assert.rejects(transport.stream(url,{},'',()=>{}),err=>err instanceof errors.AgentModelFailure&&
   err.code==='STREAM_INCOMPLETE'&&hidden(err));
 assert.equal(timers.size,0);
 state.failClose=true;
 state.stream=state.plain=()=>new Promise(()=>{});
 for(const start of [()=>transport.stream(url,{},'',()=>{}),()=>transport.get(url,{}),()=>transport.post(url,{},'')]){
   const pending=start();transport.cancel();transport.cancel();
   await assert.rejects(pending,/CANCELLED/);
   assert.equal(timers.size,0);assert.equal(state.created,state.closed);
 }
});
test('NetworkKit stream sends the provider delay through the real retry window, then delivers only successful chunks',async()=>{
 const {state,events,send,timers,transport}=host();
 state.failClose=true;
 const ticks:(RetryTick|undefined)[]=[],chunks:string[]=[];
 state.stream=async()=>{
   if(state.created===1){
     events.headersReceive({'Retry-After':'55'});
     send(JSON.stringify({error:{message:secret}}));events.dataEnd();return 503;
   }
   send('data: ready\n\n');events.dataEnd();return 200;
 };
 const retry=new ChatRetryTransport(transport,'api',()=>true,tick=>ticks.push(tick));
 const pending=retry.stream!(url,{},'{}',part=>{chunks.push(part);});
 await new Promise(resolve=>setImmediate(resolve));
 assert.equal(state.created,1);
 assert.deepEqual(chunks,[]);
 assert.equal(ticks[0]?.id,'assistant-api-retry-1');
 assert.equal(retry.now('assistant-api-retry-1'),true);
 assert.equal(retry.now('assistant-api-retry-1'),false);
 await pending;
 assert.deepEqual(chunks,['data: ready\n\n']);
 assert.equal(ticks.at(-1),undefined);
 assert.equal(timers.size,0);assert.equal(state.closed,2);
});

test('model GET omits the SDK body property and POST retains exactly the requested content',async()=>{
 const {bodies,transport}=host();
 await transport.get(url,{});
 await transport.post(url,{},'');
 await transport.post(url,{},'{}');
 assert.deepEqual(bodies,[{present:false,body:undefined},{present:true,body:''},{present:true,body:'{}'}]);
});

test('only model POSTs opt out of stale pooled connections on supported hosts and allow five minutes to read',async()=>{
  for(const version of [23,25,26]){
    const {api,state,events,sent,transport}=host();
    api.sdkApiVersion=version;
    await transport.get(url,{});
    await transport.post(url,{},'{}');
    state.stream=async()=>{events.dataEnd();return 200;};
    await assert.rejects(transport.stream(url,{},'{}',()=>{}),err=>err instanceof errors.AgentModelFailure);
    assert.equal(state.created,3);
    assert.equal(state.closed,3);
    assert.deepEqual(sent.map(o=>o.readTimeout),[60000,300000,300000]);
    assert.deepEqual(sent.map(o=>o.reuseConnections),[undefined,version>=26?false:undefined,version>=26?false:undefined]);
    assert.equal('reuseConnections' in sent[0],false);
    assert.equal('reuseConnections' in sent[1],version>=26);
    assert.equal('reuseConnections' in sent[2],version>=26);
  }
});
