// Harmony foreground lifecycle counterpart of McpServerForegroundServiceTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import {LocalMcp,LocalSocket} from '../../../entry/src/main/ets/core/pang/tools/localMcp';

function signal(){
  let fire!:()=>void;
  const wait=new Promise<void>(done=>{fire=done;});
  return {wait,fire};
}

function example(socket:LocalSocket){
  let data='';
  return new LocalMcp({read:async()=>data,write:async raw=>{data=raw;}},{
    get:async()=> 'x'.repeat(40),put:async()=>{},remove:async()=>{}
  },()=> 'example',socket,async()=>assert.fail('No requests are made'));
}

test('returning to foreground waits for the previous listener to finish closing',async()=>{
  let active=false;
  const closing=signal(),closed=signal();
  const events:string[]=[];
  const host=example({async bind(port){
    assert.equal(active,false,'cannot bind until the previous close completes');
    active=true;events.push('open '+port);
    return {async close(){
      events.push('closing');closing.fire();await closed.wait;
      active=false;events.push('closed');
    }};
  }});
  await host.configure(true,8790);
  assert.equal(host.active(),true);
  const paused=host.foreground(false);
  assert.equal(host.active(),false);
  await closing.wait;
  const resumed=host.foreground(true);
  await Promise.resolve();
  closed.fire();
  await Promise.all([paused,resumed]);
  assert.deepEqual(events,['open 8790','closing','closed','open 8790']);
  assert.equal(host.active(),true);
  await host.foreground(false);
  assert.equal(active,false);
});

test('a delayed bind is closed before a rapid foreground transition can reopen the same port',async()=>{
  const opening=signal(),allow=signal();
  let busy=false;
  const events:string[]=[];
  const host=example({async bind(port){
    assert.equal(busy,false,'listener startup is still pending');
    busy=true;events.push('bind '+port);
    opening.fire();await allow.wait;
    return {async close(){busy=false;events.push('close');}};
  }});
  const configured=host.configure(true,8790);
  await opening.wait;
  const hidden=host.foreground(false);
  const shown=host.foreground(true);
  await Promise.resolve();
  assert.equal(host.active(),false);
  allow.fire();
  await Promise.all([configured,hidden,shown]);
  assert.equal(host.active(),true);
  await host.foreground(false);
  assert.equal(busy,false);
  assert.deepEqual(events,['bind 8790','close','bind 8790','close']);
});

test('a failed listener start can be retried once without reconfiguring the host',async()=>{
  let count=0,closed=0;
  const host=example({async bind(){
    if(++count===1)throw Error('unavailable');
    return {async close(){closed++;}};
  }});
  await assert.rejects(host.configure(true,8790),/unavailable/);
  assert.equal(host.active(),false);
  await host.foreground(true);
  await host.foreground(true);
  assert.equal(host.active(),true);
  await host.configure(false,8790);
  await host.foreground(false);
  await host.foreground(true);
  assert.equal(host.active(),false);
  assert.deepEqual([count,closed],[2,1]);
});

test('returning while settings change opens the selected port and never reopens the old one',async()=>{
  const closing=signal(),release=signal();
  const events:string[]=[];
  const host=example({async bind(port){
    events.push('open '+port);
    return {async close(){
      closing.fire();await release.wait;events.push('close '+port);
    }};
  }});
  await host.configure(true,8790);
  const change=host.configure(true,9000);
  await closing.wait;
  const resume=host.foreground(true);
  release.fire();
  await Promise.all([change,resume]);
  assert.equal(host.active(),true);
  assert.equal(host.settings().port,9000);
  await host.foreground(false);
  assert.deepEqual(events,['open 8790','close 8790','open 9000','close 9000']);
});

test('an open settings page observes pause, failed resume and recovery until it leaves',async()=>{
  let available=true,closed=0;
  const host=example({async bind(){
    if(!available)throw Error('unavailable');
    return {async close(){closed++;}};
  }});
  await host.configure(true,8790);
  const states:{visible:boolean;active:boolean;enabled:boolean}[]=[];
  const release=host.observeActivity(visible=>states.push({visible,active:host.active(),enabled:host.settings().enabled}));
  const pause=host.foreground(false);
  assert.deepEqual(states,[{visible:false,active:false,enabled:true}]);
  await pause;
  available=false;
  await assert.rejects(host.foreground(true),/unavailable/);
  assert.deepEqual(states[1],{visible:true,active:false,enabled:true});
  available=true;
  await host.foreground(true);
  assert.deepEqual(states[2],{visible:true,active:true,enabled:true});
  release();
  await host.foreground(false);
  assert.equal(states.length,3);
  assert.equal(closed,2);
});
