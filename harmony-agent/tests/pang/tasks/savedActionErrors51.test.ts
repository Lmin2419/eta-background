// CommonTasksScreen.kt. Drive the actual ArkUI handlers and task library,
// substituting only the document store to simulate platform write failures.
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {test} from 'node:test';
import {runInNewContext} from 'node:vm';
import {ScriptTarget,transpileModule} from 'typescript';
import {SavedTask,SavedTasks,validTemplate} from '../../../entry/src/main/ets/core/pang/tasks/savedTasks';

interface Editor {
  save():Promise<void>;
  confirmDelete(task:SavedTask):Promise<void>;
  issue:string;
  editor:boolean;
  manage:string;
}
function callbacks(){
  const source=readFileSync('entry/src/main/ets/ui/pang/tasks/SavedTaskList.ets','utf8');
  const first=source.indexOf('private async save()'),second=source.indexOf('private remove(',first);
  const third=source.indexOf('private async confirmDelete('),end=source.indexOf('private run(',third);
  assert.ok(first>0&&second>first&&third>second&&end>third);
  const js=transpileModule('class Editor {'+source.slice(first,second)+source.slice(third,end)+'} new Editor()',
    {compilerOptions:{target:ScriptTarget.ES2022}}).outputText;
  return runInNewContext(js,{validTemplate,$r:(id:string)=>id}) as Editor;
}

test('missing platform errors keep the saved task and its edits available for retry and report only the affected operation',async()=>{
  let raw='',mode='ok';
  const store={read:async()=>raw,write:async(s:string)=>{
    if(mode==='empty')throw undefined;
    if(mode==='null')throw null;
    raw=s;
  }};
  const create=()=>new SavedTasks(store,()=> 'task');
  const tasks=create();await tasks.load();
  const initial={name:'notes',instruction:'first draft',parameterized:false};
  await tasks.save(initial);
  const original=tasks.snapshot().items[0],draft={...initial,instruction:'amended'};
  const log:string[]=[];
  const controller={ports:{savedTasks:tasks},log:(group:string,stage:string)=>log.push(group+':'+stage)};
  const editor=Object.assign(callbacks(),{controller,view:tasks.snapshot(),editor:true,manage:original.id,
    saved:original,template:()=>draft});
  mode='empty';
  await editor.save();
  assert.equal(editor.issue,'app.string.common_tasks_save_failed');
  assert.equal(editor.editor,true);
  assert.equal(editor.template().instruction,'amended');
  assert.equal(tasks.snapshot().items[0].instruction,'first draft');
  mode='ok';await editor.save();
  assert.equal(editor.issue,'');assert.equal(editor.editor,false);
  const reopened=create();await reopened.load();
  const saved=reopened.snapshot().items[0];
  assert.equal(saved.instruction,'amended');
  mode='null';await editor.confirmDelete(saved);
  assert.equal(editor.issue,'app.string.common_tasks_save_failed');
  assert.equal(editor.manage,saved.id);
  assert.equal(tasks.snapshot().items.length,1);
  await editor.confirmDelete(original);
  assert.equal(editor.issue,'app.string.common_tasks_conflict');
  assert.equal(tasks.snapshot().items.length,1);
  mode='ok';await editor.confirmDelete(saved);
  assert.equal(editor.issue,'');assert.equal(editor.manage,'');
  await reopened.load();assert.deepEqual(reopened.snapshot().items,[]);
  assert.deepEqual(log,['storage:saved-task.save','storage:saved-task.remove']);
});
