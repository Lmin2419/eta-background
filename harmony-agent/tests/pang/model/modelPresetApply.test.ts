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
async function fixture(){
  const model='gpt-6-sol',provider=(id:string)=>({id,name:id,baseUrl:'https://'+id+'.invalid/v1',model,models:[model,'unknown'],protocol:'responses',screenshots:false,allowInsecureHttp:false});
  const profileStorage=new Storage(JSON.stringify({selectedId:'alpha',profiles:[provider('alpha'),provider('beta')]}));
  const chat=new Storage(),presetStorage=new Storage(),draftStorage=new Storage();
  let seq=0,transportAttempts=0,secretAttempts=0;
  const profiles=new ProfileRepository(profileStorage,{
    async get(){secretAttempts++;throw Error('no secret reads');},
    async put(){secretAttempts++;throw Error('no secret writes');},
    async remove(){secretAttempts++;throw Error('no secret removal');}
  },()=>String(++seq));await profiles.load();
  const chats=new ConversationRepository(chat,()=>String(++seq)),drafts=new DraftRepository(draftStorage);
  const presets=new ModelPresetRepository(presetStorage,()=>String(++seq));
  const c=new FoundationController({chats,profiles,drafts,modelPresets:presets,uuid:()=>String(++seq),
    load:async()=>{await chats.load();await drafts.load();},transport:()=>{transportAttempts++;throw Error('no fixture network');}});
  await c.initialize();const id=c.snapshot().chat.id;
  const seed=async(id:string,text:string)=>{
    await chats.preferences(id,'alpha','chat',model);
    const begun=await chats.begin(id,text,model,'alpha','chat');
    await chats.finish(id,begun.turnId,'completed','Synthetic retained reply.');
  };
  await seed(id,'Synthetic first');
  await c.newConversation();const other=c.snapshot().chat.id;await seed(other,'Synthetic other');
  await chats.select(id);
  assert.equal(await c.setConversationReasoning(id,'high'),true);
  const rows=await presets.add('Exact Beta',{profileId:'beta',modelId:model,effort:'low'},target=>c.localPresetModel(target)!==null);
  const target=rows[0];
  assert.equal(c.localPresetModel(target)?.providerId,'beta');
  return {c,chats,chat,presets,presetStorage,profiles,profileStorage,id,other,target,model,transportAttempts:()=>transportAttempts,secretAttempts:()=>secretAttempts};
}
test('explicit exact saved provider/model and effort switch atomically, preserving selected conversation, turns, draft and global profile',async()=>{
  const f=await fixture(),{c,chats,id,other,target,model}=f;
  const previous=chats.get(id)!,otherBefore=chats.get(other),profileBefore=f.profileStorage.raw;
  const presetBefore=f.presetStorage.raw,presetWrites=f.presetStorage.writes;
  c.draft('Unsaved ordinary draft');
  const writes=f.chat.writes;
  assert.equal(await c.applyLocalModelPreset(id,target),false,'picker must be opened explicitly');
  c.chooseModel();
  assert.equal(c.snapshot().sheet,'models');
  assert.equal(await c.applyLocalModelPreset(id,target),true);
  assert.equal(f.chat.writes,writes+1);
  const now=chats.get(id)!;
  assert.deepEqual(now,{...previous,profileId:'beta',preferredModel:model,reasoningOverride:'low'});
  assert.deepEqual(chats.get(other),otherBefore);
  assert.equal(chats.selectedId,id);assert.equal(c.snapshot().sheet,'none');
  assert.equal(c.snapshot().chat.input,'Unsaved ordinary draft');
  assert.equal(c.snapshot().chat.profileId,'beta');assert.equal(c.reasoningChoices().override,'low');
  assert.equal(f.profiles.document.selectedId,'alpha');assert.equal(f.profileStorage.raw,profileBefore);
  assert.equal(f.presetStorage.raw,presetBefore);assert.equal(f.presetStorage.writes,presetWrites);
  const cold=new ConversationRepository(f.chat,()=> 'cold');await cold.load();
  assert.equal(cold.selectedId,id);
  const expected= parseConversationDocument(JSON.stringify({version:1,selectedId:id,conversations:[now,otherBefore!]}));
  // Repository snapshot is JSON-cloned, so compare the exact same durable representation.
  assert.deepEqual(cold.snapshot(),JSON.parse(JSON.stringify(expected)));
  assert.equal(f.transportAttempts(),0);assert.equal(f.secretAttempts(),0);
  await c.flush();
});
test('stale identity, unavailable model, unsupported effort and failed write leave preferences unchanged',async()=>{
  const f=await fixture(),{c,chats,id,target}=f;
  c.chooseModel();const previous=chats.get(id),raw=f.chat.raw,writes=f.chat.writes;
  assert.equal(await c.applyLocalModelPreset(id,{...target,id:'not-stored'}),false);
  const renamed=await f.presets.rename(target,'Updated name');
  assert.equal(await c.applyLocalModelPreset(id,target),false);
  f.profiles.document.profiles.find(p=>p.id==='beta')!.isEnabled=false;
  assert.equal(await c.applyLocalModelPreset(id,renamed[0]),false);
  f.profiles.document.profiles.find(p=>p.id==='beta')!.isEnabled=true;
  const unsupported=(await f.presets.add('Unsupported',{profileId:'beta',modelId:'unknown',effort:'high'},()=>true)).at(-1)!;
  assert.equal(c.localPresetModel(unsupported),null);
  assert.equal(await c.applyLocalModelPreset(id,unsupported),false);
  f.chat.fail=true;
  assert.equal(await c.applyLocalModelPreset(id,renamed[0]),false);
  assert.deepEqual(chats.get(id),previous);assert.equal(f.chat.raw,raw);assert.equal(f.chat.writes,writes);
  assert.equal(c.snapshot().sheet,'models');assert.ok(!c.snapshot().error.includes('synthetic private storage error'));
  assert.equal(f.transportAttempts(),0);assert.equal(f.secretAttempts(),0);
});
test('selection change during stored read, active durable row, and inherited effort clearing are guarded',async()=>{
  const f=await fixture(),{c,chats,id,other,target}=f;
  c.chooseModel();const prior=chats.get(id),otherPrior=chats.get(other);
  f.presetStorage.beforeRead=()=>chats.select(other);
  assert.equal(await c.applyLocalModelPreset(id,target),false);
  assert.deepEqual(chats.get(id),prior);assert.deepEqual(chats.get(other),otherPrior);
  f.presetStorage.beforeRead=async()=>{};await chats.select(id);
  const begun=await chats.begin(id,'Synthetic running',f.model,'alpha','chat');
  const active=chats.get(id);
  assert.equal(await c.applyLocalModelPreset(id,target),false);
  assert.deepEqual(chats.get(id),active);
  await chats.finish(id,begun.turnId,'stopped','','Synthetic stopped');
  const inherited=(await f.presets.add('Inherited',{profileId:'alpha',modelId:f.model,effort:null},t=>c.localPresetModel(t)!==null)).at(-1)!;
  const writes=f.chat.writes;
  assert.equal(await c.applyLocalModelPreset(id,inherited),true);
  assert.equal(f.chat.writes,writes+1);assert.equal(chats.get(id)?.reasoningOverride,undefined);
  assert.equal(c.snapshot().chat.model,f.model);assert.equal(c.snapshot().chat.profileId,'alpha');
  assert.equal(f.transportAttempts(),0);assert.equal(f.secretAttempts(),0);
});

test('a preset chosen while streaming applies only to future requests and survives reopening',async()=>{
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
  const {c,chats,modelPresets}=await open(),id=c.snapshot().chat.id;
  const [preset]=await modelPresets.add('next',{profileId:'local',modelId:'second',effort:null},()=>true);
  c.draft('reply one');await c.send();
  try{
    await Promise.race([started,c.runtime.idle().then(()=>{throw Error('stream was not started');})]);
    assert.equal(c.snapshot().chat.nextTurnPreset,true);
    c.chooseModel();
    assert.equal(c.snapshot().sheet,'models');
    assert.equal(await c.applyLocalModelPreset(id,preset),true);
    assert.deepEqual(requests,['first']);
    assert.equal(chats.get(id)?.turns[0].status,'running');
    assert.equal(chats.get(id)?.turns[0].modelLabel,'first');
    assert.equal(chats.get(id)?.preferredModel,'second');
  }finally{release();await c.runtime.idle();}
  assert.equal(chats.get(id)?.turns[0].status,'completed');
  await c.flush();
  const reopened=await open();
  assert.equal(reopened.c.snapshot().chat.model,'second');
  reopened.c.draft('reply two');await reopened.c.send();await reopened.c.runtime.idle();
  assert.deepEqual(requests,['first','second']);
  assert.deepEqual(reopened.chats.get(id)?.turns.map(t=>t.modelLabel),['first','second']);
});
