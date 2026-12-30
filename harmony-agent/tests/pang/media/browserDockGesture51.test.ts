// ChatBrowserDockStage.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {dockDrag,dockRelease,BrowserDockTimeline} from '../../../entry/src/main/ets/core/eta/browser/chatBrowserDock';

test('dock follows the finger with resistance, stops at the limits and ignores bad offsets',()=>{
  assert.equal(dockDrag(50),26);
  assert.equal(dockDrag(-500),-36);
  assert.equal(dockDrag(500),68);
  for(const n of [NaN,Infinity,-Infinity])assert.equal(dockDrag(n),0);
});
test('short, interrupted and stale drags leave the current surface alone',()=>{
  for(const mode of ['expanded','capsule'] as const){
    for(const delta of [-40,0,60])assert.equal(dockRelease(mode,delta,false),'none');
    for(const delta of [-110,110])assert.equal(dockRelease(mode,delta,true),'none');
  }
  assert.equal(dockRelease('hidden',200,false),'none');
});
test('all four releases execute the Android action for the starting mode',()=>{
  assert.equal(dockRelease('expanded',70,false),'collapse');
  assert.equal(dockRelease('expanded',-70,false),'full');
  assert.equal(dockRelease('capsule',-41,false),'expand');
  assert.equal(dockRelease('capsule',70,false),'dismiss');
});
test('a dismissed dock yields to a page confirmation and can be explicitly reopened',()=>{
  const dock=new BrowserDockTimeline();
  dock.choose('dismissed');
  assert.equal(dock.mode(0,false,false,false,false),'hidden');
  assert.equal(dock.mode(0,false,true,false,false),'expanded');
  dock.choose('expanded');
  assert.equal(dock.mode(0,false,false,false,false),'expanded');
});
