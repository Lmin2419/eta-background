import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createLocalImportFlowFixture } from '../../../entry/src/main/ets/pages/PangLocalImportFlowFixture';
import { ETA_TEXT_IMPORT } from '../../../entry/src/main/ets/core/conversations';
import { externalChatPages } from '../../../entry/src/main/ets/core/import/externalChatArchive';
import { combineTextPages,selectLocalTextImport } from '../../../entry/src/main/ets/core/import/localConversationImport';
import { previewSelectedConversationJson } from '../../../entry/src/main/ets/core/import/conversationPreview';

test('dedicated fixture enters existing guarded Settings import route, selects inert input and keeps original state until confirmed append',async()=>{
 const fixture=createLocalImportFlowFixture(),c=fixture.controller;
 await c.initialize();
 const originalId=fixture.existingId(),before=c.ports.chats.snapshot(),original=c.ports.chats.get(originalId);
 assert.equal(c.snapshot().ready,true);assert.equal(c.snapshot().chat.id,originalId);
 assert.deepEqual(c.snapshot().paneGroups.flatMap(group=>group.items.map(item=>item.id)),[originalId]);
 assert.equal(c.openLocalImportFromSettings(),false);
 c.navigateHub('settings');assert.equal(c.openSettingsCategory('About'),true);
 assert.equal(c.openLocalImportFromSettings(),true);assert.equal(c.snapshot().screen,'localImport');
 const input=c.ports.testOnlyLocalImportInput!;
 assert.equal(await input('chatgpt',()=>false),null);
 assert.equal(fixture.selectedInputs(),0);
 const raw=await input('chatgpt',()=>true);
 const parsed=previewSelectedConversationJson(raw!,'chatgpt');
 assert.equal(parsed.counts.conversations,1);
 assert.equal(parsed.conversations[0].title,'Import fixture ChatGPT');
 assert.deepEqual(c.ports.chats.snapshot(),before);
 await assert.rejects(c.ports.chats.appendImportedText(parsed,false),/确认/);
 assert.deepEqual(c.ports.chats.snapshot(),before);
 // Explicit repository confirmation test only, not a claimed positive UI click.
 assert.equal(await c.ports.chats.appendImportedText(parsed,true),1);
 const copied=c.ports.chats.snapshot().conversations.find(x=>x.title==='Import fixture ChatGPT')!;
 assert.ok(copied);assert.notEqual(copied.id,'external-fixture-chatgpt');
 assert.deepEqual(c.ports.chats.get(originalId),original);
 assert.equal(c.ports.chats.selectedId,originalId);
 assert.deepEqual(new Set(c.snapshot().paneGroups.flatMap(group=>group.items.map(item=>item.id))),new Set([originalId,copied.id]));
 assert.equal(c.back(),true);
 await c.selectConversation(copied.id);
 assert.equal(c.snapshot().chat.id,copied.id);
 assert.equal(c.snapshot().chat.title,'Import fixture ChatGPT');
 assert.ok(c.snapshot().chat.messages.some(m=>m.kind==='user'&&m.content==='Synthetic imported question'));
 assert.ok(c.snapshot().chat.messages.some(m=>m.kind==='assistant'&&m.content==='Synthetic imported answer'));
 assert.equal(c.runtime.active(),false);assert.equal(fixture.rejectedRequests(),0);
 assert.equal(fixture.selectedInputs(),1);
 const claude=await input('claude',()=>true);
 assert.equal(previewSelectedConversationJson(claude!,'claude').conversations[0].title,'Import fixture Claude');
 assert.equal(await input('pang',()=>true),null);
 assert.equal(fixture.rejectedRequests(),0);
});

test('dedicated input remains test-only, native picker fallback and original confirmation are intact',()=>{
 const root=new URL('../../../entry/src/main/',import.meta.url);
 const src=(name:string)=>readFileSync(new URL(name,root),'utf8');
 assert.doesNotMatch(src('ets/platform/FoundationHost.ets'),/testOnlyLocalImportInput|PangLocalImportFlowFixture/);
 assert.doesNotMatch(src('ets/core/foundation/previewFixture.ts'),/testOnlyLocalImportInput|PangLocalImportFlowFixture/);
 const wrapper=src('ets/pages/PangLocalLibraryPreview.ets');
 assert.match(wrapper,/pang-library-fixture-import-flow/);
 assert.match(wrapper,/AgentAppShell\(\{state:this\.importState/);
 const pages=JSON.parse(src('resources/base/profile/main_pages.json')).src as string[];
 assert.equal(pages.includes('pages/PangLocalLibraryPreview'),false);
 const view=src('ets/ui/eta/pages/import/LocalConversationImportScreen.ets');
 assert.match(view,/await chooseLocalConversationJson\(/);
 assert.match(view,/testOnlyLocalImportInput/);
 assert.match(view,/showAlertDialog\(/);
 assert.match(view,/primaryButton:\{value:\$r\('app\.string\.action_cancel'\),fontColor:\$r\('app\.color\.pang_text_primary'\),action:\(\)=>\{\}\}/);
 assert.match(view,/secondaryButton:\{value:\$r\('app\.string\.pang_import_append'\),fontColor:\$r\('app\.color\.miuix_primary'\),action:\(\)=>\{void this\.save\(token,preview\);\}\}/);
 assert.equal((view.match(/appendImportedText\(preview,true\)/g)||[]).length,1);
 const scene=JSON.parse(readFileSync(new URL('local-import-flow-preview.json',import.meta.url),'utf8'));
 assert.equal(scene.page,'pages/PangLocalLibraryPreview');
 assert.ok(scene.steps.some((step:{screenshot?:string})=>step.screenshot==='real-import-confirmation-open'));
 assert.ok(scene.steps.some((step:{back?:boolean})=>step.back===true));
 // Real f413fc0 run 52071051273 shard3 artifact17959929760: the native alert's
 // positive button is visibly centered at (820,1034) in 1264x1848. The tree
 // exposes only the underlying button, so this is the sole system-dialog
 // coordinate, after the unchanged negative run and a new modal screenshot.
 const negativeEnd=scene.steps.findIndex((step:{screenshot?:string})=>step.screenshot==='reopen-original-after-cancel');
 const positive=scene.steps.findIndex((step:{tapAt?:unknown})=>step.tapAt!==undefined);
 assert.ok(negativeEnd>=0&&positive>negativeEnd);
 assert.deepEqual(scene.steps.filter((step:{tapAt?:unknown})=>step.tapAt!==undefined),[{tapAt:[0.65,0.56]}]);
 assert.equal(scene.steps[positive-1].screenshot,'positive-import-confirmation-open');
});


test('app picker preview keeps the 51st raw chat selectable without writing any unconfirmed rows',async()=>{
 const fixture=createLocalImportFlowFixture(true),controller=fixture.controller;
 await controller.initialize();
 const before=controller.ports.chats.snapshot(),input=controller.ports.testOnlyLocalImportInput!;
 assert.equal(await input('chatgpt',()=>false),null);
 const raw=await input('chatgpt',()=>true);
 const pages=externalChatPages(raw!,'chatgpt',ETA_TEXT_IMPORT);
 assert.deepEqual(pages.map(p=>p.conversations.length),[50,1]);
 const last=pages[1].conversations[0];
 assert.equal(last.title,'Import page 51');
 const all=combineTextPages(pages);
 assert.equal(all.counts.conversations,51);
 const chosen=selectLocalTextImport(all,[last.candidateId],ETA_TEXT_IMPORT);
 assert.deepEqual(chosen.conversations.map(c=>c.title),['Import page 51']);
 assert.equal(chosen.counts.messages,2);
 const next=await input('claude',()=>true);
 assert.deepEqual(externalChatPages(next!,'claude',ETA_TEXT_IMPORT)[0].conversations.map(c=>c.title),
  ['Import subset Keep','Import subset Exclude']);
 assert.deepEqual(controller.ports.chats.snapshot(),before);
 assert.equal(fixture.selectedInputs(),2);
 assert.equal(fixture.rejectedRequests(),0);
});
