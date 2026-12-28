// Ported from Android DesktopSessionStateTest and DesktopProviderInferenceTest @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import {setImmediate as flush} from 'node:timers/promises';
import {DeskPeer} from './deskPeer';
import {desktopProviderSource,findModel,modelCaption,modelEfforts,readCatalog} from '../../../entry/src/main/ets/core/pang/desktop/desktopModels';

const flash={provider:'deepseek',model:'flash'};
const chat={provider:'deepseek',model:'chat'};
const catalog={default:flash,groups:[{id:'deepseek',name:'DeepSeek',models:[
  {id:'flash',name:'Flash'},
  {id:'chat',name:'Chat',reasoning:{efforts:[{id:'low'},{id:'high'}],defaultEffort:'high'}}
]}]};

test('modelPickerSelectsSessionModel',async t=>{
  const peer=new DeskPeer();
  t.after(()=>peer.client.stop());
  peer.reply=request=>request.op==='models.list'?catalog:undefined;
  peer.snapshot.model=chat;
  const client=await peer.open();
  const state=client.snapshot();
  assert.equal(peer.all('models.list').length,1);
  assert.equal(state.model?.model,'chat');
  assert.equal(desktopProviderSource(state.model!.provider),'deepseek');
  assert.equal(modelCaption(state),'Chat');
  assert.deepEqual(modelEfforts(state),{items:['low','high'],current:'high'});
  assert.deepEqual([state.model?.provider,state.model?.model],['deepseek','chat']);
  peer.push({t:'projection',sessionId:'desk',model:{...chat,reasoningEffort:'low'}});
  assert.equal(modelEfforts(client.snapshot()).current,'low');
  peer.push({t:'projection',sessionId:'other',model:flash});
  assert.equal(modelCaption(client.snapshot()),'Chat');
  peer.push({t:'projection',sessionId:'desk',model:null});
  assert.equal(modelCaption(client.snapshot()),'Chat');
  client.select('');
  assert.equal(client.snapshot().model,null);
  assert.equal(modelCaption(client.snapshot()),'Flash');
});

test('newDomesticProvidersAreRecognizedFromDesktopGroupIds',()=>{
  const ids=['volcengine','doubao','ark','zhipu','bigmodel','zai','hunyuan','tencent','kimi','somewhere'];
  const result=readCatalog({groups:ids.map(id=>({id,name:id,models:[{id:'m',name:'m'}]}))});
  assert.deepEqual(result.groups.map(group=>desktopProviderSource(group.id)),[
    'volcengine','volcengine','volcengine','zhipu','zhipu','zhipu','hunyuan','hunyuan','moonshot','custom'
  ]);
});

test('desktop model and effort selection submits only the active provider, model and offered levels',async t=>{
  const peer=new DeskPeer();
  t.after(()=>peer.client.stop());
  peer.reply=r=>r.op==='models.list'?catalog:r.op==='sessions.selectModel'?{selected:true}:undefined;
  const client=await peer.open();
  assert.equal(modelCaption(client.snapshot()),'Flash');
  assert.ok(!await client.selectModel('other',chat));
  assert.ok(!await client.selectModel('desk',{...chat,provider:'other'}));
  assert.ok(!await client.selectModel('desk',{...chat,reasoningEffort:'low'}));
  assert.equal(peer.all('sessions.selectModel').length,0);
  assert.ok(await client.selectModel('desk',chat));
  const request=peer.all('sessions.selectModel')[0];
  assert.deepEqual([request.sessionId,request.provider,request.model],['desk','deepseek','chat']);
  assert.ok(!('reasoningEffort' in request));
  peer.push({t:'projection',sessionId:'desk',model:chat});
  assert.ok(!await client.selectModel('desk',{...chat,reasoningEffort:'disabled'}));
  assert.ok(await client.selectModel('desk',{...chat,reasoningEffort:'low'}));
  assert.equal(peer.all('sessions.selectModel')[1].reasoningEffort,'low');
  peer.push({t:'projection',sessionId:'desk',model:{...chat,reasoningEffort:'low'}});
  assert.equal(modelEfforts(client.snapshot()).current,'low');
  peer.reply=r=>r.op==='sessions.selectModel'?{selected:false}:undefined;
  assert.equal(await client.selectModel('desk',flash),false);
  assert.equal(client.snapshot().error,'request');
  assert.equal(modelCaption(client.snapshot()),'Chat');
  client.select('');
  assert.ok(!await client.selectModel('desk',flash));
  assert.equal(peer.all('sessions.selectModel').length,3);
});

test('catalog absence does not break chat; reconnect refreshes choices without replaying a rejected selection',async t=>{
  const peer=new DeskPeer();
  t.after(()=>peer.client.stop());
  peer.reply=r=>r.op==='models.list'?null:undefined;
  peer.snapshot.model=chat;
  const client=await peer.open();
  assert.equal(client.snapshot().error,'');
  assert.equal(client.snapshot().loaded,true);
  assert.deepEqual(client.snapshot().catalog.groups,[]);
  assert.equal(modelCaption(client.snapshot()),'chat');
  assert.ok(!await client.selectModel('desk',chat));
  peer.reply=r=>r.op==='models.list'?catalog:undefined;
  client.reconnect();
  await flush();
  assert.equal(modelCaption(client.snapshot()),'Chat');
  assert.equal(peer.all('models.list').length,2);
  assert.equal(peer.all('sessions.selectModel').length,0);
});

test('large model catalogs retain the final entry and same-named models from separate providers',()=>{
  const groups=Array.from({length:160},(_,i)=>({id:'p'+i,models:[{id:'chat',name:'Chat '+i}]}));
  const catalog=readCatalog({groups});
  assert.equal(findModel(catalog,{provider:'p159',model:'chat'})?.name,'Chat 159');
  assert.equal(findModel(catalog,{provider:'p0',model:'chat'})?.name,'Chat 0');
  const last=readCatalog({groups:[null,{},...groups,{id:'p160',models:[{id:'chat',reasoning:{
    efforts:[{id:'unknown'},{id:'high'}],defaultEffort:'bogus'}}]}]});
  assert.equal(last.groups.length,161);
  assert.deepEqual(modelEfforts({catalog:last,model:{provider:'p160',model:'chat'}}),{items:['high'],current:'high'});
});
