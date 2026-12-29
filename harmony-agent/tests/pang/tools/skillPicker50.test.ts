// Ported from agent/skill/SkillTransferSource.kt and ui/screens/skills/SkillImportPreview.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import ts from 'typescript';
import * as source from '../../../entry/src/main/ets/core/eta/skills/skillSource';
import * as limits from '../../../entry/src/main/ets/core/eta/skills/skillTypes';
import * as utf8 from '../../../entry/src/main/ets/core/eta/skills/skillUtf8';
import {skillProblem} from '../../../entry/src/main/ets/core/pang/tools/skillNotices49';

const js=ts.transpileModule(readFileSync('entry/src/main/ets/platform/ImportSkill.ets','utf8'),
  {compilerOptions:{module:ts.ModuleKind.CommonJS,target:ts.ScriptTarget.ES2022}}).outputText;
function setup(){
  const state={picked:0,files:['content://selected'],denied:false,size:4,finalSize:4,modified:false,failSecond:false,
    reads:0,closes:0,reviewed:[] as number[]};
  const io={OpenMode:{},open:async()=>({fd:10}),close:async()=>{state.closes++;},
    stat:async()=>{
      if(state.reads&&state.failSecond)throw Error('content://private');
      return {size:state.reads?state.finalSize:state.size,mtime:state.reads&&state.modified?42:1};
    },
    read:async(_:number,chunk:ArrayBuffer)=>{
      new Uint8Array(chunk).set([state.reads+1,state.reads+2]);state.reads+=2;return 2;
    }};
  const picker={DocumentSelectOptions:class{},DocumentViewPicker:class{
    async select(opts:{maxSelectNumber:number}){state.picked++;assert.equal(opts.maxSelectNumber,1);
      if(state.denied)throw Error('content://private');
      return state.files;}
  }};
  const modules:Record<string,object>={
    '@kit.CoreFileKit':{picker,fileIo:io},'../core/eta/skills/skillTypes':limits,
    '../core/eta/skills/skillSource':source,'../core/eta/skills/skillUtf8':utf8,
    './OfflineQrReader':{readQrImage:async()=>assert.fail('must not call photo API')},
    './pang/media/ChatAttachmentStore':{DocumentCodec:class{}},
    '../core/pang/tools/userSkills':{readSkill:(v:Uint8Array)=>{state.reviewed.push(...v);return 'review';}}};
  const api={} as {importSkill:(ctx:object)=>Promise<string|null>};
  new Function('exports','require',js)(api,(k:string)=>{assert.ok(k in modules,k);return modules[k];});
  return {state,choose:()=>api.importSkill({})};
}
test('opening Skills touches no files, picker cancellation returns to settings and denial permits a fresh selection',async()=>{
  const {state,choose}=setup();
  assert.equal(state.picked,0);state.files=[];assert.equal(await choose(),null);
  state.denied=true;await assert.rejects(choose(),{message:'SKILL_FILE_UNAVAILABLE'});
  assert.equal(state.closes,0);assert.deepEqual(state.reviewed,[]);
  state.files=['file://selected'];state.denied=false;assert.equal(await choose(),'review');
  assert.equal(state.closes,1);assert.deepEqual(state.reviewed,[1,2,3,4]);
});
test('empty, growing, replaced, shortened and unreadable Skill files close before review with a localized problem',async()=>{
  for(const mode of ['empty','larger','smaller','replaced','stat']){
    const {state,choose}=setup();
    if(mode==='empty')state.size=0;
    if(mode==='larger')state.finalSize++;
    if(mode==='smaller')state.finalSize--;
    state.modified=mode==='replaced';state.failSecond=mode==='stat';
    await assert.rejects(choose(),error=>{
      assert.equal(skillProblem(error),mode==='empty'?'format':mode==='stat'?'read':'changed');
      assert.doesNotMatch(String(error),/content:|private/);
      return true;
    });
    assert.equal(state.closes,1);assert.deepEqual(state.reviewed,[]);
  }
});
