// DesktopInlineCards.kt and DesktopChatScreen.kt @ bc970716.
import test from 'node:test';
import assert from 'node:assert/strict';
import {DeskPeer} from './deskPeer';
import {commandLine,commandSuggestions,failedPrompt,readCommands,runningSince} from '../../../entry/src/main/ets/core/pang/desktop/desktopInline';
import {mergeDesktopMessages} from '../../../entry/src/main/ets/core/pang/desktop/desktopClient';

const failed=[{seq:1,k:'user',text:'continue here',files:['private filename']},
 {seq:2,k:'turn_start',time:900},{seq:3,k:'turn_end',reason:'error',message:'model not found'}];
test('only the latest failed user turn can be retried, single-flight, with no new chat or normal prompt',async t=>{
 const host=new DeskPeer();t.after(()=>host.client.stop());
 host.snapshot={cursor:3,items:failed};
 host.reply=r=>r.op==='sessions.retry'?{accepted:true}:undefined;
 const client=await host.open();
 assert.equal(await client.retryTurn(1),'failed');
 const first=client.retryTurn(3);
 assert.equal(await client.retryTurn(3),'failed');
 assert.equal(await first,'retry');
 assert.equal(host.all('sessions.retry').length,1);
 assert.equal(host.all('sessions.prompt').length,0);
 assert.equal(runningSince(client.snapshot().items),0);
 host.push({t:'item',sessionId:'desk',item:{seq:4,k:'turn_start',time:1200}});
 assert.equal(runningSince(client.snapshot().items),1200);
 assert.equal(await client.retryTurn(3),'failed');
 assert.equal(failedPrompt(mergeDesktopMessages([],[...failed,{seq:4,k:'user',text:'new'}]),3),undefined);
 assert.equal(failedPrompt(mergeDesktopMessages([],[{seq:1,k:'trigger',kind:'task'},...failed.slice(1)]),3),undefined);
});
test('an old host can resend only original text, never a second copy on rejection, nor a displayed filename',async t=>{
 const host=new DeskPeer();t.after(()=>host.client.stop());
 host.snapshot={cursor:3,items:failed};
 let code='not-retryable';
 host.reply=r=>{
   if(r.op==='sessions.retry'){host.push({t:'res',id:r.id,ok:false,error:{code}});return null;}
   if(r.op==='sessions.prompt')return {accepted:true};
   return undefined;
 };
 const client=await host.open();
 assert.equal(await client.retryTurn(3),'failed');
 assert.equal(host.all('sessions.prompt').length,0);
 code='unsupported';
 assert.equal(await client.retryTurn(3),'resent');
 assert.equal(host.all('sessions.prompt').length,1);
 assert.equal(host.all('sessions.prompt')[0].text,'continue here');
 assert.equal(client.snapshot().requestError,'');
});
test('slash suggestions keep the full catalog but present six Android matches and never run by picking',async t=>{
 const host=new DeskPeer();t.after(()=>host.client.stop());
 const commands=readCommands([...Array.from({length:8},(_,i)=>({name:'opt'+i,hint:'path'})),
    {name:'opt1'},{name:'bad name'},{name:'other'}]);
 assert.equal(commands.length,9);
 assert.equal(commandLine(commands,'/missing'),'');
 assert.deepEqual(commandSuggestions(commands,'/opt1 '),[]);
 assert.deepEqual(commandSuggestions(commands,'/OPT').map(x=>x.name),commands.slice(0,6).map(x=>x.name));
 let code='';
 host.reply=r=>{
   if(r.op==='commands.list')return {commands};
   if(r.op==='commands.run'){
     if(!code)return {kind:'success'};
     host.push({t:'res',id:r.id,ok:false,error:{code}});return null;
   }
   if(r.op==='sessions.prompt')return {accepted:true};
   return undefined;
 };
 const client=await host.open(['commands']);
 assert.deepEqual(client.snapshot().commands,commands);
 assert.equal(host.all('commands.run').length,0);
 assert.ok(await client.send('/opt7 path'));
 assert.equal(host.all('commands.run')[0].line,'/opt7 path');
 assert.equal(host.all('sessions.prompt').length,0);
 code='offline';assert.equal(await client.send('/opt6 text'),false);
 assert.equal(host.all('sessions.prompt').length,0);
 code='unknown-command';assert.ok(await client.send('/other hello'));
 assert.equal(host.all('sessions.prompt')[0].text,'/other hello');
 host.push({t:'status',sessionId:'desk',running:false,subagentsRunning:2});
 assert.equal(client.snapshot().subagentsRunning,2);
 host.push({t:'status',sessionId:'desk',running:false,subagentsRunning:0});
 assert.equal(client.snapshot().subagentsRunning,0);
});
