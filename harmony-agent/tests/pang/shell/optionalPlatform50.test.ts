// EtaFonts.kt, EtaGlow.kt and MiuixScaffoldPage.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import ts from 'typescript';
import * as permissions from '../../../entry/src/main/ets/core/pang/shell/permissionStatus';
import {EtaHaptic} from '../../../entry/src/main/ets/core/eta/hapticFeedback';

function adapter<T>(name:string, kit:object, injected:object={}):T {
  const source=readFileSync('entry/src/main/ets/platform/'+name+'.ets','utf8');
  const code=ts.transpileModule(source,{compilerOptions:{target:ts.ScriptTarget.ES2022,module:ts.ModuleKind.CommonJS}}).outputText;
  const exports={};
  runInNewContext(code,{exports,require:(id:string)=>id.endsWith('/hapticFeedback')?{EtaHaptic}:
    id.endsWith('/permissionStatus')?permissions:kit,
    console:{warn:()=>{}},$rawfile:(name:string)=>name,...injected});
  return exports as T;
}
const denied=():never=>{throw Error('denied');};
test('first launch and safe startup survive an unavailable font service or one bad face',()=>{
  const {registerEtaFonts}=adapter<{registerEtaFonts(context:object):void}>('EtaFonts',{});
  for(const getFont of [denied,()=>undefined,()=>({registerFont:denied})]){
    assert.doesNotThrow(()=>registerEtaFonts({getFont}));
  }
  const registered:string[]=[];
  registerEtaFonts({getFont:()=>({registerFont:({familyName}: {familyName:string})=>{
    if(familyName==='EtaMonospaceBold')denied();
    registered.push(familyName);
  }})});
  assert.deepEqual(registered,['EtaMonospace','PangSerif','PangSerifMedium']);
});
test('a missing effect, unsupported device or rejected vibration cannot block a tap',async()=>{
  let started=0;
  const startVibration=async()=>{started++;denied();};
  const HapticFeedback={EFFECT_HARD:'hard'};
  for(const vibrator of [undefined,{}, {HapticFeedback:{},isSupportEffectSync:()=>true,startVibration},
    {HapticFeedback,isSupportEffectSync:()=>false,startVibration},
    {HapticFeedback,isSupportEffectSync:denied,startVibration},
    {HapticFeedback,isSupportEffectSync:()=>true,startVibration:denied},
    {HapticFeedback,isSupportEffectSync:()=>true,startVibration}]){
    const {EtaHaptics}=adapter<{EtaHaptics:{enabled:boolean;perform(value:EtaHaptic):void}}>('EtaHaptics',{vibrator});
    EtaHaptics.enabled=false;EtaHaptics.perform(EtaHaptic.LongPress);
    EtaHaptics.enabled=true;assert.doesNotThrow(()=>EtaHaptics.perform(EtaHaptic.LongPress));
  }
  await Promise.resolve();assert.equal(started,1);
});
type Color={red:number;green:number;blue:number};
type Listener=(c:Color[],type:number)=>void;
interface Accent {start(on:(c:number)=>void,failed:(s:string)=>void):Promise<void>;stop():void}
function palette(kit:object,canIUse:()=>boolean=()=>true):Accent{
  const {WallpaperAccent}=adapter<{WallpaperAccent:new()=>Accent}>('WallpaperAccent',{default:kit},{canIUse});
  return new WallpaperAccent();
}
const WallpaperType={WALLPAPER_SYSTEM:0},valid={red:5,green:6,blue:7};
test('wallpaper absent, capability error, empty and denied samples keep the normal palette',async()=>{
  const errors:string[]=[],seen:number[]=[];
  const check=async(accent:Accent)=>{
    await accent.start(c=>seen.push(c),e=>errors.push(e));accent.stop();
  };
  await check(palette({},()=>false));
  await check(palette({},denied));
  await check(palette({WallpaperType,on:denied,getColors:denied}));
  for(const c of [undefined,[],[{...valid,red:NaN}],[{...valid,blue:256}]]){
    await check(palette({WallpaperType,on:()=>{},off:()=>{},getColors:async()=>c}));
  }
  assert.deepEqual(seen,[]);
  assert.deepEqual(errors,['wallpaper.capability','wallpaper.subscribe','wallpaper.read',...Array(4).fill('wallpaper.empty')]);
});
test('a late palette read or event from a stopped listener cannot recolor a reopened window',async()=>{
  const listeners:Listener[]=[],seen:number[]=[],errors:string[]=[];
  let resolve:(c:Color[])=>void=()=>{};
  const delayed=new Promise<Color[]>(done=>{resolve=done;});
  const accent=palette({WallpaperType,on:(_:string,listener:Listener)=>listeners.push(listener),off:denied,getColors:()=>delayed});
  const start=()=>accent.start(c=>seen.push(c),e=>errors.push(e));
  const first=start();accent.stop();const next=start();
  listeners[0]([{...valid,blue:8}],0);listeners[1]([valid],1);listeners[1]([valid],0);
  resolve([{...valid,red:1}]);await Promise.all([first,next]);
  accent.stop();listeners[1]([valid],0);
  assert.deepEqual(errors,['wallpaper.unsubscribe','wallpaper.unsubscribe']);
  assert.deepEqual(seen,[0xff050607]);
});

interface PermissionPort {
  readSettingsPermissions():{missing:number,notifications:boolean,microphone:boolean,
    notificationKnown:boolean,microphoneKnown:boolean};
  requestMicrophoneAccess(context:object):Promise<boolean>;
}
const mic='ohos.permission.MICROPHONE';
function permissionDevice(){
  const state={notification:true as unknown,grant:0 as unknown,token:1 as unknown,requests:0,checks:0,
    answer:{permissions:[mic],authResults:[0]} as unknown};
  const value=(v:unknown)=>v instanceof Error?denied():v;
  const kit={
    notificationManager:{isNotificationEnabledSync:()=>value(state.notification)},
    bundleManager:{BundleFlag:{GET_BUNDLE_INFO_WITH_APPLICATION:8},
      getBundleInfoForSelfSync:()=>({appInfo:{accessTokenId:value(state.token)}})},
    abilityAccessCtrl:{GrantStatus:{PERMISSION_GRANTED:0,PERMISSION_DENIED:-1},createAtManager:()=>({
      checkAccessTokenSync:(id:number,permission:string)=>{
        state.checks++;
        assert.equal(id,state.token);assert.equal(permission,mic);return value(state.grant);
      },
      requestPermissionsFromUser:async(_context:object,permissions:string[])=>{
        state.requests++;
        assert.deepEqual([...permissions],[mic]);return value(state.answer);
      }
    })}
  };
  return {state,...adapter<PermissionPort>('SettingsPermissions',kit)};
}

test('first settings read never requests permissions, distinguishes a denial and rechecks on return',()=>{
  const {state,readSettingsPermissions:read}=permissionDevice();
  state.notification=false;state.grant=-1;
  assert.equal(read().missing,2);
  state.notification=true;
  const one=read();
  assert.equal(one.missing,1);assert.equal(one.microphoneKnown,true);assert.equal(one.microphone,false);
  state.grant=0;
  assert.equal(read().missing,0);assert.equal(state.requests,0);
});
test('empty or failed system reads leave only the affected row unknown and never publish a count',()=>{
  const {state,readSettingsPermissions:read}=permissionDevice();
  for(const unavailable of [undefined,null,'',42,new Error('unavailable')]){
    state.notification=unavailable;
    let result=read();
    assert.equal(result.notificationKnown,false);assert.equal(result.microphone,true);assert.equal(result.missing,-1);
    state.notification=false;state.grant=unavailable;
    result=read();
    assert.equal(result.notificationKnown,true);assert.equal(result.microphoneKnown,false);assert.equal(result.missing,-1);
    state.grant=0;
  }
  state.checks=0;
  for(const id of [undefined,0,-1,1.5,NaN,new Error('unavailable')]){
    state.token=id;assert.equal(read().missing,-1);
  }
  assert.equal(state.checks,0);assert.equal(state.requests,0);
});
test('only an explicit mic action requests access and only a matching complete reply confirms it',async()=>{
  const {state,requestMicrophoneAccess:request}=permissionDevice();
  for(const answer of [undefined,{permissions:[],authResults:[]},{permissions:['other'],authResults:[0]},
    {permissions:[mic],authResults:[1]},new Error('service failed')]){
    state.answer=answer;await assert.rejects(request({}));
  }
  state.answer={permissions:[mic],authResults:[-1]};assert.equal(await request({}),false);
  state.answer={permissions:[mic],authResults:[0]};assert.equal(await request({}),true);
  assert.equal(state.requests,7);
});
test('keyboard dismissal tries both services even if the first service is absent or refused',async()=>{
  let hideCalls=0,clearCalls=0;
  const {hideKeyboard}=adapter<{hideKeyboard(ui:object):void}>('EtaKeyboard',{inputMethod:{
    getController:()=>({hideTextInput:async()=>{hideCalls++;denied();}})
  }});
  for(const ui of [{},{getFocusController:denied},{getFocusController:()=>({clearFocus:denied})},
    {getFocusController:()=>({clearFocus:()=>{clearCalls++;}})}]){
    assert.doesNotThrow(()=>hideKeyboard(ui));
  }
  await Promise.resolve();
  assert.equal(hideCalls,4);assert.equal(clearCalls,1);
});

interface SystemReader {
  status():Promise<string>;
}
function systemReader(batteryInfo:object,connection:object):SystemReader {
  const {HarmonySystemPort}=adapter<{HarmonySystemPort:new (context:()=>object,visible:()=>boolean)=>SystemReader}>(
    'SystemPort',{batteryInfo:Object.assign(Object.create(batteryInfo),{BatteryChargeState:{NONE:0,FULL:3}}),connection});
  return new HarmonySystemPort(()=>({}),()=>true);
}
test('missing battery, denied charge state or no network never advertises fabricated device properties',async()=>{
  for(const info of [{},{batterySOC:-1,chargingStatus:-1},{batterySOC:101,chargingStatus:9},
    {get batterySOC(){return denied();},get chargingStatus(){return denied();}}]){
    const port=systemReader(info,{getDefaultNet:denied});
    const status=JSON.parse(await port.status());
    assert.equal(status.batteryPercent,null);
    assert.equal(status.charging,null);
    assert.equal(status.networkBearerTypes,'不可用');
    assert.ok(Number.isFinite(Date.parse(status.time)));
  }
});
test('network errors are isolated from power readings, including a genuine zero percent',async()=>{
  for(const caps of [null,{}, {bearerTypes:[]},{bearerTypes:[null]}, {get bearerTypes(){return denied();}}]){
    const status=JSON.parse(await systemReader({batterySOC:0,chargingStatus:1},
      {getDefaultNet:()=>({netId:1}),getNetCapabilities:()=>caps}).status());
    assert.equal(status.networkBearerTypes,'不可用');
    assert.equal(status.batteryPercent,0);
    assert.equal(status.charging,1);
  }
  const status=JSON.parse(await systemReader({batterySOC:100,get chargingStatus(){return denied();}},
    {getDefaultNet:()=>({netId:1}),getNetCapabilities:()=>({bearerTypes:[0,1]})}).status());
  assert.equal(status.networkBearerTypes,'[0,1]');
  assert.equal(status.batteryPercent,100);
  assert.equal(status.charging,null);
});

type KeyboardHeight = (height:number)=>void;
interface KeyboardBinding{
  attach(context:object,ui:object,render:(visible:boolean)=>void):Promise<void>;
  detach():void;
}
function keyboardBinding(getLastWindow:()=>unknown):KeyboardBinding{
  const kit={window:{getLastWindow},KeyboardAvoidMode:{RESIZE:1}};
  const {WorkspaceKeyboard}=adapter<{WorkspaceKeyboard:new()=>KeyboardBinding}>('WorkspaceKeyboard',kit);
  return new WorkspaceKeyboard();
}
test('a workspace opens without a window or keyboard permission, and unregisters only its listener',async()=>{
  const faults=[()=>undefined,denied,async()=>denied(),()=>({on:denied,off:denied})];
  for(const get of faults){
    const binding=keyboardBinding(get);
    await binding.attach({}, {setKeyboardAvoidMode:denied},()=>assert.fail('no event'));
    assert.doesNotThrow(()=>binding.detach());
  }
  const changes:boolean[]=[];
  let active:KeyboardHeight=()=>assert.fail('no listener'),offCalls=0;
  const binding=keyboardBinding(()=>({
    on:(name:string,cb:KeyboardHeight)=>{assert.equal(name,'keyboardHeightChange');active=cb;},
    off:(name:string,cb:KeyboardHeight)=>{assert.equal(name,'keyboardHeightChange');assert.equal(cb,active);offCalls++;denied();}
  }));
  await binding.attach({}, {setKeyboardAvoidMode:denied},flag=>changes.push(flag));
  active(250);active(Number.NaN);active(-2);active(0);
  binding.detach();active(200);binding.detach();
  assert.equal(offCalls,1);
  assert.deepEqual(changes,[true,false]);
});
test('a late window lookup cannot install an old listener on a reopened workspace',async()=>{
  let resolve!:(main:object)=>void;
  const pending=new Promise<object>(done=>{resolve=done;});
  let count=0;
  const main={on:()=>{count++;},off:()=>{count--;}};
  let first=true;
  const binding=keyboardBinding(()=>{if(!first)return main;first=false;return pending;});
  const ui={setKeyboardAvoidMode:()=>{}};
  const old=binding.attach({},ui,()=>{});
  binding.detach();
  await binding.attach({},ui,()=>{});
  resolve(main);await old;
  assert.equal(count,1);
  binding.detach();
  assert.equal(count,0);
});
