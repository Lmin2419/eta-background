// Ported from AgentMemoryScreen.kt and EtaButtonPair.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { memoryDocumentHeight53,pairIntrinsic53 } from '../../entry/src/main/ets/core/eta/commonLayout53';

test('the memory card scrolls with its page in a short window and fills only the remaining height when tall',()=>{
  assert.equal(memoryDocumentHeight53(0,false,1),undefined);
  assert.equal(memoryDocumentHeight53(500,false,0.8),undefined);
  assert.equal(memoryDocumentHeight53(499,false,0.8),499);
  assert.equal(memoryDocumentHeight53(180,false,2),360);
  assert.equal(memoryDocumentHeight53(820,false,2),820);
  assert.equal(memoryDocumentHeight53(1000,false,2),undefined);
  assert.equal(memoryDocumentHeight53(259,true,1),259);
  assert.equal(memoryDocumentHeight53(260,true,1),undefined);
  assert.equal(memoryDocumentHeight53(519,true,2),519);
  assert.equal(memoryDocumentHeight53(520,true,2),undefined);
  assert.equal(memoryDocumentHeight53(132,true,2),360);
});

test('translated button labels including their padding must both fit into equal halves',()=>{
  // ArkUI Flex wraps equal-width items that would overflow, and distributes remaining
  // width equally with flexGrow=1, including a single item that occupies its whole line.
  const pairWidth53=(width:number,first:number,second:number)=>
    pairIntrinsic53(first,second)*2+8>width?width:(width-8)/2;
  assert.equal(pairWidth53(328,160,160),160);
  assert.equal(pairWidth53(328,160.1,60),328);
  assert.equal(pairWidth53(328,60,160.1),328);
  assert.equal(pairWidth53(328,165,165),328);
  assert.equal(pairWidth53(808,180,302),400);
  assert.equal(pairWidth53(0,100,50),0);
});
