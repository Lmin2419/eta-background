import test from 'node:test';
import assert from 'node:assert/strict';
import {nextStartup,safeStartup,stableAfterMs} from '../../../entry/src/main/ets/core/pang/shell/startupGuard';
test('two early crashes block startup and opening diagnostics alone never clears the streak',()=>{
  assert.equal(stableAfterMs,15000);
  const stable={pending:false,early:0};
  const launched=nextStartup(stable,'jsError');
  assert.equal(launched.early,0);
  const first=nextStartup(launched,'nativeCrash');assert.ok(!safeStartup(first));
  const second=nextStartup(first,'jsError');assert.ok(safeStartup(second));
  assert.ok(safeStartup(nextStartup(second,'normal')));
  assert.ok(safeStartup(nextStartup(second,'notResponding')));
  assert.ok(!safeStartup(nextStartup(stable,'notResponding')));
  for(const reason of ['normal','userRequest','upgrade','resourceControl','unknown'] as const){
    assert.equal(nextStartup(launched,reason).early,0);
  }
});

test('Android startup count continues after 999, without resetting on invalid arithmetic',()=>{
  const mark=nextStartup({early:999,pending:true},'nativeCrash');
  assert.deepEqual(mark,{early:1000,pending:true});
  assert.equal(nextStartup(mark,'notResponding').early,1001);
  assert.equal(nextStartup(mark,'normal').early,1000);
  assert.equal(nextStartup({early:Number.MAX_SAFE_INTEGER,pending:true},'jsError').early,Number.MAX_SAFE_INTEGER);
  for(const early of [NaN,Infinity,-1,0.5]){
    assert.equal(nextStartup({early,pending:true},'normal').early,0);
  }
});
