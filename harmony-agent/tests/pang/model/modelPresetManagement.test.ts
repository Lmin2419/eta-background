import test from 'node:test';
import assert from 'node:assert/strict';
import { ModelPresetRepository, parseModelPresets, type PresetTarget } from '../../../entry/src/main/ets/core/pang/model/modelPresets';
import { availablePresetMetadata, projectPresetAvailability } from '../../../entry/src/main/ets/core/pang/model/modelPresetProjection';
import { projectModelPicker, filterModelGroups, type PickerProvider } from '../../../entry/src/main/ets/core/eta/modelPicker';

function provider(id:string, options:{enabled?:boolean; modelEnabled?:boolean; configured?:boolean; name?:string}={}):PickerProvider{
  return {id,name:'Fixture provider',sourceType:'custom',isEnabled:options.enabled!==false,sortOrder:0,authMode:'api_key',
    hasApiKey:options.configured!==false,models:[{id:id+':same-model',modelId:'same-model',displayName:options.name||'Fixture model',
      isEnabled:options.modelEnabled!==false,sortOrder:0,contextWindow:null}]};
}
const target:PresetTarget={profileId:'a',modelId:'same-model',effort:null};
class Storage{
  raw='';writes=0;failing=false;afterRead:()=>void=()=>{};
  async read(){this.afterRead();return this.raw;}
  async write(value:string){this.writes++;if(this.failing)throw Error('Synthetic disk failure');this.raw=value;}
}
test('authoritative complete picker eligibility, exact pair identity and explicit known effort only',()=>{
  const full=[provider('a',{name:'Actual Alpha'}),provider('b',{name:'Actual Beta'}),provider('disabled',{enabled:false}),
    provider('disabled-model',{modelEnabled:false}),provider('unconfigured',{configured:false})];
  const search=filterModelGroups(projectModelPicker(full,null,null),'Beta',null);
  assert.deepEqual(search.map(g=>g.providerId),['b']);
  const rows=projectPresetAvailability(full,{profileId:'a',modelId:'same-model',efforts:['medium'],locked:false});
  assert.deepEqual(rows,[{profileId:'a',modelId:'same-model',label:'Actual Alpha',knownEfforts:['medium']},
    {profileId:'b',modelId:'same-model',label:'Actual Beta',knownEfforts:null}]);
  assert.equal(availablePresetMetadata(rows,target)?.label,'Actual Alpha');
  assert.equal(availablePresetMetadata(rows,{...target,effort:'medium'})?.label,'Actual Alpha');
  assert.equal(availablePresetMetadata(rows,{...target,effort:'high'}),null);
  assert.equal(availablePresetMetadata(rows,{...target,profileId:'b',effort:'medium'}),null);
  for(const id of ['disabled','disabled-model','unconfigured','missing'])assert.equal(availablePresetMetadata(rows,{...target,profileId:id}),null);
  assert.equal(availablePresetMetadata(projectPresetAvailability(full.filter(p=>p.id!=='a')),target),null);
});
test('unknown, locked and duplicate availability fail closed without copying unrelated fields',()=>{
  const input=provider('a',{name:'Known explicit label'});
  const withExtras={...input,baseUrl:'https://fixture.invalid/hidden',secretRef:'fixture-secret',prompt:'hidden-prompt',
    models:input.models.map(model=>({...model,contextWindow:1234,vision:true,toolCall:true,header:'hidden-header'}))};
  const rows=projectPresetAvailability([withExtras],{profileId:'a',modelId:'same-model',efforts:['medium'],locked:true});
  assert.deepEqual(rows,[{profileId:'a',modelId:'same-model',label:'Known explicit label',knownEfforts:null}]);
  assert.equal(availablePresetMetadata(rows,{...target,effort:'medium'}),null);
  const invalid=projectPresetAvailability([input],{profileId:'a',modelId:'same-model',efforts:['invalid' as never],locked:false});
  assert.equal(availablePresetMetadata(invalid,{...target,effort:'medium'}),null);
  const duplicated=projectPresetAvailability([input,{...input}]);
  assert.equal(availablePresetMetadata(duplicated,target),null);
});
test('bounded repository persists only allowlisted explicit fields; rename/reopen and named confirmation keep model metadata unchanged',async()=>{
  const storage=new Storage(),repo=new ModelPresetRepository(storage,()=> 'fixture-1');
  const availability=projectPresetAvailability([provider('a')]);
  const supplied={...target,apiKey:'not-a-field',baseUrl:'https://fixture.invalid',prompt:'not-a-field'};
  const saved=await repo.add(' Fixture preset ',supplied,t=>!!availablePresetMetadata(availability,t));
  assert.deepEqual(JSON.parse(storage.raw),{version:1,presets:[{id:'fixture-1',name:'Fixture preset',profileId:'a',modelId:'same-model',effort:null}]});
  const reopened=new ModelPresetRepository(storage,()=> 'fixture-2');
  assert.deepEqual(await reopened.list(),saved);
  const renamed=await reopened.rename(saved[0],'Fixture renamed');
  assert.deepEqual(renamed[0],{...saved[0],name:'Fixture renamed'});
  const before=storage.raw;
  await assert.rejects(reopened.delete(renamed[0],false),/not confirmed/);
  await assert.rejects(reopened.delete(saved[0],true),/changed/);
  assert.equal(storage.raw,before);
  assert.deepEqual(await reopened.delete(renamed[0],true),[]);
  assert.deepEqual(await new ModelPresetRepository(storage,()=> 'unused').list(),[]);
});
test('stale availability after actual read, write failure and corrupt old data fail closed',async()=>{
  const storage=new Storage(),repo=new ModelPresetRepository(storage,()=> 'fixture-1');
  let rows=projectPresetAvailability([provider('a')]);
  storage.afterRead=()=>{rows=projectPresetAvailability([]);};
  await assert.rejects(repo.add('Fixture',target,t=>!!availablePresetMetadata(rows,t)),/unavailable/);
  assert.equal(storage.writes,0);assert.equal(storage.raw,'');
  storage.afterRead=()=>{};rows=projectPresetAvailability([provider('a')]);storage.failing=true;
  await assert.rejects(repo.add('Fixture',target,t=>!!availablePresetMetadata(rows,t)),/disk failure/);
  assert.equal(storage.raw,'');
  storage.failing=false;
  storage.raw='{"version":1,"presets":[{"id":"x","name":"fixture","profileId":"a","modelId":"same-model","effort":null,"apiKey":"fixture"}]}';
  const before=storage.raw,writes=storage.writes;
  await assert.rejects(repo.add('Fixture',target,()=>true),/invalid/);
  assert.equal(storage.raw,before);assert.equal(storage.writes,writes);
  assert.throws(()=>parseModelPresets('x'.repeat(256001)),/too large/);
  assert.throws(()=>parseModelPresets(JSON.stringify({version:1,presets:Array.from({length:129},(_,i)=>({id:String(i),name:'x',profileId:'a',modelId:'same-model',effort:null}))})),/invalid/);
});
test('serial local writes retain both explicit confirmed additions; duplicate ID cannot overwrite',async()=>{
  const storage=new Storage();let count=0;const repo=new ModelPresetRepository(storage,()=>String(++count));
  const available=(t:PresetTarget)=>!!availablePresetMetadata(projectPresetAvailability([provider('a')]),t);
  await Promise.all([repo.add('One',target,available),repo.add('Two',target,available)]);
  const rows=await repo.list();assert.deepEqual(rows.map(row=>row.name),['One','Two']);
  const collision=new ModelPresetRepository(storage,()=>rows[0].id),before=storage.raw;
  await assert.rejects(collision.add('Collision',target,available),/id invalid/);assert.equal(storage.raw,before);
});
