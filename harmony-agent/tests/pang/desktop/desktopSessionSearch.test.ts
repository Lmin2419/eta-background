// DesktopSessionsScreen.kt @ bc970716 — title and message search are distinct.
import assert from 'node:assert/strict';
import test from 'node:test';
import {setTimeout as wait,setImmediate as flush} from 'node:timers/promises';
import {DesktopSessionSearch,DesktopSearchState,mergeSessionHits} from '../../../entry/src/main/ets/core/pang/desktop/desktopSessionSearch';
import {DesktopReferenceRow,desktopReferenceRows} from '../../../entry/src/main/ets/core/pang/desktop/desktopReference';
import {DeskPeer} from './deskPeer';

test('short and offline text never reaches the bridge, and rapid input only searches the last trimmed query',async t=>{
  const search=new DesktopSessionSearch();
  t.after(()=>search.clear());
  const reads:string[]=[],events:DesktopSearchState[]=[];
  const read=async(text:string)=>{reads.push(text);return [];};
  const publish=(event:DesktopSearchState)=>events.push(event);
  search.run(' x ',true,read,publish);
  search.run('offline',false,read,publish);
  assert.deepEqual(events.map(e=>e.pending),[false,false]);
  search.run('first',true,read,publish);
  search.run('  last ',true,read,publish);
  assert.deepEqual(reads,[]);
  assert.equal(events.at(-1)?.pending,true);
  await wait(450);
  assert.deepEqual(reads,['last']);
  assert.deepEqual(events.at(-1),{pending:false,failed:false,hits:[]});
});

test('leaving, going offline or typing the same query again invalidates in-flight results including errors',async t=>{
  const search=new DesktopSessionSearch();
  t.after(()=>search.clear());
  const events:DesktopSearchState[]=[];
  const publish=(event:DesktopSearchState)=>events.push(event);
  let reply!:(rows:DesktopReferenceRow[]|null)=>void;
  let started!:()=>void;
  const sent=new Promise<void>(resolve=>{started=resolve;});
  search.run('previous',true,async()=>new Promise(resolve=>{reply=resolve;started();}),publish);
  await sent;
  search.run('previous',false,async()=>[],publish);
  search.run('previous',true,async()=>desktopReferenceRows(),publish);
  reply(null);
  await flush();
  assert.equal(events.length,3);
  assert.equal(events.at(-1)?.pending,true);
  search.clear();
  await wait(450);
  assert.equal(events.length,3);
});

test('a failed message search leaves connection health intact, exposes retry and distinguishes an empty success',async t=>{
  const peer=new DeskPeer();
  const client=await peer.open();
  const search=new DesktopSessionSearch();
  t.after(()=>{search.clear();client.stop();});
  let failure=true;
  peer.reply=r=>r.op==='sessions.search'?(failure?null:{items:[]}):undefined;
  const run=()=>new Promise<DesktopSearchState>(resolve=>{
    search.run('query',true,text=>client.searchSessions(text),event=>{if(!event.pending)resolve(event);});
  });
  assert.deepEqual(await run(),{pending:false,failed:true,hits:[]});
  assert.equal(client.snapshot().error,'');
  assert.equal(client.online,true);
  failure=false;
  assert.deepEqual(await run(),{pending:false,failed:false,hits:[]});
  assert.equal(peer.all('sessions.search').length,2);
});

test('content hits merge by id and activity while preserving current status and ignoring removed or hidden rows',()=>{
  const rows=desktopReferenceRows();
  const old=rows.find(row=>row.id==='s6')!;
  const current=rows.map(row=>row.id==='s6'?{...row,unread:false}:row);
  const hidden={...old,id:'hidden',subagent:true};
  const blank={...old,id:'empty',blank:true};
  const hits=[{...old,title:'matched'},rows[4],blank,hidden,{...old,id:'removed'}];
  const merged=mergeSessionHits(current.concat([hidden,blank]),[rows[1],old],hits);
  assert.deepEqual(merged.map(r=>r.id),['s6','s2','s5']);
  assert.equal(merged[0].title,'matched');
  assert.equal(merged[0].unread,false);
  assert.equal(old.unread,true);
});

test('the session title and content excerpt are separate when the hit arrives after a rename',async t=>{
  const peer=new DeskPeer();
  t.after(()=>peer.client.stop());
  peer.reply=frame=>frame.op==='sessions.search'?{items:[{sessionId:'desk',snippet:'matching line'}]}:undefined;
  const client=await peer.open();
  const hits=await client.searchSessions('matching');
  assert.deepEqual(hits?.map(row=>[row.title,row.snippet]),[['test','matching line']]);
  peer.push({t:'projection',sessionId:'desk',title:'New title'});
  const result=mergeSessionHits(client.snapshot().rows,[],hits!);
  assert.deepEqual(result.map(row=>[row.title,row.snippet]),[['New title','matching line']]);
  assert.equal((await client.search('matching'))[0].title,'New title · matching line');
});
