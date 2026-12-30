import test from 'node:test';
import assert from 'node:assert/strict';
import { ModelPresetRepository } from '../../../entry/src/main/ets/core/pang/model/modelPresets';

test('a valid preset identifier longer than 100 characters survives creation, editing, reopening and deletion',async()=>{
  let raw='';
  const id='restored-'+('long-model-preset-'.repeat(14));
  const store={read:async()=>raw,write:async(value:string)=>{raw=value;}};
  const open=()=>new ModelPresetRepository(store,()=>id);
  const target={profileId:'profile',modelId:'model',effort:null};
  const [saved]=await open().add('name',target,()=>true);
  assert.equal(saved.id,id);
  const [changed]=await open().rename(saved,'changed');
  assert.deepEqual(await open().list(),[{id,name:'changed',...target}]);
  const previous=raw;
  await assert.rejects(open().add('duplicate',target,()=>true),/id invalid/);
  assert.equal(raw,previous);
  await open().delete(changed,true);assert.deepEqual(await open().list(),[]);
  for(const invalid of ['','id\nnot-ok','with space']){
    await assert.rejects(new ModelPresetRepository(store,()=>invalid).add('invalid',target,()=>true),/id invalid/);
  }
});
