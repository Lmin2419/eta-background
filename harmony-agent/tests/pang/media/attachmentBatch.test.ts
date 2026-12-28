import test from 'node:test';
import assert from 'node:assert/strict';
import { AttachmentCleanupError, discardAttachmentBatch, stageAttachmentSelection } from '../../../entry/src/main/ets/core/pang/media/attachmentBatch';

test('failed rollback still tries every later private copy and does not leak OS paths',async()=>{
  const tried:string[]=[];
  await assert.rejects(discardAttachmentBatch(['a','b','c'],async key=>{
    tried.push(key);
    if(key==='a')throw Error('file://private');
  }),error=>{
    assert.ok(error instanceof AttachmentCleanupError);
    assert.doesNotMatch(error.message,/file:/);
    return true;
  });
  assert.deepEqual(tried,['a','b','c']);
});

test('a camera cleanup failure rolls back all newly copied files before the draft sees them',async()=>{
  const events:string[]=[];
  await assert.rejects(stageAttachmentSelection(async()=>['new-a','new-b'],async key=>{events.push(key);},async()=>{
    events.push('camera');throw Error('camera-cache-path');
  }),AttachmentCleanupError);
  assert.deepEqual(events,['camera','new-a','new-b']);
});

test('picker cancellation stays a cancellation and read errors remain private',async()=>{
  let released=0;
  const release=async()=>{released++;};
  const unexpected=async()=>{throw new Error('already committed');};
  assert.deepEqual(await stageAttachmentSelection(async()=>[],unexpected,release),[]);
  assert.deepEqual(await stageAttachmentSelection(async()=>['photo'],unexpected,release),['photo']);
  await assert.rejects(stageAttachmentSelection(async()=>{throw Error('file://private');},unexpected,release),
    error=>error instanceof Error&&!error.message.includes('file:')&&error.message.includes('附件读取失败'));
  assert.equal(released,3);
});
