import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProfileRepository, SecretStorage } from '../../../entry/src/main/ets/core/profiles';
import { FoundationController, emptyShellState } from '../../../entry/src/main/ets/core/foundation/controller';
import { completedTasksFor, openCompletedLocalTask } from '../../../entry/src/main/ets/core/pang/tasks/taskHistoryView';
import { linePageDeclaration } from '../../../entry/src/main/ets/core/pang/base/linePages';
class Memory { raw=''; async read(){return this.raw;} async write(v:string){this.raw=v;} }
async function fixture(){
  let serial=0,now=1000,requests=0;const id=()=>`own-${++serial}`;
  const secret:SecretStorage={put:async()=>{},get:async()=>'',remove:async()=>{}};
  const chats=new ConversationRepository(new Memory(),id,()=>now);
  const profiles=new ProfileRepository(new Memory(),secret,id);const drafts=new DraftRepository(new Memory());
  const c=new FoundationController({chats,profiles,drafts,uuid:id,load:async()=>{await chats.load();await profiles.load();await drafts.load();},transport:()=>({post:async()=>{requests++;throw Error('must not call model');},cancel:()=>{}})});
  await c.initialize();const first=chats.selectedId;await chats.rename(first,'Local task fixture');
  const t=await chats.begin(first,'synthetic-own-request','synthetic-model','synthetic-profile','chat','local-run');
  now=2000;await chats.finish(first,t.turnId,'stopped','synthetic-own-reply');
  const another=await chats.create('synthetic-profile','chat');await c.selectConversation(another);
  return {c,chats,first,another,requests:()=>requests};
}
test('actual task hub and registered line page share explicit own-history selection; no model call',async()=>{
  assert.equal(completedTasksFor(undefined,emptyShellState()),null);
  const {c,first,another,requests}=await fixture();
  c.navigateHub('tasks');assert.equal(c.snapshot().screen,'tasks');
  const rows=completedTasksFor(c,c.snapshot())!;assert.equal(rows.length,1);assert.equal(rows[0].conversationId,first);
  assert.equal(rows[0].title,'Local task fixture');assert.equal(rows[0].status,'stopped');assert.equal(rows[0].durationMs,1000);
  assert.doesNotMatch(JSON.stringify(rows),/synthetic-own-request|synthetic-own-reply|synthetic-model|synthetic-profile/);
  assert.equal(await openCompletedLocalTask(c,{...rows[0],runId:'another-run'}),false);assert.equal(c.ports.chats.selectedId,another);
  assert.equal(await openCompletedLocalTask(c,rows[0]),true);assert.equal(c.snapshot().screen,'chat');assert.equal(c.ports.chats.selectedId,first);
  assert.equal(await openCompletedLocalTask(c,rows[0]),false); // stale detached page callback
  await c.selectConversation(another);assert.equal(linePageDeclaration('Tasks')?.line,'tasks');assert.equal(c.openLinePage('Tasks'),true);
  assert.equal(await openCompletedLocalTask(c,rows[0]),true);assert.equal(c.navigation.linePages.size,0);assert.equal(c.ports.chats.selectedId,first);assert.equal(requests(),0);
});
test('current hub route and line dispatcher share one production TasksScreen, and all three scheduled routes require the scheduler',async()=>{
  const shell=readFileSync('entry/src/main/ets/ui/eta/navigation/AgentAppShell.ets','utf8');
  const dispatcher=readFileSync('entry/src/main/ets/ui/pang/tasks/TasksPages.ets','utf8');
  assert.match(shell,/name === 'PangTasks'\) \{ TasksPages\(\{state:this\.state,controller:this\.controller,name:'Tasks'\}\)/);
  assert.match(dispatcher,/this\.name==='Tasks'\)\{TasksScreen/);
  assert.doesNotMatch(shell,/PangTaskCenter/);
  const {c}=await fixture();
  const expected={line:'tasks',presentation:'window',available:true,linePage:true,existingLocalCallback:null};
  assert.deepEqual(linePageDeclaration('ScheduledTasks'),{...expected,name:'ScheduledTasks',argument:'none',settingsRow:'route_scheduled_tasks'});
  assert.deepEqual(linePageDeclaration('ScheduledTaskDetail'),{...expected,name:'ScheduledTaskDetail',argument:'local-id'});
  assert.deepEqual(linePageDeclaration('ScheduledTaskEditor'),{...expected,name:'ScheduledTaskEditor',argument:'reserved-typed'});
  assert.equal(c.openLinePage('ScheduledTasks'),false);
  assert.equal(c.openLinePage('ScheduledTaskDetail','task-id'),false);
  assert.equal(c.openLinePage('ScheduledTaskEditor'),false);
  assert.deepEqual(c.snapshot().linePages,[]);assert.equal(c.snapshot().screen,'chat');
});
