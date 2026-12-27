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
