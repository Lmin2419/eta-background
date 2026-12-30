// ProjectEditorSheet.kt and native system picker return.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import {test} from 'node:test';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {ScriptTarget,transpileModule} from 'typescript';

function editor(){
 const source=readFileSync('entry/src/main/ets/ui/pang/library/PangProjectsHubTab.ets','utf8');
 const start=source.indexOf('private operation:number'),end=source.indexOf('@State private name:',start);
 assert.ok(start>0&&end>start);
 const js=transpileModule('new class Editor { '+source.slice(start,end)+' }()',{compilerOptions:{target:ScriptTarget.ES2022}}).outputText;
 const state={time:1000,exits:0};
 const model=runInNewContext(js,{Date:{now:()=>state.time},DismissReason:{PRESS_BACK:0}}) as {
   chooseFolder():Promise<void>;dismissFolderSheet(action:{reason:number;dismiss():void}):void;folder(uri:string):void
 };
 const ui=Object.assign(model,{sheetVisible:true,sheetMode:'editor',folders:{choose:async()=>''},
   name:'project49',busy:false,uri:'',pickerError:false,pickerCancelled:false});
 const dismiss=(reason=0)=>ui.dismissFolderSheet({reason,dismiss:()=>{state.exits++;}});
 return {ui,state,dismiss};
}
test('the picker return and trailing Back from the same key keep an unsaved project open; a second Back closes it',async()=>{
 const {ui,state,dismiss}=editor();
 const pending=ui.chooseFolder();assert.equal(ui.busy,true);
 dismiss();assert.equal(state.exits,0);
 await pending;assert.equal(ui.busy,false);assert.equal(ui.pickerCancelled,true);
 state.time+=84;dismiss();
 assert.equal(state.exits,0);assert.equal(ui.name,'project49');
 dismiss();assert.equal(state.exits,1);
});

test('no stale suppression on later Back, another project, or explicit sheet dismissal',async()=>{
 const {ui,state,dismiss}=editor();
 ui.folders.choose=async()=>{throw Error('declined');};
 await ui.chooseFolder();assert.equal(ui.pickerError,true);
 state.time+=500;dismiss();assert.equal(state.exits,1);
 ui.folders.choose=async()=>'selected';
 await ui.chooseFolder();assert.equal(ui.uri,'selected');dismiss(1);assert.equal(state.exits,2);
 await ui.chooseFolder();ui.folder('');dismiss();assert.equal(state.exits,3);
});
