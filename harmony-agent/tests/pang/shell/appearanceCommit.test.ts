import test from 'node:test';
import assert from 'node:assert/strict';
import {commitAppearance} from '../../../entry/src/main/ets/core/eta/appearanceCommit';

for (const failedAt of ['put','flush','after-flush']) {
  test('appearance restores the prior record and live cache after '+failedAt,async()=>{
    const old='{"themeMode":"dark","interfaceScale":0.95}';
    let disk=old, live=old, recoveries=0;
    const put=async(value:string)=>{
      live=value;
      if(live==='new'&&failedAt==='put')throw new Error('put');
    };
    const flush=async()=>{
      if(live==='new'&&failedAt==='flush')throw new Error('flush');
      disk=live;
      if(live==='new'&&failedAt==='after-flush')throw new Error('after-flush');
    };
    await assert.rejects(commitAppearance(old,'new',put,flush,()=>{recoveries++;}),{message:failedAt});
    assert.equal(live,old);
    assert.equal(disk,old);
    assert.equal(recoveries,0);
    await commitAppearance(old,'retry',put,flush,()=>{recoveries++;});
    assert.equal(disk,'retry');
  });
}
test('a failed recovery is reported without losing the original error',async()=>{
  let current='', recoveries=0;
  await assert.rejects(commitAppearance('','new',async value=>{current=value;},
    async()=>{throw new Error(current?'first':'second');},()=>{recoveries++;}),{message:'first'});
  assert.equal(current,'');
  assert.equal(recoveries,1);
});
