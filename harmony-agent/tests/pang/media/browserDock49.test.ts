import test from 'node:test';
import assert from 'node:assert/strict';
import { BrowserDockTimeline, DockState, resolveBrowserDockMode, stageCanvasHeight } from '../../../entry/src/main/ets/core/eta/browser/chatBrowserDock';

const base:DockState={available:true,userControlling:false,needsAttention:false,agentActive:false,streaming:false,
  usedInTurn:false,settled:false,yielded:false,keyboard:false,deckConflict:false,companion:false,preference:'auto'};
test('unavailable and wide companion suppress the inline stage, urgent attention overrides ordinary visibility',()=>{
  assert.equal(resolveBrowserDockMode(base),'hidden');
  assert.equal(resolveBrowserDockMode({...base,needsAttention:true,available:false}),'hidden');
  assert.equal(resolveBrowserDockMode({...base,needsAttention:true,companion:true}),'hidden');
  assert.equal(resolveBrowserDockMode({...base,needsAttention:true,preference:'dismissed'}),'expanded');
  assert.equal(resolveBrowserDockMode({...base,needsAttention:true,keyboard:true}),'capsule');
  assert.equal(resolveBrowserDockMode({...base,needsAttention:true,deckConflict:true}),'capsule');
});
test('manual preferences and a real browser operation control whether to stay expanded while the model is thinking',()=>{
  assert.equal(resolveBrowserDockMode({...base,streaming:true}),'hidden');
  assert.equal(resolveBrowserDockMode({...base,userControlling:true}),'expanded');
  assert.equal(resolveBrowserDockMode({...base,preference:'expanded'}),'expanded');
  assert.equal(resolveBrowserDockMode({...base,preference:'expanded',keyboard:true}),'capsule');
  assert.equal(resolveBrowserDockMode({...base,streaming:true,usedInTurn:true}),'expanded');
  assert.equal(resolveBrowserDockMode({...base,streaming:true,usedInTurn:true,yielded:true}),'capsule');
  assert.equal(resolveBrowserDockMode({...base,streaming:true,yielded:true,agentActive:true}),'expanded');
  assert.equal(resolveBrowserDockMode({...base,agentActive:true,preference:'dismissed'}),'capsule');
});
test('final text yields after 1200ms, settle for 900ms, pause after 280ms and free the page after 90 seconds',()=>{
  const timeline=new BrowserDockTimeline(),mode=(time:number)=>timeline.mode(time,false,false,false,false);
  timeline.update(true,false,1000);timeline.onAgent();
  assert.equal(mode(3000),'expanded');
  timeline.update(true,true,5000);timeline.update(true,true,5900);
  assert.equal(mode(6199),'expanded');assert.equal(mode(6200),'capsule');
  timeline.update(false,false,9000);
  assert.equal(mode(9899),'capsule');assert.equal(mode(9900),'hidden');
  assert.equal(timeline.shouldPause(10179),false);assert.equal(timeline.shouldPause(10180),true);
  assert.equal(timeline.shouldRelease(100179),false);assert.equal(timeline.shouldRelease(100180),true);
  timeline.choose('expanded');assert.equal(mode(100181),'expanded');
  assert.equal(timeline.shouldPause(100181),false);assert.equal(timeline.shouldRelease(100181),false);
});
test('new tool activity cancels yield and a subsequent turn cancels idle release',()=>{
  const timeline=new BrowserDockTimeline();
  timeline.update(true,false,1);timeline.onAgent();timeline.update(true,true,100);
  assert.equal(timeline.mode(1300,false,false,false,false),'capsule');
  timeline.onAgent();assert.equal(timeline.mode(1301,false,false,false,false),'expanded');
  timeline.update(false,false,2000);timeline.update(true,false,4500);timeline.onAgent();
  assert.equal(timeline.shouldRelease(100000),false);
  timeline.choose('collapsed');assert.equal(timeline.mode(5000,false,false,false,false),'capsule');
  timeline.choose('expanded');assert.equal(timeline.mode(5000,false,false,false,false),'expanded');
});
test('Android short windows cap the canvas and desktop mode preserves its aspect in the supported range',()=>{
  assert.equal(stageCanvasHeight(false,360,880),176);
  assert.equal(stageCanvasHeight(false,360,540),135);
  assert.equal(stageCanvasHeight(false,360,260),88);
  assert.equal(stageCanvasHeight(true,320,940),200);
  assert.equal(stageCanvasHeight(true,411,940),224);
  assert.equal(stageCanvasHeight(true,218,940),168);
});
test('a manually opened capsule stays reachable, collapse during an active browser turn no longer pins the page afterwards',()=>{
  const timeline=new BrowserDockTimeline();
  timeline.choose('collapsed');
  assert.equal(timeline.mode(1,false,false,false,false),'capsule');
  timeline.update(true,false,2);timeline.onAgent();timeline.choose('collapsed');
  assert.equal(timeline.mode(3,false,false,false,false),'capsule');
  timeline.update(false,false,4);
  assert.equal(timeline.mode(5,false,false,false,false),'hidden');
  assert.equal(timeline.shouldPause(284),true);
});

test('after a browser reply the menu can reopen the auto-hidden page without losing it',()=>{
  const timeline=new BrowserDockTimeline();
  timeline.update(true,false,0);timeline.onAgent();
  timeline.update(true,true,100);
  timeline.update(false,false,1800);
  assert.equal(timeline.mode(2100,false,false,false,false),'capsule');
  assert.equal(timeline.mode(2700,false,false,false,false),'hidden');
  assert.equal(timeline.shouldPause(2980),true);
  timeline.choose('expanded');
  assert.equal(timeline.mode(3100,false,false,false,false),'expanded');
  assert.equal(timeline.shouldPause(3100),false);
  assert.equal(timeline.shouldRelease(100000),false);
});
