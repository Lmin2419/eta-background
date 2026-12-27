import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ProfileRepository, ModelProfile } from '../../../entry/src/main/ets/core/profiles';
import { ModelMetadata } from '../../../entry/src/main/ets/core/modelMetadata';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProviderEditor } from '../../../entry/src/main/ets/core/foundation/providerEditor';
import { capabilityDraft,updatedCapabilities } from '../../../entry/src/main/ets/core/eta/modelCapabilityEditor';
import { HttpTransport } from '../../../entry/src/main/ets/core/model';

test('existing local model edit preserves unknown / false / true vision metadata and all untouched capabilities',async()=>{
 const fixture=(vision:boolean|undefined,id:string):ModelMetadata=>({
  id,name:'Fixture '+id,source:'custom',contextWindow:128000,
  ...(vision===undefined?{}:{vision}),reasoning:false,enabled:false,toolCall:false,attachment:false,
  inputModalities:['text'],outputModalities:['text'],supportsTemperature:false,structuredOutput:false
 });
 const metadata=[fixture(undefined,'unknown'),fixture(false,'false'),fixture(true,'true')];
 const original:ModelProfile={id:'fixture-disabled',name:'Fixture disabled',baseUrl:'https://fixture.invalid/v1',
  protocol:'chat_completions',model:'unknown',models:metadata.map(m=>m.id),metadata,screenshots:false,allowInsecureHttp:false,isEnabled:false};
 let profileText=JSON.stringify({profiles:[original],selectedId:''}),draftText='';
 const store={read:async()=>profileText,write:async(value:string)=>{profileText=value;}};
 const draftStore={read:async()=>draftText,write:async(value:string)=>{draftText=value;}};
 let secrets=0,transports=0,requests=0;
 const secure={async get(){secrets++;throw Error('synthetic fixture has no secret');},
  async put(){secrets++;throw Error('synthetic fixture has no secret');},
  async remove(){secrets++;throw Error('synthetic fixture has no secret');}};
 const transport=():HttpTransport=>{transports++;const reject=async():Promise<string>=>{requests++;throw Error('synthetic fixture forbids transport');};return{post:reject,get:reject,cancel(){}};};
 const repo=new ProfileRepository(store,secure,()=>{throw Error('fixture must retain identity');});
 const drafts=new DraftRepository(draftStore);await repo.load();await drafts.load();
 const before=JSON.parse(JSON.stringify(repo.document.profiles[0])) as ModelProfile;
 const editor=new ProviderEditor(repo,drafts,transport,()=>{});await editor.open(original.id);
 for(const m of editor.models()){
  // Same call as the actual dialog, without modifying reasoning or any runtime flags.
  const capabilities=updatedCapabilities(capabilityDraft(m.metadata),m.metadata,false);
  assert.equal(editor.editModel(m.id,m.id,m.displayName+' edited','128000',m.vision,capabilities),true);
 }
 assert.deepEqual(JSON.parse(JSON.stringify(repo.document.profiles[0])),before);
 assert.equal(await editor.save(),true);editor.close();
 const restored=new ProfileRepository(store,secure,()=>{throw Error('fixture must retain identity');});
 await restored.load();
 const after=JSON.parse(JSON.stringify(restored.document.profiles[0])) as ModelProfile;
 assert.deepEqual(after.models,before.models);assert.equal(restored.document.selectedId,'');
 assert.equal(after.isEnabled,false);
 for(const m of before.metadata||[]){
  const actual=after.metadata?.find(x=>x.id===m.id);
  assert.deepEqual(actual,{...m,name:m.name+' edited'});
 }
 assert.deepEqual({...after,metadata:[]},{...before,metadata:[]});
 assert.equal(secrets,0);assert.equal(transports,0);assert.equal(requests,0);
});

test('actual model edit dialog forwards the original optional vision metadata without boolean coercion',()=>{
 const source=readFileSync(new URL('../../../entry/src/main/ets/ui/eta/pages/providers/ProviderModelsTab.ets',import.meta.url),'utf8');
 assert.match(source,/this\.contextWindow,this\.model\.vision,updatedCapabilities\(/);
 assert.doesNotMatch(source,/!!this\.model\.vision/);
});
