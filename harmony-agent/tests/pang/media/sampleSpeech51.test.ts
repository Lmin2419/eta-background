// Exercise the disposable system callback source through the production session.
import test from 'node:test';
import assert from 'node:assert/strict';
import ts from 'typescript';
import {readFileSync} from 'node:fs';
import {VoiceSession, VoiceStatus, VoiceDevice} from '../../../entry/src/main/ets/core/speech/voiceSession';

interface SampleService {
  start(context:object,result:(text:string)=>void,status:VoiceStatus):Promise<void>;
  finish():Promise<void>;
  cancel():void;
  speak(text:string,status:VoiceStatus,speed:number):Promise<void>;
  pauseSpeech():void;
  resumeSpeech():void;
  stopSpeaking():void;
}
function sample():SampleService {
  const code=ts.transpileModule(readFileSync('scripts/pang-ci/native/overlay/SampleSpeech.ets','utf8'),
    {compilerOptions:{target:ts.ScriptTarget.ES2022,module:ts.ModuleKind.CommonJS}}).outputText;
  const output={} as {SampleSpeech:new()=>SampleService};
  new Function('exports','require',code)(output,(name:string)=>{
    assert.equal(name,'../../../emulator/ets/platform/SpeechService');
    return {SpeechService:class {}};
  });
  return new output.SampleSpeech();
}

test('only speech callbacks drive sample failure, dictation, playback and interruption',async()=>{
  const service=sample();
  const device:VoiceDevice={
    available:true, foreground:()=>{},
    start:(result,status)=>service.start({},result,status), finish:()=>service.finish(), cancel:()=>service.cancel(),
    speak:(text,status,speed)=>service.speak(text,status,speed),
    pause:()=>service.pauseSpeech(),resume:()=>service.resumeSpeech(),stopSpeaking:()=>service.stopSpeaking()
  };
  const session=new VoiceSession(device,()=>{}),sent:string[]=[];
  const listen=(continuous=false)=>session.listen('owner',false,text=>{sent.push(text);},continuous);
  await listen();
  assert.equal(session.snapshot().phase,'error');
  assert.equal(session.snapshot().text,'示例识别服务暂不可用');
  await listen();
  assert.equal(session.snapshot().phase,'listening');
  assert.equal(session.snapshot().text,'voice fixture');
  assert.deepEqual(sent,[]);
  await session.finish();
  assert.deepEqual(sent,['voice fixture']);
  await session.read('owner','reply',1.25);
  assert.equal(session.snapshot().phase,'playing');
  session.togglePlayback();
  assert.equal(session.snapshot().phase,'paused');
  session.togglePlayback();
  assert.equal(session.snapshot().phase,'playing');
  session.stop();
  assert.equal(session.snapshot().phase,'idle');
  await listen(true);
  assert.equal(session.snapshot().text,'local task fixture');
  session.stop();
  await service.finish();
  assert.deepEqual(sent,['voice fixture']);
  assert.equal(session.snapshot().phase,'idle');
});
