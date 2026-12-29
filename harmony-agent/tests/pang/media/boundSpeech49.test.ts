import test from 'node:test';
import assert from 'node:assert/strict';
import { ModelProfile,ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { CloudSpeechStore,emptyCloud,SpeechCrypto,SpeechHttp } from '../../../entry/src/main/ets/core/speech/cloudSpeech';
import { bindSpeech,boundChatAudio,boundChatRequest,boundOutput,boundTranscript,speechChoices } from '../../../entry/src/main/ets/core/speech/boundSpeech';
import { seedSpeechExample } from '../../../entry/src/main/ets/core/speech/boundPreview';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';

const profile:ModelProfile={name:'Voice',id:'audio',protocol:'chat_completions',hasApiKey:true,baseUrl:'https://voice.example/v1',
  model:'whisper-1',models:['whisper-1','tts-1','voice-chat','gpt-4o-transcribe-diarize','plain','tts-1-hd'],
  screenshots:false,allowInsecureHttp:false,metadata:[{id:'voice-chat',name:'Audio model',source:'provider',inputModalities:['Audio'],outputModalities:['audio']},
    {id:'tts-1-hd',name:'Hidden',source:'provider',enabled:false}]};
const crypto:SpeechCrypto={base64:bytes=>Buffer.from(bytes).toString('base64'),encode:text=>new Uint8Array(Buffer.from(text)),
  async hmac(){throw Error('not needed');},async sha256(){throw Error('not needed');}};
const storage=()=>{let raw='';return {read:async()=>raw,write:async(value:string)=>{raw=value;}};};
let id=0;
const next=()=>String(++id);

test('Android BoundSpeechScreenTest fixture round trips separate input and output choices without copying keys',async()=>{
  const c=previewController(false,'zh-Hans');
  await seedSpeechExample(c);
  const store=c.ports.cloudSpeech!,account=await store.read();
  assert.equal(account.asrBinding?.modelId,'whisper-1');
  assert.equal(account.ttsBinding?.modelId,'tts-1');
  assert.equal((await store.boundInput(account)).choice.label,'我的语音服务 · 语音转写');
  assert.equal((await store.boundSpeaker()).config.model,'tts-1');
  assert.equal(c.snapshot().voice.preferences.engine,'bound');
  assert.equal(c.snapshot().voice.preferences.tts,'bound');
  assert.doesNotMatch(JSON.stringify(account)+JSON.stringify(c.snapshot()),/test-fixture/);
  c.ports.profiles.clearSessionKeys();
  await assert.rejects(store.boundInput(account));
  await assert.rejects(store.boundSpeaker());
});

test('no insecure, disabled, unauthenticated, unsupported or mismatched binding appears',()=>{
  for(const change of [{baseUrl:'http://voice.example'},{baseUrl:'https://user@example.com'},{baseUrl:'https://voice.example#frag'},
    {hasApiKey:false},{isEnabled:false},{isBuiltIn:true,id:'builtin-kimi'}])assert.deepEqual(speechChoices([{...profile,...change}],false),[]);
  assert.deepEqual(speechChoices([profile],false).map(i=>i.model),['whisper-1','whisper-1','voice-chat']);
  assert.deepEqual(speechChoices([profile],true).map(i=>i.model),['tts-1','tts-1','voice-chat']);
  assert.equal(speechChoices([{...profile,protocol:'responses'}],false).some(i=>i.api==='chat'),false);
  assert.equal(speechChoices([{...profile,protocol:'gemini'}],false)[0].model,'voice-chat');
  assert.deepEqual(speechChoices([{...profile,protocol:'gemini',baseUrl:'https://us-aiplatform.googleapis.com'}],false),[]);
  assert.equal(speechChoices([{...profile,id:'builtin-minimax'}],false).length,0);
});

test('service and model identity are rechecked after asynchronous credential retrieval',async()=>{
  let release:(v:string)=>void=()=>{};
  const repository=new ProfileRepository(storage(),{get:async()=>new Promise(resolve=>{release=resolve;}),put:async()=>{},remove:async()=>{}},next);
  repository.document={selectedId:'audio',profiles:[{...profile,secretRef:'secure'}]};
  const pending=bindSpeech(repository,{providerId:'audio',modelId:'whisper-1'},false);
  repository.document.profiles[0]={...repository.document.profiles[0],baseUrl:'https://new.example'};
  release('obsolete');
  await assert.rejects(pending);
  await assert.rejects(bindSpeech(repository,{providerId:'audio',modelId:'tts-1'},false));
});

test('bound chat transcription uses the chosen provider and audio modality, Gemini extracts non-thought words',async()=>{
  let body='',url='',header:Record<string,string>={};
  const http:SpeechHttp={async pause(){},async send(_method,path,h,b){body=String(b);url=path;header=h;
    if(h['x-goog-api-key'])return '{"candidates":[{"content":{"parts":[{"thought":true,"text":"hidden"},{"text":"words"}]}}]}';
    return '{"choices":[{"message":{"content":"spoke"}}]}';}};
  const choice=speechChoices([profile],false).at(-1)!;
  assert.equal(await boundTranscript({choice,key:'source',base:profile.baseUrl},emptyCloud(),new Uint8Array([1,2]),crypto,http,next),'spoke');
  assert.equal(url,'https://voice.example/v1/chat/completions');
  assert.equal(header.Authorization,'Bearer source');
  assert.equal(JSON.parse(body).messages[0].content[1].input_audio.data,'AQI=');
  const gemini={...profile,protocol:'gemini' as const};
  const selected=speechChoices([gemini],false)[0];
  assert.equal(await boundTranscript({choice:selected,key:'gem',base:'https://voice.example/v1beta'},emptyCloud(),new Uint8Array([3,4]),crypto,http,next),'words');
  assert.equal(url,'https://voice.example/v1beta/models/voice-chat:generateContent');
  assert.equal(header['x-goog-api-key'],'gem');assert.equal(header.Authorization,undefined);
});

test('bound speech output requests PCM16 with the original voice and rejects missing, odd or malformed data',()=>{
  const choice=speechChoices([profile],true).at(-1)!;
  const output=boundOutput({choice,key:'secret',base:profile.baseUrl},emptyCloud());
  assert.equal(output.chatAudio,true);
  const request=boundChatRequest(output.config,'hello');
  assert.deepEqual(JSON.parse(request.body).audio,{voice:'alloy',format:'pcm16'});
  assert.equal(request.url,'https://voice.example/v1/chat/completions');
  assert.doesNotMatch(request.body,/secret/);
  const decode=(data:string)=>new Uint8Array(Buffer.from(data,'base64'));
  const response=(data:string)=>JSON.stringify({choices:[{message:{audio:{data}}}]});
  assert.deepEqual([...boundChatAudio(response('AQI='),decode)],[1,2]);
  for(const raw of [response('AQ=='),response('bad!'),'{}'])assert.throws(()=>boundChatAudio(raw,decode));
});

test('only the selected provider and model IDs enter the speech vault, and the original account survives rejection',async()=>{
  const entries=new Map<string,string>();
  const pointer=storage();
  const open=()=>new CloudSpeechStore(pointer,{get:async k=>entries.get(k)||'',put:async(k,v)=>{entries.set(k,v);},remove:async k=>{entries.delete(k);}},next);
  const binding={providerId:'voice',modelId:'whisper-1',key:'never-save'};
  await open().save({asrBinding:binding,ttsBinding:{providerId:'other'}});
  assert.doesNotMatch(Array.from(entries.values()).join(''),/never-save/);
  const before=await open().read();
  assert.deepEqual(before.asrBinding,{providerId:'voice',modelId:'whisper-1'});
  await assert.rejects(open().save({asrBinding:{providerId:''}}));
  assert.deepEqual(await open().read(),before);
});
