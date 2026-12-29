import test from 'node:test';
import assert from 'node:assert/strict';
import { AppearanceSettingsRepository } from '../../../entry/src/main/ets/core/eta/appearanceSettings';
import { availableShellSettingRows,searchSettings } from '../../../entry/src/main/ets/core/pang/shell/settingsCategories';
test('haptics are discoverable when the real preference store is available, including when disabled',()=>{
 const keys=availableShellSettingRows({memory:false,appearance:true,language:false,haptics:true});
 assert.equal(keys.includes('settings_haptics_title'),true);
 const results=searchSettings(keys,'触感',key=>key==='settings_haptics_title'?'触感反馈':key);
 assert.equal(results[0].key,'General');
 assert.deepEqual(results[0].sections[0].rows,['settings_haptics_title']);
});
test('feedback defaults on, survives reopening without a ready window, and restores the hardware setting on failed writes',async()=>{
 let stored='{}',reject=false,applied=false,windowReady=true;
 const store={read:async()=>stored,write:async(value:string)=>{if(reject)throw Error('write');stored=value;}};
 const fresh=()=>new AppearanceSettingsRepository(store,{apply:async settings=>{
    applied=settings.hapticsEnabled!==false;
    if(!windowReady)throw Error('window');
 }},()=>{});
 const first=fresh();await first.load();assert.equal(applied,true);
 await first.update({hapticsEnabled:false});
 assert.equal(applied,false);assert.equal(JSON.parse(stored).hapticsEnabled,false);
 const second=fresh();windowReady=false;
 await assert.rejects(second.load(),/window/);
 assert.equal(second.snapshot().hapticsEnabled,false);
 windowReady=true;await second.load();
 reject=true;
 await assert.rejects(second.update({hapticsEnabled:true}),/write/);
 assert.equal(second.snapshot().hapticsEnabled,false);assert.equal(applied,false);
 reject=false;await second.update({hapticsEnabled:true});
 const third=fresh();await third.load();assert.equal(applied,true);
});
