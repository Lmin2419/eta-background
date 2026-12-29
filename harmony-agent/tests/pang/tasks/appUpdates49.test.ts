import test from 'node:test';
import assert from 'node:assert/strict';
import {checkForUpdate,latestHarmonyRelease,PANG_SOURCE_URL} from '../../../entry/src/main/ets/core/pang/shell/appUpdate';

const candidate=(code:number,name='pang.hap')=>{
 const tag_name='etax-'+code+'-cafe42';
 return {tag_name,html_url:PANG_SOURCE_URL+'/releases/tag/'+tag_name,prerelease:true,draft:false,assets:[{name,state:'uploaded'}]};
};
test('update check ignores Android packages, drafts, plugin tags, external URLs and incomplete uploads',()=>{
 const entry=candidate(2026122901);
 const list=[candidate(2026111657,'Pangxiaopang-3.3.5-2026111657.apk'),{...entry,draft:true},
  {...entry,html_url:PANG_SOURCE_URL+'.other/releases/tag/'+entry.tag_name},
  {...entry,tag_name:'bridge-2026122901-cafe42'},candidate(2026122901,'bridge.hap'),
  {...entry,assets:[{name:'pang.hap',state:'open'}]},null];
 assert.equal(latestHarmonyRelease(JSON.stringify(list)),undefined);
 list.push(candidate(2026122901,'pang-native.hap'),candidate(2026122904),candidate(2026122903));
 assert.deepEqual(latestHarmonyRelease(JSON.stringify(list)),{versionCode:2026122904,url:candidate(2026122904).html_url});
});
test('check distinguishes no compatible package, available, installed and rejected metadata',async()=>{
 let body='[]',version=90040;
 const source={installedCode:()=>version,releases:async()=>body};
 assert.equal((await checkForUpdate(source)).kind,'noHarmonyPackage');
 body=JSON.stringify([candidate(2026122901)]);
 assert.equal((await checkForUpdate(source)).kind,'available');
 version=2026122901;assert.equal((await checkForUpdate(source)).kind,'latest');
 version++;assert.equal((await checkForUpdate(source)).kind,'latest');
 body='{}';await assert.rejects(checkForUpdate(source),/INVALID_RELEASE_LIST/);
 body='[';await assert.rejects(checkForUpdate(source),SyntaxError);
 version=0;await assert.rejects(checkForUpdate(source),/INVALID_INSTALLED_VERSION/);
 await assert.rejects(checkForUpdate({installedCode:()=>90040,releases:async()=>{throw Error('offline');}}),/offline/);
});
