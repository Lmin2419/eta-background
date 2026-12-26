import test from 'node:test';
import assert from 'node:assert/strict';
import {contextWindowPresets,contextWindowInputError} from '../../../entry/src/main/ets/core/eta/providerConfigDraft';
import {ProfileRepository,ModelProfile} from '../../../entry/src/main/ets/core/profiles';
import {DraftRepository} from '../../../entry/src/main/ets/core/drafts';
import {ProviderEditor} from '../../../entry/src/main/ets/core/foundation/providerEditor';
import type {HttpTransport} from '../../../entry/src/main/ets/core/model';

test('fixed Android context presets include 512K; explicit disabled local edit stages, saves and rereads without network or secrets',async()=>{
 assert.deepEqual(contextWindowPresets,[128000,200000,256000,512000,1000000]);
 const chosen=contextWindowPresets.find(value=>value===512000);assert.equal(chosen,512000);
 assert.equal(contextWindowInputError(String(chosen)),null);
 assert.notEqual(contextWindowInputError(''),null);
 assert.notEqual(contextWindowInputError('0'),null);
 assert.notEqual(contextWindowInputError('2147483648'),null);
 const model={id:'fixture-context',name:'Example Model',source:'custom' as const,contextWindow:128000,vision:false,reasoning:true};
 const original:ModelProfile={id:'context41-disabled',name:'Fixture Context',baseUrl:'https://context.invalid/v1',
   protocol:'chat_completions',model:model.id,models:[model.id],metadata:[model],screenshots:false,allowInsecureHttp:false,isEnabled:false};
 let metadata=JSON.stringify({selectedId:'',profiles:[original]}),draft='';
 const store={read:async()=>metadata,write:async(value:string)=>{metadata=value;}};
 const draftStore={read:async()=>draft,write:async(value:string)=>{draft=value;}};
 let secretCalls=0,transportCalls=0,requests=0;
 const secure={async get(){secretCalls++;throw Error('No secrets in fixture');},
  async put(){secretCalls++;throw Error('No secrets in fixture');},
  async remove(){secretCalls++;throw Error('No secrets in fixture');}};
 const transport=():HttpTransport=>{transportCalls++;const reject=async():Promise<string>=>{requests++;throw Error('No network in fixture');};
   return{post:reject,get:reject,cancel(){}};};
 const repo=new ProfileRepository(store,secure,()=>{throw Error('Existing fixture must retain ID');});
 const drafts=new DraftRepository(draftStore);
 await repo.load();await drafts.load();
 const editor=new ProviderEditor(repo,drafts,transport,()=>{});
 await editor.open(original.id);
 const before=repo.document.profiles[0];
 assert.equal(editor.state.draft.apiKey,'');assert.equal(before.isEnabled,false);
 assert.equal(editor.editModel(model.id,model.id,model.name,String(chosen),model.vision),true);
 assert.equal(editor.state.draft.metadata?.[0].contextWindow,512000);
 assert.equal(repo.document.profiles[0].metadata?.[0].contextWindow,128000);
 assert.equal(await editor.save(),true);
 assert.equal(repo.document.profiles[0].metadata?.[0].contextWindow,512000);
 assert.equal(repo.document.profiles[0].isEnabled,false);assert.equal(repo.document.selectedId,'');
 editor.close();
 const restored=new ProfileRepository(store,secure,()=>{throw Error('Existing fixture must retain ID');});
 const reloadedDrafts=new DraftRepository(draftStore);
 await restored.load();await reloadedDrafts.load();
 const reread=new ProviderEditor(restored,reloadedDrafts,transport,()=>{});
 await reread.open(original.id);
 assert.equal(reread.state.draft.metadata?.[0].contextWindow,512000);
 assert.equal(reread.state.draft.metadata?.[0].name,model.name);
 assert.equal(reread.state.draft.metadata?.[0].vision,model.vision);
 assert.equal(reread.state.draft.metadata?.[0].reasoning,model.reasoning);
 assert.equal(reread.state.draft.protocol,original.protocol);assert.equal(reread.state.draft.baseUrl,original.baseUrl);
 assert.equal(reread.state.draft.isEnabled,false);assert.equal(reread.state.draft.apiKey,'');assert.equal(restored.document.selectedId,'');
 assert.equal(secretCalls,0);assert.equal(transportCalls,0);assert.equal(requests,0);
 reread.close();
});
