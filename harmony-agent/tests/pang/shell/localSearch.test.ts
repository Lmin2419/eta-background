import assert from 'node:assert/strict';
import test from 'node:test';
import { localConversationSearch,visibleLocalSearchRows,authoritativeLocalSearchRows } from '../../../entry/src/main/ets/core/pang/shell/localSearch';
import { availableShellSettingRows } from '../../../entry/src/main/ets/core/pang/shell/settingsCategories';
const rows=[
  {id:'old',title:'alpha',preview:'one',updatedAt:1,count:1},
  {id:'new',title:'Beta',preview:'alpha',updatedAt:2,count:1,archived:true},
  {id:'third',title:'alpha',preview:'three',updatedAt:3,count:1},
  {id:'fourth',title:'alpha',preview:'four',updatedAt:4,count:1},
  {id:'unrelated',title:'gamma',preview:'unrelated',updatedAt:5,count:1},
];
test('manual local query matches existing local title/preview, includes archives, never dumps empty query',()=>{
  assert.deepEqual(localConversationSearch(rows,'  ALPHA ').map(row=>row.id),['fourth','third','new','old']);
  assert.deepEqual(localConversationSearch(rows,' '),[]);
  assert.deepEqual(localConversationSearch(rows,'unavailable'),[]);
  assert.equal(rows[0].id,'old');
  assert.deepEqual(visibleLocalSearchRows(localConversationSearch(rows,'alpha'),false).map(row=>row.id),['fourth','third','new']);
  assert.equal(visibleLocalSearchRows(localConversationSearch(rows,'alpha'),true).length,4);
});
test('local settings availability is accurate and does not infer missing ports',()=>{
  assert.deepEqual(availableShellSettingRows({memory:false,appearance:false,language:false}),['ui_model_provider_e8c7f5','ui_about_version_title']);
  assert.deepEqual(availableShellSettingRows({memory:true,appearance:true,language:true}),['ui_model_provider_e8c7f5','ui_about_version_title','ui_memory_b55ff5','appearance_title','appearance_turn_stats','settings_language']);
});

test('authoritative existing full-text result is retained only for exact manual query and readiness',()=>{
  assert.deepEqual(authoritativeLocalSearchRows([rows[0]],'body-only','body-only',true).map(row=>row.id),['old']);
  assert.deepEqual(authoritativeLocalSearchRows(rows,'new','old',true),[]);
  assert.deepEqual(authoritativeLocalSearchRows(rows,'','',true),[]);
  assert.deepEqual(authoritativeLocalSearchRows(rows,'new','new',false),[]);
});
