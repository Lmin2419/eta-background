// HomeEmptyState.kt and AgentAppRoot.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ModuleKind,ScriptTarget,transpileModule } from 'typescript';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { homeTasks,suggestionAllowed } from '../../../entry/src/main/ets/core/pang/chat/homeEmptyState';
import { renderTemplate,SavedTasks,type SavedTask } from '../../../entry/src/main/ets/core/pang/tasks/savedTasks';

interface Form {
  pick(task:SavedTask):void;run(task:SavedTask):Promise<void>;fits():boolean;
  values:string[];running:boolean;failed:boolean;selected?:SavedTask;sheet:boolean[][];
}
const template={name:'quick51',instruction:'{{topic}}-{{mode}}-51',parameterized:true};
function form(owner:ReturnType<typeof previewController>):Form{
  const source=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/chat/HomeEmptyState.ets',import.meta.url),'utf8');
  const methods=source.slice(source.indexOf('  private pick('),source.indexOf('  private example()'));
  const js=transpileModule('class Shortcut {running=false;failed=false;values=[];sheet=[];onTaskSheet=open=>{this.sheet.push([open,!!this.selected]);};'+methods+'}',{
    compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.None}}).outputText;
  return Function('suggestionAllowed','renderTemplate','controller',js+
    ';return Object.assign(new Shortcut(),{controller,state:controller.snapshot()})')(suggestionAllowed,renderTemplate,owner);
}
async function fixture(){
  const c=previewController();await c.initialize();await c.newConversation();
  const tasks=c.ports.savedTasks!,id=await tasks.save(template);
  const task=homeTasks(tasks.snapshot().items)[0];
  assert.equal(task.id,id);
  return {c,tasks,task};
}
test('home task requires both parameters, never applies an edited task to the old form and protects the draft',async()=>{
  const {c,tasks,task}=await fixture(),ui=form(c),id=c.snapshot().chat.id;
  ui.pick(task);assert.deepEqual(ui.values,['','']);assert.equal(ui.fits(),false);
  // 首页要先知道面板要开，键盘弹出时才不会把面板挂着的那一块撤掉。
  assert.deepEqual(ui.sheet,[[true,false]]);
  ui.values=['discard',' '];assert.equal(ui.fits(),false);
  ui.pick(task);assert.deepEqual(ui.values,['','']);
  ui.values=['hello','world'];assert.equal(ui.fits(),true);
  await tasks.save({...template,instruction:'changed {{topic}}'},task.id,task.revision);
  await ui.run(task);
  assert.equal(ui.running,false);assert.equal(ui.failed,true);assert.equal(ui.selected,task);
  assert.deepEqual(ui.values,['hello','world']);assert.equal(c.snapshot().chat.id,id);
  assert.equal(c.snapshot().chat.rows.length,0);
  c.draft('private draft');await ui.run(task);await c.flush();
  assert.equal(c.snapshot().chat.input,'private draft');assert.equal(c.snapshot().chat.id,id);
});
test('a rejected home shortcut keeps the ordinary failure notice, repeated taps cannot start a second chat',async()=>{
  const {c,task}=await fixture(),ui=form(c);
  ui.pick(task);ui.values=['quota','prefix'];
  const before=c.snapshot().chat.id;
  const first=ui.run(task);
  assert.equal(ui.running,true);
  await Promise.all([first,ui.run(task)]);await c.runtime.idle();await c.flush();
  assert.equal(ui.running,false);assert.equal(ui.selected,undefined);
  const chat=c.snapshot().chat;assert.notEqual(chat.id,before);assert.equal(chat.rows.length,1);
  assert.equal(chat.rows[0].request,'quota-prefix-51');
  assert.match(chat.rows[0].notice||'',/服务商额度不足/);
  assert.equal(c.snapshot().conversations.filter(row=>row.count>0).length,1);
});
test('reopened tasks remember the template and order without saving any previous parameter values',async()=>{
  let raw='';
  const store={async read(){return raw;},async write(value:string){raw=value;}};
  const first=previewController();first.ports.savedTasks=new SavedTasks(store,()=> 'shortcut51');
  await first.initialize();await first.newConversation();await first.ports.savedTasks.save(template);
  const original=homeTasks(first.ports.savedTasks.snapshot().items)[0],last=form(first);
  last.pick(original);last.values=['private','words'];await last.run(original);
  await first.runtime.idle();await first.flush();
  assert.doesNotMatch(raw,/private|words/);
  const next=previewController();next.ports.savedTasks=new SavedTasks(store,()=> 'other');
  await next.initialize();await next.newConversation();
  const task=homeTasks(next.ports.savedTasks.snapshot().items)[0],ui=form(next);
  assert.equal(task.homeOrder,1);ui.pick(task);assert.deepEqual(ui.values,['','']);
  ui.values=['news','today'];await ui.run(task);await next.runtime.idle();await next.flush();
  const chat=next.snapshot().chat;
  assert.equal(chat.rows.length,1);assert.equal(chat.rows[0].request,'news-today-51');
  assert.match(chat.rows[0].reply,/这是预览数据/);assert.doesNotMatch(raw,/news|today/);
});
