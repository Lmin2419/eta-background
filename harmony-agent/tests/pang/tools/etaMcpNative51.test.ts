// Exercise the platform adapter with an in-process, synthetic SDK. No network.
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {ModuleKind,ScriptTarget,transpileModule} from 'typescript';
import * as client from '../../../entry/src/main/ets/core/eta/mcp/mcpHttpClient';

const js=transpileModule(readFileSync('entry/src/main/ets/platform/EtaMcp.ets','utf8'),{
  compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}
}).outputText;
const wire:client.McpWireRequest={url:'https://example.invalid/',method:'POST',headers:{},body:'{}'};

function adapter(){
  let closes=0;
  const state={code:200 as unknown,deny:false,closeError:false,unavailable:false,empty:false,failListener:false};
  const events=new Map<string,(data?:unknown)=>void>();
  const clocks=new Set<()=>void>();
  const http={RequestMethod:{POST:1,DELETE:2},createHttp(){
    if(state.unavailable)throw Error('private SDK payload');
    return {
      destroy(){closes++;if(state.closeError)throw Error('private SDK payload');},
      on(name:string,cb:(data?:unknown)=>void){
        if(state.failListener)throw Error('private SDK payload');
        events.set(name,cb);
      },
      requestInStream(){
        if(state.deny)return Promise.reject({code:201,message:'private SDK payload'});
        if(state.empty)return undefined;
        return Promise.resolve(state.code);
      },
      request(){throw Error('private SDK payload');}
    };
  }};
  const modules:Record<string,unknown>={
    '@kit.NetworkKit':{http},'@kit.BasicServicesKit':{deviceInfo:{sdkApiVersion:26}},
    '@kit.ArkTS':{util:{TextDecoder:{create:()=>{const decoder=new TextDecoder('utf-8',{fatal:true});
      return {decodeToString:(v:Uint8Array,o:TextDecodeOptions)=>decoder.decode(v,o)};}}}},
    '../core/eta/mcp/mcpHttpClient':client,'./Utf8':{},'@kit.AssetStoreKit':{},
    '../core/eta/mcp/mcpRepository':{},'./RuntimeStorage':{}
  };
  const target={} as {HarmonyMcpTransport:new()=>client.McpTransport};
  runInNewContext(js,{exports:target,Uint8Array,require:(key:string)=>{assert.ok(key in modules,key);return modules[key];},
    setTimeout:(cb:()=>void)=>{clocks.add(cb);return cb;},clearTimeout:(cb:()=>void)=>clocks.delete(cb)});
  function send(name:string,value?:unknown){events.get(name)?.(value);}
  return {state,mcp:new target.HarmonyMcpTransport(),send,clocks,closes:()=>closes};
}

test('first MCP call decodes split text arriving before headers and accepts an empty 202 acknowledgement',async()=>{
  const {mcp,send,closes,clocks,state}=adapter();
  let text='';
  const req=mcp.exchange(wire,chunk=>{text+=chunk;return true;});
  const split=new TextEncoder().encode('你好');
  send('dataReceive',split.slice(0,2).buffer);send('headersReceive',{'Content-Type':'application/json'});
  send('dataReceive',split.slice(2).buffer);send('dataEnd');
  assert.equal((await req).status,200);assert.equal(text,'你好');
  state.code=202;
  const ack=mcp.exchange(wire,()=>true);
  send('headersReceive',{});send('dataEnd');
  assert.equal((await ack).status,202);assert.equal(closes(),2);assert.equal(clocks.size,0);
});

test('MCP rejects missing or invalid statuses immediately and can retry after denied or failed setup',async()=>{
  for(const code of [undefined,null,0,100.1,NaN,600,'200']){
    const {state,mcp,send,clocks,closes}=adapter();
    state.code=code;
    const pending=mcp.exchange(wire,()=>true);
    send('headersReceive',{});send('dataEnd');
    await Promise.resolve();await Promise.resolve();
    // The timeout is not the response to an already completed, malformed request.
    clocks.forEach(f=>f());
    await assert.rejects(pending,/MCP_RESPONSE_INVALID/);
    assert.equal(closes(),1);assert.equal(clocks.size,0);
  }
  for(const flag of ['deny','empty','unavailable','failListener'] as const){
    const {state,mcp,clocks,closes,send}=adapter();
    state[flag]=true;
    await assert.rejects(mcp.exchange(wire,()=>true),/MCP_NETWORK_FAILED/);
    assert.equal(clocks.size,0);
    state[flag]=false;
    const ok=mcp.exchange(wire,()=>true);send('headersReceive',{});send('dataEnd');
    assert.equal((await ok).status,200);assert.equal(closes(),flag==='unavailable'?1:2);
  }
});

test('MCP cancel or system cleanup failure never masks the outcome, throws on exit, or closes a request twice',async()=>{
  const {state,mcp,closes,clocks,send}=adapter();
  state.closeError=true;
  const pending=mcp.exchange(wire,()=>{assert.fail('a late frame must be ignored');});
  const check=assert.rejects(pending,/MCP_CANCELLED/);
  assert.doesNotThrow(()=>mcp.cancel());mcp.cancel();send('headersReceive',{});send('dataEnd');
  await check;
  assert.equal(closes(),1);assert.equal(clocks.size,0);
  const ok=mcp.exchange(wire,()=>true);send('headersReceive',{});send('dataEnd');
  assert.equal((await ok).status,200);
  assert.doesNotThrow(()=>mcp.release({...wire,method:'DELETE'}));
  assert.equal(closes(),3);
  state.unavailable=true;
  assert.doesNotThrow(()=>mcp.release({...wire,method:'DELETE'}));
});

function localStorage(){
  const state={empty:false,denied:false,result:[] as unknown,removed:undefined as unknown};
  let written:Uint8Array|undefined;
  let calls=0;
  const asset={
    Tag:{ALIAS:1,SECRET:2,ACCESSIBILITY:3,SYNC_TYPE:4,CONFLICT_RESOLUTION:5,RETURN_TYPE:6},
    Accessibility:{DEVICE_FIRST_UNLOCKED:1},SyncType:{NEVER:1},ConflictResolution:{OVERWRITE:1},ReturnType:{ALL:1},
    add(attrs:Map<number,Uint8Array>){
      calls++;written=attrs.get(2);
      if(state.empty)return undefined;
      return state.denied?Promise.reject({code:201}):Promise.resolve();
    },
    query(){calls++;return state.denied?Promise.reject({code:201}):Promise.resolve(state.result);},
    remove(){calls++;if(state.empty)return undefined;return state.denied?Promise.reject(state.removed):Promise.resolve();}
  };
  type Store={put:(k:string,v:string)=>Promise<void>;get:(k:string)=>Promise<string>;remove:(k:string)=>Promise<void>};
  const modules:Record<string,unknown>={
    '@kit.NetworkKit':{},'@kit.BasicServicesKit':{},'@kit.AssetStoreKit':{asset},
    './Utf8':{utf8Bytes:(v:string)=>new TextEncoder().encode(v)},
    '@kit.ArkTS':{util:{TextDecoder:{create:()=>({decodeToString:(b:Uint8Array)=>new TextDecoder().decode(b)})}}},
    '../core/eta/mcp/mcpHttpClient':client,
    '../core/eta/mcp/mcpRepository':{McpServerRepository:class {constructor(_db:object,readonly store:Store){}}},
    './RuntimeStorage':{DatabaseDocumentStorage:class {}}
  };
  const target={} as {createEtaMcpRepository:(db:object)=>{store:Store}};
  runInNewContext(js,{exports:target,Uint8Array,require:(key:string)=>{assert.ok(key in modules,key);return modules[key];}});
  return {state,store:target.createEtaMcpRepository({}).store,calls:()=>calls,written:()=>written};
}

test('no system access on opening MCP settings, empty first read and rejected reads cannot become a saved value',async()=>{
  const {state,calls,store}=localStorage();
  assert.equal(calls(),0);
  for(const result of [[],null,[new Map([[2,new Uint8Array(0)]])]]){
    state.result=result;
    await assert.rejects(store.get('test'),/MCP_SECRET_READ_FAILED/);
  }
  const fresh=new TextEncoder().encode('sample');
  state.result=[new Map([[2,fresh]])];state.denied=true;
  await assert.rejects(store.get('test'),/MCP_SECRET_READ_FAILED/);
  state.denied=false;assert.equal(await store.get('test'),'sample');
  assert.ok(fresh.every(b=>b===0));
});

test('MCP storage confirms completed writes only, erasing temporary bytes after all failures and retries',async()=>{
  const {state,store,written}=localStorage();
  for(const mode of ['empty','denied'] as const){
    state[mode]=true;
    await assert.rejects(store.put('test','sample'),/MCP_SECRET_WRITE_FAILED/);
    assert.ok(written()?.every(b=>b===0));state[mode]=false;
  }
  await store.put('test','sample');
  assert.ok(written()?.every(b=>b===0));
});

test('MCP removal distinguishes missing item from refusal or absent SDK response',async()=>{
  const {state,store}=localStorage();
  state.empty=true;await assert.rejects(store.remove('test'),/MCP_SECRET_REMOVE_FAILED/);
  state.empty=false;state.denied=true;
  for(const error of [undefined,null,{code:201}]){
    state.removed=error;await assert.rejects(store.remove('test'),/MCP_SECRET_REMOVE_FAILED/);
  }
  state.removed={code:24000002};await store.remove('test');
  state.denied=false;await store.remove('test');
});
