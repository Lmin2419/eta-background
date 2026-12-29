import test from 'node:test';
import assert from 'node:assert/strict';
import { RunControl } from '../../../entry/src/main/ets/core/types';
import { VoiceDevice,VoiceSession,VoiceStatus } from '../../../entry/src/main/ets/core/speech/voiceSession';
import { probeSpeech } from '../../../entry/src/main/ets/core/speech/systemSpeechProbe';
import { SpeechRefinement,plausibleTranscript,refinementPrompt } from '../../../entry/src/main/ets/core/speech/speechRefinement';
import { voiceDefaults,VoicePreferencesRepository } from '../../../entry/src/main/ets/core/speech/voicePreferences';
import type { HttpTransport } from '../../../entry/src/main/ets/core/model';

function device(start:VoiceDevice['start'],cancel:()=>void=()=>{}):VoiceDevice{
  return {available:true,cloudAvailable:true,start,cancel,foreground(){},async speak(){},async finish(){},pause(){},resume(){},stopSpeaking(){}};
}
const noop=()=>{};
const config=async()=>({model:'current',baseUrl:'https://provider.example/v1',apiKey:'do-not-emit',screenshots:false});
function reply(content:string,reason='stop'){
  return JSON.stringify({choices:[{message:{role:'assistant',content},finish_reason:reason}]});
}

test('the recognition service check needs both callbacks and audio setup, and exports no captured words',async()=>{
  let state:VoiceStatus=noop,progress=0,canceled=0;
  const engine=device(async(text,status)=>{
    state=status;
    status('','permissionGranted');status('','permissionGranted');
    text('do not include words');
  },()=>canceled++);
  const running=probeSpeech(engine,new RunControl(),()=>progress++);
  await new Promise(resolve=>setImmediate(resolve));
  assert.equal(progress,1);assert.equal(canceled,0);
  state('','started');
  assert.deepEqual(await running,{outcome:'ready'});
  state('','failed',42);
  assert.equal(canceled,1);
  assert.deepEqual(await probeSpeech(undefined,new RunControl(),noop),{outcome:'none'});
  const broken=device(async(_text,status)=>{status('','started');status('','audioUnavailable');throw Error('not recorded');});
  assert.deepEqual(await probeSpeech(broken,new RunControl(),noop),{outcome:'audio'});
  const denied=device(async(_text,status)=>{status('','permissionDenied');throw Error('permission');});
  assert.deepEqual(await probeSpeech(denied,new RunControl(),noop),{outcome:'denied'});
  const stopped=device(async(_text,status)=>{status('device text','failed',201);});
  assert.deepEqual(await probeSpeech(stopped,new RunControl(),noop),{outcome:'refused'});
});

test('probe times out five seconds after permission and is canceled on page close',async t=>{
  t.mock.timers.enable({apis:['setTimeout']});
  let state:VoiceStatus=noop;
  const delayed=device(async(_text,status)=>{state=status;status('','permissionGranted');await new Promise<void>(()=>{});});
  const voice=new VoiceSession(delayed,noop);
  const first=voice.probe('speech',noop);
  t.mock.timers.tick(4999);
  assert.equal(voice.snapshot().phase,'opening');
  t.mock.timers.tick(1);
  assert.deepEqual(await first,{outcome:'silent'});
  const next=voice.probe('speech',noop);
  voice.sync('other');
  state('','started');
  assert.equal(await next,undefined);
  assert.equal(voice.snapshot().phase,'idle');
});

test('optional transcript refinement persists and sends no chat history, screenshots or tools',async()=>{
  let stored='';
  const open=()=>new VoicePreferencesRepository({read:async()=>stored,write:async v=>{stored=v;}});
  const first=open();await first.load();
  assert.equal(!!voiceDefaults().refineTranscript,false);
  await first.save({refineTranscript:true});
  const second=open();await second.load();
  assert.equal(second.snapshot().refineTranscript,true);
  let body='';
  const transport:HttpTransport={post:async(_u,_h,text)=>{body=text;return reply('Python 代码');},cancel:noop};
  const refiner=new SpeechRefinement(config,()=>transport,noop);
  assert.equal(await refiner.refine('配森 代码',new RunControl()),'Python 代码');
  const input=JSON.parse(body);
  assert.deepEqual(input.messages.map((m:{content:string})=>m.content),[refinementPrompt,'配森 代码']);
  assert.equal(input.tools?.length||0,0);assert.doesNotMatch(body,/do-not-emit/);
});

test('refinement rejects tool calls, incomplete or implausible output, empty replies and credential echo',async()=>{
  for(const output of ['null','abcdefgh'.repeat(8),'','do-not-emit']){
    const run=new SpeechRefinement(config,()=>({post:async()=>reply(output),cancel:noop}),noop);
    assert.equal(await run.refine('配森 代码',new RunControl()),'配森 代码');
  }
  assert.equal(plausibleTranscript('abcde','xy'),true);
  assert.equal(plausibleTranscript('abcde','x'),false);
  for(const reason of ['tool_calls','length']){
    const run=new SpeechRefinement(config,()=>({post:async()=>reply('Python 代码',reason),cancel:noop}),noop);
    assert.equal(await run.refine('配森 代码',new RunControl()),'配森 代码');
  }
  let loaded=0;
  const skip=new SpeechRefinement(async()=>{loaded++;return undefined;},()=>{throw Error('should not open');},noop);
  assert.equal(await skip.refine('a',new RunControl()),'a');
  assert.equal((await skip.refine('a'.repeat(2001),new RunControl())).length,2001);
  assert.equal(loaded,0);
});

test('slow model request is canceled at eight seconds even if the transport fails to settle',async t=>{
  t.mock.timers.enable({apis:['setTimeout']});
  let stopped=0;
  const run=new SpeechRefinement(config,()=>({post:async()=>new Promise<string>(()=>{}),cancel:()=>stopped++}),noop);
  const task=run.refine('original',new RunControl());
  await new Promise(resolve=>setImmediate(resolve));
  t.mock.timers.tick(7999);assert.equal(stopped,0);
  t.mock.timers.tick(1);assert.equal(await task,'original');
  assert.equal(stopped,1);
});

test('switching owner cancels correction without submitting a stale dictation',async()=>{
  let done:VoiceStatus=noop,next:(word:string)=>void=noop,canceled=0;
  const service=device(async(text,status)=>{done=status;text('original');});
  const session=new VoiceSession(service,noop,{refine:async(_text,control)=>{
    control.onStop(()=>canceled++);
    return new Promise(resolve=>{next=resolve;});
  }});
  const received:string[]=[];
  await session.listen('chat',false,value=>received.push(value),false,'system',undefined,true);
  done('','completed');
  assert.equal(session.snapshot().phase,'recognizing');
  session.sync('elsewhere');next('unexpected');
  await new Promise(resolve=>setImmediate(resolve));
  assert.equal(canceled,1);assert.deepEqual(received,[]);
});
