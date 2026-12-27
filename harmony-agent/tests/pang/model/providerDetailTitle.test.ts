import test from 'node:test';
import assert from 'node:assert/strict';
import {ProfileRepository,ModelProfile} from '../../../entry/src/main/ets/core/profiles';
import {DraftRepository} from '../../../entry/src/main/ets/core/drafts';
import {ProviderEditor} from '../../../entry/src/main/ets/core/foundation/providerEditor';

// Android bc970716 ModelProviderDetailScreen uses initial.name, not configDraft.name.
test('provider detail title reflects committed name across invalid save, cached draft, valid save and reopen',async()=>{
 const original:ModelProfile={id:'title-local',name:'Saved title',baseUrl:'https://fixture.invalid/v1',
  model:'',models:[],screenshots:false,allowInsecureHttp:false,protocol:'chat_completions',isEnabled:false};
 let metadata=JSON.stringify({selectedId:'',profiles:[original]}),cached='';
 const store={read:async()=>metadata,write:async(value:string)=>{metadata=value;}};
 const draftStore={read:async()=>cached,write:async(value:string)=>{cached=value;}};
 const forbidden=()=>{throw Error('No credentials, network or new provider identity');};
 const secure={get:async()=>forbidden(),put:async()=>forbidden(),remove:async()=>forbidden()};
 const open=async()=>{const repo=new ProfileRepository(store,secure,forbidden),drafts=new DraftRepository(draftStore);
  await repo.load();await drafts.load();const editor=new ProviderEditor(repo,drafts,forbidden,()=>{});
  await editor.open(original.id);return {repo,editor};};
 let {repo,editor}=await open();
 assert.equal(editor.snapshot().persistedName,original.name);
 editor.text('name','');assert.equal(editor.snapshot().draft.name,'');
 assert.equal(editor.snapshot().persistedName,original.name);
 assert.equal(await editor.save(),false);assert.equal(editor.snapshot().persistedName,original.name);
 editor.text('name','Uncommitted title');assert.equal(editor.snapshot().draft.name,'Uncommitted title');
 assert.equal(editor.snapshot().persistedName,original.name);await editor.flush();editor.close();
 ({repo,editor}=await open());assert.equal(editor.snapshot().draft.name,'Uncommitted title');
 assert.equal(editor.snapshot().persistedName,original.name);assert.equal(await editor.save(),true);
 assert.equal(editor.snapshot().persistedName,'Uncommitted title');
 assert.equal(repo.document.profiles[0].id,original.id);assert.equal(repo.document.selectedId,'');
 await editor.flush();editor.close();({repo,editor}=await open());
 assert.equal(editor.snapshot().persistedName,'Uncommitted title');assert.equal(editor.snapshot().draft.name,'Uncommitted title');
 assert.equal(repo.document.profiles[0].id,original.id);editor.close();
});
