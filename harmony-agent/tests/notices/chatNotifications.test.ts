import test from 'node:test';
import assert from 'node:assert/strict';
import { ChatNotifications, ChatProgress } from '../../entry/src/main/ets/core/notices/chatNotifications';
import { NoticeView } from '../../entry/src/main/ets/core/notifications';
import { TaskLedger } from '../../entry/src/main/ets/core/runtime';

function store(){let value='';return {read:async()=>value,write:async(raw:string)=>{value=raw;}};}
function fixture(){
  const pref=store(),data=store(),cards=new Map<number,NoticeView>();
  let n=0;
  async function reopen(grant=true){
    const ledger=new TaskLedger(data,()=>String(++n).padStart(20,'0'));
    await ledger.load();
    const notices=new ChatNotifications(ledger,pref,{
      request:async()=>grant,enabled:async()=>grant,activeIds:async()=>[...cards.keys()],canAlert:async()=>false,
      publish:async v=>{cards.set(v.id,v);},cancel:async id=>{cards.delete(id);}
    },()=>{});
    await notices.load();await notices.flush();
    return {notices,ledger};
  }
  return {cards,reopen};
}
const run:ChatProgress={conversationId:'chat',id:'a',phase:'正在准备',status:'running'};
test('opt in persists, progress has exact stop identity, completion opens the same conversation after reload',async()=>{
  const {cards,reopen}=fixture();
  const {notices,ledger}=await reopen();
  notices.observe(run);await notices.flush();assert.equal(cards.size,0);
  await notices.toggle();notices.observe(run);await notices.flush();
  const card=[...cards.values()][0];
  assert.deepEqual(card.actions.map(a=>a.name),['stop']);assert.equal(card.text,'preparing');
  const task=ledger.validAction(card.runId,card.token)!;
  let stops=0;
  assert.equal(ledger.validAction(card.runId,'wrong'),undefined);
  assert.equal(notices.stop(task,'b',()=>stops++),false);
  assert.ok(notices.stop(task,'a',()=>stops++));assert.equal(stops,1);
  notices.observe({...run,phase:'正在整理上下文'});await notices.flush();assert.equal(cards.get(card.id)?.text,'organizing');
  notices.observe({...run,status:'completed'});await notices.flush();
  assert.equal(cards.get(card.id)?.text,'completed');assert.equal(cards.get(card.id)?.actions[0].name,'open');
  const restored=await reopen();assert.ok(restored.notices.enabled);
  assert.equal(restored.ledger.validAction(card.runId,card.token)?.conversationId,'chat');
  await restored.notices.toggle();assert.equal(cards.size,0);assert.equal((await reopen()).notices.enabled,false);
});
test('denied permission and manual dismissal do not recreate notifications',async()=>{
  const {cards,reopen}=fixture();
  const denied=await reopen(false);await denied.notices.toggle();assert.equal(denied.notices.enabled,false);
  const {notices,ledger}=await reopen();await notices.toggle();
  notices.observe(run);await notices.flush();cards.clear();
  notices.observe({...run,phase:'private payload'});await notices.flush();
  notices.observe({...run,status:'stopped'});await notices.flush();
  assert.equal(cards.size,0);assert.equal(ledger.list()[0].state,'cancelled');
  assert.doesNotMatch(JSON.stringify(ledger.list()),/private payload/);
});

test('first reply can offer notifications once without granting permission or overwriting a rapid opt-in',async()=>{
  const f=fixture();
  const {notices}=await f.reopen();
  assert.equal(notices.takeOffer(),true);
  assert.equal(notices.takeOffer(),false);
  await notices.flush();
  const again=await f.reopen();
  assert.equal(again.notices.enabled,false);
  assert.equal(again.notices.takeOffer(),false);
  const fresh=fixture();
  const start=(await fresh.reopen()).notices;
  assert.equal(start.takeOffer(),true);
  await start.toggle();
  const after=(await fresh.reopen()).notices;
  assert.equal(after.enabled,true);
  assert.equal(after.takeOffer(),false);
});
