import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { localDiagnosticReport, readLocalDiagnosticVersion, LocalDiagnosticVersion } from '../entry/src/main/ets/core/diagnostic/localReport';
test('local self diagnostic report uses only version and explicit UI booleans, three languages',()=>{
 for(const locale of ['zh-Hans','zh-Hant','en']){
  const r=localDiagnosticReport('0.9.40',90040,true,false,locale);
  assert.equal(r.versionAvailable,true);
  assert.ok(r.report.includes('0.9.40'));assert.ok(r.report.includes('90040'));
  assert.equal(r.report.split('\n').length,7);
  assert.ok(Object.isFrozen(r));assert.doesNotMatch(r.report,/https?:|file:|Bearer|\/storage\//);
 }
 assert.match(localDiagnosticReport('1.0.0',1,true,false,'en').report,/App initialized: Yes\nApp operation in progress: No/);
 assert.match(localDiagnosticReport('1.0.0',1,true,false,'en').report,/Repeated-crash safe mode: not implemented/);
});
test('unavailable or malformed bundle versions and invalid result data never copied as free text',()=>{
 for(const name of ['http://example.invalid', '1.2.3\nsynthetic secret', 'token=synthetic', '/storage/synthetic','1.2.3.4.5',null]){
  const r=localDiagnosticReport(name,90040,true,false,'en');
  assert.equal(r.versionAvailable,false);assert.match(r.report,/App version: Unavailable\nVersion code: Unavailable/);
  if(name)assert.ok(!r.report.includes(name));
 }
 for(const code of [NaN,Infinity,-1,2.5,9999999999,null]){
  const r=localDiagnosticReport('1.2.3',code,true,false,'en');assert.equal(r.versionAvailable,false);
  assert.ok(!r.report.includes('1.2.3'));
 }
 const r=localDiagnosticReport('1.2.3',1,'synthetic chat' as unknown as boolean,'synthetic path' as unknown as boolean,'synthetic locale');
 assert.doesNotMatch(r.report,/synthetic/);
});
test('bounded self-version lookup returns unavailable on expiry and ignores late settlement',async()=>{
 let expire=()=>{},cancelled=0,settle=(_value:LocalDiagnosticVersion)=>{};
 const pending=new Promise<LocalDiagnosticVersion>(resolve=>{settle=resolve;});
 const deadline=readLocalDiagnosticVersion(()=>pending,cb=>{expire=cb;return ()=>{cancelled++;};});
 await Promise.resolve();
 expire();
 assert.equal(await deadline,null);
 settle({version:'0.9.40',code:90040});
 await Promise.resolve();
 assert.equal(await deadline,null);
 assert.equal(cancelled,1);
 const report=localDiagnosticReport(null,null,true,false,'en');
 assert.equal(report.versionAvailable,false);
 assert.match(report.report,/App version: Unavailable/);
});
test('successful and failed self-version lookups cancel deadline once, returning no error details',async()=>{
 let expiry=()=>{},cancelled=0;
 const schedule=(cb:()=>void)=>{expiry=cb;return ()=>{cancelled++;};};
 assert.deepEqual(await readLocalDiagnosticVersion(async()=>({version:'0.9.40',code:90040}),schedule),{version:'0.9.40',code:90040});
 expiry();
 assert.equal(cancelled,1);
 assert.equal(await readLocalDiagnosticVersion(async()=>{throw Error('synthetic hidden error');},schedule),null);
 expiry();
 assert.equal(cancelled,2);
});
test('new page reads no legacy logs and copies the exact preview with per-item local-device clipboard scope',()=>{
 const p=readFileSync(new URL('../entry/src/main/ets/ui/harmony/PangLocalDiagnosticsScreen.ets',import.meta.url),'utf8');
 assert.match(p,/getBundleInfoForSelf\(bundleManager\.BundleFlag\.GET_BUNDLE_INFO_DEFAULT\)/);
 assert.match(p,/version=info\.versionName;code=info\.versionCode/);
 assert.match(p,/readLocalDiagnosticVersion\(async/);
 assert.match(p,/if\(this\.checking\)\{LoadingProgress\(\)/);
 assert.match(p,/if\(this\.copying\)\{LoadingProgress\(\)/);
 assert.match(p,/onClick\(\(\)=>\{void this\.check\(\);\}\)/);
 assert.match(p,/onClick\(\(\)=>\{void this\.copy\(\);\}\)/);
 assert.match(p,/text=this\.report/);
 assert.match(p,/property\.shareOption=pasteboard\.ShareOption\.LOCALDEVICE/);
 assert.match(p,/data\.setProperty\(property\)/);
 assert.match(p,/await pasteboard\.getSystemPasteboard\(\)\.setData\(data\)/);
 assert.match(p,/if\(this\.current\(token\)\)this\.notice=\$r\('app\.string\.pang_local_diag_copied'\)/);
 assert.doesNotMatch(p,/diagnosticReport\(|DiagnosticLog|\.events\(|getSystemPasteboard\(\)\.getData|@kit\.NetworkKit|@kit\.CoreFileKit|console\.|hilog|setInterval\(/);
});
