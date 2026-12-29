import test from 'node:test';
import assert from 'node:assert/strict';
import {ToolSettingsStore} from '../../../entry/src/main/ets/core/pang/tools/toolSettings';
import {availableShellSettingRows} from '../../../entry/src/main/ets/core/pang/shell/settingsCategories';
import {productTools} from '../../../entry/src/main/ets/core/foundation/productTools';
import {chatToolNames} from '../../../entry/src/main/ets/core/foundation/chatTools';
import {tool} from '../../../entry/src/main/ets/core/model';
import {RunControl} from '../../../entry/src/main/ets/core/types';

function fixture(){
 let raw='',failed=false,sequence=0;
 const secrets=new Map<string,string>();
 const repo=()=>new ToolSettingsStore({read:async()=>raw,write:async value=>{if(failed)throw Error('disk');raw=value;}},
  {put:async(k,v)=>{secrets.set(k,v);},get:async k=>secrets.get(k)||'',remove:async k=>{secrets.delete(k);}},()=>String(++sequence));
 return {repo,stored:()=>raw,fail:()=>{failed=true;},secrets,damage:()=>{raw=raw.replace('"browserToolsEnabled":false','"browserToolsEnabled":"false"');}};
}
test('web master hides all definitions and rejects child dispatch without forgetting individual choices or credentials',async()=>{
 const f=fixture(),store=f.repo(),draft=store.snapshot();
 assert.equal(store.browserEnabled,true);
 draft.disabled=['web_fetch','file_delete'];draft.search.key='fixture-only';
 await store.save(draft);
 const alias=[...f.secrets.keys()];
 await store.setBrowserEnabled(false);
 assert.deepEqual([...f.secrets.keys()],alias);assert.doesNotMatch(f.stored(),/fixture-only/);
 const reopened=f.repo();await reopened.load();
 assert.equal(reopened.browserEnabled,false);
 assert.deepEqual(reopened.snapshot().disabled,draft.disabled);
 assert.deepEqual(reopened.snapshot().search,draft.search);
 const ops=['browser_open','browser_read','browser_snapshot','browser_click','browser_batch','browser_readable','browser_input','browser_scroll'];
 let calls=0;
 const active=productTools({post:async()=>{calls++;return '';},cancel(){}},
  {foreground:()=>true,calendar:async()=>1,status:async()=>'',contact:async()=>'',location:async()=>''},
  {list:async()=>[],read:async()=>'',write:async()=>{},remove:async()=>{}},async()=>true,
  [{definitions:ops.map(name=>tool(name,name,{},[])),device:{execute:async()=>{calls++;return {ok:true};},invalidate(){}}}],
  await reopened.resolvedRuntime());
 const names=chatToolNames(active.definitions);
 assert.ok(names.includes('time_now'));
 for(const name of [...ops,'web_search','web_fetch','browser_use']){
  assert.ok(!names.includes(name),name);assert.equal((await active.device.execute(name,{},new RunControl())).ok,false);
 }
 assert.equal(calls,0);
 await reopened.setBrowserEnabled(true);
 assert.deepEqual(reopened.runtime().disabled,draft.disabled);
 assert.equal(reopened.browserEnabled,true);
});
test('concurrent web editor writes cannot revert a group change and failure retains the last persisted value',async()=>{
 const f=fixture(),store=f.repo(),old=store.snapshot();
 old.disabled=['file_read'];
 await Promise.all([store.setBrowserEnabled(false),store.save(old)]);
 assert.equal(store.browserEnabled,false);
 assert.deepEqual(store.snapshot().disabled,old.disabled);
 f.fail();await assert.rejects(store.setBrowserEnabled(true),/disk/);
 assert.equal(store.browserEnabled,false);
 const reopened=f.repo();await reopened.load();
 assert.equal(reopened.browserEnabled,false);
 f.damage();await assert.rejects(reopened.load(),/INVALID_TOOL/);
 assert.equal(reopened.browserEnabled,false);
 assert.ok(reopened.disabledTools().includes('browser_use'));
 await assert.rejects(reopened.setBrowserEnabled(true),/NOT_LOADED/);
});
test('settings only exposes the group when the tool settings store is present',()=>{
 const config={memory:false,appearance:false,language:false};
 const key='ui_enable_web_browsing_tools_8b6b03';
 assert.ok(!availableShellSettingRows(config).includes(key));
 assert.ok(availableShellSettingRows({...config,browserTools:true}).includes(key));
});
