// Android BrowserSessionRegistryTest and BrowserAddressBar @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import {BrowserNavigation} from '../../../entry/src/main/ets/core/eta/browser/browserPanelState';

const first='https://first.test/';
const next='https://next.test/';

test('progressCallbacksCannotFinishOrRestartMainPageLoading',()=>{
  const page=new BrowserNavigation();
  page.begin(first);
  for(const progress of [10,100,40]){
    page.progressChanged(progress);
    assert.equal(page.loading,true);
    assert.equal(page.progress,progress);
  }
  assert.equal(page.end(first,first),true);
  for(const progress of [80,100,20]){
    page.progressChanged(progress);
    assert.equal(page.loading,false);
  }
  page.begin(next);
  assert.equal(page.loading,true);
  assert.equal(page.progress,0);
  assert.equal(page.end(first,first),false);
  assert.equal(page.loading,true);
});

test('user stop ignores synchronous page-end and late failure, and permits an explicit same-address reload',()=>{
  const page=new BrowserNavigation();
  let stops=0;
  page.begin(first);
  page.progressChanged(47);
  page.stopFromUser(()=>{
    stops++;
    assert.equal(page.end(first,first),false);
    assert.equal(page.loading,false);
  });
  page.stopFromUser(()=>assert.fail('already stopped'));
  page.progressChanged(100);
  assert.equal(page.loading,false);
  assert.equal(page.fail(first,true),false);
  assert.equal(page.end(first,first),false);
  assert.equal(stops,1);
  page.begin(first);
  assert.equal(page.loading,true);
  assert.equal(page.progress,0);
  assert.equal(page.end(first,first),true);
  assert.equal(page.loading,false);
});

test('failed native stop can be retried and cannot replace the next navigation',()=>{
  const page=new BrowserNavigation();
  page.begin(first);
  page.progressChanged(75);
  assert.throws(()=>page.stopFromUser(()=>{throw Error('private page content');}),/^Error: BROWSER_STOP_FAILED$/);
  assert.equal(page.loading,true);
  assert.equal(page.progress,75);
  assert.throws(()=>page.stopFromUser(()=>{
    page.begin(next);
    throw Error('previous page');
  }),/^Error: BROWSER_STOP_FAILED$/);
  assert.equal(page.loading,true);
  assert.equal(page.progress,0);
  assert.equal(page.end(first,first),false);
  assert.equal(page.end(next,next),true);
  assert.equal(page.loading,false);
});

test('failed page loads ignore stale progress and a stopped page never invokes native stop again',()=>{
  const page=new BrowserNavigation();
  page.begin(first);
  assert.equal(page.fail(first,true),true);
  page.progressChanged(60);
  assert.equal(page.loading,false);
  page.stopFromUser(()=>assert.fail('failed page'));
  page.begin(next);
  page.progressChanged(18);
  page.progressChanged(NaN);
  assert.equal(page.progress,18);
  assert.equal(page.fail(first,true),false);
  assert.equal(page.loading,true);
  page.stopFromUser(()=>{});
  assert.equal(page.end(next,next),false);
});
