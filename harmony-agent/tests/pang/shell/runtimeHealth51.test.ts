// Ported from agent/runtime/{StartupTrace,LocalCrashLog}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import ts from 'typescript';
import * as health from '../../../entry/src/main/ets/core/diagnostic/runtimeHealth';

interface HealthAdapter {
  begin(context:object,launch:number):void;
  pending():Promise<void>;
  snapshot(ctx:object):Promise<health.HealthHistory>;
  clear(ctx:object,time:number):Promise<void>;
  claimStartupCrash():boolean;
  windowStarted():void;
  firstFrame(ui:object):void;
  current?:health.RuntimeHistory;
}
type Watcher={onReceive(domain:string,groups:unknown):void};
const code=ts.transpileModule(readFileSync('entry/src/main/ets/platform/RuntimeHealth.ets','utf8'),
  {compilerOptions:{target:ts.ScriptTarget.ES2022,module:ts.ModuleKind.CommonJS}}).outputText;
const now=1759999900000;
function setup(disk=new Map<string,unknown>()){
  const control={denyVersion:false,denyStorage:false,denyWatch:false,failFlush:false,uptime:60000,watch:undefined as Watcher|undefined};
  const prefs={getSync:(key:string,fallback:unknown)=>disk.get(key)??fallback,
    putSync:(key:string,value:unknown)=>{disk.set(key,value);},
    get:async(key:string,fallback:unknown)=>disk.get(key)??fallback,
    put:async(key:string,value:unknown)=>{disk.set(key,value);},
    flush:async()=>{if(control.failFlush)throw Error('full');},
    flushSync:()=>{if(control.failFlush)throw Error('full');}};
  const kit={preferences:{getPreferencesSync:()=>{if(control.denyStorage)throw Error('denied');return prefs;}},
    bundleManager:{BundleFlag:{GET_BUNDLE_INFO_DEFAULT:0},getBundleInfoForSelfSync:()=>{
      if(control.denyVersion)throw Error('denied');return {versionCode:100};}},
    hiAppEvent:{domain:{OS:'os'},event:{APP_CRASH:'crash',APP_FREEZE:'freeze',APP_KILLED:'killed'},
      addWatcher:(watch:Watcher)=>{if(control.denyWatch)throw Error('denied');control.watch=watch;}},
    systemDateTime:{TimeType:{ACTIVE:0},getUptime:()=>control.uptime},FrameCallback:class {}};
  const exports:{RuntimeHealth?:HealthAdapter}={};
  runInNewContext(code,{exports,Date:{now:()=>now},setTimeout:(cb:()=>void)=>cb(),console:{warn:()=>{}},
    require:(id:string)=>id.endsWith('/runtimeHealth')?health:
      id.endsWith('/localReport')?{LocalDiagnosticExitRuntime:{read:()=>undefined}}:kit});
  return {runtime:exports.RuntimeHealth!,disk,control};
}
test('unknown launch uptime must not assign the phone boot time to this run',async()=>{
  const {runtime,disk,control}=setup();
  runtime.begin({},0);
  assert.equal(disk.get('started'),now);
  assert.equal(runtime.claimStartupCrash(),false);
  runtime.windowStarted();
  assert.doesNotThrow(()=>runtime.firstFrame({postFrameCallback:()=>{throw Error('page closed');}}));
  control.uptime+=16;
  runtime.firstFrame({postFrameCallback:(frame:{onFrame(t:number):void})=>frame.onFrame(0)});
  await runtime.pending();
  assert.equal(runtime.current?.read().starts[0].total,16);
  assert.equal(runtime.current?.read().starts[0].cold,false);
});
test('empty groups, malformed payloads and unrecognized events do not hide the following crash',async()=>{
  const {runtime,control}=setup();
  runtime.begin({},59000);
  const send=(groups:unknown)=>control.watch!.onReceive('os',groups);
  send(undefined);send([undefined,{}, {appEventInfos:[]}]);
  send([{appEventInfos:[null,{name:'crash',params:{}},{name:'other',params:{time:now}},
    {name:'crash',params:{time:now-1,crash_type:'JS_ERROR',message:'not for reports'}}]}]);
  await runtime.pending();
  assert.deepEqual(runtime.current?.read().incidents,[{time:now-1,kind:'js',observed:false}]);
});
test('version lookup denial does not prevent the local watcher or mislabel the preceding session',async()=>{
  const {runtime,control,disk}=setup(new Map<string,unknown>([['version',99],['started',now-10000]]));
  control.denyVersion=true;
  runtime.begin({},59000);
  assert.ok(control.watch);
  control.watch.onReceive('os',[{appEventInfos:[{name:'freeze',params:{time:now-5000}}]}]);
  await runtime.pending();
  assert.equal(runtime.current?.read().incidents[0].code,99);
  assert.equal(disk.get('version'),0);
});
test('startup crash stays available after a failed acknowledgement and stays read across reopen',()=>{
  const {runtime,disk,control}=setup();
  runtime.begin({},59000);
  runtime.current!.addIncident({kind:'native',time:now-1000});
  control.failFlush=true;
  assert.equal(runtime.claimStartupCrash(),false);
  control.failFlush=false;
  assert.equal(runtime.claimStartupCrash(),true);
  const reopened=setup(disk);
  reopened.runtime.begin({},59000);
  assert.equal(reopened.runtime.claimStartupCrash(),false);
});
test('storage or watcher failure never prevents opening and a later launch can retry',()=>{
  const {runtime,control}=setup();
  control.denyStorage=true;
  runtime.begin({},0);
  assert.equal(runtime.claimStartupCrash(),false);
  control.denyStorage=false;control.denyWatch=true;
  runtime.begin({},0);
  assert.equal(control.watch,undefined);
  control.denyWatch=false;
  runtime.begin({},0);
  assert.ok(control.watch);
});

test('a failed asynchronous clear preserves earlier incidents and cannot strand subsequent OS events',async()=>{
  const {runtime,disk,control}=setup();
  runtime.begin({},59000);
  const report=(time:number)=>control.watch!.onReceive('os',[{appEventInfos:[{name:'freeze',params:{time}}]}]);
  report(now-5000);
  assert.equal((await runtime.snapshot({})).incidents.length,1);
  control.failFlush=true;
  await assert.rejects(runtime.clear({},now-4000),/full/);
  control.failFlush=false;
  report(now-3000);
  assert.deepEqual((await runtime.snapshot({})).incidents.map(row=>row.time),[now-3000,now-5000]);
  const removing=runtime.clear({},now-2000);
  report(now-1000);
  await removing;
  await runtime.pending();
  const next=setup(disk).runtime;next.begin({},0);
  assert.deepEqual((await next.snapshot({})).incidents.map(row=>row.time),[now-1000]);
});
