import test from 'node:test';
import assert from 'node:assert/strict';
import { attachmentAlias,attachmentKey } from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';
import { documentLink,parseDocumentCitation,resolveDocumentCitation,DOCUMENT_ORIGIN } from '../../../entry/src/main/ets/core/pang/media/documentCitation';
import { prepareAttachments,type AttachmentShelf } from '../../../entry/src/main/ets/core/pang/media/chatAttachments';
import type { Conversation,ChatTurn } from '../../../entry/src/main/ets/core/conversations';
import { safeMarkdownWebUrl } from '../../../entry/src/main/ets/core/pang/chat/markdownWebLink';
import { renderSpans } from '../../../entry/src/main/ets/core/eta/markdown/markdownRendering';
import { inlineText } from '../../../entry/src/main/ets/core/eta/markdown/markdownInline';
import { RunControl } from '../../../entry/src/main/ets/core/types';

const sheet=attachmentKey('00000000-0000-0000-0000-000000000001','April.xlsx');
const url=documentLink(sheet,{sheet:'成本 + 税费(含税)',range:'B2:D8'});
const reply='[查看表格]('+url+')';
function turn(id:string,attachments:string[]=[]):ChatTurn{
  return {id,request:'read',reply,attachments,status:'completed',mode:'chat',startedAt:0,modelLabel:'test',steps:[],notice:''};
}
function chat(...turns:ChatTurn[]):Conversation{return {id:'c1',title:'fixture',mode:'chat',profileId:'p',updatedAt:0,createdAt:0,turns};}
test('generated citations survive actual Markdown parsing, with literal sheet names and encoded cell addresses',()=>{
  assert.equal(safeMarkdownWebUrl(url),null);
  const span=renderSpans(inlineText(reply)).find(s=>s.text==='查看表格')!;
  assert.equal(span.url,url);
  assert.equal(parseDocumentCitation(span.url)?.query.sheet,'成本 + 税费(含税)');
  assert.equal(parseDocumentCitation(span.url)?.query.range,'B2:D8');
  assert.equal(parseDocumentCitation(documentLink(sheet,{page:7}))?.query.page,7);
  assert.ok(!url.includes('April'));
});
test('rejects other schemes, fragments, path segments, unknown or repeated keys, invalid bounds and controls',()=>{
  const base=DOCUMENT_ORIGIN+attachmentAlias(sheet);
  for(const bad of ['?sheet=x&sheet=y','?token=x','?page=0','?page=50000001','?page=1#x','?range=B4:A1',
    '?sheet=%0A','?sheet=%ff','/child','?sheet='+'x'.repeat(129),'?range=A0','?page=1&range=BAD']){
    assert.equal(parseDocumentCitation(base+bad),null,bad);
    assert.equal(safeMarkdownWebUrl(base+bad),null);
  }
  for(const bad of ['file:///tmp/x',DOCUMENT_ORIGIN+'../a.txt',base.replace('https','http'),base+'~label']){
    assert.equal(parseDocumentCitation(bad),null,bad);
  }
});
test('resolve only the same persisted answer and its prior granted documents, never a future attachment or draft',()=>{
  const c=chat(turn('a',[sheet]),turn('b'));
  const reopen:Conversation=JSON.parse(JSON.stringify(c));
  assert.equal(resolveDocumentCitation(reopen,'b-assistant',reply,url)?.key,sheet);
  assert.equal(resolveDocumentCitation(chat(turn('b'),turn('c',[sheet])),'b-assistant',reply,url),null);
  assert.equal(resolveDocumentCitation(chat(turn('b')),'b-assistant',reply,url),null);
  assert.equal(resolveDocumentCitation(c,'b-assistant','old',url),null);
  assert.equal(resolveDocumentCitation(c,'b-user',reply,url),null);
  assert.equal(resolveDocumentCitation(c,'b-assistant',reply,url+'x'),null);
  c.turns[1].status='running';assert.equal(resolveDocumentCitation(c,'b-assistant',reply,url),null);
});
test('model gets a link in the initial read and another for the exact subsequent read_file range',async()=>{
  const shelf:AttachmentShelf={select:async()=>[],thumbnail:()=>'',remove:async()=>{},
    read:async()=>({text:'data',page:1,sheet:'Sheet1'})};
  const info=await prepareAttachments(shelf,'c1',[sheet],false,false);
  assert.ok(JSON.stringify(info.parts).includes(DOCUMENT_ORIGIN+attachmentAlias(sheet)+'?page=1'));
  const result=await info.tools!.device.execute('read_file',{path:'/attachments/'+attachmentAlias(sheet),range:'A1:B2'},new RunControl());
  assert.ok(JSON.stringify(result.data).includes(documentLink(sheet,{range:'A1:B2'})));
});

import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
test('real preview picker and submit produce an inline document link and open its exact durable snapshot',async()=>{
  const c=previewController();await c.initialize();
  assert.equal(await c.pickAttachment('file'),true);
  c.draft('cite-fixture-45');await c.send();await c.runtime.idle();
  const owner=c.ports.chats.get(c.ports.chats.selectedId)!;
  const row=owner.turns[0],span=renderSpans(inlineText(row.reply)).find(s=>s.text==='文档出处')!;
  assert.ok(span,row.reply);
  const target=resolveDocumentCitation(owner,row.id+'-assistant',row.reply,span.url);
  assert.ok(target);
  assert.equal((await c.previewAttachment(target.key,0,target.query)).text,'Synthetic attachment text.');
  await c.flush();
});
