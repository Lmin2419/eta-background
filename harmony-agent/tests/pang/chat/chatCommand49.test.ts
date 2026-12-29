// ChatCommandPanel.kt @ bc970716. Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { chatCommands,commandQuery,matchingCommands,commandDraft } from '../../../entry/src/main/ets/core/pang/chat/chatCommand';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { BUILTIN_SKILLS } from '../../../entry/src/main/ets/core/eta/skills/builtinSkills';

test('slash query accepts the Android 100-unit input and rejects paths, multiline and leading whitespace',()=>{
  for(const input of ['','a','/ ','/ query','/a/b','/a\\b','/a\rb','/b\n','/a\tb','/'+ 'x'.repeat(100)]){
    assert.equal(commandQuery(input),null);
  }
  assert.equal(commandQuery('/'),'');
  assert.equal(commandQuery('/今日 计划'),'今日 计划');
  assert.equal(commandQuery('/'+'a'.repeat(99))?.length,99);
});
test('enabled skill and role stay visible beside common tasks, and matching prioritizes exact, prefix, substring and subsequence',async()=>{
  const c=previewController(true);await c.initialize();
  const {savedTasks,activeSkills,localRoles}=c.ports;
  for(const name of ['Today time','actt','tt','ttop','Trial tests']){
    await savedTasks!.save({name,instruction:'Recall '+name,parameterized:false});
  }
  const skill=BUILTIN_SKILLS[0];
  await activeSkills!.set(skill.id,true);
  const {record}=await localRoles!.save({name:'Reader',description:'example'},null);
  const commands=await chatCommands(c);
  assert.deepEqual(commands.slice(0,3).map(c=>c.kind),['Task','Skill','Character']);
  const hits=matchingCommands(commands,'TT ').filter(item=>item.kind==='Task');
  assert.deepEqual(hits.map(c=>c.name),['tt','ttop','actt','Today time','Trial tests']);
  assert.equal(commandDraft(hits[1],'x'),'Recall ttop');
  assert.equal(commandDraft(commands[1],'使用 %1$s'),'使用 '+skill.name);
  assert.equal(commandDraft(commands[2],''),null);assert.equal(commands[2].id,record.id);
  await activeSkills!.set(skill.id,false);
  assert.deepEqual((await chatCommands(c)).map(i=>i.kind),['Task','Character','Task','Task','Task','Task']);
  c.draft('/Reader');assert.equal(c.openLinePage('CharacterDetail',record.id),true);
  assert.equal(c.back(),true);
  assert.equal(c.snapshot().chat.input,'/Reader');assert.equal(c.runtime.active(),false);
});
