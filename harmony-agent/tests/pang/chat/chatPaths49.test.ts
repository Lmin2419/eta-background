// Ported from AgentChatFileAttachments.kt and AgentFileReferenceGateway.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { attachmentPath,folderManifest,folderReference,isFolderReference,pickedAttachmentPath } from '../../../entry/src/main/ets/core/pang/media/chatPaths';
import { attachmentKey,validAttachment } from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';
import { stageAttachmentSelection,AttachmentPickError } from '../../../entry/src/main/ets/core/pang/media/attachmentBatch';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { prepareAttachments } from '../../../entry/src/main/ets/core/pang/media/chatAttachments';

const id='11111111-0000-0000-0000-000000000001';
test('typed paths are hints only except ordinary workspace files; reselecting another path never grants it',()=>{
  for(const value of ['relative','/','//private','/workspace/a/b.txt','/workspace/.secret','/workspace/MEMORY.md',
    '/workspace/MEMORY-role-one.md','/workspace/../a','/projects/a\\b.txt','/projects/\0/notes']){
    assert.equal(attachmentPath(value),null);
  }
  assert.equal(attachmentPath(' /workspace/notes.md ')?.workspace,'notes.md');
  assert.equal(attachmentPath('/workspace')?.workspace,'');
  assert.deepEqual(attachmentPath('/Docs/test project/test.pdf'),{
    path:'/Docs/test project/test.pdf',pickerDirectory:'file://docs/Docs/test%20project'});
  assert.equal(pickedAttachmentPath('file://docs/Docs/a%20b.md','/Docs/a b.md'),'file://docs/Docs/a%20b.md');
  for(const uri of ['https://test.invalid/Docs/a.md','file://docs/Docs/other.md','file://docs/Docs/%2e%2e/a.md']){
    assert.throws(()=>pickedAttachmentPath(uri,'/Docs/a.md'));
  }
});
test('directory snapshots retain a safe name, never masquerade an imported file as a folder, and list just this level',()=>{
  const key=folderReference(id,'project'.repeat(19));assert.ok(validAttachment(key));assert.ok(isFolderReference(key));
  assert.equal(isFolderReference(attachmentKey(id,'forged.folder49')),false);
  const listing=folderManifest('Demo',[{name:'notes.txt',bytes:25,directory:false},{name:'dir',bytes:120,directory:true},
    {name:'../elsewhere',bytes:100,directory:false}]);
  assert.deepEqual(JSON.parse(listing),{directory:'Demo',entries:[{name:'dir/'},{name:'notes.txt',bytes:25}]});
});
test('folder, scoped file and document reader use the same persisted alias, delete removes the actual private copy',async()=>{
  const owner=previewController();await owner.initialize();
  const chat=owner.snapshot().chat.id,shelf=owner.ports.attachments!;
  assert.equal(await owner.pickAttachment('folder'),true);
  assert.equal(await owner.pickAttachment('path','/workspace/notes.md'),true);
  const attachments=owner.snapshot().chat.attachments!;
  assert.equal(attachments.length,2);
  const [folder,file]=attachments;
  assert.equal(isFolderReference(folder),true);assert.equal(await owner.attachmentBytes(file),26);
  assert.match((await owner.previewAttachment(folder)).text,/notes.md/);
  await owner.flush();await owner.ports.drafts.load();
  assert.deepEqual(owner.snapshot().chat.attachments,attachments);
  const prepared=await prepareAttachments(shelf,chat,attachments,false,false);
  assert.match(JSON.stringify(prepared.parts),/notes.md/);assert.doesNotMatch(JSON.stringify(prepared.parts),/file:\/\/|\/workspace\//);
  await owner.removeAttachment(folder);
  assert.deepEqual(owner.snapshot().chat.attachments,[file]);
  await assert.rejects(shelf.read(chat,folder,0,10,0));assert.equal(await owner.attachmentBytes(folder),-1);
});
test('distinguishes camera launch and storage errors while still clearing the staging target',async()=>{
  for(const message of ['camera unavailable','photo preparation failed']){
    let removed=false;
    await assert.rejects(stageAttachmentSelection(async()=>{throw new AttachmentPickError(message);},async()=>{},
      async()=>{removed=true;}),{message});
    assert.equal(removed,true);
  }
});
