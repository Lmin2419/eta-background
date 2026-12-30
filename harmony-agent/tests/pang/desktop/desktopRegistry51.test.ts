// DesktopSessionsScreen.kt and DesktopBridge.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { setImmediate as flush } from 'node:timers/promises';
import { runInNewContext } from 'node:vm';
import { ScriptTarget,transpileModule } from 'typescript';
import type { DeskState,DesktopClient } from '../../../entry/src/main/ets/core/pang/desktop/desktopClient';
import { presetAction } from '../../../entry/src/main/ets/core/pang/desktop/desktopFailure';
import { projectDesktopReference,recentDesktopWorkspace } from '../../../entry/src/main/ets/core/pang/desktop/desktopReference';
import { DeskPeer } from './deskPeer';
import { desktopWorkspacePreview } from '../../../entry/src/main/ets/core/pang/desktop/linkedPreview';

const registry={sessions:[{id:'desk',title:'First',workspaceId:'two'}],workspaces:[
 {id:'one',title:'One',path:'one/example'},{id:'two',title:'Two',path:'two/example'}
]};

// Exercise the exact ArkTS handlers. Rendering, keyboard and routing are the
// only UI substitutes. Requests go through the product client and socket.
function handlers<T>(name:string,begin:string,end:string):T{
 const source=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/desktop/'+name+'.ets',import.meta.url),'utf8');
 const from=source.indexOf(begin),to=source.indexOf(end,from+1);
 assert.ok(from>=0&&to>from);
 const body='new class TestSurface { '+source.slice(from,to)+' }()';
 const js=transpileModule(body,{compilerOptions:{target:ScriptTarget.ES2022}}).outputText;
 return runInNewContext(js,{hideKeyboard:()=>{},presetAction,$r:(key:string)=>key}) as T;
}

test('first list error, detailed refresh rejection and malformed list retain the last good registry until a valid empty reply',async t=>{
 const peer=new DeskPeer();t.after(()=>peer.client.stop());
 peer.reply=r=>r.op==='sessions.list'?null:undefined;
 const client=await peer.open();
 assert.equal(client.snapshot().rowsLoaded,undefined);
 assert.equal(client.snapshot().listFailed,true);
 assert.equal(client.snapshot().refreshing,false);
 peer.reply=r=>r.op==='sessions.list'?registry:undefined;
 await client.refreshList();
 const current=client.snapshot();
 assert.equal(current.rowsLoaded,true);assert.equal(current.listFailed,false);
 assert.equal(recentDesktopWorkspace(current.rows,current.workspaces),'two');
 assert.deepEqual(current.workPaths,['one/example','two/example']);
 peer.reply=r=>{
   if(r.op!=='sessions.list')return undefined;
   peer.push({t:'res',id:r.id,ok:false,error:{code:'busy',message:'temporarily busy'}});
   return null;
 };
 await client.refreshList();
 assert.equal(client.snapshot().listFailed,true);
 assert.equal(client.snapshot().failure?.detail,'temporarily busy');
 for(const reply of [{},{sessions:'bad'},{sessions:[null]},{sessions:[{id:' '}]},
   {sessions:[],workspaces:{}},{sessions:[],workspaces:[null]}]){
   peer.reply=r=>r.op==='sessions.list'?reply:undefined;
   await client.refreshList();
   const failed=client.snapshot();
   assert.equal(failed.listFailed,true);assert.equal(failed.refreshing,false);assert.equal(failed.error,'request');
   assert.equal(failed.failure,undefined);
   assert.deepEqual(failed.rows,current.rows);assert.deepEqual(failed.workspaces,current.workspaces);
   assert.deepEqual(failed.workPaths,current.workPaths);
 }
 peer.reply=r=>r.op==='sessions.list'?{sessions:[]}:undefined;
 await client.refreshList();
 const empty=client.snapshot();
 assert.equal(empty.listFailed,false);assert.equal(empty.error,'');assert.equal(empty.rowsLoaded,true);
 assert.deepEqual(empty.rows,[]);assert.deepEqual(empty.workspaces,[]);assert.deepEqual(empty.workPaths,[]);
});

test('menu reloads after disconnect or removal without replaying edits and keeps a rejected rename for manual resubmission',async t=>{
 const peer=new DeskPeer();t.after(()=>peer.client.stop());
 const client=await peer.open(['titles','pin','archive']);
 const menu=handlers<{desk:DeskState,client:DesktopClient,failed:boolean,draft:string,
   change(action:string):Promise<void>,canRetry():boolean,retry():void}>('DesktopSessionMenu','private row():','// EtaPreferenceColors');
 let closed=0;
 Object.assign(menu,{client,failed:false,sessionId:'desk',active:true,editing:true,draft:'New title',
   getUIContext:()=>({}),close:()=>{closed++;}});
 t.after(client.observe(()=>{menu.desk=client.snapshot();}));
 peer.reply=r=>r.op==='sessions.rename'?null:undefined;
 await menu.change('rename');
 assert.equal(menu.failed,true);assert.equal(closed,0);assert.equal(menu.desk.rows[0].title,'test');
 assert.equal(menu.draft,'New title');assert.equal(peer.all('sessions.rename').length,1);
 peer.disconnect();
 assert.equal(menu.desk.online,false);assert.equal(menu.canRetry(),true);
 await menu.change('rename');assert.equal(peer.all('sessions.rename').length,1);
 peer.reply=r=>r.op==='sessions.list'?{sessions:[]}:undefined;
 menu.retry();assert.equal(menu.canRetry(),false);menu.retry();await flush();
 assert.equal(menu.desk.online,true);assert.equal(menu.desk.rows.length,0);
 assert.equal(peer.all('hello').length,2);assert.equal(peer.all('sessions.rename').length,1);
 peer.reply=r=>r.op==='sessions.list'?registry:undefined;
 menu.retry();assert.equal(menu.canRetry(),false);menu.retry();await flush();
 assert.equal(peer.all('sessions.list').length,3);assert.equal(menu.desk.rows[0].title,'First');
 assert.equal(menu.draft,'New title');assert.equal(closed,0);
 await menu.change('rename');
 assert.equal(menu.failed,false);assert.equal(closed,1);assert.equal(menu.desk.rows[0].title,'New title');
 assert.deepEqual(peer.all('sessions.rename').map(r=>[r.sessionId,r.title]),[['desk','New title'],['desk','New title']]);
});

test('desktop workspace button retries failed preset loading and creation without accidental fallback or duplicate sessions',async t=>{
 const peer=new DeskPeer();t.after(()=>peer.client.stop());
 const client=await peer.open(['presets']);
 const page=handlers<{desk:DeskState,preparingSession:boolean,showPresets:boolean,targetWorkspace:string,
   createConversation(workspace:string):Promise<void>,createWith(id:string):Promise<void>}>('DesktopPages','private open(id:string)','@Builder private referencePanel');
 const opened:string[]=[];
 Object.assign(page,{preparingSession:false,showPresets:false,client:()=>client,unsubscribe:()=>{},
   controller:{snapshot:()=>({linePages:[{name:'DesktopSessions'}]}),openLinePage:(name:string,id:string)=>opened.push(name+'/'+id)}});
 t.after(client.observe(()=>{page.desk=client.snapshot();}));
 let presets=false,create=false;
 peer.reply=r=>r.op==='sessions.list'?registry:r.op==='presets.list'?
   presets?{presets:[{id:'x',name:'X',isDefault:true},{id:'y',name:'Y'}]}:null:
   r.op==='sessions.create'?create?{sessionId:'created'}:null:undefined;
 await client.refreshList();
 const workspace=recentDesktopWorkspace(page.desk.rows,page.desk.workspaces);
 assert.equal(workspace,'two');
 await page.createConversation(workspace);
 assert.equal(page.desk.error,'request');assert.equal(page.preparingSession,false);
 assert.equal(page.showPresets,false);assert.equal(peer.all('sessions.create').length,0);
 presets=true;
 await page.createConversation(workspace);
 assert.equal(page.showPresets,true);assert.equal(page.targetWorkspace,'two');
 await page.createWith('y');
 assert.equal(page.desk.pending,false);assert.equal(page.preparingSession,false);
 assert.equal(page.showPresets,false);assert.deepEqual(opened,[]);
 create=true;
 await page.createConversation(workspace);
 await Promise.all([page.createWith('y'),page.createWith('y')]);
 assert.deepEqual(opened,['DesktopChat/created']);
 assert.deepEqual(peer.all('sessions.create').map(r=>[r.workspaceId,r.agentPreset]),[['two','y'],['two','y']]);
});

test('the empty-list button only replaces a fully loaded registry and can create a real conversation through the preset path',async()=>{
 const home=desktopWorkspacePreview();
 await home.initialize();assert.equal(home.openLinePage('DesktopSessions'),true);
 const client=home.ports.desktop!;
 const page=handlers<{desk:DeskState,projected:ReturnType<typeof projectDesktopReference>,emptySessions():boolean}>(
   'DesktopPages','private emptySessions():','private sessionActions(');
 const update=()=>{
   page.desk=client.snapshot();
   page.projected=projectDesktopReference(page.desk.rows,page.desk.workspaces,'',page.desk.prefs.toggledGroups);
 };
 update();assert.equal(home.firstDesktopVisit(),false);
 assert.equal(page.desk.server?.version,'0.9.0');assert.equal(page.emptySessions(),false);
 assert.equal(page.projected.groups[0].expanded,true);
 await client.toggleSessionGroup('workspace:fixture');
 await client.refreshList();update();
 assert.equal(page.desk.listFailed,true);assert.equal(page.emptySessions(),false);
 await client.refreshList();update();
 assert.equal(page.desk.listFailed,false);assert.equal(page.emptySessions(),false);
 assert.equal(home.back(),true);assert.equal(home.openLinePage('DesktopSessions'),true);
 update();assert.equal(page.projected.groups[0].expanded,false);
 await client.refreshList();update();assert.equal(page.emptySessions(),true);
 page.desk.rowsLoaded=false;assert.equal(page.emptySessions(),false);
 page.desk.rowsLoaded=true;page.desk.listFailed=true;assert.equal(page.emptySessions(),false);
 update();page.projected=projectDesktopReference([],[],'unmatched',[]);assert.equal(page.emptySessions(),false);
 update();assert.equal(page.emptySessions(),true);
 assert.equal(await client.create('fixture','ptc'),'');
 const id=await client.create('','ptc');assert.ok(id);
 assert.equal(home.openLinePage('DesktopChat',id),true);client.select(id);
 assert.equal(client.snapshot().loaded,true);
 home.foreground(false);
});
