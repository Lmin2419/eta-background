import test from 'node:test';
import assert from 'node:assert/strict';
import {ConversationRepository} from '../../../entry/src/main/ets/core/conversations';
import {ProfileRepository} from '../../../entry/src/main/ets/core/profiles';
import {FoundationChatRuntime} from '../../../entry/src/main/ets/core/foundation/chatRuntime';
import {chatToolSteps} from '../../../entry/src/main/ets/core/pang/chat/chatToolSteps';
import {RunControl} from '../../../entry/src/main/ets/core/types';
import {chatToolNames} from '../../../entry/src/main/ets/core/foundation/chatTools';
import {ActiveSkills} from '../../../entry/src/main/ets/core/pang/tools/activeSkills';
import {UserSkills} from '../../../entry/src/main/ets/core/pang/tools/userSkills';
import {chatSkillInstaller} from '../../../entry/src/main/ets/core/pang/tools/chatSkillInstaller';
import {PublicGitHubSkillSource} from '../../../entry/src/main/ets/core/eta/skills/publicGitHubSkillSource';
import {zip,skill,codec} from '../../eta/support/skillFixture';
const sha='1'.repeat(40),tree='2'.repeat(40),root='skills-'+sha;
const inspect='skills_inspect_github',curated='skills_list_curated',install='skills_install_from_github';
const args={repository:'example/skills',ref:'main',path:'example'};
const pinned={repository:'example/skills',ref:sha,paths:['example/first']};
const decode=(bytes:Uint8Array)=>new TextDecoder('utf-8',{fatal:true}).decode(bytes);
function memory(){
  let raw='';
  return {read:async()=>raw,write:async(value:string)=>{raw=value;}};
}
async function fixture(){
  const db=memory(),create=()=>new UserSkills(db,async()=>null),active=new ActiveSkills(memory());
  const store=create(),control=new RunControl(),requests:string[]=[],approvals:string[]=[];
  const archive=zip([
    [root+'/example/first/SKILL.md',skill('first','First skill')],
    [root+'/example/first/references/nested/guide.md','Reviewed resource'],
    [root+'/example/first/scripts/main.js','not retained'],
    [root+'/example/second/SKILL.md',skill('second','Second skill')],
    [root+'/private/SKILL.md',skill('other','unselected')],
  ]);
  const source=new PublicGitHubSkillSource({decode,get:async(url,headers)=>{
    assert.ok(!headers.Authorization);requests.push(url);
    const data=url.includes('/commits/')?{sha,commit:{tree:{sha:tree}}}:
      {tree:['example/first','example/second','private','skills/.curated/first'].map(path=>({type:'blob',path:path+'/SKILL.md'}))};
    return {status:200,headers:{},body:url.startsWith('https://codeload.github.com/')?archive:new TextEncoder().encode(JSON.stringify(data))};
  }});
  let visible=true,deny=0;
  const tools=()=>chatSkillInstaller(active,store,source,{...codec,decode},async(label,data)=>{
    approvals.push(JSON.stringify([label,data]));
    return deny!==approvals.length;
  },()=>visible);
  assert.equal(tools().definitions.length,0);
  await active.set('skill-installer',true);
  const chat=tools();
  assert.deepEqual(chatToolNames(chat.definitions),[curated,inspect,install]);
  return {store,active,control,db,create,requests,approvals,tools,chat,
    issue:(name:string,fields:Record<string,unknown>)=>chat.device.execute(name,fields,control),
    hide:()=>{visible=false;},deny:(index:number)=>{deny=index;}};
}
test('pinned public candidates install atomically and remain disabled on reopen',async()=>{
  const f=await fixture();
  const found=await f.issue(inspect,args);
  assert.equal(found.ok,true);assert.equal(found.data?.commitSha,sha);
  assert.deepEqual(found.data?.candidates,[{name:'first',path:'example/first'},{name:'second',path:'example/second'}]);
  const result=await f.issue(install,{...pinned,paths:['example/first','example/second']});
  assert.equal(result.ok,true);assert.equal(f.approvals.length,3);
  assert.deepEqual(result.data?.installed,['first','second']);assert.equal(result.data?.enabled,false);
  assert.equal(f.requests[2],'https://codeload.github.com/example/skills/zip/'+sha);
  assert.match(f.approvals[2],/Reviewed resource/);
  assert.doesNotMatch(await f.db.read(),/not retained|unselected/);
  const saved=f.create();await saved.load();
  assert.equal(saved.guidance(),'');
  assert.deepEqual(saved.list().map(row=>row.id),['first','second']);
  await saved.change('first',true);assert.match(saved.guidance(),/# first/);
  assert.doesNotMatch(saved.guidance(),/Reviewed resource|second/);
  assert.equal((await f.issue(install,pinned)).code,'SKILL_INSPECTION_REQUIRED');
});
test('declined review, disabled installer, changed conversation and stop cannot save skills',async()=>{
  const denied=await fixture();denied.deny(3);
  assert.equal((await denied.issue(inspect,args)).ok,true);
  assert.equal((await denied.issue(install,pinned)).code,'DENIED');
  assert.equal(await denied.db.read(),'');
  denied.hide();assert.equal((await denied.issue(install,pinned)).code,'SKILLS_UNAVAILABLE');
  assert.equal(denied.requests.length,3);
  const stopped=await fixture();
  await stopped.active.set('skill-installer',false);
  assert.equal((await stopped.issue(inspect,args)).code,'SKILLS_UNAVAILABLE');
  stopped.control.stop();await assert.rejects(stopped.issue(inspect,args),/CANCELLED/);
  assert.equal(stopped.requests.length,0);
});
test('previously inspected owner, exact root and SHA are required in the same run',async()=>{
  const f=await fixture();
  assert.equal((await f.issue(install,pinned)).code,'SKILL_INSPECTION_REQUIRED');
  await f.issue(inspect,args);
  assert.equal((await f.issue(install,{...pinned,repository:'other/skills'})).code,'SKILL_INSPECTION_REQUIRED');
  assert.equal((await f.issue(install,{...pinned,ref:'main'})).code,'SKILL_INSPECTION_REQUIRED');
  assert.equal((await f.issue(install,{...pinned,paths:['private']})).code,'INVALID_SELECTION');
  f.chat.device.invalidate();assert.equal((await f.issue(install,pinned)).code,'SKILL_INSPECTION_REQUIRED');
  assert.equal(f.requests.length,2);assert.equal(await f.db.read(),'');
});
test('replacement consumes one exact reviewed conflict and does not download it again',async()=>{
  const f=await fixture();
  await f.store.change('first',{id:'first',name:'first',description:'original',instructions:'original',active:false});
  await f.store.change('first',true);
  await f.issue(inspect,args);
  assert.equal((await f.issue(install,pinned)).code,'SKILL_CONFLICT');
  const retry={...pinned,replaceExisting:true,expectedReplacementId:'first'};
  assert.equal((await f.issue(install,{...retry,expectedReplacementId:'other'})).code,'INVALID_SELECTION');
  assert.match(f.store.guidance(),/original/);
  assert.equal((await f.issue(install,retry)).ok,true);
  assert.equal(f.store.guidance(),'');assert.equal(f.requests.length,3);
  assert.equal((await f.issue(install,retry)).code,'SKILL_INSPECTION_REQUIRED');
});
test('curated source remains opt-in and only lists the curated subdirectory',async()=>{
  const f=await fixture();
  const result=await f.issue(curated,{});
  assert.equal(result.data?.repository,'openai/skills');
  assert.deepEqual(result.data?.candidates,[{name:'first',path:'skills/.curated/first'}]);
  assert.equal(f.approvals.length,1);assert.equal(await f.db.read(),'');
});

test('skill-installer requests produce live progress, consent, model results and durable cards',async()=>{
  const f=await fixture();
  let step=0,sequence=0;
  const db=memory(),id=()=>String(++sequence);
  const profiles=new ProfileRepository(memory(),{put:async()=>{},get:async()=>'fixture',remove:async()=>{}},id);
  await profiles.load();
  const profile=await profiles.save({id:'',name:'Fixture',baseUrl:'https://model.example/v1',model:'example',models:['example'],
    streaming:false,screenshots:false,allowInsecureHttp:false},'fixture',true);
  const chats=new ConversationRepository(db,id);await chats.load();
  const current=await chats.create(profile.id);
  const calls=[{name:curated,args:{}},{name:inspect,args},{name:install,args:pinned}];
  const running=new Set<string>();
  const runtime:FoundationChatRuntime=new FoundationChatRuntime(chats,profiles,()=>({
    cancel(){},post:async(_url,_headers,body)=>{
      const request=JSON.parse(body);
      assert.deepEqual(chatToolNames(request.tools),calls.map(c=>c.name));
      const last=request.messages.at(-1);
      if(step>0){
        assert.equal(last.role,'tool');
        const result=JSON.parse(last.content);
        assert.equal(result.ok,true);
        if(step===1)assert.equal(result.data.repository,'openai/skills');
        if(step===2)assert.equal(result.data.commitSha,sha);
        if(step===3)assert.deepEqual(result.data.installed,['first']);
      }
      assert.ok(!body.includes('Reviewed resource'));
      const call=calls[step++];
      if(!call)return JSON.stringify({choices:[{message:{role:'assistant',content:'done'},finish_reason:'stop'}]});
      const tool_calls=[{id:'call_'+step,type:'function',function:{name:call.name,arguments:JSON.stringify(call.args)}}];
      return JSON.stringify({choices:[{message:{role:'assistant',content:null,tool_calls},finish_reason:'tool_calls'}]});
    }
  }),id,()=>{
    for(const card of runtime.projection(current))if(card.kind==='tool'&&card.status==='Running')running.add(card.id);
  },undefined,Date.now,undefined,undefined,()=>f.chat);
  runtime.start(current,'inspect and save the selected fixture',profile.id,profile.model,'');
  await runtime.idle();
  const restored=new ConversationRepository(db,id);await restored.load();
  const row=restored.get(current)!,turn=row.turns[0];
  assert.equal(turn.status,'completed',turn.notice);assert.equal(turn.reply,'done');
  assert.equal(running.size,3);assert.equal(f.approvals.length,4);
  const cards=chatToolSteps(row).get(turn.id)||[];
  assert.deepEqual(cards.map(card=>card.toolName),calls.map(c=>c.name));
  assert.ok(cards.every(card=>card.status==='Success'));assert.equal(f.store.guidance(),'');
  assert.doesNotMatch(await db.read(),/Reviewed resource|not retained/);
});
