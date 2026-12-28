import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ModelPresetRepository,parseModelPresets,availablePresetModel,validPresetName,PresetTarget,presetGroupRenderKey } from '../../../entry/src/main/ets/core/pang/model/modelPresets';
import { modelPickerPreviewFixture } from '../../../entry/src/main/ets/core/pang/model/modelPickerPreviewFixture';
class Storage {
  raw='';
  failing=false;
  writes=0;
  onRead:()=>void=()=>{};
  async read(){this.onRead();return this.raw;}
  async write(value:string){this.writes++;if(this.failing)throw Error('synthetic disk failure');this.raw=value;}
}
const target:PresetTarget={profileId:'model41-preview',modelId:'fixture-reasoning',effort:null};
test('actual current local available model/effort, bounded persistent preset, rename/reopen and confirmed deletion; zero model requests',async()=>{
 const f=modelPickerPreviewFixture(),c=f.controller;await c.initialize();
 let count=0;const store=new Storage(),repo=new ModelPresetRepository(store,()=>String(++count));
 const current=()=>c.snapshot();
 const available=(t:PresetTarget)=>availablePresetModel(current().providers,current().picker,t)!==null;
 assert.ok(available(target));
 assert.equal(available({...target,profileId:'other'}),false);
 assert.equal(available({...target,modelId:'missing'}),false);
 assert.equal(available({...target,modelId:'fixture-small',effort:'high'}),false);
 assert.ok(available({...target,effort:'medium'}));
 const added=await repo.add('  日常  ',{...target,apiKey:'fake-never-persist',url:'https://example.invalid'} as PresetTarget,available);
 assert.equal(added[0].name,'日常');
 assert.deepEqual(Object.keys(added[0]).sort(),['effort','id','modelId','name','profileId']);
 assert.ok(!store.raw.includes('fake-never-persist'));
 assert.ok(!store.raw.includes('https://'));
 const reopened=new ModelPresetRepository(store,()=>String(++count));
 assert.deepEqual(await reopened.list(),added);
 const renamed=await reopened.rename(added[0],'深度');
 assert.equal(renamed[0].name,'深度');
 const before=store.raw;
 await assert.rejects(reopened.delete(renamed[0],false),/not confirmed/);
 await assert.rejects(reopened.rename(added[0],'stale'),/changed/);
 assert.equal(store.raw,before);
 assert.deepEqual(await reopened.delete(renamed[0],true),[]);
 assert.equal(f.requestCount(),0);assert.equal(c.snapshot().chat.rows.length,0);
 await c.flush();
});
test('unknown/stale provider selection, write failure and invalid document never change saved data',async()=>{
 const storage=new Storage(),repo=new ModelPresetRepository(storage,()=> 'fixture-id');
 assert.equal(validPresetName(' '),false);assert.equal(validPresetName('\u0000'),false);
 let available=true;storage.onRead=()=>{available=false;};
 await assert.rejects(repo.add('x',target,()=>available),/unavailable/);
 assert.equal(storage.writes,0);assert.equal(storage.raw,'');
 storage.onRead=()=>{};storage.failing=true;
 await assert.rejects(repo.add('x',target,()=>true),/synthetic disk failure/);
 assert.equal(storage.raw,'');
 storage.failing=false;storage.raw='{"version":1,"presets":[{"id":"x","name":"x","profileId":"p","modelId":"m","effort":null,"apiKey":"never"}]}';
 const corrupt=storage.raw,writes=storage.writes;
 await assert.rejects(repo.list(),/invalid/);
 await assert.rejects(repo.add('x',target,()=>true),/invalid/);
 assert.equal(storage.raw,corrupt);assert.equal(storage.writes,writes);
 assert.throws(()=>parseModelPresets('{"version":2,"presets":[]}'));
 assert.throws(()=>parseModelPresets('{"version":1,"presets":[{"id":"x","name":"x","profileId":"p","modelId":"m","effort":"unknown"}]}'));
});
test('serialized writes preserve both explicitly saved presets; repeated same ID rejected rather than overwriting',async()=>{
 const storage=new Storage();let count=0;
 const repo=new ModelPresetRepository(storage,()=>String(++count));
 await Promise.all([repo.add('a',target,()=>true),repo.add('b',target,()=>true)]);
 const rows=await repo.list();
 assert.deepEqual(rows.map(p=>p.name),['a','b']);
 const collision=new ModelPresetRepository(storage,()=>rows[0].id);
 await assert.rejects(collision.add('c',target,()=>true),/id invalid/);
 assert.deepEqual(await repo.list(),rows);
});
test('fixed Android preset strings equal actual reference locale manifest',()=>{
 const manifest=JSON.parse(readFileSync(new URL('./preset-resources.reference',import.meta.url),'utf8'));
 for(const locale of ['base','en_US','zh_Hant']){
  const r=JSON.parse(readFileSync(new URL('../../../entry/src/main/resources/'+locale+'/element/pang_model_preset_reference_string.json',import.meta.url),'utf8'));
  assert.deepEqual(Object.fromEntries(r.string.map((e:{name:string;value:string})=>[e.name,e.value])),
    Object.fromEntries(Object.entries(manifest.locales[locale]).map(([k,v])=>[k,(v as {value:string}).value])));
 }
});

test('displayed preset group revision changes on real membership/name/effort only',()=>{
  const a={id:'a',name:'daily',...target},b={id:'b',name:'deep',...target};
  const original=presetGroupRenderKey([a,b]);
  assert.notEqual(presetGroupRenderKey([a]),original);
  assert.notEqual(presetGroupRenderKey([b,a]),original);
  assert.notEqual(presetGroupRenderKey([{...a,name:'daily renamed'},b]),original);
  assert.notEqual(presetGroupRenderKey([{...a,effort:'medium'},b]),original);
  assert.equal(presetGroupRenderKey([{...a,profileId:'private-model-profile',modelId:'private-model-id'},b]),original);
});

test('Android preset lists remain editable after 128 entries and 256000 serialized characters',async()=>{
 const store=new Storage();let seq=0;
 const open=()=>new ModelPresetRepository(store,()=>String(++seq));
 const repo=open(),label='P'.repeat(2000);
 for(let i=0;i<130;i++)await repo.add(label+i,target,()=>true);
 assert.ok(store.raw.length>256000);
 const reopened=open(),rows=await reopened.list();
 assert.equal(rows.length,130);assert.equal(rows[129].name,label+'129');
 let selected:PresetTarget|undefined;
 await reopened.selectStored(rows[129],async value=>{selected=value;});
 assert.deepEqual(selected,target);
 const updated=await reopened.rename(rows[129],'new '+label);
 await reopened.delete(updated[0],true);
 const saved=await open().list();
 assert.equal(saved.length,129);assert.equal(saved[128].name,'new '+label);
 assert.equal(validPresetName('bad\nname'),false);
});
