import assert from 'node:assert/strict';
import test from 'node:test';
import {settingsActivity,defaultModelPresentation} from '../../../entry/src/main/ets/core/pang/shell/settingsActivity';
import {ProfileRepository} from '../../../entry/src/main/ets/core/profiles';

test('settings count local day boundaries, current activity and desktop rows independently',()=>{
  const midnight=new Date(2026,6,8).getTime();
  const chat=(id:string,updatedAt:number,archived=false)=>({id,title:id,preview:'',updatedAt,archived,count:2});
  const counts=settingsActivity([chat('a',midnight),chat('b',midnight-1),chat('c',midnight+3,true)],id=>id==='b',
    [{updatedAt:midnight-1},{updatedAt:midnight},{updatedAt:midnight+4}],midnight+42);
  assert.deepEqual(counts,{today:1,running:1,desktop:2});
  assert.deepEqual(settingsActivity([],()=>false,[]),{today:0,running:0,desktop:0});
});
function fixture(){
  const p={name:'Example',baseUrl:'https://example.invalid/v1',screenshots:false,allowInsecureHttp:false,
    model:'one',models:['two','disabled'],metadata:[{id:'disabled',name:'disabled',source:'custom',enabled:false}]};
  let data=JSON.stringify({selectedId:'a',profiles:[{...p,id:'a'},{...p,id:'b'},{...p,id:'hidden',isEnabled:false}]});
  let failed=false;
  return {open:()=>new ProfileRepository({async read(){return data;},async write(s){if(failed)throw Error('disk full');data=s;}},
    {async put(){throw Error('unexpected key mutation');},async remove(){throw Error('unexpected removal');},async get(){return '';}},
    ()=>{throw Error('unexpected new profile');}),fail:(value:boolean)=>{failed=value;}};
}
test('choosing a default persists the pair, keeps the previous option and does not rotate credentials',async()=>{
  const disk=fixture(),repo=disk.open();await repo.load();
  await repo.selectDefaultModel('b','two');
  const next=await disk.open().load();
  assert.equal(next.selectedId,'b');
  assert.equal(next.profiles[0].model,'one');
  assert.equal(next.profiles[1].model,'two');
  assert.ok(next.profiles[1].models?.includes('one'));
  await repo.selectDefaultModel('b','one');
  assert.equal((await disk.open().load()).profiles[1].model,'one');
});
test('a stale disabled choice or failed write retains both old values, retry can succeed',async()=>{
  const disk=fixture(),repo=disk.open();await repo.load();
  for(const [id,model] of [['unknown','one'],['hidden','one'],['b','disabled'],['b','missing']]){
    await assert.rejects(repo.selectDefaultModel(id,model));
  }
  disk.fail(true);
  await assert.rejects(repo.selectDefaultModel('b','two'),/disk full/);
  assert.equal(repo.document.selectedId,'a');
  assert.equal(repo.document.profiles[1].model,'one');
  assert.equal((await disk.open().load()).selectedId,'a');
  disk.fail(false);
  await repo.selectDefaultModel('b','two');
  assert.equal((await disk.open().load()).selectedId,'b');
});

test('SettingsHome uses the Android 8-option menu boundary without hiding models',()=>{
  assert.equal(defaultModelPresentation(0),'providers');
  for(let i=1;i<=8;i++)assert.equal(defaultModelPresentation(i),'menu');
  for(const count of [9,50,200,1000])assert.equal(defaultModelPresentation(count),'sheet');
});
