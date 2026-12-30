// Exercise the production SkillShareDialog.kt port with a local archive and
// system replacements. No actual system picker or sharing target is opened.
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {test} from 'node:test';
import {runInNewContext} from 'node:vm';
import {ScriptTarget,transpileModule} from 'typescript';

const file=readFileSync('entry/src/main/ets/ui/pang/tools/SkillTransferDialog.ets','utf8');
const start=file.indexOf('  aboutToAppear():void');
const stop=file.indexOf('  private async submit()',start);
assert.ok(start>0&&stop>start);
const script=transpileModule('class Transfer {'+file.slice(start,stop)+'} new Transfer()',
  {compilerOptions:{target:ScriptTarget.ES2022}}).outputText;
interface Transfer {
  ready:boolean;error:boolean;busy:boolean;qrSave:boolean;archive?:Uint8Array;bitmap?:unknown;
  prepare():Promise<void>;exportFile(mode:string):Promise<void>;aboutToDisappear():void;
}
function setup(){
  const stages:string[]=[],saves:string[]=[];
  const state={closed:0,renders:0,releases:0,shared:0,ready:false,permit:false,confirm:false,current:true,
    release:'ok',empty:false,emptyPng:false,changeWhileEncoding:false,closeWhileRendering:false};
  const api={
    Error,offlineQr:()=>({}),
    qrPixelMap:async()=>{
      state.renders++;
      if(state.closeWhileRendering)dialog.aboutToDisappear();
      if(state.empty)return undefined;
      return {release:()=>{
        state.releases++;
        if(state.release==='throw')throw Error('private');
        if(state.release==='reject')return Promise.reject();
        if(state.release==='absent')return undefined;
        return Promise.resolve();
      }};
    },
    shareQrPng:async()=>{
      state.shared++;
      if(!state.permit)throw Error('private');
    },
    qrPng:async()=>{
      if(state.changeWhileEncoding)state.current=false;
      return state.emptyPng?new Uint8Array():new Uint8Array([1,2]);
    },
    saveBinary:async(_context:unknown,name:string,data:Uint8Array)=>{
      saves.push(name+' '+data.byteLength);return state.confirm;
    }
  };
  const dialog:Transfer=Object.assign(runInNewContext(script,api),{
    preparing:false,ready:false,busy:false,qrSave:false,closed:false,error:false,
    record:(stage:string)=>stages.push(stage),isCurrent:()=>state.current,
    source:{id:'timer',transferLink:'sample'},packaged:()=>state.ready?new Uint8Array([1]):new Uint8Array(),
    getUIContext:()=>({getHostContext:()=>({})}),controller:{close:()=>{state.closed++;}}
  });
  return {dialog,state,stages,saves};
}

test('empty Skill archive stays retryable, denied QR sharing permits a cancelled and then confirmed PNG save',async()=>{
  const {dialog,state,stages,saves}=setup();
  await dialog.prepare();
  assert.equal(dialog.ready,false);assert.equal(dialog.error,true);
  assert.equal(dialog.archive,undefined);
  assert.deepEqual(stages,['skill ZIP review']);
  state.ready=true;await dialog.prepare();
  assert.equal(dialog.ready,true);assert.equal(dialog.error,false);
  assert.equal(state.renders,0);
  await dialog.exportFile('image');
  assert.equal(dialog.error,true);assert.equal(dialog.qrSave,true);
  assert.equal(state.renders,1);
  await dialog.exportFile('save');
  assert.equal(state.closed,0);
  assert.equal(dialog.error,false);
  state.confirm=true;await dialog.exportFile('save');
  assert.deepEqual(saves,['timer.png 2','timer.png 2']);
  assert.equal(state.closed,1);assert.equal(state.renders,1);
  assert.deepEqual(stages,['skill ZIP review','skill QR share']);
  dialog.aboutToDisappear();
  assert.equal(state.releases,1);
});

test('empty, stale and late QR results cannot open a system target or write a file',async()=>{
  const {dialog,state,stages,saves}=setup();
  state.ready=true;await dialog.prepare();
  state.empty=true;await dialog.exportFile('image');
  assert.equal(state.shared,0);assert.equal(dialog.error,true);
  state.empty=false;state.emptyPng=true;await dialog.exportFile('save');
  assert.equal(dialog.error,true);
  state.emptyPng=false;state.changeWhileEncoding=true;await dialog.exportFile('save');
  assert.equal(dialog.error,true);assert.deepEqual(saves,[]);
  assert.deepEqual(stages,['skill QR render','skill PNG encode','skill PNG encode']);
  dialog.aboutToDisappear();
  const late=setup();
  late.state.ready=true;await late.dialog.prepare();
  late.state.closeWhileRendering=true;await late.dialog.exportFile('image');
  assert.equal(late.state.shared,0);assert.equal(late.state.releases,1);
  assert.equal(late.dialog.bitmap,undefined);
});

test('closing the Skill share dialog releases the bitmap once even on a sync throw, empty return or async rejection',async()=>{
  for(const mode of ['ok','throw','absent','reject']){
    const {dialog,state,stages}=setup();
    state.ready=true;state.permit=true;state.release=mode;
    await dialog.prepare();await dialog.exportFile('image');
    assert.equal(dialog.error,false);assert.equal(dialog.qrSave,false);
    assert.equal(state.shared,1);
    assert.doesNotThrow(()=>dialog.aboutToDisappear());
    dialog.aboutToDisappear();await Promise.resolve();
    assert.equal(state.releases,1);
    assert.deepEqual(stages,mode==='ok'?[]:['skill QR release']);
  }
});
