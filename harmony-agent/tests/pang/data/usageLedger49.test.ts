import assert from 'node:assert/strict';
import test from 'node:test';
import { UsageLedger,DAILY_USAGE_CHOICES,UsageEntry } from '../../../entry/src/main/ets/core/pang/model/usageLedger';
import { ConversationDocument } from '../../../entry/src/main/ets/core/conversations';
import { previewController,LOCAL_USAGE_FIXTURE_REQUEST } from '../../../entry/src/main/ets/core/foundation/previewFixture';

const start=new Date(2026,11,31,18).valueOf(),tomorrow=new Date(2027,0,1,1).valueOf();
const empty={conversations:[],selectedId:''} as unknown as ConversationDocument;
function fixture(){
  const disk=new Map<string,string>(),alerts:number[]=[],errors:string[]=[];
  const env={disk,alerts,errors,failWrite:false,failPrompt:false};
  function reopen(){
    return new UsageLedger(key=>({read:async()=>disk.get(key)??'',write:async value=>{
      if(env.failWrite)throw Error('full');disk.set(key,value);
    }}),async value=>{if(env.failPrompt)throw Error('window unavailable');alerts.push(value);},stage=>errors.push(stage));
  }
  return {env,reopen};
}
function entry(id:string,time=start,model='demo'):UsageEntry{
  return {id,time,model,usage:{input:44000,output:6000,total:50000,cachedTokens:31000}};
}

test('daily choices round trip, concurrent completion at the threshold is claimed only once, off retains the same-day receipt',async()=>{
  const {env,reopen}=fixture();
  assert.deepEqual(DAILY_USAGE_CHOICES,[0,100000,500000,1000000,2000000,5000000]);
  const ledger=reopen();
  assert.equal(await ledger.limit(),0);
  await ledger.setLimit(100000);
  assert.equal(await reopen().limit(),100000);
  await ledger.record(entry('one'));
  assert.deepEqual(env.alerts,[]);
  await Promise.all([ledger.record(entry('one')),ledger.record(entry('two')),ledger.record(entry('three'))]);
  assert.deepEqual(env.alerts,[100000]);
  await reopen().setLimit(0);
  await reopen().setLimit(100000);
  await reopen().record(entry('four'));
  assert.deepEqual(env.alerts,[100000]);
  await reopen().record(entry('five',tomorrow,'second'));
  await reopen().record(entry('six',tomorrow,'second'));
  assert.deepEqual(env.alerts,[100000,100000]);
  const weekly=await reopen().summary(empty,tomorrow);
  assert.equal(weekly.models.length,2);
  assert.equal(weekly.today.total,100000);
  assert.equal(weekly.today.cached,62000);
  assert.equal(weekly.days[5].totals.total,200000);
  assert.equal((await reopen().summary(empty,new Date(2027,0,9).valueOf())).models.length,0);
});
test('a rejected write preserves the saved limit, prompt failures retry, damaged months are not overwritten',async()=>{
  const {env,reopen}=fixture();
  const ledger=reopen();
  await ledger.setLimit(100000);
  env.failWrite=true;
  await assert.rejects(ledger.setLimit(0));
  assert.equal(await reopen().limit(),100000);
  env.failWrite=false;
  await ledger.record(entry('one'));
  env.failPrompt=true;
  await assert.rejects(ledger.record(entry('two')));
  env.failPrompt=false;
  await ledger.record(entry('three'));
  assert.deepEqual(env.errors,['usage preference save','usage alert display']);
  assert.deepEqual(env.alerts,[150000]);
  env.disk.set('eta_usage_2026-12','{bad');
  await assert.rejects(ledger.record(entry('four')));
  assert.equal(env.disk.get('eta_usage_2026-12'),'{bad');
});
test('ledger stores only measurement fields and never estimates missing cache counters',async()=>{
  const {env,reopen}=fixture();
  const row={...entry('a'),request:'private question',reply:'private output',usage:{input:10,output:0,total:10,private:'do not store'}};
  await reopen().record(row);
  assert.equal((await reopen().summary(empty,start)).today.cached,undefined);
  assert.doesNotMatch(Array.from(env.disk.values()).join(','),/private|question|output":"|do not store/);
});
test('real application completion books once and retains usage after removing the source conversation',async()=>{
  const c=previewController();
  await c.initialize();
  c.draft(LOCAL_USAGE_FIXTURE_REQUEST);await c.send();await c.runtime.idle();
  const ledger=c.ports.usageLedger!;
  const doc=c.ports.chats.snapshot();
  const report=await ledger.summary(doc,Date.now());
  assert.equal(report.today.knownTurns,1);
  assert.equal(report.today.total,15);
  await c.ports.chats.remove(doc.selectedId);
  const after=await ledger.summary(c.ports.chats.snapshot(),Date.now());
  assert.equal(after.today.total,15);
  assert.equal(after.today.knownTurns,1);
});
