import test from 'node:test';
import assert from 'node:assert/strict';
import { SelectionViewport } from '../../../entry/src/main/ets/core/pang/chat/selectionViewport';

function selected():SelectionViewport {
  const view=new SelectionViewport();
  assert.equal(view.measure(411,651),0);
  assert.equal(view.update(true,1,false),651);
  assert.equal(view.measure(411,704),651);
  assert.equal(view.update(true,1,false),651);
  return view;
}
test('selection holds the measured chat height until cancel, then accepts a new composer size',()=>{
  const view=selected();
  assert.equal(view.update(false,2,false),0);
  assert.equal(view.measure(411,622),0);
  assert.equal(view.update(true,3,false),622);
});
test('rotation, resizing, keyboard or a new message page release the held height',()=>{
  assert.equal(selected().measure(896,240),0);
  assert.equal(selected().measure(411,640),0);
  const view=selected();
  assert.equal(view.update(true,2,false),0);
  assert.equal(view.update(true,2,false),0);
  assert.equal(selected().update(true,1,true),0);
  const typing=new SelectionViewport();
  typing.measure(411,380);
  assert.equal(typing.update(true,1,true),0);
  assert.equal(typing.update(true,1,false),0);
  assert.equal(typing.measure(411,704),0);
});
