import test from 'node:test';
import assert from 'node:assert/strict';
import { PangLocalRoleRepository, validLocalRoleDraft } from '../entry/src/main/ets/core/role/localRoleLibrary';

function fixture(initial=''){
 let raw=initial,writes=0,seq=0,fail=false;
 const storage={read:async()=>raw,write:async(value:string)=>{if(fail)throw Error('synthetic failure');raw=value;writes++;}};
 return {storage,repo:new PangLocalRoleRepository(storage,()=>String(++seq)),raw:()=>raw,writes:()=>writes,fail:(value:boolean)=>{fail=value;}};
}
test('manual add and edit commit one independent local document and survive new repository reads',async()=>{
 const f=fixture();
 const draft={name:'  Synthetic botanist  ',description:'<script>inert</script>\nNo model binding'};
 const added=await f.repo.save(draft,null);
 assert.equal(added.record.name,'Synthetic botanist');assert.equal(added.records.length,1);
 assert.equal(f.writes(),1);
 const reopened=new PangLocalRoleRepository(f.storage,()=> 'new-id');
 assert.deepEqual(await reopened.list(),[added.record]);
 const edited=await reopened.save({name:'Synthetic botanist',description:'edited'},added.record);
 assert.equal(edited.record.id,added.record.id);assert.equal(edited.record.description,'edited');assert.equal(f.writes(),2);
 assert.deepEqual(await f.repo.list(),[edited.record]);
});
test('failed save, stale edit and unconfirmed/stale delete cannot alter committed records',async()=>{
 const f=fixture();
 const first=(await f.repo.save({name:'Fixture',description:'initial'},null)).record;
 const initial=f.raw();
 f.fail(true);await assert.rejects(f.repo.save({name:'New',description:''},null));assert.equal(f.raw(),initial);
 f.fail(false);
 await assert.rejects(f.repo.remove(first,false));assert.equal(f.raw(),initial);
 const edited=(await f.repo.save({name:'Fixture',description:'new'},first)).record;
 const current=f.raw();
 await assert.rejects(f.repo.save({name:'Obsolete',description:''},first));
 await assert.rejects(f.repo.remove(first,true));assert.equal(f.raw(),current);
 f.fail(true);await assert.rejects(f.repo.remove(edited,true));assert.equal(f.raw(),current);
 f.fail(false);assert.deepEqual(await f.repo.remove(edited,true),[]);assert.deepEqual(await f.repo.list(),[]);
});
test('invalid existing document fails closed and no overwrite, bounds, collisions or invalid input',async()=>{
 for(const initial of ['invalid','{"version":2,"roles":[]}','{"version":1,"roles":[],"extra":"ignored?"}','{"version":1,"roles":[{"id":"x","name":"A","description":""},{"id":"x","name":"B","description":""}]}']){
  const f=fixture(initial);await assert.rejects(f.repo.list());await assert.rejects(f.repo.save({name:'Valid',description:''},null));assert.equal(f.writes(),0);assert.equal(f.raw(),initial);
 }
 const f=fixture();
 assert.equal(validLocalRoleDraft({name:'',description:''}),false);
 assert.equal(validLocalRoleDraft({name:'x',description:'\u0000'}),false);
 assert.equal(validLocalRoleDraft({name:'x'.repeat(81),description:''}),false);
 assert.equal(validLocalRoleDraft({name:'x',description:'x'.repeat(2001)}),false);
 await assert.rejects(f.repo.save({name:'',description:''},null));assert.equal(f.writes(),0);
 const repo=new PangLocalRoleRepository(f.storage,()=> 'fixed');
 await repo.save({name:'First',description:''},null);
 await assert.rejects(repo.save({name:'Collision',description:''},null));assert.equal((await repo.list()).length,1);
});
test('single instance serializes concurrent independent additions without losing earlier records',async()=>{
 const f=fixture();
 await Promise.all([f.repo.save({name:'A',description:''},null),f.repo.save({name:'B',description:''},null)]);
 assert.deepEqual((await f.repo.list()).map(r=>r.name),['A','B']);
});

test('mixed-case role name and description round-trip byte-for-byte, independently of Previewer input limits',async()=>{
 const f=fixture(),draft={name:'MiXeD Case',description:'Synthetic UPPER and lower\nLine Two'};
 const result=await f.repo.save(draft,null);
 const reopened=new PangLocalRoleRepository(f.storage,()=> 'reopened');
 assert.equal(result.record.name,draft.name);
 assert.equal(result.record.description,draft.description);
 assert.deepEqual(await reopened.list(),[{id:result.record.id,...draft}]);
});
