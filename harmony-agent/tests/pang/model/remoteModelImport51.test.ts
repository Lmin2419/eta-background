// ProviderModelsTab.kt, RemoteModelImportSheet.kt, RemoteModelReconciliation.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import { ProviderEditor } from '../../../entry/src/main/ets/core/foundation/providerEditor';
import { ProfileRepository, ModelProfile } from '../../../entry/src/main/ets/core/profiles';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';

const provider:ModelProfile={id:'local',name:'Saved',model:'retired',models:['retired','manual','reused','built-in'],
  baseUrl:'https://sample.invalid/v1',protocol:'chat_completions',screenshots:false,allowInsecureHttp:false,
  metadata:[{id:'retired',name:'Retired',source:'provider'},{id:'manual',name:'Mine',source:'custom'},
    {id:'reused',name:'Old',source:'provider',contextWindowOverride:32000,enabled:false,reasoningOverride:false},
    {id:'built-in',name:'Local preset',source:'catalog'}]};
const models=[{id:'Reused',name:'Updated',context_length:64000},{id:'new-a',name:'Whale',context_length:131072},
  {id:'NEW-A',name:'Duplicate'}, {id:'new-b',name:'Orca'}];
function harness(){
  let raw=JSON.stringify({profiles:[provider],selectedId:'local'}),draft='',answer=JSON.stringify({data:models}),fail=false;
  const store={async read(){return raw;},async write(v:string){if(fail)throw Error('storage-full');raw=v;}};
  const open=async()=>{
    const repo=new ProfileRepository(store,{async get(){return '';},async put(){},async remove(){}},()=> 'unused');
    await repo.load();
    const drafts=new DraftRepository({async read(){return draft;},async write(v:string){draft=v;}});await drafts.load();
    const editor=new ProviderEditor(repo,drafts,()=>({cancel(){},async get(){return answer;},async post(){throw Error('unused');}}),()=>{});
    await editor.open('local');editor.tab('models');return {repo,editor};
  };
  return {open,raw:()=>raw,answer:(s:unknown)=>{answer=JSON.stringify(s);},fail:()=>{fail=true;}};
}

test('cancel discards remote metadata, including unselected and already imported rows',async()=>{
  const h=harness(),{editor}=await h.open(),before=editor.snapshot().draft,raw=h.raw();
  assert.ok(await editor.probe(false));
  assert.deepEqual(editor.state.catalog,['new-a','new-b']);
  editor.search('Whale');editor.toggleVisible();
  assert.deepEqual(editor.state.selected,['new-a']);
  editor.search('Orca');editor.toggleVisible();editor.toggleVisible();
  assert.deepEqual(editor.state.selected,['new-a']);
  editor.dismissCatalog();await editor.flush();
  assert.deepEqual(editor.snapshot().draft,before);
  assert.equal(editor.state.query,'');assert.deepEqual(editor.state.catalog,[]);assert.deepEqual(editor.state.selected,[]);
  assert.equal(h.raw(),raw);
  assert.deepEqual((await h.open()).editor.snapshot().draft,before);
});

test('explicit confirm persists only the catalog, preserves overrides and repairs the current model on restart',async()=>{
  const h=harness(),{editor}=await h.open();
  editor.text('name','Unsaved connection');
  assert.ok(await editor.probe(false));editor.toggle('new-a');
  assert.equal(await editor.confirmCatalog(),true);await editor.flush();
  assert.equal(await editor.confirmCatalog(),false);
  const reopened=await h.open(),stored=reopened.repo.document.profiles.find(p=>p.id==='local')!;
  assert.deepEqual(stored.models,['manual','Reused','built-in','new-a']);
  assert.equal(stored.model,'manual');assert.equal(stored.name,'Saved');
  assert.deepEqual(reopened.editor.state.draft.models,stored.models);
  assert.equal(reopened.editor.state.draft.name,'Unsaved connection');
  assert.equal(stored.metadata?.find(m=>m.id==='new-a')?.name,'Whale');
  assert.equal(stored.metadata?.find(m=>m.id==='new-a')?.contextWindow,131072);
  assert.ok(!stored.metadata?.some(m=>m.id==='new-b'||m.id==='retired'));
  const refreshed=stored.metadata!.find(m=>m.id==='Reused')!;
  assert.equal(refreshed.name,'Updated');assert.equal(refreshed.enabled,false);
  assert.equal(refreshed.contextWindowOverride,32000);assert.equal(refreshed.reasoningOverride,false);
  assert.equal(refreshed.catalogContextWindow,64000);
});

test('no candidates refreshes stored metadata, a partial or empty response never retires a model',async()=>{
  const h=harness(),{editor}=await h.open();
  h.answer({data:[models[0]],next:'incomplete'});
  assert.equal(await editor.probe(false),false);await editor.flush();
  const stored=(await h.open()).repo.document.profiles.find(p=>p.id==='local')!;
  assert.ok(stored.models!.includes('retired'));
  assert.equal(stored.metadata!.find(m=>m.id==='Reused')?.name,'Updated');
  const raw=h.raw();h.answer({data:[]});assert.equal(await editor.probe(false),false);
  assert.equal(editor.state.modelNotice,'empty');assert.equal(h.raw(),raw);
  h.answer({data:[models[0]]});assert.equal(await editor.probe(false),false);await editor.flush();
  assert.deepEqual((await h.open()).repo.document.profiles.find(p=>p.id==='local')?.models,['manual','Reused','built-in']);
});

test('failed confirm leaves durable and draft data unchanged and reports an error',async()=>{
  const h=harness(),{editor}=await h.open(),before=editor.snapshot().draft,raw=h.raw();
  await editor.probe(false);editor.toggle('new-b');h.fail();
  assert.equal(await editor.confirmCatalog(),false);
  assert.match(editor.state.error,/storage-full/);assert.equal(editor.state.modelNotice,'syncError');
  await editor.flush();assert.equal(h.raw(),raw);assert.deepEqual(editor.snapshot().draft,before);
  assert.deepEqual((await h.open()).editor.snapshot().draft,before);
});

test('a sheet opened against an older provider cannot overwrite a more recent change',async()=>{
  const h=harness(),{editor,repo}=await h.open();
  await editor.probe(false);editor.toggle('new-b');
  await repo.saveModelCatalog({...provider,model:'manual'});
  const raw=h.raw();
  assert.equal(await editor.confirmCatalog(),false);
  assert.equal(editor.state.modelNotice,'syncError');
  assert.match(editor.state.error,/重新拉取/);
  assert.equal(h.raw(),raw);
});

test('a catalog fetched under a different connection cannot leak into the saved service',async()=>{
  for(const change of ['key','header','version','enabled']){
    const h=harness(),{editor}=await h.open(),raw=h.raw();
    if(change==='key')editor.text('apiKey','temporary-value');
    if(change==='header')editor.state.draft.headerDrafts=[{id:'custom',name:'X-Group',value:'temporary-value'}];
    if(change==='version')editor.state.draft.anthropicVersion='2026-01-01';
    if(change==='enabled')editor.state.draft.isEnabled=false;
    assert.ok(await editor.probe(false));editor.toggle('new-a');
    assert.equal(await editor.confirmCatalog(),false,change);
    assert.equal(h.raw(),raw);assert.equal(editor.state.modelNotice,'syncError');
    assert.match(editor.state.error,/保存服务连接/);assert.doesNotMatch(editor.state.error,/temporary-value/);
    await editor.flush();
  }
});
