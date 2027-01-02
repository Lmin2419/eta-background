// DesktopModelFailureTest and DesktopBridge.refreshCatalog @ 263f2bc56.
import assert from 'node:assert/strict';
import test from 'node:test';
import {DeskPeer} from './deskPeer';
import {readCatalog,selectableModel,validModelChoice} from '../../../entry/src/main/ets/core/pang/desktop/desktopModels';

const previous={provider:'old',model:'atlas'};
const active={provider:'new',model:'atlas'};
const listing={default:previous,groups:[{id:'new',name:'New',models:[{id:'atlas',name:'Atlas'}]}],
  failures:[{id:'old',name:'Old',message:'no configured model'}]};

test('a retired model is not selected by matching the name under a different provider',()=>{
  const catalog=readCatalog(listing);
  for(const model of [null,previous]){
    const state={catalog,model};
    assert.equal(selectableModel(state),null);
    assert.equal(validModelChoice(state,previous),false);
    assert.equal(validModelChoice(state,active),true);
  }
  assert.deepEqual(selectableModel({catalog,model:active}),active);
});
test('catalog refresh distinguishes failed, stale and confirmed empty model lists',async t=>{
  const peer=new DeskPeer();
  t.after(()=>peer.client.stop());
  peer.reply=req=>req.op==='models.list'?listing:undefined;
  const client=await peer.open();
  assert.deepEqual(client.snapshot().catalog,readCatalog(listing));
  for(const reply of [null,{}, {groups:'N/A'}]){
    peer.reply=()=>reply;
    await client.refreshCatalog();
    assert.deepEqual(client.snapshot().catalog,readCatalog(listing));
    assert.equal(client.snapshot().error,'');
  }
  peer.reply=()=>({groups:[]});
  await client.refreshCatalog();
  assert.deepEqual(client.snapshot().catalog,readCatalog({groups:[]}));
  assert.equal(client.snapshot().catalog.checked,true);
  assert.equal(await client.selectModel('desk',active),false);
  assert.equal(peer.all('sessions.selectModel').length,0);
  assert.equal(peer.all('models.list').length,5);
  assert.equal(readCatalog().checked,false);
});
test('a pre-turn model rejection can be closed without retrying, and never follows the user between sessions',async t=>{
  const peer=new DeskPeer();
  t.after(()=>peer.client.stop());
  const client=await peer.open();
  peer.reply=req=>{
    if(req.op==='sessions.prompt')peer.push({t:'res',id:req.id,ok:false,
      error:{code:'session/model-unavailable',message:'pi-ai provider "sample" has no configured model "Atlas"'}});
    return undefined;
  };
  assert.equal(await client.send('Atlas'),false);
  assert.equal(client.snapshot().failure?.hint,'model');
  client.dismissRejectedModel('other');
  assert.equal(client.snapshot().failure?.chooseModel,true);
  client.dismissRejectedModel('desk');
  assert.equal(client.snapshot().failure,undefined);
  assert.equal(client.snapshot().error,'');
  assert.equal(peer.all('sessions.prompt').length,1);
  assert.equal(await client.send('Atlas'),false);
  client.select('');
  assert.equal(client.snapshot().failure,undefined);
  assert.equal(client.snapshot().error,'');
  assert.equal(peer.all('sessions.prompt').length,2);
});
