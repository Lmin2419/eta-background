// PANG Harmony I2: repository persistence only, never equate a mock apply with native window resize.
import test from 'node:test';
import assert from 'node:assert/strict';
import { AppearanceSettingsRepository, AppearanceSettings } from '../../entry/src/main/ets/core/eta/appearanceSettings';
test('selected interface scale and theme reload independently into the platform adapter',async()=>{
 let stored='';
 const storage={read:async()=>stored,write:async(value:string)=>{stored=value;}};
 const applied:AppearanceSettings[]=[];
 const first=new AppearanceSettingsRepository(storage,{apply:async(settings:AppearanceSettings)=>{applied.push({...settings});}});
 await first.update({interfaceScale:.95});
 await first.update({themeMode:'dark'});
 assert.equal(first.snapshot().interfaceScale,.95);
 assert.equal(first.snapshot().themeMode,'dark');
 assert.equal(JSON.parse(stored).interfaceScale,.95);
 const reopened=new AppearanceSettingsRepository(storage,{apply:async(settings:AppearanceSettings)=>{applied.push({...settings});}});
 await reopened.load();
 assert.equal(reopened.snapshot().interfaceScale,.95);
 assert.equal(reopened.snapshot().themeMode,'dark');
 assert.equal(applied.at(-1)?.interfaceScale,.95);
 assert.equal(applied.at(-1)?.themeMode,'dark');
});
