import test from 'node:test';
import assert from 'node:assert/strict';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository, parseConversationDocument } from '../../../entry/src/main/ets/core/conversations';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ModelPresetRepository } from '../../../entry/src/main/ets/core/pang/model/modelPresets';

class Storage {
  writes=0;fail=false;beforeRead:()=>Promise<void>=async()=>{};
  constructor(public raw=''){}
  async read(){await this.beforeRead();return this.raw;}
  async write(raw:string){if(this.fail)throw Error('synthetic private storage error');this.writes++;this.raw=raw;}
}
test('a title model chosen while streaming applies only to future requests and survives reopening',async()=>{
  const provider={id:'local',name:'Local',model:'first',models:['first','second'],baseUrl:'https://local.invalid/v1',
    allowInsecureHttp:false,screenshots:false,protocol:'chat_completions',streaming:true};
  const profileStorage=new Storage(JSON.stringify({selectedId:'local',profiles:[provider]}));
  const chatStorage=new Storage(),presetStorage=new Storage(),requests:string[]=[];
  let seq=0,release!:()=>void,announce!:()=>void;
  const pending=new Promise<void>(done=>{release=done;}),started=new Promise<void>(done=>{announce=done;});
  const open=async()=>{
    const uuid=()=>String(++seq);
    const profiles=new ProfileRepository(profileStorage,{async get(){return '';},async put(){},async remove(){}},uuid);
    const chats=new ConversationRepository(chatStorage,uuid),drafts=new DraftRepository(new Storage());
    const modelPresets=new ModelPresetRepository(presetStorage,uuid);
    const c=new FoundationController({profiles,chats,drafts,modelPresets,uuid,
      load:async()=>{await profiles.load();await chats.load();await drafts.load();},
      transport:()=>({cancel(){},async post(){throw Error('stream expected');},
        async stream(_url,_headers,body,onChunk){
          requests.push(JSON.parse(body).model);
          if(requests.length===1){announce();await pending;}
          onChunk('data: '+JSON.stringify({choices:[{delta:{content:'reply'},finish_reason:'stop'}]})+'\n\ndata: [DONE]\n\n');
        }})});
    await c.initialize();
    return {c,chats,modelPresets};
  };
  const {c,chats}=await open(),id=c.snapshot().chat.id;
  c.draft('reply one');await c.send();
  try{
    await Promise.race([started,c.runtime.idle().then(()=>{throw Error('stream was not started');})]);
    assert.equal(c.snapshot().chat.nextTurnPreset,false);
    assert.equal(c.snapshot().chat.nextTurnModel,true);
    c.chooseModel();
    assert.equal(c.snapshot().sheet,'none');
    c.openTitleModelPicker();
    assert.equal(c.snapshot().sheet,'models');
    const target=c.snapshot().pickerGroups[0].models.find(m=>m.modelId==='second')!;
    c.confirmPickerModel(target);
    for(let i=0;i<100&&c.snapshot().sheet==='models';i++)await new Promise(resolve=>setTimeout(resolve,20));
    assert.equal(c.snapshot().sheet,'none');
    assert.equal(c.snapshot().chat.queuedModel,true);
    assert.equal(c.snapshot().chat.changedModel,'');
    assert.deepEqual(requests,['first']);
    assert.equal(chats.get(id)?.turns[0].status,'running');
    assert.equal(chats.get(id)?.turns[0].modelLabel,'first');
    assert.equal(chats.get(id)?.preferredModel,'second');
  }finally{release();await c.runtime.idle();}
  assert.equal(chats.get(id)?.turns[0].status,'completed');
  assert.equal(c.snapshot().chat.queuedModel,false);
  assert.equal(c.snapshot().chat.changedModel,'second');
  await c.flush();
  const reopened=await open();
  assert.equal(reopened.c.snapshot().chat.model,'second');
  reopened.c.draft('reply two');await reopened.c.send();await reopened.c.runtime.idle();
  assert.deepEqual(requests,['first','second']);
  assert.deepEqual(reopened.chats.get(id)?.turns.map(t=>t.modelLabel),['first','second']);
});
