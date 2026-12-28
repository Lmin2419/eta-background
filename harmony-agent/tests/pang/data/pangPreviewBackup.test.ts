// In-memory port shared by the backup screen and its text-only import screen.
import test from 'node:test';
import assert from 'node:assert/strict';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';

test('home text import reads the selected PANG file: malformed first, then this export, without any write',async()=>{
  const controller=previewController();
  await controller.initialize();
  const port=controller.ports.backup!,chats=controller.ports.chats;
  const read=port.previewTextDocument!;
  const id=chats.selectedId;
  const run=await chats.begin(id,'import source','demo','preview','chat');
  await chats.finish(id,run.turnId,'completed','保存的回复');
  const before=chats.snapshot();
  await assert.rejects(read(),/INVALID_BACKUP/);
  assert.deepEqual(chats.snapshot(),before);
  assert.equal(await port.save(chats.snapshot(),controller.ports.profiles.document,'',controller.ports.subagents!.snapshot()),true);
  const [selected]=await read();
  assert.deepEqual(selected.counts,{conversations:1,messages:2,omitted:0});
  assert.deepEqual(selected.conversations[0].messages.map(m=>m.text),['import source','保存的回复']);
  assert.deepEqual(chats.snapshot(),before);
});
