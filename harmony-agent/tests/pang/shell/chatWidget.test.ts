import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { launcherIntent,widgetState } from '../../../entry/src/main/ets/core/pang/shell/chatWidget';
import { ConversationSummary } from '../../../entry/src/main/ets/core/conversations';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';

const summary=(id:string,updatedAt:number,options:Partial<ConversationSummary>={}):ConversationSummary=>({
  id,updatedAt,title:'  '+id+'\nnot shown',count:1,preview:'private preview',...options
});
test('card selects only three recent, unarchived conversations, without draft or turn data',()=>{
  const source=[summary('a',3),summary('archived',100,{archived:true}),summary('blank',97,{count:0}),
    summary('b',2),summary('pinned',1,{pinned:true}),summary('c',5,{title:'\n\n'})];
  const state=widgetState(source,id=>id==='a'||id==='b'||id==='archived');
  assert.deepEqual(state,{active:2,task:'a',recent:[{id:'c',title:''},{id:'a',title:'a'},{id:'b',title:'b'}]});
  assert.doesNotMatch(JSON.stringify(state),/private preview|not shown|archived|blank|pinned/);
  assert.equal(source[1].archived,true);
});
test('a cold compose shortcut and tasks card use ordinary home navigation and preserve unrelated draft text',async()=>{
  const controller=previewController();
  assert.ok(await controller.launchFromDesktop('new_chat',''));
  const first=controller.snapshot().chat.id;
  controller.draft('pending text');
  assert.ok(await controller.launchFromDesktop('new_chat',''));
  const next=controller.snapshot().chat.id;
  assert.notEqual(first,next);assert.equal(controller.snapshot().chat.input,'');
  assert.equal(controller.ports.drafts.message(first).text,'pending text');
  assert.ok(await controller.launchFromDesktop('new_chat',''));
  assert.equal(controller.snapshot().chat.id,next);
  assert.ok(await controller.launchFromDesktop('tasks','stale-id'));
  assert.equal(controller.snapshot().screen,'tasks');
  assert.equal(await controller.launchFromDesktop('recent','missing'),false);
  assert.equal(controller.snapshot().screen,'tasks');
  assert.ok(await controller.launchFromDesktop('voice',''));
  assert.equal(controller.snapshot().linePages.at(-1)?.name,'SpeechSettings');
});
test('only the three static shortcuts and the two in-card routes can resolve',()=>{
  for(const value of ['new_chat','voice','common_tasks','recent','tasks'])assert.equal(launcherIntent(value),value);
  for(const value of ['send','stop','auto','',{},null,undefined])assert.equal(launcherIntent(value),undefined);
  const read=(file:string)=>readFileSync(new URL('../../../entry/src/main/'+file,import.meta.url),'utf8');
  const module=JSON.parse(read('module.json5')).module;
  assert.ok(module.abilities[0].metadata.some((entry:{name:string})=>entry.name==='ohos.ability.shortcuts'));
  const shortcuts=JSON.parse(read('resources/base/profile/shortcuts.json')).shortcuts;
  assert.deepEqual(shortcuts.map((s:{shortcutId:string})=>s.shortcutId),['new_chat','voice','common_tasks']);
  for(const shortcut of shortcuts){
    assert.equal(shortcut.wants[0].abilityName,module.mainElement);
    assert.equal(shortcut.wants[0].parameters.pangLaunch,shortcut.shortcutId);
  }
  const extension=module.extensionAbilities.find((e:{type:string})=>e.type==='form');
  assert.ok(extension.metadata.some((entry:{name:string})=>entry.name==='ohos.extension.form'));
  const card=JSON.parse(read('resources/base/profile/forms.json')).forms[0];
  assert.equal(card.name,'PangChat');
  assert.deepEqual(card.supportDimensions,['2*2','2*4','4*4']);
  assert.match(read(card.src),/postCardAction\(this,\{action:'router',abilityName:'EntryAbility'/);
  assert.match(read(extension.srcEntry),/onAddForm/);
});

import { projectChatWidget } from '../../../entry/src/main/ets/core/pang/shell/chatWidget';
import type { Conversation,TurnStatus } from '../../../entry/src/main/ets/core/conversations';
test('card uses live plan ordinals, never plan text or model data, and restores the latest applicable outcome',()=>{
  const chat=(id:string,status:TurnStatus,time:number):Conversation=>({
    id,title:id+'\nprivate title tail',profileId:'private provider',mode:'chat',createdAt:0,updatedAt:time,
    turns:[{id:'turn',mode:'chat',request:'private prompt',reply:'private reply',notice:'private notice',modelLabel:'private model',
      startedAt:1,endedAt:time,status,steps:[{id:'p',tool:'update_plan',status:'completed',startedAt:1,
        detail:'✓First\n▸Secret\n○More',argsLength:'✓First\n▸Secret\n○More'.length}]}]});
  const open=chat('open','running',1),done=chat('done','completed',2),attention=chat('attention','interrupted',3),
    failed=chat('failed','failed',4),archived={...chat('archived','completed',5),archived:true};
  const source=[done,open,attention,archived,failed];
  const live=projectChatWidget(source,id=>id==='open',true);
  assert.equal(live.step,2);assert.equal(live.total,3);assert.equal(live.taskTitle,'open');
  assert.equal(live.finished,undefined);assert.equal(live.active,1);assert.equal(live.task,'open');
  assert.doesNotMatch(JSON.stringify(live),/private|Secret|First|More|archived/);
  const finish=projectChatWidget(source,()=>false,true);
  assert.equal(finish.finished,'failed');assert.equal(finish.step,undefined);assert.equal(finish.task,'failed');
  assert.equal(projectChatWidget([done,attention],()=>false,true).finished,'attention');
  assert.equal(projectChatWidget([done],()=>false,true).finished,'success');
  assert.equal(projectChatWidget([],()=>false,false).needsSetup,true);
  assert.equal(widgetState([summary('a',1,{title:'x'.repeat(90)})],()=>false).recent[0].title.length,80);
});
