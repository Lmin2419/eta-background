import test from 'node:test';
import assert from 'node:assert/strict';
import {RevealLatch} from '../../../entry/src/main/ets/core/eta/markdown/revealLatch';

test('回复放完以后重新排版不改回去；正文变了或又开始生成才重新算',()=>{
  const latch=new RevealLatch();
  assert.equal(latch.next(false,true,'你'),false);assert.equal(latch.next(false,false,'你好'),false);
  assert.equal(latch.next(true,false,'你好'),true);assert.equal(latch.next(false,false,'你好'),true);assert.equal(latch.next(true,false,'你好'),true);
  assert.equal(latch.next(false,false,'你好呀'),false);assert.equal(latch.next(false,false,'你好'),false);
  assert.equal(latch.next(true,false,'你好'),true);assert.equal(latch.next(false,true,'你好'),false);assert.equal(latch.next(false,false,'你好'),false);
});
