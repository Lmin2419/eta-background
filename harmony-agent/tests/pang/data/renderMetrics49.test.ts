import test from 'node:test';
import assert from 'node:assert/strict';
import {FrameWindow,RenderSources} from '../../../entry/src/main/ets/core/diagnostic/renderMetrics';
import {AppearanceSettingsRepository,normalizeAppearance} from '../../../entry/src/main/ets/core/eta/appearanceSettings';

test('two second render window uses a strict one-frame deadline, retains the boundary, expires stale samples',()=>{
  const w=new FrameWindow();
  const none={frames:0,late:0,avgMs:0,maxMs:0};
  assert.deepEqual(w.stats(1e7),none);
  w.add(1e9,10e6);
  w.add(2e9,15e6);
  w.add(3e9,5e6);
  assert.deepEqual(w.stats(1e7),{frames:3,late:1,avgMs:10,maxMs:15});
  assert.deepEqual(w.stats(1e7,3e9+1),{frames:2,late:1,avgMs:10,maxMs:15});
  assert.deepEqual(w.stats(1e7,5e9+1),none);
  w.add(6e9,4e6);w.add(1e9,2e6);w.add(2e9,-1);
  assert.deepEqual(w.stats(1e7),{frames:1,late:0,avgMs:2,maxMs:2});
});
test('registered backdrop sources have independent lifetimes and idempotent cleanup',()=>{
  const s=new RenderSources();
  const a=s.attach('toolbar'),b=s.attach('toolbar'),c=s.attach('chat');
  assert.equal(s.total(),3);
  assert.equal(s.summary(),'chat、toolbar×2');
  a();a();c();
  assert.equal(s.summary(),'toolbar');
  b();
  assert.equal(s.total(),0);
});
test('render diagnostics is off by default, persists across relaunches, and failed writes do not enable it',async()=>{
  let raw='',error=true;
  const open=()=>new AppearanceSettingsRepository({read:async()=>raw,write:async value=>{
    if(error)throw Error('unavailable');raw=value;
  }},{apply:async()=>{}});
  assert.equal(normalizeAppearance({renderDiagnosticsEnabled:'true' as unknown as boolean}).renderDiagnosticsEnabled,false);
  const first=open();await first.load();
  assert.equal(first.snapshot().renderDiagnosticsEnabled,false);
  await assert.rejects(first.update({renderDiagnosticsEnabled:true}));
  assert.equal(first.snapshot().renderDiagnosticsEnabled,false);
  error=false;
  await first.update({renderDiagnosticsEnabled:true});
  const second=open();await second.load();
  assert.equal(second.snapshot().renderDiagnosticsEnabled,true);
  await second.update({renderDiagnosticsEnabled:false});
  const third=open();await third.load();
  assert.equal(third.snapshot().renderDiagnosticsEnabled,false);
});
