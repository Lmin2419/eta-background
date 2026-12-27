import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import type {ModelProfile} from '../../../entry/src/main/ets/core/profiles';
import type {ModelMetadata} from '../../../entry/src/main/ets/core/modelMetadata';
import {foundationPickerProviders} from '../../../entry/src/main/ets/core/eta/foundationModelPicker';
import {filterModelGroups,modelCount,projectModelPicker} from '../../../entry/src/main/ets/core/eta/modelPicker';

const row=(id:string,data:Partial<ModelMetadata>={}):ModelMetadata=>({id,name:id,source:'custom',...data});
const profile=(id:string,metadata:ModelMetadata[],extra:Partial<ModelProfile>={}):ModelProfile=>({
  id,name:'Fixture '+id,baseUrl:'https://fixture.invalid/v1',model:metadata[0].id,models:metadata.map(m=>m.id),metadata,
  screenshots:false,allowInsecureHttp:false,isEnabled:true,...extra
});
test('common picker projects only known exact metadata and override; unknown and disabled do not advertise a capability',()=>{
  const p=profile('p',[
    row('known',{vision:true,reasoning:true,toolCall:true}),
    row('false',{vision:false,reasoning:false,toolCall:false,reasoningCapabilities:{supportedEfforts:['high']}}),
    row('unknown-reasoning-vision-tools'),
    row('override-off',{reasoning:true,reasoningOverride:false,reasoningCapabilities:{supportedEfforts:['high']}}),
    row('override-on',{reasoning:false,reasoningOverride:true,reasoningCapabilitiesOverride:{supportedEfforts:['medium']}}),
    row('explicit',{reasoningCapabilities:{supportedEfforts:['high']}}),
    row('only-default',{reasoningCapabilities:{supportedEfforts:['default']}}),
    row('only-off',{reasoningCapabilities:{supportedEfforts:['off']}}),
    row('disabled-model',{enabled:false,vision:true,toolCall:true,reasoning:true})
  ]);
  const disabled=profile('disabled',[row('hidden',{vision:true,toolCall:true,reasoning:true})],{isEnabled:false});
  const other=profile('other',[row('known')]);
  const picker=projectModelPicker(foundationPickerProviders([p,disabled,other]),'p','p:known');
  assert.equal(modelCount(picker),9);
  assert.equal(picker.selectedModel?.id,'p:known');
  assert.deepEqual(picker.providerGroups.map(g=>g.providerId),['p','other']);
  const models=picker.providerGroups[0].models;
  const features=(id:string)=>{const model=models.find(m=>m.modelId===id)!;return [model.vision,model.reasoning,model.tools];};
  assert.deepEqual(features('known'),[true,true,true]);
  assert.deepEqual(features('false'),[false,false,false]);
  assert.deepEqual(features('unknown-reasoning-vision-tools'),[undefined,undefined,undefined]);
  assert.deepEqual(features('override-off'),[undefined,false,undefined]);
  assert.deepEqual(features('override-on'),[undefined,true,undefined]);
  assert.deepEqual(features('explicit'),[undefined,true,undefined]);
  assert.deepEqual(features('only-default'),[undefined,undefined,undefined]);
  assert.deepEqual(features('only-off'),[undefined,undefined,undefined]);
  assert.equal(models.some(m=>m.modelId==='disabled-model'),false);
  assert.deepEqual([picker.providerGroups[1].models[0].vision,picker.providerGroups[1].models[0].reasoning,picker.providerGroups[1].models[0].tools],[undefined,undefined,undefined]);
  const filtered=filterModelGroups(picker,'override','p');
  assert.deepEqual(filtered.flatMap(g=>g.models.map(m=>m.id)),['p:override-off','p:override-on']);
});
test('common model capability labels have exactly the three fixed Android reference keys in each locale',()=>{
  const reference=JSON.parse(readFileSync(new URL('./picker-labels-resources.reference',import.meta.url),'utf8'));
  for(const locale of ['base','en_US','zh_Hant']){
    const {string}=JSON.parse(readFileSync(new URL('../../../entry/src/main/resources/'+locale+'/element/pang_model_picker_reference_string.json',import.meta.url),'utf8'));
    assert.deepEqual(Object.keys(reference.locales[locale]),['eta_vision','eta_reasoning','eta_tools']);
    // 三个标签与模型面板共用一份资源（重名会被 restool 拒绝），这里只取这三个键，并要求各出现一次。
    const labels=string.filter((e:{name:string;value:string})=>Object.hasOwn(reference.locales[locale],e.name));
    assert.equal(labels.length,3);
    assert.deepEqual(Object.fromEntries(labels.map((e:{name:string;value:string})=>[e.name,e.value])),Object.fromEntries(Object.entries(reference.locales[locale]).map(([k,v])=>[k,(v as {value:string}).value])));
  }
});
