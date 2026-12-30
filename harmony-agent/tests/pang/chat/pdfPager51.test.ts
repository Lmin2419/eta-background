// PageReader.kt, DocumentPreview.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { pdfGalleryShelf } from '../../../entry/src/main/ets/core/pang/chat/pdfGalleryFixture';
import { AttachmentUnavailableError,type AttachmentPage } from '../../../entry/src/main/ets/core/pang/media/chatAttachments';
import { attachmentExt,isChatImage } from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';

test('real home leaves a cancelled choice empty, then reopens the PDF draft, distinct pages and bounds',async()=>{
  const sample=previewController();await sample.initialize();
  const {profiles,uuid}=sample.ports;
  let history='',draft='';
  const store={async read(){return history;},async write(value:string){history=value;}};
  const shelf=pdfGalleryShelf();
  const open=async()=>{
    const chats=new ConversationRepository(store,uuid);
    const drafts=new DraftRepository({async read(){return draft;},async write(value:string){draft=value;}});
    const c=new FoundationController({chats,profiles,uuid,attachments:shelf,drafts,
      load:async()=>{await chats.load();await drafts.load();},
      transport:()=>{throw Error('Rendering a file cannot send a request');}});
    await c.initialize();return c;
  };
  let c=await open();
  await c.pickAttachment('image');
  assert.deepEqual(c.snapshot().chat.attachments,[]);
  await c.pickAttachment('file');await c.flush();
  const key=c.snapshot().chat.attachments![0];
  assert.match(key,/~two-pages\.pdf$/);
  const first=await c.previewAttachment(key,0,{page:1}),second=await c.previewAttachment(key,0,{page:2});
  for(const [i,item] of [first,second].entries()){
    assert.equal(item.page,i+1);assert.equal(item.count,2);
    assert.match(item.image!,/^data:image\/jpeg;base64,\/9j/);
    const bytes=Buffer.from(item.image!.split(',')[1],'base64');
    assert.equal(bytes.readUInt16BE(0),0xffd8);assert.equal(bytes.readUInt16BE(bytes.length-2),0xffd9);
  }
  assert.notEqual(first.image,second.image);
  assert.match(first.text,/First page - BLUE/);assert.match(second.text,/Second page - GREEN/);
  await assert.rejects(c.previewAttachment(key,0,{page:3}));
  assert.doesNotMatch(draft+history,/base64|BLUE|GREEN/);
  c=await open();
  assert.deepEqual(c.snapshot().chat.attachments,[key]);
  assert.deepEqual(await c.previewAttachment(key),first);
  assert.deepEqual(await c.previewAttachment(key,0,{page:2}),second);
  await c.removeAttachment(key);await c.flush();
  await assert.rejects(c.previewAttachment(key));
  assert.deepEqual((await open()).snapshot().chat.attachments,[]);
});
test('a corrupt document and an unavailable second page do not poison the following read',async()=>{
  const c=previewController();await c.initialize();c.ports.attachments=pdfGalleryShelf();
  const pick=async()=>{await c.pickAttachment('file');return c.snapshot().chat.attachments!.at(-1)!;};
  const first=await pick(),corrupt=await pick(),recovered=await pick();
  await assert.rejects(c.previewAttachment(corrupt),/Incomplete PDF/);
  await assert.rejects(c.previewAttachment(recovered,0,{page:2}),AttachmentUnavailableError);
  assert.deepEqual(await c.previewAttachment(recovered),await c.previewAttachment(first));
  assert.deepEqual(await c.previewAttachment(recovered,0,{page:2}),await c.previewAttachment(first,0,{page:2}));
  await assert.rejects(c.ports.attachments.read('other',recovered,0,100,-1),AttachmentUnavailableError);
});
test('closing the real page controls invalidates a delayed PDF render before another file opens',async()=>{
  const source=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/media/ChatAttachmentStrip.ets',import.meta.url),'utf8');
  const logic=source.slice(source.indexOf('  private close()'),source.indexOf('  private readingPages()'));
  const js=transpileModule('class Pager{generation=0;offsets=[];page={text:""};'+logic+'}',{
    compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.None}}).outputText;
  const mount=Function('isChatImage','attachmentExt',js+';return new Pager()');
  let finish!:(page:AttachmentPage)=>void;
  const late=new Promise<AttachmentPage>(resolve=>{finish=resolve;});
  const shelf=pdfGalleryShelf(),[one]=await shelf.select('chat','file');
  await shelf.select('chat','file');
  const [two]=await shelf.select('chat','file');
  const pager=mount(isChatImage,attachmentExt);
  pager.controller={previewAttachment:(key:string)=>key===one?late:shelf.read('chat',key,0,6000,-1,{page:1})};
  const old=pager.readPage(one,[{page:2,offset:0}]);pager.close();
  await pager.readPage(two,[{page:1,offset:0}]);
  finish(await shelf.read('chat',one,0,6000,-1,{page:2}));await old;
  assert.equal(pager.selected,two);assert.equal(pager.page.page,1);assert.match(pager.page.text,/BLUE/);
  assert.deepEqual(pager.offsets,[{page:1,offset:0}]);assert.equal(pager.loading,false);
});
