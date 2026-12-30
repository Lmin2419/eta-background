// AgentAppTheme.kt / CompactWindowTest.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import ts from 'typescript';
import * as appearance from '../../../entry/src/main/ets/core/eta/appearanceSettings';
import * as commit from '../../../entry/src/main/ets/core/eta/appearanceCommit';
import * as compact from '../../../entry/src/main/ets/core/pang/shell/compactWindow49';

const code=ts.transpileModule(readFileSync('entry/src/main/ets/platform/EtaAppearance.ets','utf8'),
  {compilerOptions:{target:ts.ScriptTarget.ES2022,module:ts.ModuleKind.CommonJS}}).outputText;
interface Entry{
  prepare(stage:object):Promise<void>;afterContent():Promise<void>;detach():void;configurationChanged():Promise<void>;
  repository:appearance.AppearanceSettingsRepository;
}
interface WindowSize{width:number;height:number}
function setup(){
  const faults:string[]=[],applied:number[]=[],storage=new Map<string,unknown>();
  const control={density:2,applyFailed:false,unavailable:false,readFailed:false};
  let raw='',size={width:600,height:900},listener:(size:WindowSize)=>void=()=>{};
  const main={getWindowProperties:()=>({displayId:7,windowRect:size}),
    on:(event:string,cb:typeof listener)=>{assert.equal(event,'windowSizeChange');listener=cb;},
    off:()=>{listener=()=>{};},setWindowLayoutFullScreen:async()=>{},setWindowBackgroundColor:()=>{},setWindowSystemBarProperties:async()=>{}};
  const stage={getMainWindow:async()=>main,setCustomDensity:(v:number,children:boolean)=>{
    if(control.applyFailed)throw Error('system');assert.equal(children,true);applied.push(v);
  }};
  const prefs={get:async()=>{if(control.readFailed)throw Error('denied');return raw;},put:async(_:string,v:string)=>{raw=v;},flush:async()=>{}};
  const context={config:{},getApplicationContext:()=>({setColorMode:()=>{}}),resourceManager:{getColorSync:()=>0,getStringSync:()=>''}};
  const exports={} as {EtaAppearance:new(c:object,f:()=>void,r:(s:string)=>void)=>Entry};
  runInNewContext(code,{exports,$r:()=>({id:1}),AppStorage:{setOrCreate:(k:string,v:unknown)=>storage.set(k,v)},
    require:(id:string):unknown=>{
      if(id.endsWith('/appearanceSettings'))return appearance;
      if(id.endsWith('/appearanceCommit'))return commit;
      if(id.endsWith('/compactWindow49'))return compact;
      if(id.endsWith('/EtaHaptics'))return {EtaHaptics:{}};
      if(id==='@kit.AbilityKit')return {ConfigurationConstant:{ColorMode:{COLOR_MODE_DARK:2}}};
      if(id==='@kit.ArkData')return {preferences:{getPreferences:async()=>prefs}};
      if(id==='@kit.ArkUI')return {display:{getDisplayByIdSync:(n:number)=>{
        assert.equal(n,7);if(control.unavailable)throw Error('detached');return {densityPixels:control.density};
      },getDefaultDisplaySync:()=>({densityPixels:2})}};
      throw Error(id);
    }});
  const instance=new exports.EtaAppearance(context,()=>{},s=>faults.push(s));
  return {instance,control,applied,faults,storage,stage,read:()=>raw,listener:()=>listener,
    resize:(width:number,height:number)=>{size={width,height};listener(size);}};
}
test('empty preferences and display startup do not override the first usable window or persist layout density',async()=>{
  const f=setup();
  f.resize(0,0);await f.instance.prepare(f.stage);await f.instance.afterContent();
  assert.deepEqual(f.applied,[]);
  f.resize(600,900);f.resize(600,900);
  assert.equal(f.storage.get('pangWindowHeight49'),480);
  f.resize(1600,1800);
  assert.deepEqual(f.applied,[1.875,2]);
  const stale=f.listener();f.instance.detach();
  await f.instance.prepare({...f.stage});await f.instance.afterContent();
  stale({width:600,height:900});
  assert.deepEqual(f.applied,[1.875,2,2]);assert.equal(f.read(),'');
});
test('a reading denial and unsupported density can be retried without losing the saved user scale',async()=>{
  const f=setup();
  f.control.readFailed=true;await assert.rejects(f.instance.prepare(f.stage));assert.equal(f.read(),'');
  f.control.readFailed=false;await f.instance.prepare(f.stage);await f.instance.afterContent();
  await f.instance.repository.update({interfaceScale:0.9});
  assert.equal(JSON.parse(f.read()).interfaceScale,0.9);
  f.control.applyFailed=true;f.resize(500,900);
  assert.ok(f.faults.includes('appearance.resize'));f.control.applyFailed=false;f.resize(500,900);
  assert.equal(f.applied.at(-1),500/320);
  f.control.unavailable=true;f.resize(1400,1000);assert.ok(f.faults.includes('appearance.display'));
  f.control.unavailable=false;f.control.density=3;await f.instance.configurationChanged();
  assert.equal(f.applied.at(-1),2.7);assert.equal(JSON.parse(f.read()).interfaceScale,0.9);
});
test('a measurable cover gets its density before Index mounts and does not resize a second time',async()=>{
  const f=setup();
  await f.instance.prepare(f.stage);
  assert.deepEqual(f.applied,[1.875]);
  assert.equal(f.storage.get('pangWindowHeight49'),480);
  await f.instance.afterContent();
  assert.deepEqual(f.applied,[1.875]);
  f.resize(1800,1200);
  assert.deepEqual(f.applied,[1.875,2]);
  assert.equal(f.read(),'');
});
test('an unsupported stage at first paint still opens and retries on resize without writing preferences',async()=>{
  const f=setup();
  f.control.applyFailed=true;
  await f.instance.prepare(f.stage);
  await f.instance.afterContent();
  assert.deepEqual(f.applied,[]);
  assert.ok(f.faults.includes('appearance.initialDensity'));
  assert.equal(f.storage.get('pangWindowHeight49'),450);
  f.control.applyFailed=false;f.resize(600,900);
  assert.deepEqual(f.applied,[1.875]);
  assert.equal(f.storage.get('pangWindowHeight49'),480);
  assert.equal(f.read(),'');
});
test('an empty density on a newly connected display falls back and the first good configuration wins',async()=>{
  const f=setup();
  f.control.density=0;
  await f.instance.prepare(f.stage);await f.instance.afterContent();
  assert.deepEqual(f.applied,[1.875]);
  assert.ok(f.faults.includes('appearance.display'));
  f.control.density=3;await f.instance.configurationChanged();
  assert.deepEqual(f.applied,[1.875,3*0.7]);
  assert.equal(f.read(),'');
});
test('a destroyed stage cannot set a stale cover density after the main window lookup completes',async()=>{
  const f=setup();
  let release=()=>{},started=()=>{};
  const waiting=new Promise<void>(resolve=>{release=resolve;});
  const lookup=new Promise<void>(resolve=>{started=resolve;});
  const old={...f.stage,getMainWindow:async()=>{started();await waiting;return f.stage.getMainWindow();}};
  const preparing=f.instance.prepare(old);
  await lookup;f.instance.detach();release();await preparing;
  assert.deepEqual(f.applied,[]);
  f.resize(1600,900);await f.instance.prepare(f.stage);await f.instance.afterContent();
  assert.deepEqual(f.applied,[2]);
});
test('a missing main window after load is retried on the next configuration event',async()=>{
  const f=setup();
  let available=true;
  const stage={...f.stage,getMainWindow:async()=>{if(!available)throw Error('no window');return f.stage.getMainWindow();}};
  f.resize(0,0);
  await f.instance.prepare(stage);available=false;
  await f.instance.afterContent();
  assert.ok(f.faults.includes('appearance.mainWindow'));
  available=true;f.resize(600,900);
  await f.instance.configurationChanged();
  f.resize(1600,900);
  assert.deepEqual(f.applied,[1.875,2]);
  assert.equal(f.read(),'');
});
test('cover touch bounds follow the applied density, including a rejected resize and unfold',async()=>{
  const f=setup();
  const ratio=()=>f.storage.get('pangWindowUnitRatio51');
  f.resize(500,900);
  f.control.applyFailed=true;
  await f.instance.prepare(f.stage);
  await f.instance.afterContent();
  assert.equal(ratio(),1);
  f.control.applyFailed=false;
  f.resize(500,900);
  assert.equal(ratio(),320/250);
  f.control.applyFailed=true;
  f.resize(1000,900);
  assert.equal(ratio(),320/250);
  f.control.applyFailed=false;
  f.resize(1000,900);
  assert.equal(ratio(),1);
  assert.equal(f.read(),'');
});
