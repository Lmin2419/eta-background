import test from 'node:test';
import assert from 'node:assert/strict';
import { newTask, ScheduledTasks } from '../../../entry/src/main/ets/core/pang/tasks/scheduledTasks';
import { scheduleNotice } from '../../../entry/src/main/ets/core/pang/tasks/scheduleNotice';
import { WifiUnavailable } from '../../../entry/src/main/ets/core/pang/tasks/wifiSchedule';

const at=new Date(2026,9,2,9).getTime();
function memory(){return {value:'',async read(){return this.value;},async write(v:string){this.value=v;}};}
function draft(){return {...newTask(at),profileId:'p',model:'chosen',name:'Report',prompt:'Observe'};}
test('Wi-Fi fill only reads on request, keeps exact names private and handles empty, disabled, unsupported, denied and broken services',async()=>{
  const logs:string[]=[],store=memory();let result:unknown,reads=0;
  const tasks=new ScheduledTasks(store,()=>'id',async()=>'',undefined,()=>at,{
    log:s=>logs.push(s),wifi:async()=>{reads++;if(typeof result==='string')return result;throw result;}
  });
  await tasks.load();tasks.foreground(true);
  try{
    assert.equal(reads,0);
    result='  "My office"  ';assert.equal(await tasks.currentWifi(),'My office');
    result='" office "' ;assert.equal(await tasks.currentWifi(),' office ');
    const failures:[unknown,string][]=[
      ['', 'wifi'],['"   "', 'wifi'],['"<unknown ssid>"','wifi'],
      [{code:2501001},'wifi'],[Error('WIFI_OFFLINE'),'wifi'],
      [{code:201,message:'Private SSID'},'wifi_denied'],[{code:801},'wifi_unsupported'],
      [Error('Private SSID'),'wifi_failed'],[{code:2501000},'wifi_failed']
    ];
    for(const [failure,key] of failures){
      result=failure;
      await assert.rejects(tasks.currentWifi(),(e:Error)=>scheduleNotice(e.message)===key);
    }
    assert.equal(reads,2+failures.length);
    assert.equal(logs.length,failures.length);assert.doesNotMatch(logs.join(','),/office|Private/i);
    assert.equal(store.value,'');
  }finally{tasks.foreground(false);}
});
test('Only an enabled foreground trigger listens; disabling, leaving or reopening invalidates old events and failures',async()=>{
  const store=memory(),logs:string[]=[];
  const events:((network:string)=>void)[]=[],errors:((reason?:WifiUnavailable)=>void)[]=[];
  let runs=0,stopped=0;
  const open=()=>new ScheduledTasks(store,()=>'wifi',async()=>String(++runs),undefined,()=>at,{
    listen:(ok,failed)=>{events.push(ok);errors.push(failed);return ()=>{stopped++;throw Error('old event');};},
    log:s=>logs.push(s)
  });
  let tasks=open();
  tasks.foreground(true);await tasks.load();
  const schedule={...draft().schedule,kind:'wifi' as const,ssid:'  "office" ',cooldown:15};
  try{
    await assert.rejects(tasks.save({...draft(),schedule:{...schedule,ssid:'<unknown ssid>'}}),/请填写 Wi-Fi 名称/);
    const id=await tasks.save({...draft(),enabled:false,schedule});
    assert.equal(events.length,0);
    await tasks.toggle(id,true);assert.equal(events.length,1);
    await tasks.toggle(id,false);assert.equal(stopped,1);
    await tasks.toggle(id,true);assert.equal(events.length,2);
    events[0]('office');errors[0]('denied');assert.equal(tasks.snapshot().error,'');
    errors[1]('denied');assert.equal(scheduleNotice(tasks.snapshot().error),'wifi_denied');
    tasks.foreground(false);assert.equal(stopped,2);
    tasks=open();await tasks.load();assert.equal(events.length,2);
    tasks.foreground(true);assert.equal(events.length,3);
    errors[1]('failed');events[1]('office');events[2]('not target');
    await new Promise(resolve=>setImmediate(resolve));
    assert.equal(tasks.snapshot().error,'');assert.equal(runs,0);
    assert.ok(!store.value.includes('not target'));
    await tasks.wifiConnected('office');assert.equal(runs,1);
    assert.ok(logs.includes('scheduled.wifi.listen.denied'));
    assert.ok(logs.includes('scheduled.wifi.unsubscribe'));
    assert.ok(!logs.join(' ').includes('office'));
  }finally{tasks.foreground(false);}
});
