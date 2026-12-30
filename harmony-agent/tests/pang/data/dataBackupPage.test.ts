import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {backupNoticeDuration} from '../../../entry/src/main/ets/core/pang/data/backupNotice';
import {linePageDeclaration} from '../../../entry/src/main/ets/core/pang/base/linePages';
import {availableSettingsCategories,availableShellSettingRows} from '../../../entry/src/main/ets/core/pang/shell/settingsCategories';

test('DataBackup is an actual settings page, replaces legacy direct entries while mounting their real existing behavior',()=>{
 const route=linePageDeclaration('DataBackup');assert.equal(route?.line,'data');assert.equal(route?.settingsRow,'data_backup_title');
 const rows=availableShellSettingRows({memory:false,appearance:false,language:false,localBackup:true,localImport:true,linePages:true});
 const about=availableSettingsCategories(rows).find(c=>c.key==='About')!;const entries=about.sections.flatMap(g=>g.rows);
 assert.ok(entries.includes('data_backup_title'));assert.ok(!entries.includes('pang_backup_inventory_title'));assert.ok(!entries.includes('pang_import_title'));
 const root=new URL('../../../entry/src/main/',import.meta.url),src=(f:string)=>readFileSync(new URL(f,root),'utf8');
 assert.match(src('ets/ui/pang/data/DataPages.ets'),/DataBackupScreen\(/);
 const page=src('ets/ui/pang/data/DataBackupScreen.ets');
 assert.match(page,/PangBackupInventoryScreen\(/);assert.match(page,/LocalConversationImportScreen\(/);
 assert.match(page,/this\.childCanLeave&&!this\.childCanLeave\(\)/);
 assert.match(page,/this\.controller\?\.navigation\.linePages\.onBack/);
 assert.doesNotMatch(page,/restoreBackup|restoreAll|exportBackup|fileIo|fetch\(|Web\(|Mcp|tool\(/);
 assert.match(src('ets/ui/eta/pages/import/LocalConversationImportScreen.ets'),/this\.attachCanLeave\(\(\)=>!this\.saving\)/);
 const scenario=JSON.parse(readFileSync(new URL('../../ui/41-pang-backup-inventory-entry.json',import.meta.url),'utf8'));
 assert.ok(scenario.steps.some((s:{tap?:{id?:string}})=>s.tap?.id==='pang-settings-row-data_backup_title'));
 assert.ok(scenario.steps.some((s:{expectMissing?:{text?:string}})=>s.expectMissing?.text==='恢复备份'));
});

test('backup status preserves normal reading time and allows for enlarged text and screen readers',()=>{
  assert.equal(backupNoticeDuration(1,()=>false),4000);
  assert.equal(backupNoticeDuration(0.8,()=>false),4000);
  assert.equal(backupNoticeDuration(NaN,()=>false),4000);
  assert.equal(backupNoticeDuration(2,()=>false),8000);
  assert.equal(backupNoticeDuration(2,()=>true),10000);
  assert.equal(backupNoticeDuration(3,()=>true),12000);
  assert.equal(backupNoticeDuration(1.5,()=>{throw Error('service unavailable');}),6000);
});
