// Real chat loop, durable skill review and conversation storage. No external requests or script execution.
import test from 'node:test';
import assert from 'node:assert/strict';
import {ConversationRepository} from '../../../entry/src/main/ets/core/conversations';
import {ProfileRepository} from '../../../entry/src/main/ets/core/profiles';
import {FoundationChatRuntime} from '../../../entry/src/main/ets/core/foundation/chatRuntime';
import {chatToolNames} from '../../../entry/src/main/ets/core/foundation/chatTools';
import {chatToolSteps} from '../../../entry/src/main/ets/core/pang/chat/chatToolSteps';
import {RunControl} from '../../../entry/src/main/ets/core/types';
import {ActiveSkills} from '../../../entry/src/main/ets/core/pang/tools/activeSkills';
import {readSkill,UserSkills} from '../../../entry/src/main/ets/core/pang/tools/userSkills';
import {chatSkills} from '../../../entry/src/main/ets/core/pang/tools/chatSkills';
import {zip,skill,codec} from '../../eta/support/skillFixture';

function memory(){
  let raw='';
  return {read:async()=>raw,write:async(value:string)=>{raw=value;}};
}
const path='references/nested/guide.md',secret='fixture reference only';
const text='x'.repeat(511)+'😃'+secret;
const content=zip([['demo/SKILL.md',skill('demo','selected')],['demo/'+path,text],
  ['demo/references/ignored.bin','\0'],['demo/scripts/run.sh','no script'],['other/references/wrong.md','not in the package']]);
const reader={...codec,decode:(b:Uint8Array)=>new TextDecoder('utf-8',{fatal:true}).decode(b)};
const args={skillId:'demo',relativePath:path};
async function enabled(){
  const store=memory(),builtin=new ActiveSkills(memory());
  const create=()=>new UserSkills(store,async()=>readSkill(content,reader,true));
  const initial=create(),selected=(await initial.pick())!;
  assert.deepEqual(selected.references,[{path,content:text}]);
  await initial.change(selected.id,selected);
  selected.references![0].content='changed after review';
  assert.deepEqual(chatSkills(builtin,initial).definitions,[]);
  await initial.change(selected.id,true);
  const users=create();await users.load();
  assert.doesNotMatch(users.guidance(),/fixture reference/);
  assert.doesNotMatch(await store.read(),/no script|not in the package|changed after review/);
  const snapshot=users.list();snapshot[0].references![0].content='mutable external copy';
  return {users,builtin,chat:chatSkills(builtin,users)};
}

test('reviews and reopens enabled references, rejects stale access, non-text and unselected resources',async()=>{
  const {chat,users,builtin}=await enabled(),control=new RunControl();
  assert.deepEqual(chatToolNames(chat.definitions),['skills_list','skills_read','skills_read_resource']);
  const execute=(relativePath:string,maxChars=16000)=>chat.device.execute('skills_read_resource',{...args,relativePath,maxChars},control);
  const shortened=await execute(path,512);
  assert.equal(shortened.data?.truncated,true);assert.equal(shortened.data?.text,'x'.repeat(511));
  assert.equal((await execute(path)).data?.text,text);
  assert.equal((await execute('references/ignored.bin')).code,'RESOURCE_NOT_FOUND');
  assert.equal((await execute('scripts/run.sh')).code,'RESOURCE_NOT_FOUND');
  assert.equal((await execute('../other/references/wrong.md')).code,'INVALID_RELATIVE_PATH');
  await users.change('demo',false);
  assert.equal((await execute(path)).code,'NEXT_TURN_REQUIRED');
  assert.equal(chatSkills(builtin,users).definitions.length,0);
  await builtin.set('skill-creator',true);
  const tools=chatSkills(builtin,users);
  assert.deepEqual(chatToolNames(tools.definitions),['skills_list','skills_read']);
  assert.equal((await tools.device.execute('skills_read',{skillId:'demo'},control)).code,'NOT_FOUND');
  assert.equal((await tools.device.execute('skills_read',{skillId:'skill-creator'},control)).ok,true);
});

test('skills_list, skills_read and skills_read_resource run through chat with live and reopened cards',async()=>{
  const {chat}=await enabled();
  let sequence=0,step=0;
  const db=memory(),id=()=>String(++sequence);
  const profiles=new ProfileRepository(memory(),{put:async()=>{},get:async()=>'fixture',remove:async()=>{}},id);
  await profiles.load();
  const profile=await profiles.save({id:'',name:'Fixture',baseUrl:'https://model.example/v1',model:'example',models:['example'],
    streaming:false,screenshots:false,allowInsecureHttp:false},'fixture',true);
  const chats=new ConversationRepository(db,id);await chats.load();
  const current=await chats.create(profile.id);
  const calls=[{name:'skills_list',args:{query:'DEMO'}},{name:'skills_read',args:{skillId:'skills/demo/SKILL.md'}},
    {name:'skills_read_resource',args}];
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
        if(step===1)assert.equal(result.data.items[0].id,'demo');
        if(step===2){assert.deepEqual(result.data.references,[path]);assert.match(result.data.bodyMarkdown,/# demo/);}
        if(step===3)assert.equal(result.data.text,text);
      }
      if(step<3)assert.ok(!body.includes(secret));
      const call=calls[step++];
      if(!call)return JSON.stringify({choices:[{message:{role:'assistant',content:'done'},finish_reason:'stop'}]});
      const tool_calls=[{id:'call_'+step,type:'function',function:{name:call.name,arguments:JSON.stringify(call.args)}}];
      return JSON.stringify({choices:[{message:{role:'assistant',content:null,tool_calls},finish_reason:'tool_calls'}]});
    }
  }),id,()=>{
    for(const card of runtime.projection(current))if(card.kind==='tool'&&card.status==='Running')running.add(card.id);
  },undefined,Date.now,undefined,undefined,()=>chat);
  runtime.start(current,'use selected skill',profile.id,profile.model,'');
  await runtime.idle();
  const restored=new ConversationRepository(db,id);await restored.load();
  const row=restored.get(current)!,turn=row.turns[0];
  assert.equal(turn.status,'completed',turn.notice);assert.equal(turn.reply,'done');
  assert.equal(running.size,3);
  const cards=chatToolSteps(row).get(turn.id)||[];
  assert.deepEqual(cards.map(card=>card.toolName),calls.map(c=>c.name));
  assert.ok(cards.every(card=>card.status==='Success'));assert.ok(!JSON.stringify(cards).includes(secret));
});
