// OverlayVisibility.kt, AgentRuntimeScreenOnTest and DesktopPlacementTest @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {ModuleKind,ScriptTarget,transpileModule} from 'typescript';

const source=transpileModule(readFileSync('entry/src/main/ets/platform/CapsuleScreen.ets','utf8'),
  {compilerOptions:{module:ModuleKind.CommonJS,target:ScriptTarget.ES2022}}).outputText;
const flush=()=>new Promise<void>(resolve=>setImmediate(resolve));
type Event=(err:unknown,data:{event:string})=>void;
function fixture(){
  const state={active:true as unknown,locked:true as unknown,events:[] as string[],listeners:0,displays:[] as boolean[],
    read:async():Promise<unknown>=>state.locked,receive:((_:unknown,__:object)=>{}) as Event};
  const kit={power:{isActive:()=>state.active},screenLock:{isScreenLocked:()=>state.read()},commonEventManager:{
    Support:{COMMON_EVENT_SCREEN_OFF:'off',COMMON_EVENT_SCREEN_ON:'on',COMMON_EVENT_SCREEN_LOCKED:'locked',COMMON_EVENT_SCREEN_UNLOCKED:'unlocked'},
    createSubscriber:async({events}:{events:string[]})=>{state.events=events;return {};},
    subscribe:(_:object,listener:Event)=>{state.listeners++;state.receive=listener;},
    unsubscribe:()=>{state.listeners--;}
  }};
  const show=(key:string,visible:boolean)=>{assert.equal(key,'pangTaskCapsulesVisible');state.displays.push(visible);};
  const target={} as {CapsuleScreen:new()=>{start():void;resume(active:boolean):void;close():void}};
  runInNewContext(source,{exports:target,AppStorage:{setOrCreate:show},require:(id:string)=>{
    assert.equal(id,'@kit.BasicServicesKit');return kit;
  }});
  const screen=new target.CapsuleScreen();
  return {screen,state,fire:async(event:string)=>{state.receive(undefined,{event});await flush();},
    visible:()=>state.displays.at(-1)};
}
test('screen-on while locked does not attach task strips; screen unlock restores them only while interactive and foreground',async()=>{
  const {screen,state,fire,visible}=fixture();
  screen.start();screen.resume(true);await flush();
  assert.equal(visible(),false);assert.deepEqual([...state.events].sort(),['locked','off','on','unlocked']);
  await fire('on');assert.equal(visible(),false);
  state.locked=false;await fire('unlocked');assert.equal(visible(),true);
  state.active=false;await fire('off');assert.equal(visible(),false);
  await fire('unlocked');assert.equal(visible(),false);
  state.active=true;await fire('on');assert.equal(visible(),true);
  screen.resume(false);await fire('unlocked');assert.equal(visible(),false);
  screen.resume(true);await flush();assert.equal(visible(),true);
  await fire('locked');assert.equal(visible(),false);
  screen.close();assert.equal(state.listeners,0);
  await fire('unlocked');assert.equal(visible(),false);
});
test('late or failed lock checks cannot reveal an old task, even on an unlock callback',async()=>{
  const {screen,state,fire,visible}=fixture();
  screen.start();screen.resume(true);await flush();
  let release:(value:boolean)=>void=()=>{};
  state.read=()=>new Promise(resolve=>{release=resolve;});
  await fire('on');await fire('locked');release(false);await flush();assert.equal(visible(),false);
  state.read=async()=>undefined;await fire('unlocked');assert.equal(visible(),false);
  state.read=async()=>{throw Error('unavailable');};await fire('on');assert.equal(visible(),false);
  state.read=async()=>false;state.active=undefined;await fire('unlocked');assert.equal(visible(),false);
  state.active=true;await fire('unlocked');assert.equal(visible(),true);
  state.receive(Error('disconnected'),{event:'on'});assert.equal(visible(),false);
  screen.close();
});
