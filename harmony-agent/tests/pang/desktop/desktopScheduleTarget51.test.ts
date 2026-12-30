// DesktopSchedulesScreen.kt target selection @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import {test} from 'node:test';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {ScriptTarget,transpileModule} from 'typescript';
import {checkDraft,scheduleDraft} from '../../../entry/src/main/ets/core/pang/desktop/desktopSchedules';

function edit(){
 const source=readFileSync('entry/src/main/ets/ui/pang/desktop/DesktopSchedules.ets','utf8');
 const begin=source.indexOf('private async save()'),end=source.indexOf('private remove(',begin);
 assert.ok(begin>0&&end>begin);
 const js=transpileModule('new class Form {'+source.slice(begin,end)+'}()',{compilerOptions:{target:ScriptTarget.ES2022}}).outputText;
 const handler=runInNewContext(js,{hideKeyboard:()=>{},Edge:{Bottom:'bottom'},$r:(id:string)=>id}) as {save():Promise<void>};
 const draft={...scheduleDraft(),target:'session',title:'agenda',prompt:'report'};
 const moves:string[]=[];
 const controls={
   client:{saveSchedule:async()=>checkDraft(draft).problem},draft,request:0,editing:true,showSheet:true,issue:'',
   ready:()=>true,getUIContext:()=>({}),notify:()=>{},log:()=>{},formScroller:{scrollEdge:(edge:string)=>moves.push(edge)}
 };
 return {form:Object.assign(handler,controls),moves};
}

test('missing session brings the last section into view without selecting a row or submitting a different target',async()=>{
 const {form,moves}=edit();
 await form.save();assert.equal(form.issue,'session');assert.equal(form.showSheet,true);
 assert.equal(form.draft.sessionId,'');assert.deepEqual(moves,['bottom']);
 form.draft.sessionId='test';await form.save();
 assert.equal(form.showSheet,false);assert.deepEqual(moves,['bottom']);
});
test('a different validation error or late reply cannot move a new sheet',async()=>{
 const {form,moves}=edit();
 form.draft.prompt='';await form.save();assert.notEqual(form.issue,'session');
 assert.deepEqual(moves,[]);
 form.draft.prompt='report';const pending=form.save();form.request++;
 await pending;assert.deepEqual(moves,[]);
});
