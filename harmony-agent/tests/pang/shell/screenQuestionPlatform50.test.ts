// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/ask/ScreenQuestion.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import { readFileSync } from 'node:fs';
import ts from 'typescript';
import * as core from '../../../entry/src/main/ets/core/pang/shell/screenQuestion49';
import type { ScreenQuestionPreferences } from '../../../entry/src/main/ets/core/pang/shell/screenQuestion49';
type Prefs={read():ScreenQuestionPreferences;save(next:ScreenQuestionPreferences):void};
const js=ts.transpileModule(readFileSync('entry/src/main/ets/platform/ScreenQuestionSettings.ets','utf8'),
  {compilerOptions:{target:ts.ScriptTarget.ES2022,module:ts.ModuleKind.CommonJS}}).outputText;
function setup(){
  const store=new Map<string,unknown>();
  const mock={denied:false,flush:false,calls:0,uris:[] as string[]};
  const sdk={
    preferences:{getPreferencesSync:()=>{
      if(mock.denied)throw Error('denied');
      return {getSync:(k:string,fallback:unknown)=>store.get(k)??fallback,
        putSync:(k:string,value:unknown)=>{store.set(k,value);},
        flushSync:()=>{if(mock.flush)throw Error('I/O');}};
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
test('opening settings never reads photos, preserves older dismissals and a later enable survives a fresh owner',()=>{
  const {mock,open,store}=setup();
  assert.deepEqual(open().read(),core.shotPreferences());
  store.set('hint',true);store.set('ignored',5);
  assert.deepEqual(open().read(),core.shotPreferences(false,5,true));
  open().save(core.shotPreferences(true,0,true));
  assert.deepEqual(open().read(),core.shotPreferences(true,0,true));
  assert.equal(mock.calls,0);
});
test('read denial is retryable, partial settings cannot enable, and failed flush rolls back process cache and switch',()=>{
  const {mock,open,store}=setup(),settings=open();
  mock.denied=true;assert.throws(()=>settings.read(),/denied/);mock.denied=false;
  store.set('state.v1','{}');assert.throws(()=>settings.read(),/invalid/);
  settings.save(core.shotPreferences(false));
  let shown=false;
  const owner=new core.ScreenQuestion49(settings.read(),next=>{
    try{settings.save(next);return true;}catch{return false;}
  },prompt=>{shown=!!prompt;});
  mock.flush=true;owner.configure(true);owner.show(true);
  assert.equal(shown,false);assert.equal(open().read().enabled,false);
  mock.flush=false;owner.configure(true);owner.show(true);
  assert.equal(shown,true);assert.equal(open().read().enabled,true);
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
