// DesktopChatScreen.kt and DesktopChatProjector.branchPoints @ bc970716.
import test from 'node:test';
import assert from 'node:assert/strict';
import {DeskPeer} from './deskPeer';
import {filesAllowed,recoveredSession,rewindPoint} from '../../../entry/src/main/ets/core/pang/desktop/desktopBranches';
import {mergeDesktopMessages} from '../../../entry/src/main/ets/core/pang/desktop/desktopClient';

const items=[{seq:4,k:'turn_start',turn:1},{seq:5,k:'user',text:'first',files:['private.txt']},
 {seq:6,k:'user',text:'second',imageRefs:[{attachmentId:'screenshot'}]},
 {seq:7,k:'assistant',blocks:[{type:'text',text:'reviewed'}]},{seq:8,k:'turn_end',turn:1,reason:'completed'}];
test('reask is rooted before the original turn, merges opening prompts and preserves only original images',async t=>{
 const host=new DeskPeer();t.after(()=>host.client.stop());host.snapshot={items,cursor:8};
 host.reply=r=>r.op==='sessions.fork'?{sessionId:'branched'}:r.op==='sessions.prompt'?{accepted:true}:
   r.op==='attachments.image'?{mediaType:'image/png',data:'aQ=='}:undefined;
 const client=await host.open(['fork']);
 assert.deepEqual(await client.branchPrompt(7),{id:'branched',moved:false,sent:true,hadFiles:true});
 assert.equal(host.all('sessions.fork')[0].atSeq,3);
 const sent=host.all('sessions.prompt')[0];
 assert.deepEqual([sent.sessionId,sent.text,sent.files,sent.images],['branched','first\n\nsecond',undefined,[{mediaType:'image/png',data:'aQ=='}]]);
 assert.equal(client.draft('branched'),'');
 assert.equal(client.snapshot().sessionId,'desk');
 assert.equal(await client.branchPrompt(6),null);
 assert.equal((await client.branchPrompt(5,'edit'))?.sent,true);
 assert.equal(host.all('sessions.prompt')[1].text,'edit');
 assert.equal(host.all('attachments.image').length,1);
 const triggered=mergeDesktopMessages([],[items[0],{k:'trigger',seq:6,kind:'schedule'},items[3],items[4]]);
 assert.equal(rewindPoint(triggered,7),undefined);
});
test('a moved workspace in either plugin response format suppresses resend and draft even for a legacy host',async t=>{
 const host=new DeskPeer();t.after(()=>host.client.stop());host.snapshot={items,cursor:8};
 const code='session/workspace-attach-failed',message='session "legacy-id" was forked but could not attach to workspace "moved": missing';
 assert.equal(recoveredSession('sessions.fork','unavailable',message),'');
 assert.equal(recoveredSession('sessions.prompt',code,message),'');
 assert.equal(recoveredSession('sessions.fork',code,'invalid '+message),'');
 let legacy=false;
 host.reply=r=>{
   if(r.op!=='sessions.fork')return undefined;
   if(!legacy)return {sessionId:'moved-id',workspaceMoved:{from:'old'}};
   host.push({t:'res',id:r.id,ok:false,error:{code,message}});return null;
 };
 const client=await host.open(['fork']);
 for(const id of ['moved-id','legacy-id']){
   assert.deepEqual(await client.branchPrompt(7),{id,moved:true,sent:false,hadFiles:true});
   assert.equal(client.draft(id),'');assert.equal(client.workspaceMoved(id),true);
   legacy=true;
 }
 assert.equal(host.all('attachments.image').length,0);
 assert.equal(host.all('sessions.prompt').length,0);
});
test('an unaccepted branch prompt remains a draft on its own target',async t=>{
 const host=new DeskPeer();t.after(()=>host.client.stop());host.snapshot={items,cursor:8};
 host.reply=r=>r.op==='sessions.fork'?{sessionId:'review'}:r.op==='sessions.prompt'?{accepted:false}:undefined;
 const client=await host.open(['fork']);
 const result=await client.branchPrompt(5,'please review');
 assert.equal(result?.sent,false);assert.equal(client.draft('review'),'please review');assert.equal(client.draft('desk'),'');
});
test('file-only send requires advertised support, uses Android limits and does not turn text into a command',async t=>{
 const host=new DeskPeer();t.after(()=>host.client.stop());
 const file={name:'notes.txt',data:'aQ=='};
 assert.equal(filesAllowed(Array(8).fill(file)),true);
 assert.equal(filesAllowed(Array(9).fill(file)),false);
 assert.equal(filesAllowed([{...file,name:'../notes.txt'}]),false);
 assert.equal(filesAllowed([{...file,data:'A'.repeat(14_000_004)}]),false);
 host.reply=r=>r.op==='sessions.prompt'?{accepted:true}:undefined;
 const client=await host.open(['commands','files']);
 assert.equal(await client.send('',[],Array(9).fill(file)),false);
 assert.equal(await client.send('',[],[file]),true);
 assert.equal(await client.send('/compact',[],[file]),true);
 assert.deepEqual(host.all('sessions.prompt')[0].files,[file]);
 assert.equal(host.all('commands.run').length,0);
 const old=new DeskPeer();t.after(()=>old.client.stop());
 const previous=await old.open();assert.equal(await previous.send('sample',[],[file]),false);
 assert.equal(old.all('sessions.prompt').length,0);
});
