// Fixed PANG greeting hour edges, independent of the clock/timezone.
import test from 'node:test';
import assert from 'node:assert/strict';
import { homeGreetingPeriod } from '../../entry/src/main/ets/core/eta/homeGreeting';
test('all local hours match PANG fixed late/morning/afternoon/evening boundaries',()=>{
  assert.deepEqual(Array.from({length:24},(_,hour)=>homeGreetingPeriod(hour)),[
    'late','late','late','late','late',
    'morning','morning','morning','morning','morning','morning','morning',
    'afternoon','afternoon','afternoon','afternoon','afternoon','afternoon',
    'evening','evening','evening','evening','evening','evening']);
});
