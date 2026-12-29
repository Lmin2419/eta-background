// Android SpeechTtsProviderFields.kt and agent/voice speech synthesis adapters @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { ttsDefaults,ttsProviders,ttsStyle,ttsSpeed,ttsRequest,ttsAudio,ttsChunks,validTts } from '../../../entry/src/main/ets/core/speech/providerTts';
import { asrDefaults } from '../../../entry/src/main/ets/core/speech/providerAsr';
import { CloudSpeechStore } from '../../../entry/src/main/ets/core/speech/cloudSpeech';
import { VoiceDevice,VoiceSession,VoiceStatus } from '../../../entry/src/main/ets/core/speech/voiceSession';
import { VoicePreferencesRepository } from '../../../entry/src/main/ets/core/speech/voicePreferences';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';

const decode=(s:string)=>new Uint8Array(Buffer.from(s,'base64'));
const frame=(value:unknown)=>'data: '+JSON.stringify(value)+'\r\n\r\n';
const bytes=new Uint8Array([1,2,3,4]);
function memory(initial=''){return {async read(){return initial;},async write(value:string){initial=value;}};}
function vault(profiles?:ProfileRepository){
  const pointer=memory(),assets=new Map<string,string>();
  let id=0;
  const storage={
    async put(alias:string,value:string){assert.ok(Buffer.byteLength(value)<=1024);assets.set(alias,value);},
    async get(alias:string){return assets.get(alias)||'';},
    async remove(alias:string){assets.delete(alias);}
  };
  return {pointer,assets,open:()=>new CloudSpeechStore(pointer,storage,()=>String(++id),profiles)};
}
test('Five cloud playback providers have distinct protocol, model, delivery and credential policies',()=>{
  for(const provider of ttsProviders){
    const config={...ttsDefaults()[provider],key:'sample',speed:1.25,style:'quiet',filterMarkdown:false};
    const request=ttsRequest(provider,config,'example');
    assert.equal(request.sse,!['openai','deepseek'].includes(provider));
    const body=JSON.parse(request.body);
    assert.equal(request.body.includes(config.key+'"'),false);
    assert.equal(request.headers[provider==='gemini'?'x-goog-api-key':'Authorization'],provider==='gemini'?'sample':'Bearer sample');
    assert.equal(request.body.includes('1.25'),ttsSpeed(provider));
    assert.equal(request.body.includes('quiet'),ttsStyle(provider,config.model));
    if(provider==='gemini'){
      assert.equal(request.url,'https://generativelanguage.googleapis.com/v1beta/interactions');
      assert.equal(body.input[0].content[0].annotations[0].style,'quiet');
      assert.equal(body.generation_config.speech_config[0].voice,'Kore');assert.equal(body.store,false);
    }else if(provider==='minimax'){
      assert.equal(request.url,'https://api.minimax.cn/v1/t2a_v2');assert.equal(body.voice_setting.speed,1.25);
      assert.equal(body.stream_options.exclude_aggregated_audio,true);assert.equal(body.audio_setting.sample_rate,24000);
    }else if(provider==='mimo'){
      assert.equal(request.url,'https://api.xiaomimimo.com/v1/chat/completions');
      assert.deepEqual(body.messages,[{role:'user',content:'quiet'},{role:'assistant',content:'example'}]);
    }else if(provider==='deepseek'){
      assert.equal(request.url,'https://api.deepseek.com/v1/tools/tts');
      assert.deepEqual(body,{text:'example',voice_id:'stella',format:'pcm',filter_markdown:false});
    }else{
      assert.equal(request.url,'https://api.openai.com/v1/audio/speech');
      assert.equal(body.instructions,'quiet');assert.equal(body.response_format,'pcm');
      for(const model of ['tts-1','tts-1-hd']){
        const legacy=ttsRequest(provider,{...config,model,speed:1},'example');
        assert.doesNotMatch(legacy.body,/instructions|speed/);
      }
    }
    assert.throws(()=>ttsRequest(provider,{...config,baseUrl:'http://localhost'},'read'));
    assert.throws(()=>ttsRequest(provider,{...config,key:'invalid\nheader'},'read'));
    assert.equal(validTts(provider,{...config,style:'x'.repeat(501)}),false);
    for(const speed of [0.25,3,4])assert.equal(validTts(provider,{...config,speed}),provider==='openai');
  }
});
test('SSE completion, interleaved events and trailing aggregate packets do not duplicate PCM',()=>{
  const gemini='event: step.delta\r\n'+frame({delta:{type:'audio',data:'AQIDBA=='}})+frame({event_type:'interaction.completed',interaction:{status:'completed'}});
  const minimax=frame({base_resp:{status_code:0},data:{status:1,audio:'01020304'}})+
    frame({base_resp:{status_code:0},data:{status:2,audio:'01020304'}});
  const mimo=frame({choices:[]})+frame({choices:[{delta:{audio:{data:'AQI='}}}]})+
    frame({choices:[{delta:{audio:{data:'AwQ='}},finish_reason:'stop'}]})+'data: [DONE]\n\n';
  for(const [provider,raw] of [['gemini',gemini],['minimax',minimax],['mimo',mimo]] as const){
    assert.deepEqual(ttsAudio(provider,'text/event-stream',raw,decode),bytes);
    assert.throws(()=>ttsAudio(provider,'text/event-stream',frame({error:{message:'invalid'}}),decode),/tts service/);
  }
  assert.throws(()=>ttsAudio('gemini','',gemini.replace('"type":"audio"','"type":"audio","channels":2'),decode),/tts format/);
  assert.throws(()=>ttsAudio('minimax','',minimax.replace('01020304','abc'),decode),/tts encoding/);
  assert.throws(()=>ttsAudio('mimo','',mimo.replace('"stop"','"content_filter"'),decode),/tts filter/);
  assert.throws(()=>ttsAudio('mimo','',mimo.replace('"stop"','null'),decode),/tts incomplete/);
  for(const provider of ['deepseek','openai'] as const){
    assert.deepEqual(ttsAudio(provider,'audio/pcm',bytes,decode),bytes);
    assert.throws(()=>ttsAudio(provider,'application/json',bytes,decode));
    assert.throws(()=>ttsAudio(provider,'Text/HTML',bytes,decode));
    assert.throws(()=>ttsAudio(provider,'audio/pcm',new Uint8Array([1]),decode));
  }
});
test('Long replies use all Android chunks, prefer punctuation and never split UTF-16 surrogate pairs',()=>{
  const sentence='字'.repeat(312)+'。';
  const text=sentence+'a'.repeat(499)+'🪴'+'水'.repeat(875);
  const chunks=ttsChunks(text);assert.equal(chunks[0],sentence);assert.equal(chunks[1].length,499);
  assert.equal(chunks.join(''),text);assert.ok(chunks.every(chunk=>chunk.length<=500));
  assert.deepEqual(ttsChunks('  \n'),[]);
});
test('TTS and ASR keys are isolated on reopen, DeepSeek model reuse is restricted to its original HTTPS host',async()=>{
  const c=previewController();await c.initialize();
  const profiles=c.ports.profiles,base=profiles.document.profiles[0];
  profiles.document.profiles.unshift({...base,id:'builtin-deepseek',baseUrl:'https://api.deepseek.com',isBuiltIn:true,hasApiKey:true});
  profiles.key=async()=> 'model-only-value';
  const {assets,open}=vault(profiles),tts=ttsDefaults(),asr=asrDefaults();
  asr.deepseek.key='asr-only';tts.openai.key='reader';tts.gemini.style='示'.repeat(499);
  await open().save({asr});await open().save({tts});
  assert.equal((await open().effectiveTts('deepseek')).key,'model-only-value');
  assert.equal((await open().read()).tts!.deepseek.key,'');
  assert.equal((await open().read()).asr!.deepseek.key,'asr-only');
  assert.equal((await open().read()).tts!.gemini.style,tts.gemini.style);
  assert.doesNotMatch(JSON.stringify(Array.from(assets)),/model-only-value/);
  tts.deepseek.baseUrl='https://api.deepseek.com.example.com';
  await open().save({tts});assert.equal((await open().effectiveTts('deepseek')).key,'');
  tts.deepseek.key='private';await open().save({tts});assert.equal((await open().effectiveTts('deepseek')).key,'private');
});
test('Home → read-aloud settings → test → save → reopen on a cloud-only device, then pause, resume and stop',async()=>{
  const {open,pointer}=vault(),prefs=memory(),events:string[]=[];
  let result:VoiceStatus=()=>{};
  const voice:VoiceDevice={available:false,cloudAvailable:true,foreground(){},cancel(){},stopSpeaking(){},
    async start(){},async finish(){},pause(){events.push('pause');},resume(){events.push('resume');result('','started');},
    async speak(text,status,speed,engine,preview){
      assert.equal(engine,'openai');result=status;
      events.push(preview?'test':'reply');status('','started');
    }};
  const load=async()=>{
    const c=new FoundationController({...previewController().ports,voice,cloudSpeech:open(),voicePreferences:new VoicePreferencesRepository(prefs)});
    await c.initialize();return c;
  };
  const c=await load(),tts=ttsDefaults();
  c.navigateHub('settings');assert.ok(c.openSettingsCategory('Assistant'));assert.ok(c.openLinePage('SpeechSettings'));assert.ok(c.openLinePage('SpeechSynthesis'));
  await assert.rejects(c.saveVoiceSettings({tts:'openai',synthesis:true}));
  tts.openai.key='private-sample';tts.openai.speed=3;
  c.previewSpeech('test',3,'openai',tts.openai);
  assert.equal(c.snapshot().voice.phase,'playing');c.voice.stop();assert.equal((await open().read()).tts,undefined);
  await open().save({tts});await c.saveVoiceSettings({tts:'openai',synthesis:true});
  const next=await load();assert.ok(next.canReadReply());assert.equal(next.snapshot().voice.preferences.tts,'openai');
  assert.doesNotMatch(JSON.stringify(next.snapshot())+await prefs.read()+await pointer.read(),/private-sample/);
  const session=new VoiceSession(voice,()=>{});await session.read('chat','answer',1,undefined,'openai');
  session.togglePlayback();assert.equal(session.snapshot().phase,'paused');session.togglePlayback();assert.equal(session.snapshot().phase,'playing');
  session.foreground(false);result('','started');assert.equal(session.snapshot().phase,'idle');
  assert.deepEqual(events,['test','reply','pause','resume']);
});
