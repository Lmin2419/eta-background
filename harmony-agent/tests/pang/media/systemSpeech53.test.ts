import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {transpileModule,ScriptTarget,ModuleKind} from 'typescript';
import * as sound from '../../../entry/src/main/ets/core/audio';
import type {VoiceStatus} from '../../../entry/src/main/ets/core/speech/voiceSession';

interface Recognition {
  onResult(id:string,result:unknown):void;
  onComplete(id:string):void;
  onError(id:string,code:number):void;
  onStart(id:string):void;
}
interface Player {onStop(id:string):void;onError(id:string,code:number):void}
interface Service {
  start(context:object,result:(text:string)=>void,status:VoiceStatus):Promise<void>;
  speak(text:string,status:VoiceStatus):Promise<void>;
  cancel():void;
  stopSpeaking():void;
}
const code=transpileModule(readFileSync('entry/src/default/ets/platform/SpeechService.ets','utf8'),
 {compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
function setup(){
  let serial=0,id='',speaker='';
  const listeners:Recognition[]=[],speakers:Player[]=[],results:string[]=[],events:string[]=[],released:string[]=[];
  const callbacks=new Map<string,(payload:unknown)=>void>();
  const resources={resourceManager:{getStringSync:(key:string)=>key}};
  const status:VoiceStatus=(text,event)=>{events.push(event+':'+text);};
  const ports:Record<string,object>={
   '@kit.AudioKit':{audio:{AudioSamplingRate:{},AudioChannel:{},AudioSampleFormat:{},AudioEncodingType:{},SourceType:{},
     InterruptHint:{INTERRUPT_HINT_STOP:1,INTERRUPT_HINT_PAUSE:2,INTERRUPT_HINT_DUCK:3,INTERRUPT_HINT_MUTE:4},
     async createAudioCapturer(){return {
       on:(event:string,handler:(value:unknown)=>void)=>callbacks.set(event,handler),
       start:async()=>{},stop(){throw Error('interrupted');},async release(){released.push('recorder');}
     };}}},
   '@kit.AbilityKit':{abilityAccessCtrl:{createAtManager:()=>({requestPermissionsFromUser:async()=>({authResults:[0]})})}},
   '@kit.ArkTS':{util:{generateRandomUUID:()=>String(++serial)}},
   '@kit.CoreSpeechKit':{
     speechRecognizer:{createEngine:async()=>({
       setListener:(value:Recognition)=>listeners.push(value),
       startListening:(input:{sessionId:string})=>{id=input.sessionId;},cancel(){},shutdown(){released.push('recognizer');}
     })},
     textToSpeech:{createEngine:async()=>({
       setListener:(value:Player)=>speakers.push(value),
       speak:(_text:string,options:{requestId:string})=>{speaker=options.requestId;},
       stop(){},shutdown(){released.push('speaker');}
     })}
   },
   '../../../main/ets/core/audio':sound
  };
  const api={} as {SpeechService:new()=>Service};
  runInNewContext(code,{exports:api,require:(key:string)=>ports[key],setTimeout,clearTimeout,$r:(id:string)=>({id})});
  const service=new api.SpeechService();
  return {service,results,events,listeners,speakers,callbacks,released,
   async listen(){await service.start(resources,v=>results.push(v),status);return id;},
   async speak(){await service.speak('Read aloud',status);return speaker;}};
}
test('a call interrupt releases the recorder, stale and empty ASR callbacks cannot inject text into the next session',async()=>{
  const f=setup();const first=await f.listen(),old=f.listeners[0];
  try{
    old.onStart(first);old.onResult(first,undefined);old.onResult(first,{result:''});
    old.onResult('wrong',{result:'bad'});assert.deepEqual(f.results,[]);
    const interrupt=f.callbacks.get('audioInterrupt')!;
    interrupt({hintType:0});assert.deepEqual(f.released,[]);
    interrupt({hintType:2});old.onComplete(first);
    await Promise.resolve();assert.deepEqual(f.released.sort(),['recognizer','recorder']);
    assert.equal(f.events.at(-1),'failed:app.string.voice_interruption_microphone_busy');
    const next=await f.listen();
    old.onResult(first,{result:'late',isFinal:true});old.onError(first,201);interrupt({hintType:1});
    f.listeners[1].onResult(next,{result:'new',isFinal:true});f.listeners[1].onComplete(next);
    assert.deepEqual(f.results,['new']);assert.equal(f.events.at(-1),'completed:app.string.pang53_system_speech_complete');
    assert.equal(f.events.filter(v=>v.startsWith('failed:')).length,1);
  }finally{f.service.cancel();}
});
test('only an unexpected native stop of the active speech request is reported as focus loss',async()=>{
  const f=setup();
  const id=await f.listen();f.service.cancel();f.listeners[0].onError(id,201);
  const first=await f.speak();f.service.stopSpeaking();f.speakers[0].onStop(first);
  assert.equal(f.events.filter(v=>v.startsWith('failed:')).length,0);
  const second=await f.speak();f.speakers[1].onStop(first);f.speakers[1].onStop(second);
  f.speakers[1].onError(second,100);
  assert.deepEqual(f.events.filter(v=>v.startsWith('failed:')),['failed:app.string.voice_i18n_audio_focus_unavailable']);
  assert.equal(f.released.filter(v=>v==='speaker').length,2);
});
