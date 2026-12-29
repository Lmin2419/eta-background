// Ported from ui/screens/subagent/SubagentSettingsScreen.kt and ui/model/AgentModelPickerUiState.kt.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { auxiliaryGroups, matchingAuxiliaryGroups } from '../../../entry/src/main/ets/core/pang/chat/auxiliaryModelPicker';
import { ModelProfile } from '../../../entry/src/main/ets/core/profiles';

function profile(id:string,name:string):ModelProfile{
  return {id,name,model:'tiny-1',models:['tiny-1','tiny-2','tiny-3'],baseUrl:'https://example.org',
    screenshots:false,allowInsecureHttp:false,metadata:[
      {id:'tiny-1',name:'First',source:'custom'},
      {id:'tiny-2',name:'Second',source:'custom',enabled:false}
    ]};
}
test('Shared picker resolves provider, alias and ID together, omitting disabled models and providers',()=>{
  const groups=auxiliaryGroups([profile('one','North'),profile('two','South'),{...profile('three','West'),isEnabled:false}]);
  assert.deepEqual(groups.map(g=>g.id),['one','two']);
  assert.deepEqual(groups[0].options.map(o=>o.name),['First','tiny-3']);
  assert.deepEqual(matchingAuxiliaryGroups(groups,'tiny1 north FIRST','')[0].options.map(o=>o.key),['one:tiny-1']);
  assert.deepEqual(matchingAuxiliaryGroups(groups,' first ','two')[0].options.map(o=>o.key),['two:tiny-1']);
  assert.deepEqual(matchingAuxiliaryGroups(groups,'North','two'),[]);
  assert.deepEqual(matchingAuxiliaryGroups(groups,'Second',''),[]);
  assert.deepEqual(matchingAuxiliaryGroups(groups,'',''),groups);
});
