// ConversationTitleSettingsScreen.kt and ContextCompactionSettingsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { RuntimePreferencesRepository } from '../../../entry/src/main/ets/core/eta/runtimePreferences';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { auxiliaryModels,auxiliarySettings } from '../../../entry/src/main/ets/core/pang/chat/conversationTitle';

class Store {
  raw='';fail=false;writes=0;
  async read(){return this.raw;}
  async write(raw:string){if(this.fail)throw Error('write denied');this.raw=raw;this.writes++;}
}
for(const key of ['titleModel','compactionModel'] as const){
  test(key+' keeps long model names through save, rejection, reopening, and actual auxiliary request selection',async()=>{
    const model='供应商/deployment-'+('model-name/'.repeat(50))+'end';
    const data=new Store();
    const profiles=new ProfileRepository(data,{get:async()=>'',put:async()=>{},remove:async()=>{}},()=> 'fixture');
    await profiles.load();
    const profile=await profiles.save({id:'',name:'test',baseUrl:'https://example.invalid/v1',
      protocol:'responses',model,models:[model,'small'],screenshots:false,allowInsecureHttp:false,
      metadata:[{id:model,name:model,source:'custom',reasoning:true,
        reasoningCapabilities:{supportedEfforts:['low','medium','high'],canDisable:true}}]},'',false);
    const target=auxiliaryModels([profile]).find(s=>s.model===model)!;
    assert.ok(target.key.length>385);
    const storage=new Store(),prefs=new RuntimePreferencesRepository(storage);
    const effortKey=key==='titleModel'?'titleEffort':'compactionEffort';
    await prefs.update({[key]:target.key,[effortKey]:'high'});
    const before=storage.raw;
    storage.fail=true;
    await assert.rejects(prefs.update({[key]:'small'}),/write denied/);
    assert.equal(storage.raw,before);
    assert.equal(prefs.snapshot()[key],target.key);
    const restored=new RuntimePreferencesRepository(storage);
    await restored.load();
    const settings=restored.snapshot();
    assert.equal(settings[key],target.key);
    assert.equal(settings[effortKey],'high');
    const request=await auxiliarySettings(profiles,settings,target,settings[effortKey]);
    assert.equal(request.model,model);assert.equal(request.reasoningEffort,'high');
    storage.fail=false;
    await restored.update({[key]:'',[effortKey]:null});
    const reset=new RuntimePreferencesRepository(storage);
    await reset.load();
    assert.equal(reset.snapshot()[key],'');assert.equal(reset.snapshot()[effortKey],null);
    assert.equal(storage.writes,2);
  });
  test(key+' still rejects malformed stored values without writing',async()=>{
    const storage=new Store();
    storage.raw=JSON.stringify({thinkingEnabled:true,autoCompactionEnabled:true,[key]:{}});
    const prefs=new RuntimePreferencesRepository(storage);
    await assert.rejects(prefs.load(),/运行偏好无效/);
    assert.equal(storage.writes,0);
  });
}
