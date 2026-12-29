import test from 'node:test';import assert from 'node:assert/strict';
import {characterTags,characterColumns,characterJavaNameHash,characterMonogram,characterMonogramColor,characterMonogramFont,characterTileRows,filteredLocalCharacters} from '../../../entry/src/main/ets/core/pang/library/characterPresentation';
import {PangLocalRoleRepository} from '../../../entry/src/main/ets/core/role/localRoleLibrary';
const roles=['常安','青川','风禾','南山','林舟'].map((name,i)=>({id:`role${i}`,name,description:'synthetic local only'}));
test('fixed Android portrait hash palette and dark shade; Unicode monogram preserves literal name',()=>{
 assert.equal(characterJavaNameHash(' 常安 '),771153);assert.deepEqual(roles.map(r=>characterMonogramColor(r.name,false)),['#BD5634','#6267DE','#AB4CBF','#AB4CBF','#6C63C9']);
 assert.equal(characterMonogramColor('常安',true),'#A64C2E');assert.equal(characterMonogram(' 青川 '),'青');assert.equal(characterMonogram(' local botanist'),'L');assert.equal(characterMonogram('🌿'),'🌿');assert.equal(characterMonogram('  '),'?');
});
test('Android adaptive column rule produces 2 phone, 4 wide, 2 wide-200%, 1 narrow and fixed monogram scale',()=>{
 assert.equal(characterColumns(379,1),2);assert.equal(characterColumns(768,1),4);assert.equal(characterColumns(768,2),2);assert.equal(characterColumns(218,1),1);assert.equal(characterColumns(0,1),2);assert.equal(characterMonogramFont(320,2),characterMonogramFont(160,1));
 const rows=characterTileRows(roles,'',4);assert.deepEqual(rows.map(r=>r.tiles.map(t=>t.kind)),[['role','role','role','role'],['role','create','blank','blank']]);
 const narrow=characterTileRows(roles,'',1);assert.equal(narrow.length,6);assert.deepEqual(characterTileRows([],'',2),[]);
});
test('only literal local name filter, no tag or description execution; preserves supplied records',()=>{
 const before=JSON.stringify(roles);assert.deepEqual(filteredLocalCharacters(roles,' 青 ').map(r=>r.id),['role1']);assert.deepEqual(filteredLocalCharacters(roles,'synthetic'),[]);assert.equal(characterTileRows(roles,'青',2)[0].tiles[1].kind,'blank');assert.equal(JSON.stringify(roles),before);
});
test('actual local CRUD and stale delete guard without altering existing record shape or executing text',async()=>{
 let raw='',seq=0;const storage={async read(){return raw;},async write(v:string){raw=v;}};const repo=new PangLocalRoleRepository(storage,()=>`role${++seq}`);
 const added=await repo.save({name:'local botanist',description:'literal {{user}} text'},null);const edited=await repo.save({name:'local botanist',description:'literal {{user}} text revised'},added.record);
 await assert.rejects(repo.remove(added.record,true));await assert.rejects(repo.remove(edited.record,false));assert.equal(JSON.parse(raw).roles[0].description,'literal {{user}} text revised');
 const opened=new PangLocalRoleRepository(storage,()=> 'unused');assert.deepEqual(await opened.list(),edited.records);await opened.remove(edited.record,true);assert.deepEqual(await opened.list(),[]);
});

test('copy display name uses exact pinned Android formatting when the native formatting API is unavailable',async()=>{
 const {characterDuplicateCopyName}=await import('../../../entry/src/main/ets/core/pang/library/characterPresentation');
 const {readFileSync}=await import('node:fs');
 const name='Literal $& %1$s';
 for(const [resourceLocale,locale] of [['base','zh-Hans'],['en_US','en'],['zh_Hant','zh-Hant']]){
   const data=JSON.parse(readFileSync(new URL(`../../../entry/src/main/resources/${resourceLocale}/element/pang_line_library.json`,import.meta.url),'utf8'));
   const template=data.string.find((item:{name:string,value:string})=>item.name==='character_duplicate_name').value as string;
   const expected=template.replace('%1$s',()=>name);
   assert.equal(characterDuplicateCopyName(name,locale,''),expected);
   assert.equal(characterDuplicateCopyName(name,locale,template),expected);
   assert.equal(characterDuplicateCopyName(name,locale,expected),expected);
   assert.equal(characterDuplicateCopyName(name,locale,'unsupported mock'),expected);
   // A native resource result is authoritative even when the configured locale is absent.
   assert.equal(characterDuplicateCopyName(name,'',expected),expected);
 }
 assert.equal(characterDuplicateCopyName(name,'default',''),null);
 assert.equal(characterDuplicateCopyName(name,'ja','unsupported mock'),null);
 assert.equal(characterDuplicateCopyName(name,'en-US',''),name+' Copy');
 assert.equal(characterDuplicateCopyName(name,'zh-TW',''),name+' 副本');
});

test('Card captions use the first two labels while search can still find the third. Missing metadata is safe',()=>{
 const role={...roles[0],cardJson:JSON.stringify({data:{tags:['alpha','beta','gamma']}})};
 assert.deepEqual(characterTags(role).slice(0,2),['alpha','beta']);
 assert.equal(filteredLocalCharacters([role],'gamma')[0],role);
 assert.deepEqual(characterTags({...role,cardJson:'{'}),[]);
 assert.deepEqual(characterTags({...role,cardJson:'{"data":{"tags":[null,4]}}'}),[]);
});
