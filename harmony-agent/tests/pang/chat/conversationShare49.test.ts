// ConversationShare.kt / AgentAppRoot.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { createMarkdownExportFlowFixture } from '../../../entry/src/main/ets/pages/PangMarkdownExportFlowFixture';
import { canShareMarkdownName,expiredShareFolder } from '../../../entry/src/main/ets/core/pang/chat/conversationShare';

test('share targets the selected conversation at click time and never sends the transcript to the export destination',async()=>{
  const fixture=createMarkdownExportFlowFixture(),controller=fixture.controller;
  await controller.initialize();
  const selected=fixture.selectedOtherId();
  assert.equal(controller.canShareConversation(),false);
  assert.equal(await controller.shareConversation(selected),false);
  let attempts=0,name='',body='';
  controller.ports.shareMarkdown=async(n,b)=>{attempts++;name=n;body=b;};
  assert.equal(controller.canShareConversation(),true);
  assert.equal(await controller.shareConversation(fixture.sourceId()),false);
  assert.equal(attempts,0);
  const before=controller.ports.chats.snapshot();
  assert.equal(await controller.shareConversation(selected),true);
  assert.equal(attempts,1);assert.ok(canShareMarkdownName(name));
  assert.match(body,/selected answer B/);assert.doesNotMatch(body,/Synthetic 中文 question A/);
  assert.equal(fixture.attempts(),0);assert.equal(fixture.rejectedRequests(),0);
  assert.deepEqual(controller.ports.chats.snapshot(),before);
  controller.ports.shareMarkdown=async()=>{throw Error('hidden-path');};
  assert.equal(await controller.shareConversation(selected),false);
  assert.doesNotMatch(JSON.stringify(controller.snapshot()),/hidden-path/);
});
test('private share cache cleanup is limited to expired app-created folders and Markdown basenames',()=>{
  const now=1750000000000,tag=(n:number)=>n+'-12345678-0a0b-4321-aabc-11223344aa00';
  assert.equal(expiredShareFolder(tag(now-86400000),now),false);
  assert.equal(expiredShareFolder(tag(now-86400001),now),true);
  assert.equal(expiredShareFolder('../'+tag(now-86400001),now),false);
  assert.equal(expiredShareFolder('stale',now),false);
  assert.equal(canShareMarkdownName('随身助手-中文 title-20260101-1221.md'),true);
  for(const input of ['../x.md','x\\y.md','a.pdf','.md','x\ny.md','\0a.md']){
    assert.equal(canShareMarkdownName(input),false);
  }
});
