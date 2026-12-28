// Home navigation uses the product FoundationController. Only the app's
// unrelated ports, pairing storage and DSH host are fixtures.
import assert from 'node:assert/strict';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture.ts';
import {DesktopClient} from '../../../entry/src/main/ets/core/pang/desktop/desktopClient.ts';
import {desktopPair} from '../../../entry/src/main/ets/core/pang/desktop/desktopSocket.ts';
import {manualPair} from '../../../entry/src/main/ets/core/pang/desktop/manualPair.ts';
import {scheduleDraft} from '../../../entry/src/main/ets/core/pang/desktop/desktopSchedules.ts';

// Installed only for the extra Home traversal, after the original transport
// checks have shut down their server. DSH owns the flags across client launches.
export function homeRegistry(controller){
  let title='Example';
  const list=controller.list;
  controller.list=async(...args)=>{
    const state=await list(...args);
    for(const item of state.items)if(item.sessionId==='s1')item.projections.values.title=title;
    return state;
  };
  controller.rename=async request=>{
    assert.equal(request.sessionId,'s1');
    title=request.title;
    return {accepted:true};
  };
  const archived=new Set(),pinned=new Set();
  return {
    list:()=>[],
    get archivedSessionIds(){return Array.from(archived);},
    get pinnedSessionIds(){return Array.from(pinned);},
    pinSession:async id=>{assert.equal(id,'s1');assert.ok(!archived.has(id));pinned.add(id);},
    unpinSession:async id=>{assert.equal(id,'s1');pinned.delete(id);},
    archiveSession:async id=>{assert.equal(id,'s1');archived.add(id);pinned.delete(id);},
    unarchiveSession:async id=>{assert.equal(id,'s1');archived.delete(id);}
  };
}

export async function verifyHome({ports,endpoint,pin,token,until,writes}){
  async function launch(){
    const controller=previewController();
    const client=new DesktopClient(ports);
    controller.ports.desktop=client;
    await controller.initialize();
    const pages=()=>controller.snapshot().linePages.map(route=>route.name);
    function open(name,argument=''){
      const previous=pages();
      assert.ok(controller.openLinePage(name,argument));
      assert.deepEqual(pages(),[...previous,name]);
      if(name==='DesktopChat')client.select(argument);
    }
    function back(){
      const stack=pages();
      if(stack.at(-1)==='DesktopChat')client.select('');
      assert.ok(controller.back());
      assert.deepEqual(pages(),stack.slice(0,-1));
    }
    assert.deepEqual(pages(),[]);
    open('DesktopSessions');
    const detach=client.observe(()=>{});
    await until(()=>!client.snapshot().loading);
    return {client,open,back,close:()=>{detach();client.stop();}};
  }

  const first=await launch();
  try{
    const {client,open,back}=first;
    const initial=writes();
    assert.equal(client.snapshot().address,'');
    open('DesktopBridgeSettings');
    // The input is valid but the user leaves before pressing Pair.
    const draft=manualPair(endpoint,pin,token);
    assert.equal(draft.error,'');
    back();
    assert.equal(writes(),initial);
    assert.ok(!await ports.read());
    open('DesktopBridgeSettings');
    assert.equal(desktopPair('invalid'),null);
    assert.equal(manualPair('invalid',pin,token).error,'address');
    assert.equal(manualPair(endpoint,'incomplete',token).error,'pin');
    assert.equal(manualPair(endpoint,pin,'invalid text').error,'token');
    assert.equal(writes(),initial);
    assert.ok(!await ports.read());

    assert.ok(await client.pair(draft.code));
    await until(()=>client.snapshot().rows[0]?.id==='s1'&&client.snapshot().scheduleReady);
    back();
    assert.equal(client.snapshot().online,true);
    open('DesktopChat','s1');
    await until(()=>client.snapshot().loaded);
    assert.equal(client.snapshot().title,'Example');
    assert.deepEqual(client.snapshot().items.map(item=>item.seq),[5,6,7,8]);
    assert.equal(client.snapshot().items.at(-1).text,'back online');
    await client.jobs();
    assert.equal(client.snapshot().controls.jobs[0]?.status,'stopped');
    assert.equal(client.snapshot().controls.tasks[0]?.owner,'Tester');
    assert.equal((await client.previewFile('sample.txt')).next,2);
    assert.equal(client.snapshot().usage.used,131);
    assert.equal((await client.ledger()).items[0]?.wall,140);
    back();
    assert.equal(client.snapshot().sessionId,'');
    assert.ok(await client.changeSession('s1','rename','  Renamed  '));
    assert.equal(client.snapshot().rows[0].title,'Renamed');
    assert.ok(await client.changeSession('s1','pin'));
    assert.equal(client.snapshot().rows[0].pinned,true);
    assert.ok(await client.changeSession('s1','unpin'));
    assert.equal(client.snapshot().rows[0].pinned,false);
    assert.ok(await client.changeSession('s1','pin'));
    open('DesktopSchedules');
    assert.deepEqual(client.snapshot().schedules,[]);
    const schedule={...scheduleDraft(),kind:'every',interval:'2',unit:3600,
      title:'Periodic',prompt:'Local fixture',target:'session',sessionId:'s1'};
    assert.equal(await client.saveSchedule(schedule),'');
    assert.equal(client.snapshot().schedules[0]?.every,7200);
    back();
    back();
  }finally{first.close();}

  // A new controller and socket must recover the saved pairing, the existing
  // plugin schedule and the same conversation without replaying the prompt.
  const second=await launch();
  try{
    const {client,open,back}=second;
    await until(()=>client.snapshot().rows[0]?.id==='s1'&&client.snapshot().scheduleReady);
    assert.equal(client.snapshot().rows[0].title,'Renamed');
    assert.equal(client.snapshot().rows[0].pinned,true);
    assert.ok(await client.changeSession('s1','archive'));
    assert.equal(client.snapshot().rows[0].archived,true);
    assert.equal(client.snapshot().rows[0].pinned,false);
    assert.equal(await client.changeSession('s1','pin'),false);
    await client.refresh();
    assert.equal(client.snapshot().rows[0].archived,true);
    assert.ok(await client.changeSession('s1','unarchive'));
    assert.equal(client.snapshot().rows[0].archived,false);
    assert.ok(await client.changeSession('s1','rename','Example'));
    open('DesktopSchedules');
    const task=client.snapshot().schedules[0];
    assert.deepEqual([task.title,task.kind,task.every,task.sessionId],['Periodic','every',7200,'s1']);
    const weekly={...scheduleDraft(task),kind:'weekly',time:'08:20',weekdays:[1,2,3,4,5]};
    assert.equal(await client.saveSchedule(weekly,task),'');
    const changed=client.snapshot().schedules[0];
    assert.deepEqual([changed.kind,changed.time,changed.timeZone,changed.weekdays,changed.every],
      ['weekly','08:20',Intl.DateTimeFormat().resolvedOptions().timeZone,[1,2,3,4,5],0]);
    const cron={...scheduleDraft(changed),kind:'cron',cron:'0 10 * * 4'};
    assert.equal(await client.saveSchedule(cron,changed),'');
    const expression=client.snapshot().schedules[0];
    assert.deepEqual([expression.kind,expression.expression,expression.timeZone,expression.weekdays],
      ['cron','0 10 * * 4',Intl.DateTimeFormat().resolvedOptions().timeZone,[]]);
    await client.scheduleAction(expression,'delete');
    assert.deepEqual(client.snapshot().schedules,[]);
    back();
    open('DesktopChat','s1');
    await until(()=>client.snapshot().loaded);
    assert.deepEqual(client.snapshot().items.map(item=>item.seq),[5,6,7,8]);
    assert.equal(client.snapshot().items.at(-1).text,'back online');
    assert.equal(client.snapshot().usage.used,131);
    assert.equal((await client.ledger()).items[0]?.model,80);
    back();
    open('DesktopBridgeSettings');
    back(); // Closing without confirming Forget keeps the current pairing.
    assert.ok(client.online);
    assert.ok(await ports.read());
    open('DesktopBridgeSettings');
    assert.ok(await client.pair(''));
    assert.ok(!await ports.read());
    assert.deepEqual(client.snapshot().rows,[]);
    back();
    back();
  }finally{second.close();}

  const afterForget=writes();
  const third=await launch();
  try{
    assert.equal(third.client.snapshot().address,'');
    assert.equal(third.client.online,false);
    assert.equal(writes(),afterForget);
    third.back();
  }finally{third.close();}
}
