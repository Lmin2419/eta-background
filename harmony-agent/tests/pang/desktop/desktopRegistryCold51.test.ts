// DesktopBridge.kt loadCachedSessions and saveCachedSessions @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import {setImmediate as flush} from 'node:timers/promises';
import {DesktopClient,DesktopPorts} from '../../../entry/src/main/ets/core/pang/desktop/desktopClient';
import {DeskPeer} from './deskPeer';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';

function fixture(){
 const peer=new DeskPeer();
 const ports=(peer.client as unknown as {ports:DesktopPorts}).ports;
 const local={raw:'',prefs:'',events:[] as string[],denied:'',reads:0,clears:0};
 ports.notices={
  read:async()=>local.prefs,write:async value=>{if(local.denied==='prefs')throw Error();local.prefs=value;},
  log:stage=>local.events.push(stage),request:async()=>{throw Error('unexpected permission');},show:async()=>{}
 };
 ports.registry={
  read:async()=>{local.reads++;if(local.denied==='read')throw null;return local.raw;},
  write:async value=>{if(local.denied==='write')throw Error('private');local.raw=value;},
  clear:async()=>{local.clears++;if(local.denied==='clear')throw undefined;local.raw='';}
 };
 const data={sessions:[
   {id:'desk',workspaceId:'project',title:'早班',pinned:true,running:true,updatedAt:23,cwd:'private-work-dir',snippet:'private-message'},
   {id:'archive',title:'历史',archived:true},{id:'blank-row',blank:true},{id:'agent-row',subagent:true}],
   workspaces:[{id:'project',title:'工作区',path:'private-path'}]};
 peer.reply=request=>request.op==='sessions.list'?data:undefined;
 peer.client=new DesktopClient(ports);
 async function cold(){
   peer.client.stop();
   const client=peer.client=new DesktopClient(ports);
   // AgentAppShell dispatches this action for both bottom and vertical home tabs.
   const controller=previewController();controller.ports.desktop=client;
   await controller.initialize();
   assert.ok(controller.openLinePage('DesktopSessions'));
   const initial:string[][]=[];
   const release=client.observe(()=>initial.push(client.snapshot().rows.map(row=>row.title)));
   await flush();release();
   return {client,initial};
 }
 return {peer,ports,local,cold};
}

test('cold list is a display-only snapshot, authoritative success including empty replaces it',async t=>{
 const {peer,local,cold}=fixture();t.after(()=>peer.client.stop());
 await peer.open(['titles']);
 assert.ok(local.raw.includes('早班'));
 assert.doesNotMatch(local.raw,/private-|peer\.example|sample|blank-row|agent-row|running|message|path/i);
 assert.doesNotMatch(local.prefs,/早班|工作区/);
 peer.reply=request=>request.op==='sessions.list'?null:undefined;
 const {client}=await cold();
 const saved=client.snapshot();
 assert.equal(saved.listFailed,true);assert.equal(saved.rowsLoaded,true);
 assert.deepEqual(saved.rows.map(row=>[row.title,row.archived,row.pinned,row.busy,row.attention,row.unread]),
  [['早班',false,true,false,false,false],['历史',true,false,false,false,false]]);
 assert.deepEqual(saved.workspaces,[{id:'project',title:'工作区'}]);assert.deepEqual(saved.workPaths,[]);
 peer.reply=request=>request.op==='sessions.list'?{sessions:[{id:'new',title:'夜班'}]}:undefined;
 const next=await cold();
 assert.ok(next.initial.some(row=>row[0]==='早班'));
 assert.deepEqual(next.client.snapshot().rows.map(row=>row.title),['夜班']);
 assert.ok(local.raw.includes('夜班')&&!local.raw.includes('早班'));
 peer.reply=request=>request.op==='sessions.list'?{sessions:[]}:undefined;
 await next.client.refreshList();await flush();
 assert.equal(local.raw,'');
 peer.reply=request=>request.op==='sessions.list'?null:undefined;
 assert.deepEqual((await cold()).client.snapshot().rows,[]);
});

test('malformed or denied private cache never blocks connecting, failed writes do not hide live data',async t=>{
 const {peer,local,cold}=fixture();t.after(()=>peer.client.stop());
 await peer.open();
 assert.ok(local.raw);const saved=local.raw;
 for(const invalid of ['',undefined,'{','null','[]',JSON.stringify({...JSON.parse(saved),rows:[null]}),
                      JSON.stringify({...JSON.parse(saved),tag:'another-profile'})]){
   local.raw=invalid as string;
   const {client,initial}=await cold();
   assert.equal(client.online,true);
   assert.equal(client.snapshot().rows[0].title,'早班');
   assert.ok(initial.some(entries=>entries[0]==='早班'));
   assert.ok(local.raw.includes('早班'));
 }
 local.denied='read';const {client}=await cold();assert.equal(client.online,true);
 assert.ok(local.events.includes('desktop.registry.read'));
 local.denied='write';
 peer.reply=request=>request.op==='sessions.list'?{sessions:[{id:'v2',title:'新列表'}]}:undefined;
 await client.refreshList();await flush();
 assert.equal(client.snapshot().rows[0].title,'新列表');
 assert.ok(local.events.includes('desktop.registry.write'));
 assert.ok(local.events.every(event=>!event.includes('private')));
});

test('server-confirmed edits persist, unpairing clears saved rows, failed cleanup cannot cross profiles',async t=>{
 const {peer,local,cold}=fixture();t.after(()=>peer.client.stop());
 const client=await peer.open(['titles']);
 assert.equal(await client.changeSession('desk','rename','更新标题'),true);await flush();
 assert.ok(local.raw.includes('更新标题'));
 const previous=local.raw;
 local.denied='clear';
 assert.equal(await client.pair(''),true);await flush();
 assert.equal(local.raw,previous);assert.ok(local.events.includes('desktop.registry.clear'));
 const reads=local.reads;
 const empty=await cold();assert.equal(empty.client.snapshot().address,'');assert.equal(local.reads,reads);
 peer.reply=request=>request.op==='sessions.list'?null:undefined;
 const again=await peer.open();assert.deepEqual(again.snapshot().rows,[]);
 assert.deepEqual((await cold()).client.snapshot().rows,[]);
 local.denied='';
 assert.equal(await peer.client.pair(''),true);
 assert.equal(local.raw,'');
});

test('disabling a link suppresses cache access, stale and malformed rows never appear before the live update',async t=>{
 const {peer,local,cold}=fixture();t.after(()=>peer.client.stop());
 await peer.open();const saved=JSON.parse(local.raw);const before=local.reads;
 const prefs=JSON.parse(local.prefs);
 local.prefs=JSON.stringify({...prefs,enabled:false});
 const disabled=await cold();assert.equal(local.reads,before);assert.deepEqual(disabled.client.snapshot().rows,[]);
 local.prefs=JSON.stringify(prefs);
 peer.reply=request=>request.op==='sessions.list'?null:undefined;
 for(const invalid of [{...saved,tag:'other'},{...saved,rows:[saved.rows[0],{}]},{...saved,workspaces:[null]}]){
   local.raw=JSON.stringify(invalid);const {client,initial}=await cold();
   assert.equal(client.online,true);
   assert.ok(initial.every(entries=>!entries.length));assert.deepEqual(client.snapshot().rows,[]);
 }
});

test('switch waits for in-flight list writes and clears the previous computer before showing new data',async t=>{
 const {peer,local,ports}=fixture();t.after(()=>peer.client.stop());
 let release!:()=>void;
 const delay=new Promise<void>(done=>{release=done;});
 const write=ports.registry!.write;
 ports.registry!.write=async value=>{await delay;await write(value);};
 const client=await peer.open();
 const clears=local.clears;
 const switched=client.pair('');
 await flush();assert.equal(local.clears,clears);
 release();assert.equal(await switched,true);await flush();
 assert.equal(local.raw,'');assert.equal(local.clears,clears+1);assert.deepEqual(client.snapshot().rows,[]);
});
