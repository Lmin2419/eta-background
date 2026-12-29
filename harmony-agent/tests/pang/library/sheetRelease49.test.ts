import test from 'node:test';
import assert from 'node:assert/strict';
import { sheetRelease } from '../../../entry/src/main/ets/core/pang/chat/sheetRelease';
test('a deliberate upward drag expands the panel, small handle movements leave it unchanged',()=>{
  assert.equal(sheetRelease(false,true,-49,320,0),'expand');
  assert.equal(sheetRelease(false,true,-48,320,-600),'stay');
  assert.equal(sheetRelease(false,true,-18,320,-601),'expand');
  assert.equal(sheetRelease(false,true,0,320,605),'stay');
});
test('slow downward drags collapse tall panels, quick flings dismiss only when allowed',()=>{
  assert.equal(sheetRelease(true,true,49,640,100),'collapse');
  assert.equal(sheetRelease(true,true,48,640,100),'stay');
  assert.equal(sheetRelease(true,true,64,640,601),'dismiss');
  assert.equal(sheetRelease(true,false,64,640,601),'collapse');
  assert.equal(sheetRelease(false,false,500,320,601),'stay');
});
test('dragging past midpoint dismisses unless the user reverses direction',()=>{
  assert.equal(sheetRelease(false,true,161,320,0),'dismiss');
  assert.equal(sheetRelease(false,true,160,320,600),'stay');
  assert.equal(sheetRelease(false,true,190,320,-600),'stay');
});
