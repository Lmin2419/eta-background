// Ported from ui/components/HomeEmptyState.kt and ui/app/AgentAppRoot.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { emptyShellState } from '../../../entry/src/main/ets/core/foundation/controller';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { SavedTasks } from '../../../entry/src/main/ets/core/pang/tasks/savedTasks';
import { homeTasks,homeWorkbenchRows,homeDesktopRuns,suggestionAllowed,workbenchVisible } from '../../../entry/src/main/ets/core/pang/chat/homeEmptyState';

test('regular new conversation suggestions preserve drafts and never dispatch automatically',async()=>{
  const owner=previewController();
  await owner.initialize();const id=owner.snapshot().chat.id;
  assert.equal(workbenchVisible(owner.snapshot()),false);
  await owner.newConversation();
  assert.equal(suggestionAllowed(owner.snapshot()),true);
  owner.reuse('compare phones');
  assert.equal(suggestionAllowed(owner.snapshot()),false);
  assert.equal(owner.runtime.active(),false);
  await owner.newConversation();
  assert.notEqual(owner.snapshot().chat.id,id);
  await owner.selectConversation(id);
  assert.equal(owner.snapshot().chat.input,'compare phones');
  assert.equal(owner.snapshot().chat.rows.length,0);
  const project=owner.snapshot();project.chat.projectId='project';
  assert.equal(workbenchVisible(project),false);
  const role=owner.snapshot();role.chat.characterName='R';
  assert.equal(workbenchVisible(role),false);
});
test('workbench recency excludes archived, role, and current conversations without changing drawer ordering',()=>{
  const s=emptyShellState();s.ready=true;s.chat.id='8';
  s.conversations=Array.from({length:8},(_,n)=>({id:String(n+1),title:String(n+1),updatedAt:n+1,
    count:1,preview:'',archived:n===6,isCharacter:n===5,pinned:n===0}));
  s.paneGroups=[{label:'today',id:'today',section:'Today',items:s.conversations.map(c=>({id:c.id,title:c.title,preview:'',
    updatedAtMillis:c.updatedAt,timeLabel:'',isActiveRun:c.id==='5',runStatus:null,isPinned:c.pinned!,isArchived:c.archived}))}];
  assert.deepEqual(homeWorkbenchRows(s).recent.map(c=>c.id),['5','4','3']);
  assert.equal(s.paneGroups[0].items.length,8);
  const desk={title:'Desktop',updatedAt:1,pinned:false,busy:true,attention:false,unread:false,archived:false,blank:false,subagent:false,workspaceId:null};
  const rows=[{...desk,id:'open'},{...desk,id:'hidden',archived:true},{...desk,id:'idle',busy:false},{...desk,id:'sub',subagent:true}];
  assert.deepEqual(homeDesktopRuns(rows,true).map(r=>r.id),['open']);
  assert.deepEqual(homeDesktopRuns(rows,false),[]);
});
test('the two task shortcuts retain recent order after reopen, edits and removals without keeping parameter values',async()=>{
  let stored='',next=0;
  const open=async()=>{
    const s=new SavedTasks({read:async()=>stored,write:async raw=>{stored=raw;}},()=>String(++next));
    await s.load();return s;
  };
  const store=await open();
  const task={instruction:'Search {{term}}',parameterized:true};
  for(let n=1;n<=22;n++){const id=await store.save({...task,name:'task'+n});await store.markRun(id,1);}
  assert.equal(store.snapshot().items.filter(t=>t.homeOrder).length,20);
  assert.equal(store.instruction('21',1,['private search']),'Search private search');
  await store.markRun('21',1);
  await store.save({...task,name:'renamed'},'21',1);
  assert.deepEqual(homeTasks((await open()).snapshot().items).map(t=>t.name),['renamed','task22']);
  assert.equal(stored.includes('private search'),false);
  await store.remove('21',2);
  assert.deepEqual(homeTasks((await open()).snapshot().items).map(t=>t.id),['22','20']);
  await assert.rejects(()=>store.markRun('21',1));
});
