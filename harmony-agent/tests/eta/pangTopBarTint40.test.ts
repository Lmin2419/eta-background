// PANG 40 visual polish: fixed page hue, unchanged legacy backdrop opacity.
import test from 'node:test';
import assert from 'node:assert/strict';
import { pangTopBarTint } from '../../entry/src/main/ets/core/eta/pangTopBarTint';
test('dark and light source canvas keep their hue and use original blur opacity',()=>{
  assert.equal(pangTopBarTint(0xff1f1e1d,false),'#CC1f1e1d');
  assert.equal(pangTopBarTint(0xff161615,true),'#4D161615');
  assert.equal(pangTopBarTint(0xfff3f2ef|0,false),'#CCf3f2ef');
  assert.equal(pangTopBarTint(0xffffffff,true),'#4Dffffff');
});
