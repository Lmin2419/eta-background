import { strict as assert } from 'node:assert';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { runInNewContext } from 'node:vm';
import { ModuleKind,ScriptTarget,transpileModule } from 'typescript';
import * as cloud from '../../../entry/src/main/ets/core/speech/cloudSpeech';
import * as doubao from '../../../entry/src/main/ets/core/speech/doubaoTts';
import * as provider from '../../../entry/src/main/ets/core/speech/providerTts';
import * as realtime from '../../../entry/src/main/ets/core/speech/realtimeAsr';
import * as streaming from '../../../entry/src/main/ets/core/speech/realtimeTts';

function source(name:string):string {
  return transpileModule(readFileSync('entry/src/main/ets/platform/'+name+'.ets','utf8'),{
    compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}
  }).outputText;
}
const player=source('CloudSpeechPlayer'),device=source('CloudVoiceDevice');
interface Device {
  start(...args:unknown[]):Promise<void>;
  finish():Promise<void>;
  cancel():void;
  player:{speak(...args:unknown[]):Promise<void>;stop():void};
}
type Listener=(event:unknown)=>unknown;
const tick=()=>new Promise<void>(resolve=>setImmediate(resolve));
const focus='failed:app.string.voice_i18n_audio_focus_unavailable';

function trial(){
  const events:string[]=[],calls:string[]=[];
  const live:Record<string,Listener>={};
  const options={responseLimit:0,empty:false,failRegistration:false,failStop:false};
  function make(label:string){
    calls.push(label);
    return {
      on(kind:string,callback:Listener){
        if(kind==='audioInterrupt'&&options.failRegistration)throw Error('private audio data');
        live[kind]=callback;
      },
      off(kind:string){delete live[kind];},
      async start(){calls.push('start');},async drain(){calls.push('drain');},
      stop(){calls.push('stop');if(options.failStop)throw Error('private stop error');return Promise.resolve();},
      async release(){calls.push('release');}
    };
  }
  const modules:Record<string,object>={
    '@kit.AbilityKit':{abilityAccessCtrl:{createAtManager:()=>({
      requestPermissionsFromUser:async()=>({authResults:[0]})
    })}},
    '@kit.ArkTS':{util:{generateRandomUUID:()=>'sample',Base64Helper:class {encodeToStringSync(){return 'AA==';}}}},
    '@kit.BasicServicesKit':{deviceInfo:{sdkApiVersion:23}},
    '@kit.AudioKit':{audio:{
      AudioSamplingRate:{},AudioChannel:{},AudioSampleFormat:{},AudioEncodingType:{},SourceType:{},StreamUsage:{},
      AudioDataCallbackResult:{VALID:1,INVALID:0},
      InterruptHint:{INTERRUPT_HINT_STOP:3,INTERRUPT_HINT_PAUSE:2,INTERRUPT_HINT_DUCK:4,INTERRUPT_HINT_MUTE:6},
      createAudioCapturer:async()=>make('microphone'),createAudioRenderer:async()=>make('speaker')
    }},
    '@kit.NetworkKit':{http:{RequestMethod:{},HttpDataType:{},createHttp:()=>({
      async request(url:string,input:{maxLimit:number}){
        calls.push('http');options.responseLimit=input.maxLimit;
        if(url.includes('chat/completions'))return {responseCode:200,header:{},result:'{}'};
        return {responseCode:200,header:{},result:new ArrayBuffer(options.empty?0:4)};
      },
      destroy(){calls.push('destroy');}
    })}},
    '@kit.CryptoArchitectureKit':{},'../core/speech/cloudSpeech':cloud,'../core/speech/realtimeAsr':realtime,
    '../core/speech/realtimeTts':streaming,'../core/speech/providerTts':provider,'../core/speech/doubaoTts':doubao,'../core/speech/boundSpeech':{},
    './Utf8':{},'./TextSha256':{},'./RealtimeSpeechDevice':{},'./QwenSpeechSocket':{}
  };
  function load(source:string,exports:object){
    runInNewContext(source,{exports,ArrayBuffer,Uint8Array,setTimeout,clearTimeout,
      $r:(id:string)=>({id}),require:(key:string)=>{assert.ok(Object.hasOwn(modules,key),key);return modules[key];}});
  }
  const audioPort={},voicePort={} as {CloudVoiceDevice:new(...args:object[])=>Device};
  load(player,audioPort);modules['./CloudSpeechPlayer']=audioPort;
  load(device,voicePort);
  const context={resourceManager:{getStringSync:(id:string)=>id}};
  const store={effectiveTts:async()=>({...provider.ttsDefaults().openai,key:'sample'})};
  const port=new voicePort.CloudVoiceDevice(context,store,{},()=> 'id');
  const status=(label:string,event:string)=>events.push(event+':'+label);
  const listen=()=>port.start(()=>assert.fail('interrupted audio must be discarded'),status,'flash',{key:'demo',international:false});
  const read=()=>port.player.speak('你好',status,'openai');
  const stop=()=>{port.cancel();port.player.stop();};
  return {events,calls,options,live,listen,read,stop,finish:()=>port.finish()};
}

test('system interrupts recording before transcription, drops late frames and releases even on native stop exception',async t=>{
  const {events,calls,options,live,listen,stop}=trial();t.after(stop);
  await listen();
  const interrupt=live.audioInterrupt,old=live.readData;
  assert.equal(typeof interrupt,'function');
  old(new ArrayBuffer(200));
  interrupt({hintType:1});assert.deepEqual(events,['permissionGranted:']);
  options.failStop=true;
  interrupt({hintType:3});await tick();
  assert.deepEqual(events,['permissionGranted:',focus]);
  assert.deepEqual(calls,['microphone','start','stop','release']);
  assert.deepEqual(Object.keys(live),[]);
  options.failStop=false;
  await listen();
  old(new ArrayBuffer(200));interrupt({hintType:2});
  assert.equal(events.at(-1),'permissionGranted:');assert.equal(calls.at(-1),'start');
  live.audioInterrupt({hintType:6});await tick();
  assert.equal(events.at(-1),focus);
  assert.equal(calls.filter(x=>x==='release').length,2);
  assert.ok(!calls.includes('http'));
});

test('interrupted playback ends without waiting for another audio frame, stale interrupts cannot stop a new read',async t=>{
  const {events,calls,live,read,stop}=trial();t.after(stop);
  const first=read();await tick();
  assert.deepEqual(events,['started:']);
  const interrupt=live.audioInterrupt,write=live.writeData;
  assert.equal(typeof interrupt,'function');
  interrupt({hintType:5});assert.deepEqual(events,['started:']);
  interrupt({hintType:2});await tick();
  assert.deepEqual(events,['started:',focus]);await first;
  assert.deepEqual(calls,['http','destroy','speaker','start','release']);
  assert.deepEqual(Object.keys(live),[]);
  const second=read();await tick();
  interrupt({hintType:4});assert.equal(write(new ArrayBuffer(4)),0);
  assert.equal(live.writeData(new ArrayBuffer(8)),1);
  await second;
  assert.deepEqual(events,['started:',focus,'started:','completed:']);
  assert.deepEqual(calls.slice(-2),['drain','release']);
  assert.deepEqual(Object.keys(live),[]);
});

test('failed native interrupt listener registration leaves no active stream and can be retried',async t=>{
  const {events,calls,options,live,listen,read,stop}=trial();t.after(stop);
  options.failRegistration=true;
  await assert.rejects(listen(),/voice_i18n_recorder_init_failed/);await tick();
  assert.deepEqual(calls,['microphone','stop','release']);
  const failed=read();await tick();
  assert.equal(events.at(-1),'failed:app.string.pang_speech_synthesis_unavailable');await failed;
  assert.equal(calls.at(-1),'release');assert.deepEqual(Object.keys(live),[]);
  options.failRegistration=false;await listen();
  assert.equal(calls.at(-1),'start');
});

test('empty speech never opens a speaker and a new read succeeds',async t=>{
  const {events,calls,options,live,read,stop}=trial();t.after(stop);
  options.empty=true;await read();
  assert.deepEqual(events,['failed:app.string.voice_i18n_audio_format_or_length_invalid']);
  assert.deepEqual(calls,['http','destroy']);
  options.empty=false;const retry=read();await tick();
  assert.equal(live.writeData(new ArrayBuffer(4)),1);await retry;
  assert.equal(events.at(-1),'completed:');
});

test('a malformed transcription response uses the Android 2 MiB JSON budget, reports failure and releases the request',async t=>{
  const {events,calls,options,live,listen,finish,stop}=trial();t.after(stop);
  await listen();live.readData(new ArrayBuffer(4));await finish();
  assert.equal(options.responseLimit,2*1024*1024);
  assert.deepEqual(calls,['microphone','start','stop','release','http','destroy']);
  assert.deepEqual(events,['permissionGranted:','processing:','failed:app.string.voice_i18n_qwen_asr_failed']);
});
