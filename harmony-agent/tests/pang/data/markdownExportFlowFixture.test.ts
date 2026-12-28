import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { createMarkdownExportFlowFixture, MARKDOWN_EXPORT_FIXTURE_TEXT } from '../../../entry/src/main/ets/pages/PangMarkdownExportFlowFixture';
import { prepareMarkdownExportBytes, writeVerifiedMarkdown } from '../../../entry/src/main/ets/core/eta/markdownExportWriter';

test('specifically requested source A is exported from the real controller while B remains selected; synthetic destination cancels',async()=>{
 const f=createMarkdownExportFlowFixture(),c=f.controller;
 await c.initialize();
 assert.equal(c.snapshot().ready,true);assert.equal(c.snapshot().chat.id,f.selectedOtherId());
 assert.equal(c.canExportConversation(),true);assert.equal(f.attempts(),0);
 const before=c.ports.chats.snapshot();
 // No native picker is simulated here: the test calls the same controller port
 // after a specified source choice and the synthetic destination cancels.
 assert.equal(await c.exportConversation(f.sourceId()),'cancelled');
 assert.equal(f.attempts(),1);assert.match(f.capturedName(),/Export source A-\d{8}-\d{4}\.md$/);
 assert.equal(f.capturedText(),MARKDOWN_EXPORT_FIXTURE_TEXT);
 assert.ok(!f.capturedText().includes('selected answer B'));
 assert.deepEqual(c.ports.chats.snapshot(),before);assert.equal(c.snapshot().chat.id,f.selectedOtherId());assert.equal(f.rejectedRequests(),0);
 assert.equal(await c.exportConversation('not-a-conversation'),'failed');assert.equal(f.attempts(),1);
});
test('captured controller Markdown projects exactly the expected Unicode bytes through bounded write port',async()=>{
 const f=createMarkdownExportFlowFixture();await f.controller.initialize();await f.controller.exportConversation(f.sourceId());
 const bytes=prepareMarkdownExportBytes(f.capturedText(),s=>new TextEncoder().encode(s),'fixture write failure');
 const expected=new TextEncoder().encode(MARKDOWN_EXPORT_FIXTURE_TEXT);
 let offset=0;const written=new Uint8Array(bytes.length);let flushed=false;
 await writeVerifiedMarkdown(bytes,{stat:async()=>({regular:true,size:offset}),
   write:async chunk=>{const count=Math.min(chunk.length,3);written.set(chunk.subarray(0,count),offset);offset+=count;return count;},
   flush:async()=>{flushed=true;}},'fixture write failure');
 assert.equal(flushed,true);assert.deepEqual(written,expected);
 assert.equal(new TextDecoder('utf-8',{fatal:true}).decode(written),MARKDOWN_EXPORT_FIXTURE_TEXT);
});
test('dedicated fixture is not in the production entry or generic preview and original confirmation remains',()=>{
 const root=new URL('../../../entry/src/main/',import.meta.url);
 const src=(name:string)=>readFileSync(new URL(name,root),'utf8');
 assert.doesNotMatch(src('ets/platform/FoundationHost.ets'),/PangMarkdownExportFlowFixture/);
 assert.doesNotMatch(src('ets/core/foundation/previewFixture.ts'),/PangMarkdownExportFlowFixture/);
 const wrapper=src('ets/pages/PangLocalLibraryPreview.ets');
 assert.match(wrapper,/pang-library-fixture-export-flow/);assert.match(wrapper,/AgentAppShell\(\{state:this\.exportState/);
 assert.equal((JSON.parse(src('resources/base/profile/main_pages.json')).src as string[]).includes('pages/PangLocalLibraryPreview'),false);
 const dialog=src('ets/ui/eta/components/ConversationPanePanel.ets');
 assert.match(dialog,/showAlertDialog\(\{title:\$r\('app\.string\.pang_markdown_export_title'\)/);
 assert.match(dialog,/primaryButton:\{value:\$r\('app\.string\.action_cancel'\),fontColor:\$r\('app\.color\.pang_text_primary'\),action:\(\)=>\{\}\}/);
 assert.match(dialog,/secondaryButton:\{value:\$r\('app\.string\.pang_markdown_export_choose'\),fontColor:\$r\('app\.color\.miuix_primary'\),action:\(\)=>\{/);
 assert.match(dialog,/void owner\.exportConversation\(id\)/);
 const native=src('ets/platform/EtaConversations.ets');
 assert.match(native,/new picker\.DocumentViewPicker\(this\.context\)\.save/);
 assert.match(native,/fileIo\.OpenMode\.READ_WRITE\|fileIo\.OpenMode\.NOFOLLOW/);
 const scene=JSON.parse(readFileSync(new URL('markdown-export-flow-preview.json',import.meta.url),'utf8'));
 assert.ok(scene.steps.some((x:{screenshot?:string})=>x.screenshot==='explicit-source-a-native-confirmation'));
 assert.ok(scene.steps.some((x:{screenshot?:string})=>x.screenshot==='cancelled-confirmation-no-destination'));
 assert.ok(scene.steps.some((x:{back?:boolean})=>x.back===true));
 assert.ok(!scene.steps.some((x:{tapAt?:unknown})=>x.tapAt!==undefined));
});

// The native AlertDialog is a separate child window and is not in the
// Previewer tree. This single positive button location is from the actual
// run52077030877, artifact17962842022, 1264×1848 raw screenshot
// explicit-source-a-native-confirmation.jpg (pixel ~820,1034 => 0.65,0.56).
// It only targets that own-app, explicitly named synthetic-source dialogue;
// the destination port itself still cancels and cannot open a file.
test('positive confirmation maintains the original cancellation fixture and asserts exact selected source and zero filesystem',()=>{
 const original=JSON.parse(readFileSync(new URL('markdown-export-flow-preview.json',import.meta.url),'utf8'));
 const confirmed=JSON.parse(readFileSync(new URL('markdown-export-confirmed-preview.json',import.meta.url),'utf8'));
 assert.equal(original.steps.length,24);
 assert.equal(confirmed.page,original.page);
 assert.deepEqual(confirmed.steps.slice(0,14),original.steps.slice(0,14));
 assert.deepEqual(confirmed.steps.filter((x:{tapAt?:unknown})=>x.tapAt!==undefined),[{tapAt:[0.65,0.56]}]);
 assert.equal(original.steps.some((x:{tapAt?:unknown})=>x.tapAt!==undefined),false);
 assert.deepEqual(confirmed.steps[14],{tapAt:[0.65,0.56]});
 const receipt='Test-only Markdown destination calls: 1; no filesystem; exact synthetic A text';
 assert.deepEqual(confirmed.steps[15],{waitFor:{id:'pang-markdown-export-fixture-receipt',text:receipt},timeout:10});
 assert.ok(confirmed.steps.some((x:{expect?:{id?:string;text?:string}})=>x.expect?.id==='pang-markdown-export-fixture-receipt'&&x.expect.text===receipt));
 assert.ok(confirmed.steps.some((x:{waitFor?:{text?:string}})=>x.waitFor?.text==='Synthetic 日本語 answer A'));
 assert.ok(confirmed.steps.some((x:{waitFor?:{text?:string}})=>x.waitFor?.text==='Synthetic selected answer B'));
});
