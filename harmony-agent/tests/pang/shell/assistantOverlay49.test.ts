import test from 'node:test';
import assert from 'node:assert/strict';
import { RuntimePreferencesRepository } from '../../../entry/src/main/ets/core/eta/runtimePreferences';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { assistantChoice49,assistantModelPatch } from '../../../entry/src/main/ets/core/pang/shell/assistantOverlay49';
import { answerQuestion } from '../../../entry/src/main/ets/core/pang/shell/askActivity49';
import { AskSession49 } from '../../../entry/src/main/ets/core/pang/shell/askSession49';

const memory=()=>{let raw='';return {read:async()=>raw,write:async(value:string)=>{raw=value;}};};
test('independent assistant resolves the enabled default, persists its override and sends only a text request',async()=>{
  const storage=memory(),prefs=new RuntimePreferencesRepository(storage);
  const profiles=new ProfileRepository(memory(),{put:async()=>{},get:async()=> 'fake-key',remove:async()=>{}},()=>'one');
  await profiles.load();
  const profile=await profiles.save({id:'',name:'Example',baseUrl:'https://api.openai.com/v1',model:'gpt-4o',
    models:['gpt-4o','o3'],metadata:[{id:'o3',name:'O3',source:'provider',reasoning:true,reasoningCapabilities:{defaultEnabled:true,mandatory:false,supportedEfforts:['low','high']}}],streaming:false,screenshots:false,allowInsecureHttp:false},'fake-key',true);
  const choose=()=>assistantChoice49(profiles.document.profiles,profile.id,prefs.snapshot());
  assert.equal(choose().target?.model,'gpt-4o');
  await prefs.update(assistantModelPatch([profile],profile.id,prefs.snapshot(),profile.id+':o3'));
  assert.ok(choose().choices.includes('high'));
  await prefs.update({assistantEffort:'high'});
  const reopened=new RuntimePreferencesRepository(storage);await reopened.load();
  assert.deepEqual(reopened.snapshot(),prefs.snapshot());
  const requests:string[]=[];
  let fail=true;
  const card=new AskSession49({changed(){},replace:async()=>false,open:async()=>true,
    complete:req=>answerQuestion(req,profiles,undefined,()=>({cancel(){},post:async(_url,_headers,body)=>{
      requests.push(body);
      if(fail)throw Error('offline');
      return JSON.stringify({choices:[{message:{role:'assistant',content:'ok'},finish_reason:'stop'}]});
    }}),()=>'local',reopened.snapshot())});
  card.present({assistant:true,selection:''});
  await card.submit('help',false,'text only');
  assert.equal(card.snapshot()?.reply?.failed,true);
  fail=false;
  await card.submit('help',false,'text only');
  assert.equal(card.snapshot()?.reply?.body,'ok');
  const sent=JSON.parse(requests.at(-1)!);
  assert.equal(sent.model,'o3');assert.equal(sent.reasoning_effort,'high');
  assert.equal(sent.messages.at(-1).content,'help');assert.ok(!sent.tools?.length);
  assert.equal(profiles.document.profiles.find(p=>p.id===profile.id)!.model,'gpt-4o');
  const disabled={...profile,metadata:[{...profile.metadata![0],enabled:false}]};
  assert.equal(assistantChoice49([disabled],profile.id,prefs.snapshot()).unavailable,true);
  assert.equal(assistantChoice49([],profile.id,reopened.snapshot()).unavailable,true);
  assert.equal(assistantChoice49([profile],profile.id,reopened.snapshot()).unavailable,false);
  assert.equal(assistantChoice49([disabled],profile.id,{...prefs.snapshot(),assistantModel:''}).unavailable,false);
  assert.equal(reopened.snapshot().assistantModel,profile.id+':o3');
  assert.equal(assistantChoice49([disabled],profile.id,prefs.snapshot()).target?.model,'gpt-4o');
  assert.equal(choose().target?.model,'o3');
  assert.equal(assistantModelPatch([profile],profile.id,prefs.snapshot(),'').assistantEffort,null);
  assert.throws(()=>assistantModelPatch([disabled],profile.id,prefs.snapshot(),profile.id+':o3'));
});
test('a failed save preserves the previous assistant settings and stored primary selection',async()=>{
  const storage=memory(),prefs=new RuntimePreferencesRepository(storage);
  await prefs.update({assistantModel:'one:old'});
  storage.write=async()=>{throw Error('disk full');};
  await assert.rejects(prefs.update({assistantModel:'two:new'}));
  assert.equal(prefs.snapshot().assistantModel,'one:old');
  const restored=new RuntimePreferencesRepository(storage);await restored.load();
  assert.deepEqual(restored.snapshot(),prefs.snapshot());
});
