import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { classifyOwnAppExit, LocalDiagnosticExitRuntime, LocalExitCategory, localDiagnosticReport } from '../../../entry/src/main/ets/core/diagnostic/localReport';

test('OS LastExitReason categories are fixed and ordinary exits are not falsely labeled crashes',()=>{
 const expected: LocalExitCategory[]=['unknown','notResponding','normal','nativeCrash','jsError','notResponding','resourceControl','resourceControl','upgrade','userRequest','signal'];
 assert.deepEqual(expected.map((_,i)=>classifyOwnAppExit(i)),expected);
 for(const invalid of [undefined,NaN,Infinity,-1,2.2,11,999,'4' as unknown as number])assert.equal(classifyOwnAppExit(invalid),'unknown');
});
test('only the latest OS category is retained in memory, never raw value or previous category',()=>{
 assert.equal(LocalDiagnosticExitRuntime.read(),undefined);
 LocalDiagnosticExitRuntime.capture(4);
 assert.equal(LocalDiagnosticExitRuntime.read(),'jsError');
 LocalDiagnosticExitRuntime.capture(2);
 assert.equal(LocalDiagnosticExitRuntime.read(),'normal');
 LocalDiagnosticExitRuntime.capture(undefined);
 assert.equal(LocalDiagnosticExitRuntime.read(),'unknown');
});
test('report labels the current safe mode independently of the localized optional last exit category',()=>{
 const args=['1.2.3',1,true,false] as const;
 const labeled=localDiagnosticReport(...args,'en','normal').report;
 assert.match(labeled,/System-reported last exit category for this app: Classified as normal exit/);
 assert.match(labeled,/^Repeated-crash safe mode: Inactive$/m);
 assert.match(localDiagnosticReport(...args,'en','nativeCrash',true).report,/^Repeated-crash safe mode: Active$/m);
 assert.match(localDiagnosticReport(...args,'zh-Hans','jsError',true).report,/^连续崩溃安全模式：已进入$/m);
 assert.match(localDiagnosticReport(...args,'zh-Hant','unknown',false).report,/^連續崩潰安全模式：未進入$/m);
 const malformed=localDiagnosticReport(...args,'en','normal','synthetic secret' as unknown as boolean).report;
 assert.match(malformed,/^Repeated-crash safe mode: Unavailable$/m);
 assert.doesNotMatch(malformed,/synthetic secret/);
 assert.match(labeled,/single system-reported exit category/);
 assert.match(localDiagnosticReport(...args,'zh-Hans','nativeCrash').report,/系统报告的本应用上次退出类别: 原生崩溃/);
 assert.match(localDiagnosticReport(...args,'zh-Hant','jsError').report,/系統回報的本應用上次退出類別: JS 異常/);
 assert.match(localDiagnosticReport(...args,'en','unknown').report,/last exit category for this app: Unavailable/);
 assert.doesNotMatch(localDiagnosticReport(...args,'en').report,/last exit category/);
 assert.equal(localDiagnosticReport(...args,'en').report.split('\n').length,7);
 for(const bad of ['token=synthetic-secret','https://example.invalid/private','__proto__','toString'] as unknown as LocalExitCategory[]){
   const result=localDiagnosticReport(...args,'en',bad).report;
   assert.match(result,/last exit category for this app: Unavailable/);assert.ok(!result.includes(bad));
 }
});
test('actual own UIAbility receives only the platform enum and keeps default fatal behavior; UI reads category only',()=>{
 const ability=readFileSync(new URL('../../../entry/src/main/ets/entryability/EntryAbility.ets',import.meta.url),'utf8');
 assert.match(ability,/onCreate\(want: Want, launch: AbilityConstant\.LaunchParam\): void/);
 assert.match(ability,/LocalDiagnosticExitRuntime\.capture\(launch\.lastExitReason\)/);
 assert.doesNotMatch(ability,/errorManager|onUnhandledException|lastExitMessage|lastExitDetailInfo|exitMsg|restartApp\(/);
 const screen=readFileSync(new URL('../../../entry/src/main/ets/ui/harmony/PangLocalDiagnosticsScreen.ets',import.meta.url),'utf8');
 assert.match(screen,/localDiagnosticReport\(version,code,this\.appReady,this\.appBusy,this\.locale\(\),LocalDiagnosticExitRuntime\.read\(\)\?\?'unknown',this\.safeMode\)/);
 const index=readFileSync(new URL('../../../entry/src/main/ets/pages/Index.ets',import.meta.url),'utf8');
 assert.match(index,/private safe:boolean=StartupGuard\.blocked/);
 assert.match(index,/PangLocalDiagnosticsScreen\(\{safeMode:this\.safe,onBack:/);
 assert.doesNotMatch(screen,/lastExitMessage|lastExitDetailInfo|exitMsg|restartApp\(/);
});
