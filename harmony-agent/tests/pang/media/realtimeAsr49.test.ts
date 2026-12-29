import { test } from 'node:test';
import assert from 'node:assert/strict';
import { gzipSync,gunzipSync } from 'node:zlib';
import { emptyCloud,cloudReady,CloudSpeechStore } from '../../../entry/src/main/ets/core/speech/cloudSpeech';
import { handshake,SpeechStream,qwenDefaults,doubaoDefaults,doubaoFrame,streamFrameBudget } from '../../../entry/src/main/ets/core/speech/realtimeAsr';

const codec={
  encode:(s:string)=>Buffer.from(s),
  text:(b:Uint8Array)=>Buffer.from(b).toString(),
  base64:(b:Uint8Array)=>Buffer.from(b).toString('base64'),
  gzip:async(b:Uint8Array)=>new Uint8Array(gzipSync(b)),
  gunzip:async(b:Uint8Array,max:number)=>new Uint8Array(gunzipSync(b,{maxOutputLength:max}))
};
let i=0;
const id=()=>'event-'+ ++i;
const qwen={...emptyCloud(),key:'owner',qwenAsr:{...qwenDefaults(),language:'zh',model:'custom+transcribe'},international:true};
const doubao={...emptyCloud(),doubaoAsr:{...doubaoDefaults(),key:'resource',model:'bigmodel.2'}};

test('WebSocket endpoint and authentication schemes use the exact saved profile, never a sibling key',()=>{
  const q=handshake('qwenRealtime',qwen,id);
  assert.equal(q.url,'wss://dashscope-intl.aliyuncs.com/api-ws/v1/realtime?model=custom%2Btranscribe');
  assert.deepEqual(q.headers,{Authorization:'Bearer owner'});
  for(const baseUrl of ['http://test','https://a@b/path','https://test?x=z','https://a/#b']){
    assert.throws(()=>handshake('qwenRealtime',{...qwen,qwenAsr:{...qwen.qwenAsr,baseUrl}},id));
  }
  const modern=handshake('doubao',{...doubao,key:'qwen'},id);
  assert.equal(modern.url,'wss://openspeech.bytedance.com/api/v3/sauc/bigmodel_async');
  assert.equal(modern.headers['X-Api-Key'],'resource');
  assert.equal(modern.headers['X-Api-Resource-Id'],'volc.seedasr.sauc.duration');
  assert.notEqual(modern.headers['X-Api-Connect-Id'],modern.headers['X-Api-Request-Id']);
  assert.ok(!JSON.stringify(modern).includes('qwen'));
  const legacy={...doubao,doubaoAsr:{...doubao.doubaoAsr,legacyAuth:true}};
  assert.equal(cloudReady('doubao',legacy),false);
  legacy.doubaoAsr.appId='application';
  const h=handshake('doubao',legacy,id).headers;
  assert.equal(h['X-Api-Key'],undefined);
  assert.equal(h['X-Api-App-Key'],'application');
  assert.equal(h['X-Api-Access-Key'],'resource');
});

test('Qwen waits for session.updated, replaces previews by item, ignores late previews and commits completed results only',async()=>{
  const stream=new SpeechStream('qwenRealtime',qwen,codec,id);
  const start=JSON.parse(String(await stream.initial()));
  assert.equal(start.session.input_audio_transcription.language,'zh');
  assert.equal(start.session.turn_detection.silence_duration_ms,2000);
  await assert.rejects(stream.push(new Uint8Array(8)));
  assert.deepEqual(await stream.receive('{"type":"session.updated"}'),{ready:true});
  assert.deepEqual(await stream.receive('{"type":"session.updated"}'),{});
  assert.equal(JSON.parse(String(await stream.push(new Uint8Array([1,2])))).audio,'AQI=');
  const emit=(type:string,item_id:string,text:string)=>stream.receive(JSON.stringify({type:'conversation.item.input_audio_transcription.'+type,item_id,text,stash:'?',transcript:text}));
  assert.equal((await emit('text','a','hi')).text,'hi?');
  assert.equal((await emit('text','a','hello')).text,'hello?');
  assert.equal((await emit('text','b','next')).text,'hello?next?');
  assert.equal((await emit('completed','a','Hello')).endpoint,true);
  assert.equal((await emit('text','a','out of date')).text,'Hellonext?');
  assert.equal((await emit('completed','b',' World')).endpoint,false);
  await emit('text','c','never completed');
  assert.equal(JSON.parse(String(await stream.finish())).type,'session.finish');
  assert.deepEqual(await stream.receive('{"type":"session.finished"}'),{text:'Hello World',complete:true});
  assert.deepEqual(await emit('text','c','ignored'),{});
});

test('Doubao encodes a single gzip stream per frame, keeps final PCM block and parses sequence/endpoint flags',async()=>{
  const s=new SpeechStream('doubao',doubao,codec,id);
  const first=await s.initial() as Uint8Array;
  assert.deepEqual(Array.from(first.slice(0,4)),[17,16,17,0]);
  const body=JSON.parse(gunzipSync(first.slice(8)).toString());
  assert.equal(body.audio.rate,16000);assert.equal(body.request.model_name,'bigmodel.2');
  assert.equal(await s.push(new Uint8Array([2,4])),undefined);
  const audio=await s.push(new Uint8Array([6,8])) as Uint8Array;
  assert.equal(audio[1],0x20);assert.deepEqual(Array.from(gunzipSync(audio.slice(8))),[2,4]);
  const raw=Buffer.from(JSON.stringify({result:{text:' hello ',utterances:[{definite:true}]}}));
  const frame=await doubaoFrame(codec,raw,true,false);frame[1]=0x90;
  assert.deepEqual(await s.receive(frame),{text:' hello ',endpoint:true});
  assert.deepEqual(await s.receive(frame),{text:' hello ',endpoint:false});
  const end=await s.finish() as Uint8Array;assert.equal(end[1],0x22);
  assert.deepEqual(Array.from(gunzipSync(end.slice(8))),[6,8]);
  const sequence=new Uint8Array(frame.length+4);sequence.set(frame.slice(0,4));sequence[1]=0x93;sequence.set(frame.slice(4),8);
  assert.deepEqual(await s.receive(sequence),{text:'hello',complete:true});
  await assert.rejects(s.finish());
});

test('reject malformed, oversized, failed and interrupted streams without committing partial results',async()=>{
  const s=new SpeechStream('doubao',{...doubao,silenceMs:0},codec,id);
  const config=await s.initial() as Uint8Array;
  assert.equal(JSON.parse(gunzipSync(config.slice(8)).toString()).request.end_window_size,800);
  const frame=await doubaoFrame(codec,Buffer.from('{"result":{"text":"hi","utterances":[{"definite":true}]}}'),true,false);
  frame[1]=0x90;
  assert.equal((await s.receive(frame)).endpoint,false);
  for(const malformed of [frame.slice(0,-1),config,frame.slice(0,5),new Uint8Array(streamFrameBudget+1),'text'])await assert.rejects(s.receive(malformed));
  frame[2]=0x12;await assert.rejects(s.receive(frame));
  frame[1]=0xf0;await assert.rejects(s.receive(frame),/speech server/);
  const oversize=await doubaoFrame(codec,new Uint8Array(streamFrameBudget+1),true,false);
  oversize[1]=0x90;await assert.rejects(s.receive(oversize));
  s.cancel();await assert.rejects(s.finish());
  const q=new SpeechStream('qwenRealtime',qwen,codec,id);
  await assert.rejects(q.receive('{"type":"error"}'));
});

test('segmented vault round trips independently edited live, short and file profiles across sessions',async()=>{
  let pointer='';
  const vault=new Map<string,string>();
  const open=()=>new CloudSpeechStore({read:async()=>pointer,write:async s=>{pointer=s;}},{
    get:async k=>vault.get(k)||'',put:async(k,v)=>{vault.set(k,v);},remove:async k=>{vault.delete(k);}
  },id);
  await open().save({key:qwen.key,international:qwen.international,qwenAsr:{...qwen.qwenAsr,flashModel:'short',fileModel:'file'}});
  await open().save({doubaoAsr:doubao.doubaoAsr,silenceMs:1500});
  const restored=await open().read();
  assert.equal(restored.qwenAsr?.flashModel,'short');
  assert.equal(restored.qwenAsr?.fileModel,'file');
  assert.equal(restored.doubaoAsr?.key,'resource');
  assert.equal(restored.silenceMs,1500);
  await assert.rejects(open().save({doubaoAsr:{...doubao.doubaoAsr,key:'broken\r\nkey'}}));
  assert.deepEqual(await open().read(),restored);
});

test('manual dictation never commits on a server endpoint, even with auto-send configured for the assistant',async()=>{
  const stream=new SpeechStream('qwenRealtime',{...qwen,silenceMs:1000},codec,id,false);
  assert.equal(JSON.parse(String(await stream.initial())).session.turn_detection.silence_duration_ms,800);
  await stream.receive('{"type":"session.updated"}');
  const end=await stream.receive('{"type":"conversation.item.input_audio_transcription.completed","item_id":"1","transcript":"partial"}');
  assert.equal(end.text,'partial');
  assert.equal(end.endpoint,false);
  assert.equal(JSON.parse(String(await stream.finish())).type,'session.finish');
  assert.deepEqual(await stream.receive('{"type":"session.finished"}'),{complete:true,text:'partial'});
});

import { VoiceSession,VoiceDevice,VoiceStatus } from '../../../entry/src/main/ets/core/speech/voiceSession';
test('only an active, hands-free voice conversation can end recording from a provider endpoint',async()=>{
  let event:VoiceStatus=()=>{},send:(text:string)=>void=()=>{},finishes=0;
  const accepted:string[]=[],enabled:boolean[]=[];
  const device:VoiceDevice={available:true,cloudAvailable:true,foreground(){},async speak(){},stopSpeaking(){},pause(){},resume(){},cancel(){},
    async start(text,status,_engine,_preview,automatic){event=status;send=text;enabled.push(automatic===true);},
    async finish(){finishes++;}};
  const voice=new VoiceSession(device,()=>{});
  for(const hold of [true,false]){
    await voice.listen('chat',hold,text=>accepted.push(text),false,'qwenRealtime');
    send('first');
    event('','endpoint');
    assert.equal(voice.snapshot().phase,'listening');
    assert.equal(finishes,0);
    voice.stop();
    event('','completed');
    assert.deepEqual(accepted,[]);
  }
  await voice.listen('chat',false,text=>accepted.push(text),true,'doubao');
  const stale=event;
  send('partial');
  event('','endpoint');event('','endpoint');
  assert.equal(finishes,1);
  assert.equal(voice.snapshot().phase,'recognizing');
  assert.deepEqual(accepted,[]);
  send('new text');event('','completed');
  assert.deepEqual(accepted,['new text']);
  stale('','completed');stale('','endpoint');
  assert.deepEqual(accepted,['new text']);
  assert.equal(finishes,1);
  assert.deepEqual(enabled,[false,false,true]);
});
