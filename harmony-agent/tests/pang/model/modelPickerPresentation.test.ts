import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import type { AgentModelOptionUi } from '../../../entry/src/main/ets/core/eta/modelPicker';
import type { ModelProfile } from '../../../entry/src/main/ets/core/profiles';
import { commitPickerEffort,pickerShowsSearch,pickerCapabilities,pickerEffortLevels,EffortSnapshot } from '../../../entry/src/main/ets/core/pang/model/modelPickerPresentation';
const option:AgentModelOptionUi={id:'p:m',providerId:'p',providerName:'Fixture',providerSourceType:'custom',modelId:'m',displayName:'Fixture model',contextWindow:null};
test('fixed original search threshold is strictly above six visible model options',()=>{
 for(const n of [0,1,6,7,20]){
  assert.equal(pickerShowsSearch({providerGroups:[{providerId:'p',providerName:'Fixture',providerSourceType:'custom',models:Array.from({length:n},()=>option)}],selectedModel:null,isChanging:false}),n>6);
 }
});
test('exact model and provider metadata only; unavailable features are not advertised',()=>{
 const profile:ModelProfile={id:'p',name:'Fixture',model:'m',baseUrl:'https://example.invalid',screenshots:false,allowInsecureHttp:false,protocol:'chat_completions',metadata:[{id:'m',name:'Fixture model',source:'custom',vision:true,toolCall:true}]};
 assert.deepEqual(pickerCapabilities([profile],option),{vision:true,reasoning:false,tools:true});
 assert.deepEqual(pickerCapabilities([{...profile,id:'other'}],option),{vision:false,reasoning:false,tools:false});
 assert.deepEqual(pickerCapabilities([{...profile,isEnabled:false}],option),{vision:false,reasoning:false,tools:false});
});
test('slider preserves inherit, offers only actual choices, rejects stale, locked and out-of-range commits',()=>{
 const snapshot:EffortSnapshot={chatId:'c',profileId:'p',modelId:'m',locked:false,efforts:['default','low','high']};
 assert.deepEqual(pickerEffortLevels(snapshot.efforts),[null,'default','low','high']);
 assert.deepEqual(pickerEffortLevels([]),[]);
 assert.equal(commitPickerEffort(snapshot,snapshot,0),null);
 assert.equal(commitPickerEffort(snapshot,snapshot,3),'high');
 assert.equal(commitPickerEffort(snapshot,snapshot,1.5),undefined);
 assert.equal(commitPickerEffort(snapshot,snapshot,4),undefined);
 for(const changed of [{chatId:'other'},{profileId:'else'},{modelId:'new'},{locked:true},{efforts:['default'] as EffortSnapshot['efforts']}]){
  assert.equal(commitPickerEffort(snapshot,{...snapshot,...changed},2),undefined);
 }
});
test('all added picker strings equal exact reference locale manifest',()=>{
 const manifest=JSON.parse(readFileSync(new URL('./picker-resources.reference',import.meta.url),'utf8'));
 for(const locale of ['base','en_US','zh_Hant']){
  const resource=JSON.parse(readFileSync(new URL('../../../entry/src/main/resources/'+locale+'/element/pang_model_picker_reference_string.json',import.meta.url),'utf8'));
  assert.deepEqual(Object.fromEntries(resource.string.map((e:{name:string;value:string})=>[e.name,e.value])),
   Object.fromEntries(Object.entries(manifest.locales[locale]).map(([k,v])=>[k,(v as {value:string}).value])));
 }
});
