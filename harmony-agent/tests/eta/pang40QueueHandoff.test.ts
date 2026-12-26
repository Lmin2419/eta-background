import test from 'node:test';
import assert from 'node:assert/strict';
import {FoundationController} from '../../entry/src/main/ets/core/foundation/controller';
import {ConversationRepository} from '../../entry/src/main/ets/core/conversations';
import {ProfileRepository} from '../../entry/src/main/ets/core/profiles';
import {DraftRepository} from '../../entry/src/main/ets/core/drafts';
import {latch} from './support/providerHttpFixture';
class Storage{raw='';beforeWrite?:()=>Promise<void>;async read(){return this.raw;}async write(raw:string){await this.beforeWrite?.();this.raw=raw;}}
async function fixture(){
 const storage=new Storage(),profiles=new ProfileRepository(new Storage(),{async get(){return '';},async put(){},async remove(){}},()=> 'fixture-profile');await profiles.load();await profiles.save({id:'',name:'fixture',baseUrl:'https://fixture.invalid',model:'fixture',streaming:false,screenshots:false,allowInsecureHttp:false},'',false);
 let seq=0;const chats=new ConversationRepository(storage,()=>`c${++seq}`),drafts=new DraftRepository(new Storage()),finish=latch(),entered=latch();let requests=0;
 const c=new FoundationController({chats,profiles,drafts,uuid:()=>`r${++seq}`,load:async()=>{await chats.load();await drafts.load();},transport:()=>({async post(){requests++;if(requests===1){entered.done();await finish.wait();}return JSON.stringify({choices:[{message:{role:'assistant',content:'fixture reply'},finish_reason:'stop'}]});},cancel(){finish.done();}})});await c.initialize();
 const id=c.snapshot().chat.id;c.draft('first');await c.send();await entered.wait();c.draft('waiting');await c.send();c.draft('next');await c.send();
 const queueIds=c.snapshot().chat.queuedMessages.map(x=>x.id);
 const handoff=latch(),release=latch();let blocked=false;
 storage.beforeWrite=async()=>{const previously=JSON.parse(storage.raw||'{}').conversations?.[0]?.turns?.[0];if(previously?.status==='completed'&&!blocked){blocked=true;handoff.done();await release.wait();}};
 finish.done();await handoff.wait();assert.equal(c.runtime.active(id),false);assert.equal(requests,1);
 return {c,chats,id,release,queueIds,requests:()=>requests};
}
test('manual stop during queued durable-preferences handoff does not send pending text, restores same FIFO contents',async()=>{
 const f=await fixture();try{f.c.stop();}finally{f.release.done();await f.c.runtime.idle();}
 assert.equal(f.requests(),1);assert.equal(f.chats.get(f.id)?.turns.length,1);assert.deepEqual(f.c.snapshot().chat.queuedMessages.map(x=>x.content),['waiting','next']);assert.deepEqual(f.c.snapshot().chat.queuedMessages.map(x=>x.id),f.queueIds);
});
test('background then foreground during queued handoff is not consent to send after resume',async()=>{
 const f=await fixture();try{f.c.foreground(false);f.c.foreground(true);}finally{f.release.done();await f.c.runtime.idle();}
 assert.equal(f.requests(),1);assert.equal(f.chats.get(f.id)?.turns.length,1);assert.deepEqual(f.c.snapshot().chat.queuedMessages.map(x=>x.content),['waiting','next']);assert.deepEqual(f.c.snapshot().chat.queuedMessages.map(x=>x.id),f.queueIds);
});

test('after cancelled handoff only a new explicit queue action resumes the original items',async()=>{
 const f=await fixture();try{f.c.stop();}finally{f.release.done();await f.c.runtime.idle();}
 assert.equal(f.requests(),1);await f.c.steerQueued(f.queueIds[0]);await f.c.runtime.idle();
 assert.equal(f.requests(),3);assert.deepEqual(f.chats.get(f.id)?.turns.map(t=>t.request),['first','waiting','next']);assert.equal(f.c.snapshot().chat.queuedMessages.length,0);
});
