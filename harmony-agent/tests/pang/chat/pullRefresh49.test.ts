import test from 'node:test';
import assert from 'node:assert/strict';
import { PullRefreshGesture } from '../../../entry/src/main/ets/core/pang/chat/pullRefresh';
test('pull-to-refresh consumes only overscroll, ticks once on each crossing, and requires release above the threshold',()=>{
  const gesture=new PullRefreshGesture();
  gesture.start(10);
  assert.equal(gesture.move(400,false),false);
  assert.equal(gesture.progress,0);
  assert.equal(gesture.move(536,true),false);
  assert.equal(gesture.move(544,true),true);
  assert.equal(gesture.progress,1);
  assert.equal(gesture.move(560,true),false);
  assert.equal(gesture.move(592,true),false);
  assert.equal(gesture.progress,88/72);
  assert.equal(gesture.move(568,true),false);
  assert.equal(gesture.release(false),false);
  assert.equal(gesture.progress,0);
  gesture.start(0);assert.equal(gesture.move(180,true),true);
  assert.equal(gesture.release(true),false);
});
test('a list request suppresses repeat pulls until it finishes and is never replayed on cancel',()=>{
  const gesture=new PullRefreshGesture();
  gesture.start(0);gesture.move(155,true);assert.equal(gesture.release(false),true);
  gesture.start(0);gesture.move(300,true);assert.equal(gesture.release(false),false);
  gesture.finished();
  gesture.start(0);gesture.move(150,true);gesture.move(130,true);
  assert.equal(gesture.move(220,true),true);assert.equal(gesture.release(false),true);
});
