import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {localCompactionSettingsPreviewController} from '../../../entry/src/main/ets/core/foundation/localCompactionSettingsPreviewFixture';
import {localMemoryPreviewController} from '../../../entry/src/main/ets/core/foundation/localMemoryPreviewFixture';
import {availableShellSettingRows,localSettingEntryCategory} from '../../../entry/src/main/ets/core/pang/shell/settingsCategories';
import {linePageForSettingRow} from '../../../entry/src/main/ets/core/pang/base/linePages';

test('actual settings route only appears with the existing local preference repository',async()=>{
 const base={memory:false,appearance:false,language:false,linePages:true};
 assert.ok(!availableShellSettingRows(base).includes('compaction_settings_title'));
 assert.ok(availableShellSettingRows({...base,runtimePreferences:true}).includes('compaction_settings_title'));
 assert.equal(linePageForSettingRow('compaction_settings_title'),'ContextCompactionSettings');
 assert.equal(localSettingEntryCategory('compaction_settings_title'),'Conversation');
 const without=localMemoryPreviewController();await without.initialize();
 assert.equal(without.openLinePage('ContextCompactionSettings'),false);
});
test('existing local auto-compaction switch persists explicitly with no model request, not a manual compaction command',async()=>{
 const fixture=localCompactionSettingsPreviewController(),c=fixture.controller;await c.initialize();
 assert.equal(fixture.receipt(),'auto=true;writes=0;requests=0');
 c.navigate('settings');c.openSettingsCategory('Conversation');
 assert.equal(c.openLinePage('ContextCompactionSettings','unexpected'),false);
 assert.equal(c.openLinePage('ContextCompactionSettings'),true);
 await c.updateRuntimePreferences({autoCompactionEnabled:false});
 assert.equal(fixture.receipt(),'auto=false;writes=1;requests=0');
 c.back();assert.deepEqual(c.snapshot().localPanel,{kind:'settingsCategory',category:'Conversation'});
 assert.equal(c.openLinePage('ContextCompactionSettings'),true);
 assert.equal(c.snapshot().runtimePreferences.autoCompactionEnabled,false);
 await c.updateRuntimePreferences({autoCompactionEnabled:true});
 assert.equal(fixture.receipt(),'auto=true;writes=2;requests=0');
 const root=new URL('../../../entry/src/main/ets/',import.meta.url);
 const view=readFileSync(new URL('ui/pang/chat/PangContextCompactionSettings.ets',root),'utf8');
 assert.match(view,/updateRuntimePreferences\(\{autoCompactionEnabled:enabled\}\)/);
 assert.match(view,/compaction_settings_background/);
 assert.doesNotMatch(view,/\.send\(|\.request\(|\.compact\(|\.execute\(/);
 assert.match(readFileSync(new URL('ui/pang/chat/ChatPages.ets',root),'utf8'),/ContextCompactionSettings.*PangContextCompactionSettings/);
});
