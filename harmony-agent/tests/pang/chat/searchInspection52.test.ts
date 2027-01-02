import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {test} from 'node:test';
import {ModuleKind, ScriptTarget, transpileModule} from 'typescript';

function trialWindow(){
  const source=readFileSync('scripts/pang-ci/native/overlay/NativeBridge.ets','utf8');
  const inspect=source.slice(source.indexOf('  private static inspectWindow('),source.indexOf('  static start(stage:'));
  const js=transpileModule('export class NativeBridge{'+inspect+'}',{
    compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}
  }).outputText;
  const result={} as {NativeBridge:{front:boolean;regenerateModels:boolean;inspectWindow:(ui:object,keyboard:number)=>string}};
  new Function('exports',js)(result);
  return result.NativeBridge;
}

test('resolves the two attached controls only in the foreground regeneration trial, never from an old frame',()=>{
  const field='chat-regenerate-search';
  const bridge=trialWindow();
  let main='{"$type":"root"}';
  let visible=true,attached=true,opacity=1,query='',reads=0;
  const info=(id:string)=>({$type:id===field?'TextInput':'Button',$attrs:{id,focused:id===field,text:query},$rect:'10,50,35,42'});
  const ui={
    getFilteredInspectorTree:()=>main,
    getAttachedFrameNodeById:(id:string)=>{
      reads++;
      return {isAttached:()=>attached,isVisible:()=>visible,getOpacity:()=>opacity,getId:()=>id,getInspectorInfo:()=>info(id)};
    }
  };
  bridge.front=true;
  assert.equal(bridge.inspectWindow(ui,248),main);
  bridge.regenerateModels=true;
  assert.equal(bridge.inspectWindow(ui,0),main);
  bridge.front=false;
  assert.equal(bridge.inspectWindow(ui,248),main);
  bridge.front=true;
  const base=main;
  main=JSON.stringify(info(field));
  assert.equal(bridge.inspectWindow(ui,248),main);
  assert.equal(reads,0);
  main=base;
  for(query of ['','extra']){
    const frame=JSON.parse(bridge.inspectWindow(ui,248));
    assert.deepEqual(frame.windowTree,JSON.parse(main));
    assert.deepEqual(frame.attachedSearch,[field,field+'-cancel'].map(info));
  }
  visible=false;
  assert.equal(bridge.inspectWindow(ui,248),main);
  visible=true;attached=false;
  assert.equal(bridge.inspectWindow(ui,248),main);
  attached=true;opacity=0;
  assert.equal(bridge.inspectWindow(ui,248),main);
});
