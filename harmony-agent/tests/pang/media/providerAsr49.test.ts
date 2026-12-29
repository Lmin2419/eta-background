// MimoSpeechRecognition.kt / OpenAiCompatibleSpeechRecognition.kt / DeepSeekSpeechRecognition.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { asrDefaults, changeConnection, speechRoot } from '../../../entry/src/main/ets/core/speech/providerAsr';
import { SpeechHttp, SpeechCrypto, CloudSpeech, CloudSpeechStore, asWav, emptyCloud, cloudReady } from '../../../entry/src/main/ets/core/speech/cloudSpeech';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { VoicePreferencesRepository } from '../../../entry/src/main/ets/core/speech/voicePreferences';
import { VoiceDevice } from '../../../entry/src/main/ets/core/speech/voiceSession';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';

function memory(initial=''){return {async read(){return initial;},async write(value:string){initial=value;}};}
const signatures:SpeechCrypto={
  encode:s=>new Uint8Array(Buffer.from(s)),
  base64:bytes=>Buffer.from(bytes).toString('base64'),
  async hmac(){throw Error('no oss');},async sha256(){throw Error('no oss');}
};
function connections(){
  const asr=asrDefaults();
  asr.mimo={...asr.mimo,key:'trial-mimo',language:'zh'};
  asr.deepseek.key='trial-deepseek';
  asr.openai={...asr.openai,key:'trial-openai',baseUrl:'https://voice.example.org/v1/',model:'test-one',language:'yue'};
  return asr;
}
const pcm=new Uint8Array([1,2,3,4]);
const service=()=>new CloudSpeech(signatures,memory(),()=> 'test-boundary');
function vault(profiles?:ProfileRepository){
  const pointer=memory(),assets=new Map<string,string>();
  let id=0;
  const storage={
    async put(alias:string,value:string){assert.ok(Buffer.byteLength(value)<=1024);assets.set(alias,value);},
    async get(alias:string){return assets.get(alias)||'';},
    async remove(alias:string){assets.delete(alias);}
  };
  return {pointer,assets,storage,open:()=>new CloudSpeechStore(pointer,storage,()=>String(++id),profiles)};
}

test('MiMo language, model, WAV and DeepSeek / OpenAI multipart transcription use their own endpoint and credential',async()=>{
  const asr=connections(),account={...emptyCloud(),asr};
  for(const engine of ['mimo','deepseek','openai'] as const){
    let calls=0;
    const http:SpeechHttp={async pause(){throw Error('no polling');},async send(method,url,headers,data){
      calls++;assert.equal(method,'POST');assert.equal(headers.Authorization,'Bearer trial-'+engine);
      if(engine==='mimo'){
        assert.equal(url,'https://api.xiaomimimo.com/v1/chat/completions');
        assert.ok(typeof data==='string');
        assert.deepEqual(JSON.parse(data),{model:'mimo-v2.5-asr',stream:false,
          messages:[{role:'user',content:[{type:'input_audio',input_audio:{data:'data:audio/wav;base64,'+signatures.base64(asWav(pcm))}}]}],
          asr_options:{language:'zh'}});
        return JSON.stringify({choices:[{finish_reason:'stop',message:{content:'  test  '}}]});
      }
      assert.ok(data instanceof Uint8Array);
      assert.equal(headers['Content-Type'],'multipart/form-data; boundary=pang-test-boundary');
      const body=Buffer.from(data);
      assert.ok(body.includes(Buffer.from(asWav(pcm))));
      assert.ok(body.toString().endsWith('\r\n--pang-test-boundary--\r\n'));
      if(engine==='deepseek'){
        assert.equal(url,'https://api.deepseek.com/v1/tools/asr');
        assert.doesNotMatch(body.toString(),/model|language|response_format/);
      }else{
        assert.equal(url,'https://voice.example.org/v1/audio/transcriptions');
        for(const value of ['model"\r\n\r\ntest-one','language"\r\n\r\nyue','response_format"\r\n\r\njson'])assert.ok(body.includes(value));
      }
      return '{"text":" test "}';
    }};
    assert.equal(await service().transcribe(engine,account,pcm,http,()=>true),'test');assert.equal(calls,1);
  }
});

test('Bad endpoint, incomplete replies, cancellation and server errors never produce a draft',async()=>{
  const asr=connections(),account={...emptyCloud(),asr};
  for(const root of ['','http://bad.test','https://a:b@bad.test','https://bad.test?x','https://bad.test#h','https://a.test\\@other.test','https://bad.test:99999','https://bad.test/path\nkey']){
    assert.equal(speechRoot(root),'');
    assert.equal(cloudReady('openai',{...account,asr:changeConnection(asr,'openai',{...asr.openai,baseUrl:root})}),false);
  }
  const serviceOnly=service();
  for(const reason of ['length','content_filter','tool_calls',null]){
    const http:SpeechHttp={async pause(){},async send(){return JSON.stringify({choices:[{finish_reason:reason,message:{content:'partial'}}]});}};
    await assert.rejects(serviceOnly.transcribe('mimo',account,pcm,http,()=>true));
  }
  for(const engine of ['mimo','deepseek','openai'] as const)for(const raw of ['invalid','{"error":"secret","text":"partial"}','{"text":3}','{}']){
    const http:SpeechHttp={async pause(){},async send(){return raw;}};
    await assert.rejects(serviceOnly.transcribe(engine,account,pcm,http,()=>true),/^Error: speech /);
  }
  let active=true;
  await assert.rejects(serviceOnly.transcribe('openai',account,pcm,{async pause(){},async send(){active=false;return '{"text":"discard"}';}},()=>active),/cancelled/);
});

test('DeepSeek model provider applies only at its own origin, explicitly supplied ASR keys win, inherited keys never rotate into ASSET',async()=>{
  const c=previewController();await c.initialize();
  const profiles=c.ports.profiles,base=profiles.document.profiles[0];
  profiles.document.profiles.unshift({...base,id:'builtin-deepseek',baseUrl:'https://api.deepseek.com',isBuiltIn:true,hasApiKey:true});
  profiles.key=async()=> 'model-only-value';
  const {assets,open}=vault(profiles),asr=connections();
  asr.deepseek.key='';
  await open().save({asr});
  assert.equal((await open().effective('deepseek')).asr!.deepseek.key,'model-only-value');
  assert.equal((await open().read()).asr!.deepseek.key,'');
  assert.doesNotMatch(JSON.stringify(Array.from(assets)),/model-only-value/);
  asr.deepseek.baseUrl='https://api.deepseek.com.example.com';
  await open().save({asr});
  assert.equal(cloudReady('deepseek',await open().effective('deepseek')),false);
  asr.deepseek.key='separate';
  await open().save({asr});
  assert.equal((await open().effective('deepseek')).asr!.deepseek.key,'separate');
});

test('Each native ASSET value fits 1024 UTF-8 bytes. Failed chunk or pointer writes retain the entire prior account',async()=>{
  const {storage,assets,open,pointer}=vault();
  const asr=connections();asr.mimo.model='🎙️汉字'.repeat(650);
  await open().save({asr});
  assert.ok(assets.size>3);
  assert.deepEqual((await open().read()).asr,asr);
  const before=Array.from(assets),put=storage.put;
  storage.put=async(alias,value)=>{if(alias.endsWith('-2'))throw Error('failed chunk');await put(alias,value);};
  await assert.rejects(open().save({key:'another'}));assert.deepEqual(Array.from(assets),before);
  storage.put=put;
  pointer.write=async()=>{throw Error('failed pointer');};
  await assert.rejects(open().save({key:'different'}));assert.deepEqual(Array.from(assets),before);
  assert.deepEqual((await open().read()).asr,asr);
});
test('Home → recognition settings → isolated test → persist → new process → dictation uses the saved ASR choice',async()=>{
  for(const engine of ['mimo','deepseek','openai'] as const){
    const {open,pointer}=vault(),prefs=memory(),calls:string[]=[];
    const voice:VoiceDevice={available:true,cloudAvailable:true,foreground(){},cancel(){},stopSpeaking(){},pause(){},resume(){},async speak(){},
      async start(result,status,chosen,preview){calls.push(chosen!);if(preview){result('test');status('','completed');}},async finish(){}};
    const load=async()=>{
      const controller=new FoundationController({...previewController().ports,voice,cloudSpeech:open(),voicePreferences:new VoicePreferencesRepository(prefs)});
      await controller.initialize();return controller;
    };
    let c=await load();
    c.navigateHub('settings');assert.ok(c.openSettingsCategory('Assistant'));
    assert.ok(c.openLinePage('SpeechSettings'));assert.ok(c.openLinePage('SpeechRecognition'));
    await assert.rejects(c.saveVoiceSettings({engine}));
    const asr=connections();let text='';
    c.previewRecognition(t=>{text=t;},engine,{...emptyCloud(),asr});
    await new Promise(resolve=>setImmediate(resolve));
    assert.equal(text,'test');assert.equal(c.snapshot().chat.input,'');
    await c.ports.cloudSpeech!.save({asr});await c.saveVoiceSettings({engine,recognition:true});
    c=await load();assert.equal(c.snapshot().voice.preferences.engine,engine);
    c.dictate();await new Promise(resolve=>setImmediate(resolve));
    assert.deepEqual(calls,[engine,engine]);
    assert.doesNotMatch(JSON.stringify(c.snapshot())+await prefs.read()+await pointer.read(),/trial-|voice.example/);
    c.voice.stop();
  }
});
