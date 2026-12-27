import test from 'node:test';
import assert from 'node:assert/strict';
import {PangLocalRoleRepository} from '../../../entry/src/main/ets/core/role/localRoleLibrary';
import {characterTileRows,filteredLocalCharacters} from '../../../entry/src/main/ets/core/pang/library/characterPresentation';

function fixture(initial=''){
 let raw=initial,writes=0,seq=0,fail=false;
 const storage={read:async()=>raw,write:async(value:string)=>{if(fail)throw Error('synthetic failure');raw=value;writes++;}};
 return {storage,repo:new PangLocalRoleRepository(storage,()=>String(++seq)),raw:()=>raw,writes:()=>writes,fail:(value:boolean)=>{fail=value;}};
}
test('favorite is optional v1 local metadata, persists across reopen, edits, duplicates and returns to original stored shape when cleared',async()=>{
 const f=fixture(JSON.stringify({version:1,roles:[{id:'old',name:'Old role',description:'literal text'}]}));
 const old=(await f.repo.list())[0],before=f.raw();
 assert.deepEqual(old,{id:'old',name:'Old role',description:'literal text'});assert.equal(f.writes(),0);
 const favorite=(await f.repo.toggleFavorite(old)).record;
 assert.deepEqual(favorite,{...old,favorite:true});
 assert.deepEqual(JSON.parse(f.raw()),{version:1,roles:[favorite]});
 const reopened=new PangLocalRoleRepository(f.storage,()=> 'copy');
 assert.deepEqual(await reopened.list(),[favorite]);
 const edited=(await reopened.save({name:'Renamed role',description:'literal revised'},favorite)).record;
 assert.deepEqual(edited,{...favorite,name:'Renamed role',description:'literal revised'});
 const copied=await reopened.duplicate(edited,'Renamed role Copy');
 assert.deepEqual(copied.record,{...edited,id:'copy',name:'Renamed role Copy'});
 assert.deepEqual(await reopened.remove(copied.record,true),[edited]);
 const cleared=(await reopened.toggleFavorite(edited)).record;
 const {favorite:_,...withoutFavorite}=edited;
 assert.deepEqual(cleared,withoutFavorite);
 assert.deepEqual(JSON.parse(f.raw()),{version:1,roles:[withoutFavorite]});
 assert.notEqual(f.raw(),before);
 assert.deepEqual(await f.repo.list(),[withoutFavorite]);
});

test('stale favorite changes cannot be applied to changed record; failed writes and malformed favorite values fail closed',async()=>{
 const f=fixture();
 const original=(await f.repo.save({name:'First',description:'notes'},null)).record;
 const favorited=(await f.repo.toggleFavorite(original)).record;
 const raw=f.raw(),writes=f.writes();
 await assert.rejects(f.repo.toggleFavorite(original));
 await assert.rejects(f.repo.save({name:'Stale',description:'notes'},original));
 await assert.rejects(f.repo.duplicate(original,'Stale Copy'));
 await assert.rejects(f.repo.remove(original,true));
 f.fail(true);await assert.rejects(f.repo.toggleFavorite(favorited));f.fail(false);
 assert.equal(f.raw(),raw);assert.equal(f.writes(),writes);
 assert.deepEqual(await f.repo.list(),[favorited]);
 for(const invalid of ['yes',1,null]){
  const initial=JSON.stringify({version:1,roles:[{id:'x',name:'Role',description:'',favorite:invalid}]});
  const bad=fixture(initial);
  await assert.rejects(bad.repo.list());await assert.rejects(bad.repo.save({name:'New',description:''},null));
  assert.equal(bad.writes(),0);assert.equal(bad.raw(),initial);
 }
});

test('favorites move first within a name search without reordering stored records or fabricating recency; tile keys change with displayed state',()=>{
 const roles=[{id:'a',name:'Role A',description:'A'},{id:'b',name:'Role B',description:'B'}, {id:'c',name:'Role C',description:'C'}];
 const initial=JSON.stringify(roles);
 assert.deepEqual(filteredLocalCharacters(roles,'role').map(r=>r.id),['a','b','c']);
 const favorite=[roles[0],{...roles[1],favorite:true},roles[2]];
 assert.deepEqual(filteredLocalCharacters(favorite,'ROLE').map(r=>r.id),['b','a','c']);
 assert.deepEqual(filteredLocalCharacters(favorite,'Role C').map(r=>r.id),['c']);
 assert.equal(JSON.stringify(roles),initial);
 const old=characterTileRows(roles,'Role B',2)[0],newer=characterTileRows(favorite,'Role B',2)[0];
 assert.notEqual(old.key,newer.key);assert.notEqual(old.tiles[0].key,newer.tiles[0].key);
 assert.equal(newer.tiles[0].record?.favorite,true);
});
