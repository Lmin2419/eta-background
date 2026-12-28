// Ported from agent/browser/{BrowserScreenshot,BrowserSessionRegistry}Test.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {BrowserNavigation,BrowserPanels,captureVisiblePage,uniformBlank} from '../../entry/src/main/ets/core/eta/browser/browserPanelState';
import {BrowserDocumentState} from '../../entry/src/main/ets/core/eta/browser/browserReceipt';
import {RunControl} from '../../entry/src/main/ets/core/types';

test('onlyUniformBlackWhiteOrTransparentCapturesAreRejected',()=>{
  for(const rgb of [0,7,248,255]){
    const bytes=new Uint8Array(4*101*79).fill(rgb);
    for(let i=3;i<bytes.length;i+=4)bytes[i]=255;
    assert.equal(uniformBlank(bytes,101,79,404),true);
    bytes[bytes.length-2]^=1;assert.equal(uniformBlank(bytes,101,79,404),false);
  }
  for(const [value,blank] of [[[7,39,80,0],true],[[7,39,80,255],false],[[8,8,8,255],false],[[247,247,247,255],false]] as const)
    assert.equal(uniformBlank(Uint8Array.from(value),1,1,4),blank);
  assert.equal(uniformBlank(Uint8Array.of(0,40,80,90),1,1,4,true),true);
  assert.equal(uniformBlank(Uint8Array.of(0,0,0,0,1,2,3,4,0,0,0,0),1,2,8),true);
});
test('pendingFirstBlankCaptureRetriesOnlyTheReadWithoutChangingThePage',async()=>{
  const state=new BrowserDocumentState(),generation=state.navigationStarted();
  let reads=0;
  const value=await captureVisiblePage(async()=>++reads===1?null:'image',()=>state.generation===generation);
  assert.equal(reads,2);assert.equal(value,'image');assert.equal(state.visualReady,false);assert.equal(state.generation,generation);
});
test('pageFinishedDoesNotCertifyFirstPaintOrReplaceCurrentNavigationWithALateUrl',()=>{
  const old='https://example.test/old',current='https://example.test/new';
  const page=new BrowserNavigation(),document=new BrowserDocumentState();
  page.begin(old);page.begin(current);document.navigationStarted();
  assert.equal(page.end(old,old),false);assert.equal(page.end(old,current),false);
  assert.equal(page.end(current,current),true);assert.equal(document.domReady,false);assert.equal(document.visualReady,false);
});
test('detachedWebViewDoesNotRequireACompositorCallback',async()=>{
  await assert.rejects(captureVisiblePage(async()=>assert.fail('Should never draw'),()=>false),/关闭/);
});
test('offscreen transition invalidates a pending screenshot without touching another page',async()=>{
  const panels=new BrowserPanels<string>();let draws=0;
  panels.attach('first','a',()=>{});
  await assert.rejects(captureVisiblePage(async()=>{
    draws++;panels.attach('new','b',()=>{});return 'old';
  },()=>panels.owns('first','a')),/变化/);
  assert.equal(draws,1);assert.equal(panels.current,'new');
});
test('releasingOldWindowDoesNotDetachTheReopenedBrowser',()=>{
  const panels=new BrowserPanels<object>(),first={},current={};
  let previous=0,newer=0;
  panels.attach(first,'same-chat',()=>previous++);
  panels.attach(current,'same-chat',()=>newer++);
  panels.release(first,'same-chat');
  assert.equal(previous,1);assert.equal(newer,0);assert.equal(panels.current,current);
  assert.equal(panels.owns(first,'same-chat'),false);assert.equal(panels.owns(current,'same-chat'),true);
  panels.release(current,'same-chat');assert.equal(newer,1);assert.equal(panels.current,undefined);
});
test('lateCallbacksFromAnOldPageCannotReplaceTheNewPage',async()=>{
  const panels=new BrowserPanels<object>(),first={},next={};
  const document=new BrowserDocumentState();
  panels.attach(first,'one',()=>document.navigationStarted());
  const read=document.receipt(async()=>'old body',new RunControl());
  panels.attach(next,'two',()=>{});
  await assert.rejects(read,/DOCUMENT_CHANGED/);
  assert.equal(panels.current,next);assert.equal(panels.owns(next,'two'),true);assert.equal(panels.owns(next,'one'),false);
});
test('oldCleanupCannotStopNewUserNavigation',()=>{
  const panels=new BrowserPanels<object>(),first={},next={};
  let count=0;
  panels.attach(first,'one',()=>{});
  panels.attach(next,'two',()=>count++);
  panels.release(first,'one');panels.release(next,'one');
  assert.equal(count,0);assert.equal(panels.current,next);
});
