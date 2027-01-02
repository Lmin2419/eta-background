// Device socket callback boundaries, using in-process substitutes and no network.
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {ModuleKind,ScriptTarget,transpileModule} from 'typescript';
import * as doubao from '../../../entry/src/main/ets/core/speech/doubaoTts';
import * as provider from '../../../entry/src/main/ets/core/speech/providerTts';
import * as recognition from '../../../entry/src/main/ets/core/speech/realtimeAsr';
import * as synthesis from '../../../entry/src/main/ets/core/speech/realtimeTts';
import {utf8Size} from '../../../entry/src/main/ets/core/eta/searchSuggestionsBudget';
import {CloudAccount,emptyCloud} from '../../../entry/src/main/ets/core/speech/cloudSpeech';
import {TtsConnection,ttsDefaults} from '../../../entry/src/main/ets/core/speech/providerTts';

interface SpeechPorts{
  RealtimeSpeechDevice:new(engine:string,account:CloudAccount,automatic:boolean)=>{
    start:(update:(value:unknown)=>void,failed:(code:string)=>void)=>Promise<void>;
    close:()=>void;
  };
  QwenSpeechSocket:new()=>{
    run:(config:TtsConnection,text:string,feed:(audio:Uint8Array)=>void,doubao?:boolean)=>Promise<void>;
    close:()=>void;
  };
}
const tick=()=>new Promise(resolve=>setImmediate(resolve));
const compiled=new Map<string,string>();
function fixture(input:boolean){
  const file=input?'RealtimeSpeechDevice':'QwenSpeechSocket';
  const src=compiled.get(file)||transpileModule(readFileSync('entry/src/main/ets/platform/'+file+'.ets','utf8'),{
    compilerOptions:{module:ModuleKind.CommonJS,target:ScriptTarget.ES2022}
  }).outputText;
  compiled.set(file,src);
  const handlers=new Map<string,(error?:unknown,data?:unknown)=>void>(),writes:string[]=[],timers=new Set<number>();
  let sequence=0;
  const state={closed:0,blocked:false,failSend:false};
  const socket={
    on:(name:string,handler:(error?:unknown,data?:unknown)=>void)=>{handlers.set(name,handler);},
    connect(){if(state.blocked)throw Error('sensitive detail');return Promise.resolve(true);},
    send:async(raw:string)=>{writes.push(raw);return !state.failSend;},
    close:async()=>{state.closed++;return true;}
  };
  const kit={webSocket:{createWebSocket:()=>socket}};
  const util={generateRandomUUID:()=>String(++sequence),Base64Helper:class {
    decodeSync(text:string){return Uint8Array.from(Buffer.from(text,'base64'));}
  }};
  const api={} as SpeechPorts;
  runInNewContext(src,{exports:api,require:(id:string)=>{
    if(id==='@kit.NetworkKit')return kit;
    if(id==='@kit.BasicServicesKit')return {deviceInfo:{sdkApiVersion:26}};
    if(id.endsWith('/providerTts'))return provider;
    if(id.endsWith('/doubaoTts'))return doubao;
    if(id==='@kit.ArkTS')return {util};
    if(id.endsWith('/realtimeAsr'))return recognition;
    if(id.endsWith('/realtimeTts'))return synthesis;
    if(id.endsWith('/searchSuggestionsBudget'))return {utf8Size};
    if(id==='./Utf8')return {utf8Bytes:(text:string)=>Buffer.from(text)};
    throw Error(id);
  },setTimeout:()=>{timers.add(++sequence);return sequence;},clearTimeout:(id:number)=>{timers.delete(id);}});
  const failure:string[]=[],updates:unknown[]=[];
  const start=()=>input?
    new api.RealtimeSpeechDevice('qwenRealtime',{...emptyCloud(),key:'example',qwenAsr:recognition.qwenDefaults()},false)
      .start(value=>updates.push(value),code=>failure.push(code)):
    new api.QwenSpeechSocket().run({...ttsDefaults().qwen,key:'example'},'hello',audio=>updates.push([...audio]));
  const event=(name:string,error?:unknown,data?:unknown)=>handlers.get(name)!(error,data);
  const v3=()=>new api.QwenSpeechSocket().run({...ttsDefaults().doubao,key:'example',model:doubao.DOUBAO_TTS_3,voice:'sample'},
    'hello',audio=>updates.push([...audio]),true);
  return {state,writes,start,timers,event,updates,failure,v3};
}

for(const input of [true,false]){
  const direction=input?'recognition':'synthesis';
  test(direction+' does not send configuration on a denied opening and retires its timeouts',async()=>{
    const f=fixture(input),operation=f.start().catch(error=>error.message);
    assert.equal(f.writes.length,0);
    f.event('open',{code:201});
    await tick();
    assert.equal(f.writes.length,0);
    assert.match(await operation,/connection/);
    assert.equal(f.state.closed,1);assert.equal(f.timers.size,0);
    f.event('open');assert.equal(f.writes.length,0);
  });
  test(direction+' releases the socket when connect throws and never returns system details',async()=>{
    const f=fixture(input);f.state.blocked=true;
    await assert.rejects(f.start(),/connection/);
    assert.equal(f.state.closed,1);assert.equal(f.timers.size,0);
  });
  test(direction+' rejects empty message payloads and ignores delayed data from closed sockets',async()=>{
    for(const value of [null,undefined,'',new ArrayBuffer(0)]){
      const f=fixture(input),operation=f.start().catch(error=>error.message);
      f.event('open');await tick();
      assert.doesNotThrow(()=>f.event('message',null,value));
      assert.match(await operation,/receive/);
      assert.equal(f.state.closed,1);assert.equal(f.timers.size,0);
      f.event('message',null,'{"type":"session.updated"}');
      assert.deepEqual(f.updates,[]);
    }
  });
  test(direction+' reports send failure once and does not deliver a partial result',async()=>{
    const f=fixture(input);f.state.failSend=true;
    const operation=f.start().catch(error=>error.message);
    f.event('open');assert.match(await operation,/send/);
    f.event('error');f.event('close');await tick();
    assert.equal(f.state.closed,1);assert.equal(f.timers.size,0);assert.deepEqual(f.updates,[]);
  });
}

test('a working synthesis stream receives audio once and finishes normally',async()=>{
  const f=fixture(false),operation=f.start();
  f.event('open');await tick();f.event('message',null,'{"type":"session.updated"}');await tick();
  f.event('message',null,'{"type":"response.audio.delta","delta":"AQI="}');
  f.event('message',null,'{"type":"session.finished"}');
  await operation;assert.deepEqual(f.updates,[[1,2]]);
  assert.equal(f.state.closed,1);assert.equal(f.timers.size,0);
});

test('a working recognition stream reports a later failure exactly once after startup',async()=>{
  const f=fixture(true),operation=f.start();
  f.event('open');await tick();f.event('message',null,'{"type":"session.updated"}');
  await operation;
  f.event('error');f.event('error');f.event('close');await tick();
  assert.deepEqual(f.failure,['speech connection']);assert.equal(f.state.closed,1);assert.equal(f.timers.size,0);
});

test('Doubao 3.0 waits for ready, sends text only once and retires after a checked final',async()=>{
  const f=fixture(false),operation=f.v3();
  f.event('open');await tick();assert.equal(f.writes.length,1);
  const {session_id,...init}=JSON.parse(f.writes[0]);assert.ok(session_id);
  assert.deepEqual(init,{event:'init',model_id:'doubao-seed-tts-3.0',output_format:{format:'pcm',sample_rate:24000},enable_subtitle:false});
  f.event('message',null,'{"event":"ready"}');await tick();
  f.event('message',null,'{"event":"ready"}');await tick();
  assert.deepEqual(f.writes.slice(1).map(raw=>JSON.parse(raw)),[{event:'text',content:'hello'},{event:'close'}]);
  f.event('message',null,'{"event":"audio","audio":"AQI="}');
  f.event('message',null,'{"event":"final","reason":"TTS_STREAM_FINAL_REASON_CLOSED","is_final":true}');
  await operation;
  f.event('message',null,'{"event":"audio","audio":"AwQ="}');
  assert.deepEqual(f.updates,[[1,2]]);
  assert.equal(f.state.closed,1);assert.equal(f.timers.size,0);
});

test('Doubao handshake rejection and authentication error never retry the same request in HTTP',async()=>{
  for(const refusal of [false,true]){
    const f=fixture(false),operation=f.v3().catch(e=>e.message);
    if(refusal)f.event('openInfo',null,{status:403,message:'private'});
    else{
      f.event('open');await tick();
      f.event('message',null,'{"event":"error","error":{"code":"voice_access_denied","message":"private"}}');
    }
    const code=await operation;
    assert.equal(code,refusal?'tts doubao auth':'tts doubao voice_access_denied');
    assert.equal(doubao.allowTtsFallback(false,code),false);
    assert.equal(f.state.closed,1);assert.equal(f.timers.size,0);
  }
});
