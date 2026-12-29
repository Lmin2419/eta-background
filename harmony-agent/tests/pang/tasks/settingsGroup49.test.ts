import test from 'node:test';
import assert from 'node:assert/strict';
import {availableShellSettingRows,searchSettings} from '../../../entry/src/main/ets/core/pang/shell/settingsCategories';

test('SettingsGroup resolves localized run indicator words only when the appearance page is wired',()=>{
 const key='run_indicators_title';
 const labels:Record<string,string>={settings_words_run_indicators:'Dynamic island, edge light, 边光、屏幕流光',run_indicators_title:'运行提示'};
 function matches(appearance:boolean,query:string){
   const available=availableShellSettingRows({appearance,memory:false,language:false,runIndicators:true});
   return searchSettings(available,query,k=>labels[k]??'').flatMap(c=>c.sections.flatMap(s=>s.rows));
 }
 for(const q of ['运行提示','dYnamic island',' Edge  LIGHT ','边 光','屏幕流光']){
   assert.deepEqual(matches(true,q),[key]);assert.deepEqual(matches(false,q),[]);
 }
});

import {readFileSync} from 'node:fs';
test('real localized Android words reach the run indicator row with the same whitespace and case rules',()=>{
 const available=availableShellSettingRows({appearance:true,memory:false,language:false,runIndicators:true});
 for(const [locale,query] of [['base','边光'],['en_US','Dynamic island'],['zh_Hant','邊光']]){
   const rows=JSON.parse(readFileSync('entry/src/main/resources/'+locale+'/element/pang_string.json','utf8')).string as {name:string;value:string}[];
   const label=(k:string)=>rows.find(row=>row.name===k)?.value||'';
   const result=searchSettings(available,query,label).flatMap(c=>c.sections.flatMap(s=>s.rows));
   assert.ok(result.includes('run_indicators_title'),locale);
 }
});

test('appearance without a run-indicator route does not expose an unconnected row',()=>{
 const available=availableShellSettingRows({appearance:true,memory:false,language:false,runIndicators:false});
 assert.equal(available.includes('run_indicators_title'),false);
});
