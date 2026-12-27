// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/project/ProjectRunContext.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { FoundationChatRuntime } from '../../../entry/src/main/ets/core/foundation/chatRuntime';
import { projectGuidance } from '../../../entry/src/main/ets/core/eta/presentation/localProjects';

test('project editor persists instructions atomically, appends them after provider guidance only for member chats and never writes them into messages',async()=>{
  let id=0,raw='',failure=false;
  const store={read:async()=>raw,write:async(value:string)=>{if(failure)throw Error('disk');raw=value;}};
  const uuid=()=>String(++id);
  const first=new ConversationRepository(store,uuid);
  first.useEtaEmptyConversationPolicy();await first.load();
  const project=await first.createLocalProject('Fixture','  short answer  ');
  const chat=await first.createInLocalProject(project,'demo','model');
  const seed=await first.begin(chat,'initial','model','demo','chat');
  await first.finish(chat,seed.turnId,'completed','initial answer');
  const chats=new ConversationRepository(store,uuid);
  await chats.load();
  assert.equal(projectGuidance(chats.projectFor(project)),'当前会话属于项目 "Fixture"。\n\n<project_instructions>\nshort answer\n</project_instructions>');
  const profiles=new ProfileRepository({read:async()=>'',write:async()=>{}},{put:async()=>{},get:async()=>'',remove:async()=>{}},uuid);
  profiles.document={selectedId:'demo',profiles:[{id:'demo',name:'demo',baseUrl:'https://example.com',model:'model',models:['model'],streaming:false,systemPrompt:'base',screenshots:false,allowInsecureHttp:false}]};
  const bodies:string[]=[];
  const runtime=new FoundationChatRuntime(chats,profiles,()=>({cancel(){},async post(_url,_headers,body){
    bodies.push(body);
    return JSON.stringify({choices:[{message:{role:'assistant',content:'done'},finish_reason:'stop'}]});
  }}),uuid,()=>{});
  async function send(conversation:string){
    runtime.start(conversation,'hello','demo','model');await runtime.idle();
    const messages=JSON.parse(bodies[bodies.length-1]).messages;
    assert.equal(messages[0].role,'system');
    assert.doesNotMatch(JSON.stringify(messages.slice(1)),/project_instructions/);
    return messages[0].content as string;
  }
  assert.equal(await send(chat),'base\n\n'+projectGuidance(chats.projectFor(project)));
  failure=true;
  await assert.rejects(chats.renameLocalProject(project,'Changed','new'));
  failure=false;
  await assert.rejects(chats.renameLocalProject(project,'Changed','x'.repeat(16001)));
  assert.equal(chats.projectFor(project)?.instructions,'short answer');
  await chats.renameLocalProject(project,'Fixture','new');
  assert.match(await send(chat),/project_instructions>\nnew/);
  const ordinary=await chats.create('demo','chat');
  assert.equal(await send(ordinary),'base');
  await chats.renameLocalProject(project,'Fixture','');
  profiles.document.profiles[0].systemPrompt='';
  const prompt=await send(chat);
  assert.match(prompt,/当前会话属于项目/);assert.doesNotMatch(prompt,/project_instructions/);
  assert.equal(JSON.stringify(chats.get(chat)).includes('project_instructions'),false);
});
