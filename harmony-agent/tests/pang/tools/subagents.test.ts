import test from 'node:test';
import assert from 'node:assert/strict';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
const memory=()=>{let raw='';return {read:async()=>raw,write:async(value:string)=>{raw=value;}};};
const reply=(message:object,finish_reason='stop')=>JSON.stringify({choices:[{message:{role:'assistant',content:null,...message},finish_reason}]});
import { Subagents,childDefaults } from '../../../entry/src/main/ets/core/pang/tools/subagents';
import { RunControl } from '../../../entry/src/main/ets/core/types';
import { tool } from '../../../entry/src/main/ets/core/model';
const task={description:'Research',prompt:'Outline',name:'reader',readonly:true};
const result={role:'assistant',content:'summary'};
const call=(name:string)=>({role:'assistant',content:null,tool_calls:[{id:'t123',type:'function',function:{name,arguments:'{}'}}]});
async function setup(){
  const bodies:string[]=[];let counter=0;const keys=new Map<string,string>();
  const profiles=new ProfileRepository(memory(),{put:async(id,key)=>{keys.set(id,key);},get:async id=>keys.get(id)||'',remove:async id=>{keys.delete(id);}},()=>'p'+ ++counter);
  await profiles.load();
  const p=await profiles.save({id:'',name:'Example',baseUrl:'https://model.example/v1',model:'example',models:['example'],streaming:false,screenshots:false,allowInsecureHttp:false},'example-key',true);
  const store=memory(),calls:string[]=[],answers:object[]=[];
  const connect=(s:Subagents,id='chat')=>s.connect(id,p,profiles,()=>({cancel(){},post:async(_url,_headers,body)=>{
    bodies.push(body);const answer=answers.shift()||result;
    return reply(answer,'tool_calls' in answer?'tool_calls':'stop');
  }}),()=>[{role:'user',content:'earlier'}],{
    definitions:['file_read','file_write'].map(n=>tool(n,n,{},[])),device:{invalidate(){},execute:async name=>{calls.push(name);return {ok:true,message:'sample'};}}
  })!;
  const s=new Subagents(store);
  assert.equal(connect(s).definitions.length,2);
  await s.save({...childDefaults(),enabled:true,maxSteps:8});
  return {profiles,store,s,bodies,calls,answers,connect,execute:(args:object)=>connect(s).device.execute('subagent',{...args},new RunControl())};
}
test('subagent uses local tools, returns to parent and resumes only in the same chat after restart',async()=>{
  const f=await setup();
  f.answers.push(call('file_read'),{role:'assistant',content:'answer example-key'});
  const message=await f.execute({...task,fork:true});
  assert.equal(message.ok,true);assert.equal(message.data?.subagent_id,'reader');
  assert.deepEqual(f.calls,['file_read']);assert.match(f.bodies[0],/earlier/);
  assert.doesNotMatch(f.bodies[0],/file_write/);assert.match(f.bodies[1],/sample/);
  assert.doesNotMatch(await f.store.read(),/example-key/);
  const reopened=new Subagents(f.store);await reopened.load();
  const resume={description:'Next',prompt:'more',resume:'reader'};
  assert.equal((await f.connect(reopened,'other').device.execute('subagent',resume,new RunControl())).code,'UNKNOWN_SUBAGENT');
  assert.equal((await f.connect(reopened).device.execute('subagent',resume,new RunControl())).ok,true);
  assert.match(f.bodies[2],/answer/);assert.doesNotMatch(f.bodies[2],/file_write/);
  await reopened.forget('chat');assert.doesNotMatch(await f.store.read(),/answer/);
});
test('subagent rejects recursion, unapproved writes, reserved names and conflicting forks',async()=>{
  const f=await setup();
  for(const name of ['subagent','file_write']){
    f.answers.push(call(name));assert.equal((await f.execute(task)).code,'CHILD_TOOL_DENIED');
  }
  assert.deepEqual(f.calls,[]);
  for(const args of [{...task,name:'lead'},{...task,resume:'reader',fork:true},{...task,name:'bad name'}])
    assert.equal((await f.execute(args)).code,'INVALID_SUBAGENT');
});
test('subagent step budget is enforced at execution time',async()=>{
  const f=await setup();
  for(let i=0;i<9;i++)f.answers.push(call('file_read'));
  assert.equal((await f.execute(task)).code,'CHILD_STEP_LIMIT');assert.equal(f.calls.length,8);
  await assert.rejects(f.s.save({...childDefaults(),maxSteps:65}));
});

test('F5 Android history begins at a complete user boundary, sessions survive beyond 32',async()=>{
  const f=await setup();
  for(let i=0;i<35;i++)assert.ok((await f.execute({...task,name:'agent-'+i})).ok);
  for(let i=0;i<50;i++)assert.ok((await f.execute({description:'next',prompt:'follow'+i,resume:'agent-0'})).ok);
  const doc=JSON.parse(await f.store.read());
  assert.equal(doc.sessions.length,35);
  const history=doc.sessions.at(-1).history;
  assert.equal(history.length,97);assert.match(history[0].content,/历史裁剪提示/);
  assert.equal(history[1].role,'user');assert.equal(history[1].content,'follow2');
  const reopened=new Subagents(f.store);await reopened.load();
  assert.ok((await f.connect(reopened).device.execute('subagent',
    {description:'next',prompt:'long'.repeat(7000),resume:'agent-1'},new RunControl())).ok);
  assert.match(f.bodies.at(-1)!,/Outline/);
  assert.ok(f.bodies.at(-1)!.includes('long'.repeat(7000)));
});

test('subagent uses the saved model when present, a fork follows its parent, a disabled choice falls back without data loss',async()=>{
  const f=await setup();
  const option=await f.profiles.save({id:'',name:'Secondary',baseUrl:'https://secondary.example/v1',
    model:'alternate',models:['alternate'],streaming:false,screenshots:false,allowInsecureHttp:false},'secondary-key',false);
  const saved={...childDefaults(),profile:option.id,model:option.model,enabled:true};
  await f.s.save(saved);
  assert.equal((await f.execute({...task,name:'first'})).ok,true);
  assert.equal(JSON.parse(f.bodies.at(-1)!).model,'alternate');
  assert.equal((await f.execute({...task,name:'second',fork:true})).ok,true);
  assert.equal(JSON.parse(f.bodies.at(-1)!).model,'example');
  await f.profiles.save({...option,isEnabled:false},'',false);
  assert.equal((await f.execute({...task,name:'third'})).ok,true);
  assert.equal(JSON.parse(f.bodies.at(-1)!).model,'example');
  assert.deepEqual(f.s.snapshot(),saved);
  await f.profiles.save({...option,isEnabled:true},'',false);
  assert.equal((await f.execute({...task,name:'fourth'})).ok,true);
  assert.equal(JSON.parse(f.bodies.at(-1)!).model,'alternate');
});
