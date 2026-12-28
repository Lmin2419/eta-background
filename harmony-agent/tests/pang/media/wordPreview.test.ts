import test from 'node:test';
import assert from 'node:assert/strict';
import { attachmentPreviewShelf } from '../../../entry/src/main/ets/core/pang/media/attachmentPreviewShelf';
import { attachmentLabel } from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';

test('document picker reads real OOXML in two windows, rejects truncated data and retains the good attachment', async () => {
  const shelf=attachmentPreviewShelf();
  const owner='document-owner';
  const next=async () => (await shelf.select(owner,'file'))[0];
  for (const label of ['demo.txt','data.csv']) {
    const item=await next();
    assert.equal(attachmentLabel(item),label);
    await shelf.remove(owner,item);
  }
  const good=await next();
  const bad=await next();
  assert.equal(attachmentLabel(good),'pages.docx');
  assert.equal(attachmentLabel(bad),'bad.docx');
  const read=(key:string, page:number) => shelf.read(owner,key,0,4096,0,{page});
  const first=await read(good,1);
  assert.deepEqual([first.page,first.through,first.count,first.unit],[1,20,21,'Paragraph']);
  assert.match(first.text,/¶1 Line 01/);
  assert.match(first.text,/¶20 Line 20/);
  assert.doesNotMatch(first.text,/Line 21/);
  const last=await read(good,21);
  assert.deepEqual([last.page,last.through,last.count],[21,21,21]);
  assert.equal(last.text.trim(),'¶21 Line 21');
  await assert.rejects(read(bad,1));
  assert.deepEqual(await read(good,1),first);
  await shelf.remove(owner,good);
  await assert.rejects(read(good,1));
});
