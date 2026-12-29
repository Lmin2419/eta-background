// Permission results at the boundary of the real Harmony and cloud recorders.
// No microphone, network account or remote recognizer is used here.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { runInNewContext } from 'node:vm';
import { ModuleKind,ScriptTarget,transpileModule } from 'typescript';
import * as cloudSpeech from '../../../entry/src/main/ets/core/speech/cloudSpeech';
import * as realtime from '../../../entry/src/main/ets/core/speech/realtimeAsr';

interface Recorder { start:(...args:unknown[])=>Promise<void>;cancel:()=>void }
interface Ports {
  SpeechService:new()=>Recorder;
  CloudVoiceDevice:new(context:object,store:object,journal:object,uuid:()=>string)=>Recorder;
}
function source(cloud:boolean){
  const path=cloud?'main/ets/platform/CloudVoiceDevice.ets':'default/ets/platform/SpeechService.ets';
  return transpileModule(readFileSync('entry/src/'+path,'utf8'),{
    compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}
  }).outputText;
}
const localSource=source(false),cloudSource=source(true);
function capture(cloud:boolean){
  const calls:string[]=[],events:string[]=[];
  const next={permission:async():Promise<unknown>=>({authResults:[0]})};
  const context={resourceManager:{getStringSync:(id:string)=>id}};
  const modules:Record<string,object>={
    '@kit.AbilityKit':{abilityAccessCtrl:{createAtManager:()=>({
      async requestPermissionsFromUser(target:object,permissions:string[]){
        assert.equal(target,context);
        assert.deepEqual(Array.from(permissions),['ohos.permission.MICROPHONE']);
        calls.push('prompt');return next.permission();
      }
    })}},
    '@kit.CoreSpeechKit':{speechRecognizer:{createEngine:async()=>{
      calls.push('engine');return {setListener(){},startListening(){},shutdown(){},cancel(){}};
    }}},
    '@kit.ArkTS':{util:{generateRandomUUID:()=>'session'}},
    '@kit.BasicServicesKit':{deviceInfo:{sdkApiVersion:23}},
    '@kit.AudioKit':{audio:{
      AudioSamplingRate:{},AudioChannel:{},AudioSampleFormat:{},AudioEncodingType:{},SourceType:{},
      createAudioCapturer:async()=>{calls.push('recorder');throw Error('internal native failure');}
    }},
    '@kit.NetworkKit':{},'@kit.CryptoArchitectureKit':{},
    '../../../main/ets/core/audio':{},'../core/speech/cloudSpeech':cloudSpeech,
    '../core/speech/realtimeAsr':realtime,'./RealtimeSpeechDevice':{},
    './Utf8':{},'./TextSha256':{},'./CloudSpeechPlayer':{CloudSpeechPlayer:class {stop(){}}}
  };
  const ports={} as Ports;
  runInNewContext(cloud?cloudSource:localSource,{exports:ports,setTimeout,clearTimeout,
    $r:(id:string)=>({id}),require:(key:string)=>{assert.ok(Object.hasOwn(modules,key),key);return modules[key];}});
  const device=cloud?new ports.CloudVoiceDevice(context,{},{},()=> 'id'):new ports.SpeechService();
  const status=(_text:string,event:string)=>events.push(event);
  const start=()=>cloud?device.start(()=>{},status,'flash',{key:'demo',international:false}):
    device.start(context,()=>{},status);
  return {calls,events,next,start,device};
}

for(const cloud of [false,true]){
  const kind=cloud?'Cloud':'Local';
  test(kind+' permissions wait for an explicit request. Denial prevents recorder initialization',async()=>{
    const {calls,events,next,start}=capture(cloud);
    assert.deepEqual(calls,[]);
    next.permission=async()=>({authResults:[-1]});
    await assert.rejects(start(),/speech_mic_permission/);
    assert.deepEqual(events,['permissionDenied']);assert.deepEqual(calls,['prompt']);
  });
  test(kind+' empty responses and system errors surface a local failure without exposing native messages',async()=>{
    for(const result of [null,{}, {authResults:[]},{authResults:[0,0]},'throw']){
      const {calls,events,next,start}=capture(cloud);
      next.permission=async()=>{if(result==='throw')throw Error('native value');return result;};
      await assert.rejects(start(),/voice_i18n_recorder_init_failed/);
      assert.deepEqual(calls,['prompt']);assert.deepEqual(events,['audioUnavailable']);
    }
  });
  test(kind+' a cancelled prompt cannot start the microphone or update a newer screen',async()=>{
    const {calls,events,next,start,device}=capture(cloud);
    next.permission=async()=>{device.cancel();return {authResults:[0]};};
    await start();assert.deepEqual(calls,['prompt']);assert.deepEqual(events,[]);
  });
  test(kind+' initialization failure after granting access stays actionable and private',async()=>{
    const {calls,events,start}=capture(cloud);
    await assert.rejects(start(),/voice_i18n_recorder_init_failed/);
    assert.equal(events[0],'permissionGranted');
    assert.equal(calls[0],'prompt');assert.equal(calls.at(-1),'recorder');
  });
}
