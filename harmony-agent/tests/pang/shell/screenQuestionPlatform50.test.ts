// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/ask/ScreenQuestion.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import { readFileSync } from 'node:fs';
import ts from 'typescript';
import * as core from '../../../entry/src/main/ets/core/pang/shell/screenQuestion49';
import type { ScreenQuestionPreferences } from '../../../entry/src/main/ets/core/pang/shell/screenQuestion49';
type Prefs={read():Promise<ScreenQuestionPreferences>;save(next:ScreenQuestionPreferences):Promise<void>;configure(on:boolean):Promise<ScreenQuestionPreferences>};
const js=ts.transpileModule(readFileSync('entry/src/main/ets/platform/ScreenQuestionSettings.ets','utf8'),
  {compilerOptions:{target:ts.ScriptTarget.ES2022,module:ts.ModuleKind.CommonJS}}).outputText;
function setup(){
  const store=new Map<string,unknown>(),disk=new Map<string,unknown>();
  const mock={denied:false,flush:false,calls:0,uris:[] as string[],opens:0,flushes:0,putFailed:false,evictions:0,
    beforeFlush:async()=>{},beforeRead:async()=>{}};
  const sdk={
    preferences:{getPreferences:async(_ctx:object,options:object)=>{
      assert.deepEqual(options,{name:'screen_question'});
      mock.opens++;
      if(mock.denied)throw Error('denied');
      return {get:async(k:string,fallback:unknown)=>{await mock.beforeRead();return store.get(k)??fallback;},
        put:async(k:string,value:unknown)=>{store.set(k,value);if(mock.putFailed)throw Error('partial put');},
        flush:async()=>{
          mock.flushes++;await mock.beforeFlush();if(mock.flush)throw Error('I/O');
          disk.clear();for(const [key,value] of store)disk.set(key,value);
        }};
    },removePreferencesFromCache:async(_ctx:object,options:object)=>{
      assert.deepEqual(options,{name:'screen_question'});
      mock.evictions++;store.clear();for(const [key,value] of disk)store.set(key,value);
    }},
    photoAccessHelper:{PhotoSelectOptions:class{},PhotoViewMIMETypes:{IMAGE_TYPE:'image'},
      PhotoViewPicker:class{async select(opts:object){
        mock.calls++;assert.deepEqual({...opts},{maxSelectNumber:1,MIMEType:'image'});
        if(mock.denied)throw Error('denied');
        return {photoUris:mock.uris};
      }}}
  };
  const modules=new Map<string,object>([['@kit.ArkData',sdk],['@kit.MediaLibraryKit',sdk],['../core/pang/shell/screenQuestion49',core]]);
  const api={} as {ScreenQuestionSettings:new (ctx:object)=>Prefs;pickQuestionImage:()=>Promise<string>};
  new Function('exports','require',js)(api,(name:string)=>{assert.ok(modules.has(name),name);return modules.get(name);});
  return {mock,store,open:()=>new api.ScreenQuestionSettings({}),pick:api.pickQuestionImage};
}
test('opening settings never reads photos, preserves older dismissals and a later enable survives a fresh owner',async()=>{
  const {mock,open,store}=setup();
  assert.deepEqual(await open().read(),core.shotPreferences());
  store.set('hint',true);store.set('ignored',5);
  assert.deepEqual(await open().read(),core.shotPreferences(false,5,true));
  await open().save(core.shotPreferences(true,0,true));
  assert.deepEqual(await open().read(),core.shotPreferences(true,0,true));
  assert.equal(mock.calls,0);
});
test('read denial is retryable, partial settings cannot enable, and failed flush rolls back process cache and switch',async()=>{
  const {mock,open,store}=setup(),settings=open();
  mock.denied=true;await assert.rejects(settings.read(),/denied/);mock.denied=false;
  store.set('state.v1','{}');await assert.rejects(settings.read(),/invalid/);
  await settings.save(core.shotPreferences(false));
  let shown=false;
  const owner=new core.ScreenQuestion49(await settings.read(),next=>settings.save(next),prompt=>{shown=!!prompt;});
  mock.flush=true;await owner.configure(true);owner.show(true);
  assert.equal(shown,false);assert.equal((await open().read()).enabled,false);
  mock.flush=false;await owner.configure(true);owner.show(true);
  assert.equal(shown,true);assert.equal((await open().read()).enabled,true);
  owner.dismiss();
});
test('system image picker only authorizes one image, treats cancel separately and recovers after refusal',async()=>{
  const {mock,pick}=setup();
  assert.equal(mock.calls,0);assert.equal(await pick(),'');
  mock.denied=true;await assert.rejects(pick(),/denied/);mock.denied=false;
  mock.uris=[''];await assert.rejects(pick(),/invalid/);
  mock.uris=['first','second'];await assert.rejects(pick(),/invalid/);
  mock.uris=['chosen'];assert.equal(await pick(),'chosen');
});

function gate(){
  let open=()=>{},entered=()=>{};
  const started=new Promise<void>(resolve=>{entered=resolve;});
  const pending=new Promise<void>(resolve=>{open=resolve;});
  return {started,open,pause:async()=>{entered();await pending;}};
}

test('a recreated owner queues behind a pending flush, not behind a stale process cache value',async()=>{
  const {mock,open}=setup(),first=open();
  await first.save(core.shotPreferences(false,5,true));
  const block=gate();mock.beforeFlush=block.pause;
  const writing=first.save(core.shotPreferences(true,0,true));
  await block.started;
  const opens=mock.opens;
  const reading=open().read();
  await new Promise<void>(resolve=>setImmediate(resolve));
  assert.equal(mock.opens,opens);
  block.open();await writing;
  assert.deepEqual(await reading,core.shotPreferences(true,0,true));
  assert.equal(mock.calls,0);
});

test('a switch before the first read finishes keeps older hint state, ignores stale restore and persists after unmount',async()=>{
  const {mock,open,store}=setup(),block=gate(),visible:boolean[]=[];
  store.set('hint',true);store.set('ignored',4);mock.beforeRead=block.pause;
  const owner=new core.ScreenQuestionOwner49(open(),(enabled,error)=>{assert.equal(error,'');visible.push(enabled);},()=>{});
  const loading=owner.start(true);
  await block.started;
  const disable=owner.toggle(false);
  assert.equal(owner.model,undefined);block.open();await loading;await disable;
  assert.deepEqual(visible,[false]);
  assert.deepEqual(await open().read(),core.shotPreferences(false,0,true));
  const waiting=gate();mock.beforeFlush=waiting.pause;
  const enable=owner.toggle(true);await waiting.started;
  owner.dispose();
  const reading=open().read();waiting.open();await enable;
  assert.deepEqual(await reading,core.shotPreferences(true,0,true));
  assert.deepEqual(visible,[false]);assert.equal(owner.model,undefined);
  assert.equal(mock.calls,0);
});

test('late results cannot undo a newer switch, and failed flush restores the last durable setting',async()=>{
  const {mock,open}=setup(),visible:string[]=[];
  const owner=new core.ScreenQuestionOwner49(open(),(enabled,error)=>visible.push(String(enabled)+'/'+error),()=>{});
  await owner.start(true);
  const first=gate();
  mock.beforeFlush=async()=>{
    if(mock.flushes===1)await first.pause();
    if(mock.flushes===2)throw Error('io');
  };
  const disable=owner.toggle(false);await first.started;
  const enable=owner.toggle(true);
  first.open();await disable;await enable;
  assert.deepEqual(visible,['true/','false/write']);
  assert.deepEqual(await open().read(),core.shotPreferences(false));
  await owner.toggle(true);
  assert.deepEqual(visible,['true/','false/write','true/']);
  assert.deepEqual(await open().read(),core.shotPreferences(true));
  owner.dispose();
});

test('denied read fails closed, a later explicit switch recovers and a detached read never updates the UI',async()=>{
  const {mock,open}=setup(),visible:string[]=[];
  const make=()=>new core.ScreenQuestionOwner49(open(),(enabled,error)=>visible.push(String(enabled)+'/'+error),()=>{});
  const owner=make();mock.denied=true;
  await owner.start(true);
  assert.deepEqual(visible,['false/read']);
  mock.denied=false;await owner.toggle(true);
  assert.deepEqual(visible,['false/read','true/']);
  owner.dispose();
  const block=gate(),stale=make();
  mock.beforeRead=block.pause;
  const loading=stale.start(true);await block.started;
  stale.dispose();block.open();await loading;
  assert.deepEqual(visible,['false/read','true/']);
  assert.equal(mock.calls,0);
});

test('a second error while restoring a partial put discards only the preferences cache before the next read',async()=>{
  const {mock,open}=setup();
  const saved=core.shotPreferences(false,5,true);
  await open().save(saved);
  mock.putFailed=true;
  const failure=open().save(core.shotPreferences(true));
  const reading=open().read();
  await assert.rejects(failure,/not saved/);
  assert.deepEqual(await reading,saved);
  assert.equal(mock.evictions,1);
  mock.putFailed=false;
  assert.deepEqual(await open().configure(true),core.shotPreferences(true,0,true));
  assert.equal(mock.calls,0);
});
