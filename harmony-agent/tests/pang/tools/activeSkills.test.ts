import test from 'node:test';
import assert from 'node:assert/strict';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ActiveSkills } from '../../../entry/src/main/ets/core/pang/tools/activeSkills';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
const memory=()=>{let raw='';return {read:async()=>raw,write:async(value:string)=>{raw=value;}};};

test('Skills are opt-in, ordered and durable, and reject unknown or injected instructions',async()=>{
  const store=memory(),skills=new ActiveSkills(store);
  await skills.load();assert.equal(skills.guidance(),'');
  await assert.rejects(skills.set('../../escape',true));
  await Promise.all([skills.set('skill-creator',true),skills.set('self-improving-agent',true)]);
  const reopened=new ActiveSkills(store);await reopened.load();
  assert.deepEqual(reopened.snapshot(),['self-improving-agent','skill-creator']);
  assert.match(reopened.guidance(),/# Self Improving Agent/);
  assert.doesNotMatch(reopened.guidance(),/id="skill-installer"/);
  await store.write('["untrusted instructions","skill-creator"]');
  await reopened.load();assert.deepEqual(reopened.snapshot(),['skill-creator']);
  assert.doesNotMatch(reopened.guidance(),/untrusted instructions/);
});
test('failed saves do not enable a skill or break a subsequent save',async()=>{
  let fail=true;
  const skills=new ActiveSkills({read:async()=>'',write:async()=>{if(fail)throw Error('full');}});
  await assert.rejects(skills.set('skill-creator',true));assert.equal(skills.guidance(),'');
  fail=false;await skills.set('skill-creator',true);
  assert.match(skills.guidance(),/id="skill-creator"/);
});
test('only the next request sees enabled instructions, without persisting the body as a message',async()=>{
  const bodies:string[]=[];let seq=0;
  const store=memory(),activeSkills=new ActiveSkills(store),log=memory();
  const profiles=new ProfileRepository(memory(),{put:async()=>{},get:async()=>'fixture',remove:async()=>{}},()=>'p'+ ++seq);
  await profiles.load();
  await profiles.save({id:'',name:'Fixture',baseUrl:'https://model.example/v1',model:'example',models:['example'],streaming:false,screenshots:false,allowInsecureHttp:false},'fixture',true);
  const chats=new ConversationRepository(log,()=>'c'+ ++seq),drafts=new DraftRepository(memory());
  const c=new FoundationController({chats,drafts,profiles,activeSkills,uuid:()=>'r'+ ++seq,load:async()=>{await chats.load();await drafts.load();},transport:()=>({
    post:async(_url,_headers,body)=>{bodies.push(body);return JSON.stringify({choices:[{message:{role:'assistant',content:'okay'},finish_reason:'stop'}]});},cancel(){}})});
  await c.initialize();
  const id=c.snapshot().chat.id;
  for(const enabled of [false,true,false]){
    await activeSkills.set('self-improving-agent',enabled);
    c.runtime.start(id,'hello',profiles.document.selectedId,'example');await c.runtime.idle();
  }
  assert.equal(bodies.length,3);
  assert.deepEqual(bodies.map(body=>body.includes('# Self Improving Agent')),[false,true,false]);
  assert.doesNotMatch(await log.read(),/# Self Improving Agent/);
});
