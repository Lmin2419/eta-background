import test from 'node:test';
import assert from 'node:assert/strict';
import {SpeechFields,SpeechSaveQueue,SpeechSettingsDraft} from '../../../entry/src/main/ets/core/speech/speechSettingsDraft';
import {CloudSpeechStore} from '../../../entry/src/main/ets/core/speech/cloudSpeech';
import {VoicePreferencesRepository,voiceDefaults} from '../../../entry/src/main/ets/core/speech/voicePreferences';
import {asrDefaults} from '../../../entry/src/main/ets/core/speech/providerAsr';
import {ttsDefaults} from '../../../entry/src/main/ets/core/speech/providerTts';
import {qwenDefaults,doubaoDefaults} from '../../../entry/src/main/ets/core/speech/realtimeAsr';
import {seedSpeechExample} from '../../../entry/src/main/ets/core/speech/boundPreview';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';

function fields():SpeechFields{
  return {input:false,enabled:true,loaded:true,engine:'system',refine:false,connection:asrDefaults().openai,
    qwen:qwenDefaults(),doubao:doubaoDefaults(),key:'',international:false,silenceMs:2000,
    speaker:'system',output:ttsDefaults().openai,speed:1.25};
}
function document(raw=''){
  return {read:async()=>raw,write:async(next:string)=>{raw=next;}};
}
function storage(){
  const files=document(),secrets=new Map<string,string>();
  let sequence=0;
  const open=()=>new CloudSpeechStore(files,{
    get:async key=>secrets.get(key)||'',
    put:async(key,text)=>{secrets.set(key,text);},
    remove:async key=>{secrets.delete(key);}
  },()=>String(++sequence));
  return {open,files};
}

test('SpeechSettingsStore keeps first enable, disable and provider changes explicit, then saves active speed on reopen',async()=>{
  const file=document(),repo=new VoicePreferencesRepository(file);
  await repo.load();
  const draft=new SpeechSettingsDraft(fields());
  assert.equal(await draft.allowsAutomatic(repo.snapshot()),false);
  assert.equal(await draft.persist(patch=>repo.save(patch)),1);
  const edit=new SpeechSettingsDraft({...fields(),speed:1.5});
  assert.equal(await edit.allowsAutomatic(repo.snapshot()),true);
  assert.equal(await edit.persist(patch=>repo.save(patch)),1);
  assert.equal(await new SpeechSettingsDraft({...fields(),enabled:false}).allowsAutomatic(repo.snapshot()),false);
  assert.equal(await new SpeechSettingsDraft({...fields(),speaker:'openai'}).allowsAutomatic(repo.snapshot()),false);
  const reopened=new VoicePreferencesRepository(file);
  await reopened.load();
  assert.equal(reopened.snapshot().synthesis,true);
  assert.equal(reopened.snapshot().speed,1.5);
});

test('SpeechSettingsStore coalesces edits at 600 ms, captures before unmount and serializes a pending write',async()=>{
  const queue=new SpeechSaveQueue(),written:number[]=[];
  let value=1,release=()=>{};
  const delay=new Promise<void>(resolve=>{release=resolve;});
  const capture=()=>{
    const current=value;
    return async()=>{if(current===2)await delay;written.push(current);};
  };
  queue.schedule(capture);
  value=2;queue.schedule(capture);
  await new Promise(resolve=>setTimeout(resolve,680));
  value=3;queue.schedule(capture);
  const final=queue.flush();
  value=4;
  assert.deepEqual(written,[]);
  release();await final;
  assert.deepEqual(written,[2,3]);
  await assert.rejects(queue.flush(()=>async()=>{throw Error('write');}));
  await queue.flush(capture);
  assert.deepEqual(written,[2,3,4]);
});

test('SpeechConnectionFields and SpeechModelFields validate before commit, keep the last account on a failed write',async()=>{
  const {open,files}=storage(),store=open();
  const f=fields();f.input=true;f.engine='openai';
  const prefs={...voiceDefaults(),engine:f.engine};
  f.connection.baseUrl='bad';
  assert.equal((await new SpeechSettingsDraft(f,store).input()).feedback,-4);
  f.connection.baseUrl='https://speech.example/v1';f.connection.model='';
  assert.equal((await new SpeechSettingsDraft(f,store).input()).feedback,-5);
  f.connection.model='voice-custom';
  assert.equal((await new SpeechSettingsDraft(f,store).input()).feedback,-2);
  f.connection.key='example';f.connection.language='en';
  const first=new SpeechSettingsDraft(f,store);
  assert.equal(await first.allowsAutomatic(prefs),false);
  f.connection.key='';f.connection.model='';
  assert.equal(await first.persist(async patch=>{assert.equal(patch.engine,'openai');}),1);
  const saved=(await open().read()).asr!.openai;
  assert.equal(saved.model,'voice-custom');assert.equal(saved.key,'example');
  f.connection={...saved,language:'zh'};
  assert.equal(await new SpeechSettingsDraft(f,store).allowsAutomatic(prefs),true);
  f.connection.baseUrl='https://second.example';
  assert.equal(await new SpeechSettingsDraft(f,store).allowsAutomatic(prefs),false);
  files.write=async()=>{throw Error('full');};
  await assert.rejects(new SpeechSettingsDraft(f,store).persist(async()=>assert.fail('preferences advanced')));
  assert.deepEqual((await open().read()).asr!.openai,saved);
  f.engine='doubao';f.doubao.key='fixture';f.doubao.legacyAuth=true;f.doubao.appId='';
  assert.equal((await new SpeechSettingsDraft(f,store).input()).feedback,-8);
});

test('SpeechVoiceFields persists custom voice and speed, rejects an empty voice or an unconfirmed new account',async()=>{
  const {open}=storage(),store=open(),f=fields();
  f.speaker='openai';f.output.key='fixture';f.output.voice='';
  assert.equal(await new SpeechSettingsDraft(f,store).persist(async()=>assert.fail('invalid voice')),-7);
  f.output.voice='custom';f.output.speed=1.25;
  const draft=new SpeechSettingsDraft(f,store);
  f.output.key='';f.output.voice='';
  assert.equal(await draft.persist(async()=>{}),1);
  f.output=(await open().read()).tts!.openai;
  assert.equal(f.output.voice,'custom');assert.equal(f.output.speed,1.25);
  const prefs={...voiceDefaults(),synthesis:true,tts:f.speaker};
  f.output.voice='new';f.output.speed=1.5;
  const updated=new SpeechSettingsDraft(f,store);
  assert.equal(await updated.allowsAutomatic(prefs),true);
  assert.equal(await updated.persist(async()=>{}),1);
  assert.equal((await open().read()).tts!.openai.voice,'new');
  f.output.key='different';
  assert.equal(await new SpeechSettingsDraft(f,store).allowsAutomatic(prefs),false);
  f.output.key='fixture';f.output.baseUrl='https://unconfirmed.example';
  assert.equal(await new SpeechSettingsDraft(f,store).allowsAutomatic(prefs),false);
});

test('BoundSpeechSelector rejects stale profile/model pairs and keeps the working selection',async()=>{
  const c=previewController(false,'zh-Hans');await seedSpeechExample(c);
  const s=c.ports.cloudSpeech!,saved=await s.read(),prefs=c.snapshot().voice.preferences;
  const f=fields();f.input=true;f.engine='bound';f.binding=saved.asrBinding;
  assert.equal(await new SpeechSettingsDraft(f,s).allowsAutomatic(prefs),true);
  assert.equal((await new SpeechSettingsDraft(f,s).input()).feedback,1);
  f.binding={providerId:saved.asrBinding!.providerId,modelId:'missing'};
  assert.equal(await new SpeechSettingsDraft(f,s).allowsAutomatic(prefs),false);
  assert.equal(await new SpeechSettingsDraft(f,s).persist(async()=>assert.fail('replaced input')),-9);
  f.input=false;f.speaker='bound';f.binding=saved.ttsBinding;
  assert.equal(await new SpeechSettingsDraft(f,s).allowsAutomatic(prefs),true);
  assert.equal(await new SpeechSettingsDraft(f,s).output(),1);
  f.binding=undefined;
  assert.equal(await new SpeechSettingsDraft(f,s).persist(async()=>assert.fail('replaced output')),-9);
  assert.deepEqual(await s.read(),saved);
});

test('SpeechRecognitionScreen automatically saves recognition off without enabling, changing service or reading credentials',async()=>{
  const storage=document(),repo=new VoicePreferencesRepository(storage);
  await repo.load();
  const queue=new SpeechSaveQueue();
  const input={...fields(),input:true,enabled:false,loaded:false,refine:true};
  const draft=new SpeechSettingsDraft(input);
  assert.equal(await draft.allowsAutomatic(repo.snapshot()),true);
  assert.equal(await new SpeechSettingsDraft({...input,engine:'openai'}).allowsAutomatic(repo.snapshot()),false);
  queue.schedule(()=>async()=>{assert.equal(await draft.persist(patch=>repo.save(patch)),1);});
  await queue.flush();
  const after=new VoicePreferencesRepository(storage);await after.load();
  assert.deepEqual(after.snapshot(),{...voiceDefaults(),recognition:false,refineTranscript:true});
  assert.equal(await new SpeechSettingsDraft({...input,enabled:true}).allowsAutomatic(after.snapshot()),false);
});

test('exiting speech pages in quick succession waits for the captured edit before reading any preference',async()=>{
  const file=document(),prefs=new VoicePreferencesRepository(file);
  await prefs.load();
  await prefs.save({synthesis:true,speed:1.25});
  const queue=new SpeechSaveQueue();
  let release=()=>{},opened=false;
  const slow=new Promise<void>(resolve=>{release=resolve;});
  queue.schedule(()=>async()=>{await slow;await prefs.save({speed:1.5});});
  prefs.trackPageWrite(queue.flush());
  prefs.trackPageWrite(Promise.resolve());
  const entering=prefs.afterPageWrites().then(()=>{
    opened=true;
    return prefs.snapshot();
  });
  await Promise.resolve();
  assert.equal(opened,false);
  release();
  const fresh=await entering;
  assert.equal(fresh.speed,1.5);
  await prefs.save({...fresh,refineTranscript:true});
  const reloaded=new VoicePreferencesRepository(file);
  await reloaded.load();
  assert.equal(reloaded.snapshot().speed,1.5);
  assert.equal(reloaded.snapshot().refineTranscript,true);
  prefs.trackPageWrite(Promise.reject(Error('storage')));
  await prefs.afterPageWrites();
  assert.deepEqual(prefs.snapshot(),reloaded.snapshot());
});

import { normalizeOssEndpoint } from '../../../entry/src/main/ets/core/speech/cloudSpeech';
test('a wrapped recording endpoint remains one URL and keeps invalid internal characters visible for validation',()=>{
  assert.equal(normalizeOssEndpoint(' \r\nhttps://oss-cn-bei\njing.ali\ryuncs.com  '),'https://oss-cn-beijing.aliyuncs.com');
  assert.equal(normalizeOssEndpoint('  bad address  '),'bad address');
  assert.equal(normalizeOssEndpoint(' \n '),'');
});

import {speechFormLength,stackSpeechLabel} from '../../../entry/src/main/ets/core/speech/speechSettingsDraft';
test('the multiline OSS endpoint keeps a full width row at all scales including the 360dp 130% reference',()=>{
  for(const scale of [1,1.3,1.31,2]){
    assert.equal(stackSpeechLabel('speech-oss-endpoint',scale),true);
    for(const singleLine of ['speech-oss-bucket','speech-oss-region','speech-tts-url','speech-asr-key']){
      assert.equal(stackSpeechLabel(singleLine,scale),scale>1.3);
    }
  }
});

test('speech storage heading, label and wrapped URL keep the Android 130% and 200% hierarchy',()=>{
  assert.equal(speechFormLength(17,17,1),'17fp');
  assert.equal(speechFormLength(17,17,1.3),'20vp');
  assert.equal(speechFormLength(30,30,1.3),'30vp');
  assert.equal(speechFormLength(17,17,2),'29vp');
  assert.equal(speechFormLength(30,30,2),'36.25vp');
  assert.equal(speechFormLength(17,17,3),'43.5vp');
  assert.equal(speechFormLength(30,30,NaN),'30fp');
  for(const scale of [1.01,1.3,1.5,2,2.5]){
    const size=Number.parseFloat(speechFormLength(17,17,scale));
    const line=Number.parseFloat(speechFormLength(26,17,scale));
    assert.ok(Math.abs(line*17-size*26)<1e-8);
    assert.ok(size<Number.parseFloat(speechFormLength(30,30,scale)));
  }
});
