// Device socket callback boundaries, using in-process substitutes and no network.
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {ModuleKind,ScriptTarget,transpileModule} from 'typescript';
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
    run:(config:TtsConnection,text:string,feed:(audio:Uint8Array)=>void)=>Promise<void>;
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
    if(id==='@kit.BasicServicesKit')return {};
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
  return {state,writes,start,timers,event,updates,failure};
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
