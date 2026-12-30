import test from 'node:test';
import assert from 'node:assert/strict';
import { modelProviderPreviewFixture,PREVIEW_MOVED_PROVIDER_ID,PREVIEW_MOVED_ADDRESS } from '../../../entry/src/main/ets/core/pang/model/modelProviderPreviewFixture';
import { availableProviderProtocols } from '../../../entry/src/main/ets/core/pang/model/providerProtocolOptions';
import { providerSections } from '../../../entry/src/main/ets/core/pang/model/providerList';
import { BUILTIN_PROVIDERS } from '../../../entry/src/main/ets/core/eta/builtinProviders';
test('actual isolated provider routes create, edit, select, reorder and remove without a request',async()=>{
 const f=modelProviderPreviewFixture(),c=f.controller;await c.initialize();
 c.navigate('providers');assert.equal(c.snapshot().screen,'providers');
 const all=providerSections(c.snapshot().providers,'',false);
 assert.deepEqual(all.enabled.map(p=>p.name),['Fixture Alpha','Fixture Beta','OpenAI']);
 assert.equal(all.disabledExpanded,false);
 assert.deepEqual(all.disabled.map(p=>p.name),['Fixture Disabled']);
 assert.equal(await c.reorderProviders(['provider41-beta','provider41-alpha',PREVIEW_MOVED_PROVIDER_ID,'provider41-disabled'],
  ['provider41-alpha','provider41-beta',PREVIEW_MOVED_PROVIDER_ID,'provider41-disabled']),true);
 assert.equal(c.snapshot().providers[0].id,'provider41-beta');
 await c.openProvider('','chat_completions');assert.equal(c.snapshot().screen,'provider');
 const options=availableProviderProtocols(false,'chat_completions');
 assert.deepEqual(options.map(o=>o.id),['anthropic','responses','chat_completions','gemini']);
 for(const option of options){
   c.editor.protocol(option.id);assert.equal(c.snapshot().editor.draft.protocol,option.id);
 }
 c.editor.protocol('responses');c.editor.text('name','Fixture Created');c.editor.text('baseUrl','https://created.invalid/v1');
 await c.saveProvider();
 const created=c.snapshot().editor.draft.id;assert.ok(created);
 assert.equal(c.snapshot().providers.find(p=>p.id===created)?.name,'Fixture Created');
 c.editor.text('name','Fixture Changed');await c.saveProvider();
 assert.equal(c.snapshot().providers.find(p=>p.id===created)?.name,'Fixture Changed');
 assert.equal(c.back(),true);assert.equal(c.snapshot().screen,'providers');
 await c.selectDefaultProvider(created);assert.equal(c.snapshot().selectedProviderId,created);
 // Controller action represents the explicit UI-confirmed path, not a mock delete callback.
 await c.openProvider(created);await c.deleteProvider();
 assert.equal(c.snapshot().screen,'providers');assert.ok(!c.snapshot().providers.some(p=>p.id===created));
 assert.equal(c.snapshot().chat.rows.length,0);assert.equal(f.requestCount(),0);await c.flush();
});
test('synthetic changed-address built-in reset removes obsolete key after explicit action; no network or stale secret transfer',async()=>{
 const f=modelProviderPreviewFixture(),c=f.controller;await c.initialize();c.navigate('providers');
 await c.openProvider(PREVIEW_MOVED_PROVIDER_ID);
 assert.equal(c.snapshot().editor.draft.baseUrl,PREVIEW_MOVED_ADDRESS);
 assert.equal(c.snapshot().editor.draft.id,PREVIEW_MOVED_PROVIDER_ID);
 assert.equal(f.hasStoredFixtureKey(),true);
 assert.ok(!f.metadata().includes(c.snapshot().editor.draft.apiKey));
 // Preview regression validates real post-confirmation action without claiming native dialog verification.
 await c.editor.resetBuiltIn();
 const persisted=c.snapshot().providers.find(p=>p.id===PREVIEW_MOVED_PROVIDER_ID)!;
 assert.equal(persisted.baseUrl,BUILTIN_PROVIDERS.find(p=>p.id===PREVIEW_MOVED_PROVIDER_ID)!.baseUrl);
 assert.equal(persisted.hasApiKey,false);assert.equal(f.hasStoredFixtureKey(),false);
 assert.equal(c.snapshot().editor.draft.apiKey,'');assert.equal(f.requestCount(),0);await c.flush();
});

test('reset never publishes a blank editor or an obsolete key at the restored address',async()=>{
 const f=modelProviderPreviewFixture(),c=f.controller;
 await c.initialize();c.navigate('providers');await c.openProvider(PREVIEW_MOVED_PROVIDER_ID);
 const seen:Array<{id:string,url:string,keyPresent:boolean,builtIn:boolean}>=[];
 const off=c.subscribe(()=>{
  const draft=c.snapshot().editor.draft;
  seen.push({id:draft.id,url:draft.baseUrl,keyPresent:!!draft.apiKey,builtIn:!!draft.isBuiltIn});
 });
 await c.editor.resetBuiltIn();off();
 assert.ok(seen.length>=2);
 assert.ok(seen.every(s=>s.id===PREVIEW_MOVED_PROVIDER_ID&&s.builtIn));
 assert.ok(seen.every(s=>s.url===PREVIEW_MOVED_ADDRESS||!s.keyPresent));
 assert.equal(seen.at(-1)?.url,BUILTIN_PROVIDERS.find(p=>p.id===PREVIEW_MOVED_PROVIDER_ID)!.baseUrl);
 assert.equal(c.snapshot().editor.busy,false);
 assert.equal(f.requestCount(),0);await c.flush();
});

test('typing provider fields updates the editor and draft on every key without repainting hidden routes',async()=>{
 const f=modelProviderPreviewFixture(),c=f.controller;
 await c.initialize();c.navigate('providers');await c.openProvider('','chat_completions');
 const owner=c.editor.snapshot().inputSession!;
 assert.ok(owner>0);
 let shellChanges=0;
 const off=c.subscribe(()=>{shellChanges++;});
 const name='tab49',address='https://example.invalid/v1';
 for(const [field,final] of [['name',name],['baseUrl',address]] as const){
   for(let i=1;i<=final.length;i++){
     const value=final.slice(0,i);
     assert.equal(c.editor.connectionInput(owner,field,value)?.draft[field],value);
     assert.equal(c.ports.drafts.provider('')?.[field],value);
   }
 }
 assert.equal(shellChanges,0);
 const saving=c.saveProvider();
 assert.equal(c.editor.connectionInput(owner,'name','during-save'),undefined);
 await saving;
 assert.ok(shellChanges>0);
 const id=c.editor.state.draft.id;
 assert.ok(id);
 assert.equal(c.editor.connectionInput(owner,'name','late event from new provider form'),undefined);
 assert.equal(c.back(),true);
 assert.equal(c.snapshot().providers.find(row=>row.id===id)?.name,name);
 await c.openProvider(id);
 assert.equal(c.editor.state.draft.baseUrl,address);
 const editing=c.editor.snapshot().inputSession!;
 assert.equal(c.editor.connectionInput(editing,'name','Edit before back')?.draft.name,'Edit before back');
 assert.equal(c.back(),true);
 assert.equal(c.editor.connectionInput(editing,'name','after back'),undefined);
 await c.openProvider(id);
 assert.equal(c.editor.state.draft.name,'Edit before back');
 assert.equal(c.editor.connectionInput(editing,'name','after reopen'),undefined);
 assert.equal(c.editor.state.draft.name,'Edit before back');
 assert.equal(f.requestCount(),0);
 off();await c.flush();
});

test('address input clears old credentials immediately and a prior form cannot edit the next provider',async()=>{
 const f=modelProviderPreviewFixture(),c=f.controller;
 await c.initialize();c.navigate('providers');await c.openProvider(PREVIEW_MOVED_PROVIDER_ID);
 const original=c.editor.snapshot(),owner=original.inputSession!;
 assert.ok(original.draft.apiKey);
 const cleared:boolean[]=[];
 const off=c.subscribe(()=>{cleared.push(!c.snapshot().editor.draft.apiKey);});
 const editing=c.editor.connectionInput(owner,'baseUrl','https://other.invalid')!;
 off();assert.deepEqual(cleared,[true]);
 assert.equal(editing.draft.apiKey,'');
 assert.equal(c.editor.state.draft.apiKey,'');
 assert.equal(c.ports.drafts.provider(PREVIEW_MOVED_PROVIDER_ID)?.apiKey,'');
 assert.equal(c.back(),true);
 await c.openProvider('provider41-alpha');
 assert.equal(c.editor.connectionInput(owner,'baseUrl','https://stale.invalid'),undefined);
 assert.equal(c.editor.state.draft.baseUrl,'https://alpha.invalid/v1');
 assert.equal(f.requestCount(),0);await c.flush();
});
