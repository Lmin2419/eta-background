// EtaFonts.kt, EtaGlow.kt and MiuixScaffoldPage.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import ts from 'typescript';
import {EtaHaptic} from '../../../entry/src/main/ets/core/eta/hapticFeedback';

function adapter<T>(name:string, kit:object, injected:object={}):T {
  const source=readFileSync('entry/src/main/ets/platform/'+name+'.ets','utf8');
  const code=ts.transpileModule(source,{compilerOptions:{target:ts.ScriptTarget.ES2022,module:ts.ModuleKind.CommonJS}}).outputText;
  const exports={};
  runInNewContext(code,{exports,require:(id:string)=>id.endsWith('/hapticFeedback')?{EtaHaptic}:kit,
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
