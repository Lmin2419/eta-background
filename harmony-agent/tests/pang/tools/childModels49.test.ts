import assert from 'node:assert/strict';
import { test } from 'node:test';
import { childModels, visibleChildModels } from '../../../entry/src/main/ets/core/pang/tools/childModels';
import { Subagents, childDefaults } from '../../../entry/src/main/ets/core/pang/tools/subagents';
import type { ModelProfile } from '../../../entry/src/main/ets/core/profiles';

function profile(id: string, name: string): ModelProfile {
  return {id,name,model:'shared',models:['shared',id+'-pro'],screenshots:false,allowInsecureHttp:false,baseUrl:'https://example.invalid'};
}

test('F5 overlapping names keep provider identity and the filter intersects model or provider search',()=>{
  const groups=childModels([profile('a','North'),profile('b','South'),{...profile('c','Off'),isEnabled:false}]);
  assert.deepEqual(groups.map(g=>g.id),['a','b']);
  assert.deepEqual(visibleChildModels(groups,'','  ShArEd ').map(g=>g.models),[['shared'],['shared']]);
  assert.deepEqual(visibleChildModels(groups,'b','north'),[]);
  assert.deepEqual(visibleChildModels(groups,'b','sou'),[groups[1]]);
  assert.deepEqual(visibleChildModels(groups,'','A-pro').map(g=>g.models),[['a-pro']]);
  assert.deepEqual(groups[0].models,['shared','a-pro']);
});

test('F5 a failed model change keeps the saved model, retry and follow-primary survive reload',async()=>{
  let persisted='',fail=false;
  const shelf={async read(){return persisted;},async write(raw:string){if(fail)throw Error('write failed');persisted=raw;}};
  const children=new Subagents(shelf);
  const first={...childDefaults(),enabled:true,profile:'a',model:'shared'};
  await children.save(first);
  fail=true;
  await assert.rejects(children.save({...first,profile:'b'}));
  assert.deepEqual(children.snapshot(),first);
  const reopened=new Subagents(shelf);await reopened.load();
  assert.deepEqual(reopened.snapshot(),first);
  fail=false;await reopened.save({...first,profile:'b'});
  await children.load();assert.equal(children.snapshot().profile,'b');
  await children.save({...first,profile:'',model:''});
  await reopened.load();assert.deepEqual(reopened.snapshot(),{...childDefaults(),enabled:true});
});
