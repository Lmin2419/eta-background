import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { filterModelGroups,modelCount } from '../../../entry/src/main/ets/core/eta/modelPicker';

class Store{raw='';async read(){return this.raw;}async write(value:string){this.raw=value;}}
async function fixture(){
  let seq=0;const store=new Store(),requests:string[]=[];
  const profiles=new ProfileRepository(new Store(),{get:async()=>'',put:async()=>{},remove:async()=>{}},()=> 'fixture-profile');
  await profiles.load();
  const saved=await profiles.save({id:'',name:'fixture',baseUrl:'https://fixture.invalid/v1',model:'fixture',
    models:['fixture','other',...Array.from({length:7},(_,index)=>'more-'+index)],streaming:false,screenshots:false,allowInsecureHttp:false},'',false);
  const chats=new ConversationRepository(store,()=> 'c'+ ++seq),drafts=new DraftRepository(new Store());
  const c=new FoundationController({chats,profiles,drafts,uuid:()=> 'r'+ ++seq,
    load:async()=>{await chats.load();await drafts.load();},
    transport:()=>({async post(_url,_headers,body){
      requests.push(JSON.parse(body).model);
      return JSON.stringify({choices:[{message:{role:'assistant',content:'answer '+requests.length},finish_reason:'stop'}]});
    },cancel(){}})});
  await c.initialize();
  for(const input of ['first question','second question']){c.draft(input);await c.send();await c.runtime.idle();}
  c.draft('unsent');return {c,profiles,requests,saved,store,chats};
}

test('a selected model regenerates the specified answer and remains local to its conversation on disk',async()=>{
  const {c,requests,saved,profiles,store}=await fixture();
  const view=c.snapshot().chat;
  assert.equal(modelCount(c.regenerationPicker()),9);
  const matches=filterModelGroups(c.regenerationPicker(),'OTHER')[0].models;
  assert.deepEqual(matches.map(m=>m.modelId),['other']);
  await c.requestMessageMutation(view.rows[1].id+'-assistant','regenerate',matches[0].id);
  await c.runtime.idle();await c.flush();
  assert.deepEqual(requests,['fixture','fixture','other']);
  assert.equal(c.snapshot().chat.input,'unsent');assert.equal(c.snapshot().chat.rows.length,2);
  assert.equal(c.snapshot().chat.rows[1].reply,'answer 3');
  assert.equal(profiles.document.profiles.find(p=>p.id===saved.id)?.model,'fixture');
  const disk=new ConversationRepository(store,()=> 'reopened');
  await disk.load();assert.equal(disk.get(view.id)?.preferredModel,'other');
  c.draft('next');await c.send();await c.runtime.idle();
  assert.equal(requests[3],'other');
});

test('old-answer confirmation does not switch the model when cancelled or when the selected model disappears',async()=>{
  const {c,chats,requests,saved,profiles}=await fixture();
  const view=c.snapshot().chat,target=view.rows[0].id+'-assistant',key=saved.id+':other';
  await c.requestMessageMutation(target,'regenerate',key);
  assert.equal(c.snapshot().mutation?.modelKey,key);
  c.dismissMessageMutation();
  assert.equal(chats.get(view.id)?.preferredModel,'fixture');
  await c.requestMessageMutation(target,'regenerate',key);
  await profiles.save({...saved,models:['fixture']},'',false);
  await c.confirmMessageMutation();await c.runtime.idle();
  assert.deepEqual(requests,['fixture','fixture']);assert.equal(c.snapshot().chat.rows.length,2);
  assert.equal(chats.get(view.id)?.preferredModel,'fixture');
  assert.equal(c.snapshot().chat.input,'unsent');
});
