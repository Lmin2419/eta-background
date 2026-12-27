import test from 'node:test';
import assert from 'node:assert/strict';
import { localQuickPickerHeight } from '../../../entry/src/main/ets/core/pang/model/localPickerViewport';

test('no-preset sizing keeps the old model-only estimate and exact composer-space cap',()=>{
  for(const base of [0,20,40,124,230,1000])for(const available of [-20,0,40,124,433,1000]){
    assert.equal(localQuickPickerHeight(base,available,0,14,12),Math.max(40,Math.min(available,base)));
  }
});
test('visible preset rows reserve two title lines, the summary, padding and divider without growing beyond composer space',()=>{
  // Before: actual B6 popup 248x124vp. A single preset row was 55.5vp,
  // divider extra; the last visible model text and row were clipped.
  assert.equal(localQuickPickerHeight(124,433,1,14,12),200);
  assert.equal(localQuickPickerHeight(124,433,2,14,12),274);
  assert.equal(localQuickPickerHeight(124,433,128,14,12),433);
  assert.equal(localQuickPickerHeight(124,148,1,14,12),148);
  assert.equal(localQuickPickerHeight(124,20,1,14,12),40);
  const normal=localQuickPickerHeight(124,600,1,14,12);
  assert.ok(localQuickPickerHeight(124,600,1,28,24)>normal,'200% fonts reserve more space');
  assert.equal(localQuickPickerHeight(124,180,1,28,24),180);
});
test('invalid dimensions/count cannot produce an unbounded popup',()=>{
  assert.equal(localQuickPickerHeight(NaN,Infinity,1,NaN,Infinity),40);
  assert.equal(localQuickPickerHeight(124,300,-1,14,12),124);
  assert.equal(localQuickPickerHeight(124,300,NaN,14,12),124);
});
