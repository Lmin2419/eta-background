// 整轮聊天：模型叫手机做事 → 小请求看一屏点一下 → PANG 退到后台也做完 → 回答。
import test from 'node:test';
import assert from 'node:assert/strict';
import {FoundationChatRuntime} from '../../../entry/src/main/ets/core/foundation/chatRuntime';
import {ConversationRepository} from '../../../entry/src/main/ets/core/conversations';
import {ProfileRepository} from '../../../entry/src/main/ets/core/profiles';
import {PhoneLink} from '../../../entry/src/main/ets/core/pang/phone/phoneLink';
import {PhoneWork} from '../../../entry/src/main/ets/core/pang/phone/phoneWork';
import {phoneStepSummary} from '../../../entry/src/main/ets/core/pang/phone/phoneTools';
import {FakeHarmony,PANG} from './fakeHarmony';
class Storage {raw='';async read(){return this.raw;}async write(raw:string){this.raw=raw;}}
type Body={messages:{role:string;content:unknown}[];tools?:{function:{name:string}}[];max_tokens?:number};
async function bench(saved:string,answer:(body:Body,asked:number)=>string|Promise<string>){
  let seq=0;const keys=new Map<string,string>(),chat=new Storage();
  const profiles=new ProfileRepository(new Storage(),{async put(k,v){keys.set(k,v);},async get(k){return keys.get(k)||'';},async remove(k){keys.delete(k);}},()=>'id'+ ++seq);
  const profile=await profiles.save({id:'',name:'测试',protocol:'chat_completions',baseUrl:'https://fixture.example/v1',model:'m',models:['m'],screenshots:false,allowInsecureHttp:false,streaming:false} as never,'key-secret',true);
  const chats=new ConversationRepository(chat,()=>'id'+ ++seq);await chats.load();const id=await chats.create(profile.id),bodies:Body[]=[];
  const runtime=new FoundationChatRuntime(chats,profiles,()=>({async post(_url,_headers,raw){const body=JSON.parse(raw) as Body;bodies.push(body);return answer(body,bodies.length);},cancel(){}}),()=>'id'+ ++seq,()=>{});
  const phone=new FakeHarmony(),link=new PhoneLink(phone,{read:async()=>saved,write:async()=>{}}),keep:string[]=[];
  const work=new PhoneWork({link,ownBundle:PANG,sleep:async()=>{await new Promise(resolve=>setImmediate(resolve));},store:{read:async()=>undefined,write:async()=>{}},keep:{start:async()=>{keep.push('start');},say(){},stop:async()=>{keep.push('stop');}}});
  runtime.phone=work;phone.front=PANG;
  return {runtime,work,phone,keep,bodies,chat,turn:()=>chats.get(id)!.turns[0],start:(text:string)=>runtime.start(id,text,profile.id,'m')};
}
const say=(content:string):string=>JSON.stringify({choices:[{message:{role:'assistant',content},finish_reason:'stop'}]});
const call=(name:string,args:object):string=>JSON.stringify({choices:[{message:{role:'assistant',content:null,tool_calls:[{id:'c1',type:'function',function:{name,arguments:JSON.stringify(args)}}]},finish_reason:'tool_calls'}]});

test('退到后台接着做完，做完放开手机；聊天记录里没有屏幕内容',async()=>{
  const f=await bench('127.0.0.1:40001',(body,asked)=>{
    if(asked===1)return call('operate_screen',{goal:'关掉蓝牙',app:'设置'});
    if(!body.tools){f.runtime.setForeground(false,true);return say('{"do":[{"tap":"蓝牙"},{"off":"蓝牙"},{"done":"蓝牙已关"}]}');}
    assert.ok(JSON.stringify(body.messages).includes('蓝牙已关'));return say('蓝牙已经关了。');
  });
  f.start('帮我关掉蓝牙');await f.runtime.idle();
  assert.equal(f.turn().status,'completed',f.runtime.activity(f.turn().id)?.error);assert.equal(f.turn().reply,'蓝牙已经关了。');assert.equal(f.phone.bluetooth,false);
  assert.ok(String(f.bodies[0].messages[0].content).includes('operate_screen'));assert.ok(!String(f.bodies[0].messages[0].content).includes('没有手机操作工具'));
  assert.equal(f.bodies[1].messages.length,2,'看屏幕的小请求不带聊天记录');assert.ok(!JSON.stringify(f.bodies[1]).includes('帮我'));
  assert.equal(f.work.state.phase,'idle');assert.deepEqual(f.keep,['start','stop']);assert.ok(!f.chat.raw.includes('observation_id'));
});
test('没拿着手机的普通聊天照旧：退到后台不再发新请求',async()=>{
  const f=await bench('127.0.0.1:40001',(_body,asked)=>{if(asked===1){f.runtime.setForeground(false,true);return call('time_now',{});}return say('不该到这里');});
  f.start('几点了');await f.runtime.idle();assert.notEqual(f.turn().status,'completed');assert.equal(f.bodies.length,1);
});
test('没连接手机：不给工具，告诉模型去哪里连；没有连接部件时说法不变',async()=>{
  const f=await bench('',()=>say('好的'));f.start('打开设置');await f.runtime.idle();
  assert.equal(f.bodies[0].tools?.some(item=>item.function.name==='operate_screen')||false,false);assert.ok(String(f.bodies[0].messages[0].content).includes('权限与安全'));
  const g=await bench('',()=>say('好的'));g.phone.available=false;g.start('打开设置');await g.runtime.idle();assert.ok(!String(g.bodies[0].messages[0].content).includes('权限与安全'));
});
test('停止马上放开手机',async()=>{
  const f=await bench('127.0.0.1:40001',(_body,asked)=>{if(asked===1)return call('operate_screen',{goal:'关掉蓝牙',app:'设置'});f.runtime.stop(f.work.state.conversation);return say('{"do":[{"tap":"蓝牙"}]}');});
  f.start('关掉蓝牙');await f.runtime.idle();
  assert.equal(f.turn().status,'stopped');assert.equal(f.work.state.phase,'idle');assert.equal(f.phone.page,'');
});
test('聊天里那一行不写输入的字',()=>{
  assert.equal(phoneStepSummary('type_text',{text:'私密的话'}),'4 字');assert.equal(phoneStepSummary('operate_screen',{app:'设置',goal:'关掉蓝牙'}),'设置 · 关掉蓝牙');
  assert.equal(phoneStepSummary('open_uri',{uri:'https://example.com/a?token=1'}),'https://example.com/a');assert.equal(phoneStepSummary('web_search',{}),undefined);
});
