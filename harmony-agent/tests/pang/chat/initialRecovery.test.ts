import test from 'node:test';
import assert from 'node:assert/strict';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';

test('dismissal of a load error keeps retry available until initialization succeeds',async()=>{
  let attempts=0;
  const controller=previewController(false,undefined,{beforeLoad:()=>{if(++attempts<3)throw Error('storage unavailable');}});
  assert.equal(controller.snapshot().initialLoadFailed,false);
  for(let i=0;i<2;i++){
    const pending=controller.initialize();
    assert.equal(controller.snapshot().busy,true);
    assert.equal(controller.snapshot().initialLoadFailed,false);
    await pending;
    assert.equal(controller.snapshot().ready,false);
    assert.equal(controller.snapshot().initialLoadFailed,true);
    assert.equal(controller.snapshot().error,'storage unavailable');
    controller.dismissError();
    assert.equal(controller.snapshot().error,'');
    assert.equal(controller.snapshot().initialLoadFailed,true);
  }
  await controller.initialize();
  assert.equal(controller.snapshot().ready,true);
  assert.equal(controller.snapshot().initialLoadFailed,false);
  assert.ok(controller.snapshot().chat.id);
  assert.equal(attempts,3);
});
