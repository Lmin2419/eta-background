// DesktopComponents.kt @ bc970716.
import test from 'node:test';
import assert from 'node:assert/strict';
import {DeskPeer} from './deskPeer';

test('tapping the connection strip requests a fresh session registry, collapsing repeated taps',async t=>{
 const host=new DeskPeer();t.after(()=>host.client.stop());
 host.hello.version='0.6.2';
 const client=await host.open();
 assert.equal(client.snapshot().server?.version,'0.6.2');
 const before=host.all('sessions.list').length;
 let title='updated';
 host.reply=r=>r.op==='sessions.list'?{sessions:[{id:'desk',title}]}:undefined;
 const pending=client.refreshList();
 assert.equal(client.snapshot().refreshing,true);
 await client.refreshList();await pending;
 assert.equal(host.all('sessions.list').length,before+1);
 assert.equal(client.snapshot().rows[0].title,title);
 assert.equal(client.snapshot().refreshing,false);
 const failingCode='not-live';
 host.reply=r=>{
   if(r.op==='sessions.list'){host.push({t:'res',id:r.id,ok:false,error:{code:failingCode}});return null;}
   return undefined;
 };
 await client.refreshList();
 assert.equal(client.snapshot().requestError,failingCode);
 assert.equal(client.snapshot().rows[0].title,title);
 assert.equal(client.snapshot().refreshing,false);
 host.reply=()=>undefined;
 await client.refreshList();
 assert.equal(client.snapshot().requestError,'');
 assert.equal(client.snapshot().rows[0].title,'test');
 host.disconnect();assert.equal(client.snapshot().online,false);
 assert.equal(client.snapshot().reconnectReason,'network');
});
