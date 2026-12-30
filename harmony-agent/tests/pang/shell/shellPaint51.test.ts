import test from 'node:test';
import assert from 'node:assert/strict';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';

test('the home view coalesces one burst without delaying model observers, losing the final state or painting after exit',t=>{
  t.mock.timers.enable({apis:['setTimeout']});
  const app=previewController();
  const views:boolean[]=[];
  let changes=0;
  const off=app.subscribe(()=>{changes++;});
  const leave=app.subscribeShell(state=>views.push(state.drawer));
  app.drawer(true);
  t.mock.timers.tick(16);
  app.drawer(false);
  assert.equal(changes,2);
  assert.deepEqual(views,[]);
  t.mock.timers.tick(16);
  assert.deepEqual(views,[false]);
  app.drawer(true);
  t.mock.timers.tick(32);
  assert.deepEqual(views,[false,true]);
  app.drawer(false);
  leave();leave();
  app.drawer(true);
  t.mock.timers.tick(100);
  assert.deepEqual(views,[false,true]);
  assert.equal(changes,5);
  off();
});
