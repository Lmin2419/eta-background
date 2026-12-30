import test from 'node:test';
import assert from 'node:assert/strict';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { filterModelGroups, modelCount } from '../../../entry/src/main/ets/core/eta/modelPicker';
import { regenerateGroupKey } from '../../../entry/src/main/ets/core/pang/chat/regenerationChoices';

async function setup(){
  const c=previewController();
  await c.initialize();
  const doc=c.ports.profiles.document;
  const selected=doc.profiles.find(p=>p.id===doc.selectedId);
  assert.ok(selected);
  selected.models=['示例模型','示例推理模型','fixture-a','fixture-b','fixture-c','fixture-d','fixture-e','fixture-f','fixture-extra'];
  return {c,selected};
}

test('searching within one regenerate provider invalidates rows, selection and headings independently',async()=>{
  const {c}=await setup();
  const picker=c.regenerationPicker(),id=picker.selectedModel?.id;
  assert.ok(id);
  assert.equal(modelCount(picker),9);
  const all=filterModelGroups(picker,'');
  const only=filterModelGroups(picker,'extra');
  assert.equal(all.length,1);assert.equal(only.length,1);
  assert.deepEqual(only[0].models.map(m=>m.modelId),['fixture-extra']);
  assert.equal(all[0].providerId,only[0].providerId);
  const full=regenerateGroupKey(all[0],0,false,id);
  assert.notEqual(full,regenerateGroupKey(only[0],0,false,id));
  assert.notEqual(full,regenerateGroupKey(all[0],0,false,only[0].models[0].id));
  assert.notEqual(full,regenerateGroupKey(all[0],0,true,id));
  assert.notEqual(full,regenerateGroupKey({...all[0],providerName:'renamed'},0,false,id));
  assert.deepEqual(filterModelGroups(picker,'absent'),[]);
  assert.equal(full,regenerateGroupKey(filterModelGroups(picker,'')[0],0,false,id));
});

test('choosing a model from the filtered sheet sends it for this chat only, and stale choices do nothing',async()=>{
  const {c,selected}=await setup();
  c.draft('answer51');await c.send();await c.runtime.idle();await c.flush();
  const before=c.snapshot().chat;
  const answer=before.rows[0].id+'-assistant';
  const model=filterModelGroups(c.regenerationPicker(),'extra')[0].models[0];
  const models=selected.models;
  assert.ok(models);
  selected.models=models.filter(id=>id!==model.modelId);
  await c.requestMessageMutation(answer,'regenerate',model.id);
  await c.runtime.idle();await c.flush();
  assert.deepEqual(c.snapshot().chat.rows,before.rows);
  assert.equal(c.ports.chats.get(before.id)?.preferredModel,'示例模型');
  selected.models=models;
  await c.requestMessageMutation(answer,'regenerate',model.id);
  await c.runtime.idle();await c.flush();
  assert.equal(c.ports.chats.get(before.id)?.preferredModel,'fixture-extra');
  assert.equal(c.regenerationPicker().selectedModel?.id,model.id);
  assert.equal(selected.model,'示例模型');
});
