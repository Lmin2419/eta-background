import test from 'node:test';
import assert from 'node:assert/strict';
import {ProfileRepository} from '../../entry/src/main/ets/core/profiles';
import {FoundationController} from '../../entry/src/main/ets/core/foundation/controller';
import {ConversationRepository} from '../../entry/src/main/ets/core/conversations';
import {DraftRepository} from '../../entry/src/main/ets/core/drafts';
import {latch} from './support/providerHttpFixture';
class Storage{raw='';fail=false;writes=0;hold?:Promise<void>;async read(){return this.raw;}async write(raw:string){this.writes++;if(this.fail)throw Error('fixture write failed');if(this.hold)await this.hold;this.raw=raw;}}
async function fixture(){
 let seq=0,secureCalls=0;const storage=new Storage(),secure=new Map<string,string>(),secretStore={async put(ref:string,v:string){secureCalls++;secure.set(ref,v);},async get(ref:string){secureCalls++;return secure.get(ref)||'';},async remove(ref:string){secureCalls++;secure.delete(ref);}};
 const profiles=new ProfileRepository(storage,secretStore,()=>`p${++seq}`);await profiles.load();await profiles.ensureBuiltInsMerged();
 const draft={id:'',name:'Fixture',baseUrl:'https://fixture.invalid/v1',model:'fixture',screenshots:false,allowInsecureHttp:false};
 const a=await profiles.save({...draft,extraHeaders:{'x-fixture':'synthetic-header'}},'synthetic-key',true),b=await profiles.save({...draft,name:'Session only'},'synthetic-session',false);
 const ids=()=>profiles.document.profiles.map(p=>p.id);return {profiles,storage,secure,secretStore,secureCalls:()=>secureCalls,ids,a,b,draft};
}
test('explicit full permutation persists through reopen and catalog merge, keeps selection and secure identities, new entries append',async()=>{
 const f=await fixture(),old=f.ids(),selected=f.profiles.document.selectedId,current=f.profiles.document.profiles.slice(),calls=f.secureCalls(),secure=new Map(f.secure);
 const order=[f.b.id,...old.filter(id=>id!==f.b.id)].reverse();assert.notDeepEqual(order,old);
 await f.profiles.reorder(order,old);assert.deepEqual(f.ids(),order);assert.equal(f.profiles.document.selectedId,selected);
 for(const p of current)assert.strictEqual(f.profiles.document.profiles.find(x=>x.id===p.id),p);
 assert.equal(f.secureCalls(),calls);assert.deepEqual(f.secure,secure);assert.ok(!f.storage.raw.includes('synthetic-'));
 assert.equal(await f.profiles.key(f.a),'synthetic-key');assert.equal(await f.profiles.key(f.b),'synthetic-session');
 const reopened=new ProfileRepository(f.storage,f.secretStore,()=> 'new');await reopened.load();await reopened.ensureBuiltInsMerged();assert.deepEqual(reopened.document.profiles.map(p=>p.id),order);assert.equal(reopened.document.selectedId,selected);
 const c=await f.profiles.save({...f.draft,name:'new provider'},'',false);assert.deepEqual(f.ids(),[...order,c.id]);await f.profiles.remove(c.id);assert.deepEqual(f.ids(),order);
});
test('reject incomplete, duplicate, unknown or stale permutations without writes; no-op does not write',async()=>{
 const f=await fixture(),old=f.ids(),writes=f.storage.writes,raw=f.storage.raw,calls=f.secureCalls();
 for(const bad of [old.slice(1),[...old.slice(1),old[1]],[...old.slice(1),'missing'],[...old,'extra']]) await assert.rejects(f.profiles.reorder(bad),/排序无效/);
 await assert.rejects(f.profiles.reorder(old.slice().reverse(),old.slice().reverse()),/列表已变化/);
 await f.profiles.reorder(old,old);assert.equal(f.storage.writes,writes);assert.equal(f.storage.raw,raw);assert.deepEqual(f.ids(),old);assert.equal(f.secureCalls(),calls);
});
test('async persistence leaves published order intact until commit; failure and competing mutations do not change it',async()=>{
 const f=await fixture(),old=f.ids(),order=old.slice().reverse(),raw=f.storage.raw,calls=f.secureCalls();f.storage.fail=true;
 await assert.rejects(f.profiles.reorder(order,old),/fixture write failed/);assert.deepEqual(f.ids(),old);assert.equal(f.storage.raw,raw);
 f.storage.fail=false;const release=latch();f.storage.hold=release.wait();const pending=f.profiles.reorder(order,old);
 try{assert.deepEqual(f.ids(),old);await assert.rejects(f.profiles.remove(f.b.id),/正在保存/);await assert.rejects(f.profiles.reorder(old),/正在保存/);assert.deepEqual(f.ids(),old);}finally{release.done();await pending;}
 assert.deepEqual(f.ids(),order);assert.equal(f.secureCalls(),calls);
});
test('controller exposes explicit full-order action with no request or navigation side effects',async()=>{
 const f=await fixture(),chats=new ConversationRepository(new Storage(),()=> 'conversation'),drafts=new DraftRepository(new Storage());let transportCalls=0;
 const controller=new FoundationController({chats,profiles:f.profiles,drafts,uuid:()=> 'run',transport:()=>{transportCalls++;throw Error('unexpected request');},load:async()=>{await chats.load();await drafts.load();}});
 await controller.initialize();const old=f.ids(),before=controller.snapshot(),order=old.slice().reverse();
 assert.equal(await controller.reorderProviders(order,old),true);assert.deepEqual(controller.snapshot().providers.map(p=>p.id),order);assert.equal(controller.snapshot().selectedProviderId,before.selectedProviderId);assert.deepEqual(controller.snapshot().routes,before.routes);
 assert.equal(await controller.reorderProviders(order.slice(1),order),false);assert.deepEqual(f.ids(),order);assert.equal(transportCalls,0);
});
