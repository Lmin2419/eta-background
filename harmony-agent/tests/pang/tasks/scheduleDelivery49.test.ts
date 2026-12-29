// ScheduledTaskEditorScreen.kt and ScheduledTaskRunner.kt @ bc970716.
import test from 'node:test';
import {readFileSync} from 'node:fs';
import {presetDraft,schedulePresets,schedulePreset} from '../../../entry/src/main/ets/core/pang/tasks/schedulePresets';
import {scheduleSamples} from '../../../entry/src/main/ets/core/foundation/scheduleSamples';
import assert from 'node:assert/strict';
import {ConversationRepository} from '../../../entry/src/main/ets/core/conversations';
import {ProfileRepository} from '../../../entry/src/main/ets/core/profiles';
import {newTask,ScheduledTasks,textTaskRunner} from '../../../entry/src/main/ets/core/pang/tasks/scheduledTasks';
import {parseDateTime} from '../../../entry/src/main/ets/core/pang/tasks/schedule';
import {tool} from '../../../entry/src/main/ets/core/model';

const at=parseDateTime('2026-10-02 09:00');
function memory(){return {value:'',async read(){return this.value;},async write(v:string){this.value=v;}};}
function draft(){return {...newTask(at),profileId:'p',model:'chosen',name:'Report',prompt:'Observe'};}
test('dedicated appends after restart, isolated separates, current chat and result delivery stay independent',async()=>{
 const store=memory(),chatStore=memory(),notices:string[]=[];let step=0,seq=0;
 const open=async()=>{
   const chats=new ConversationRepository(chatStore,()=>String(++seq),()=>at);
   await chats.load();
   const tasks=new ScheduledTasks(store,()=>'task',async(t,p,c,a,report)=>{
     step++;report.summary='summary '+step;report.memo='cursor '+step;
     report.outcome=step===1?'no_change':'deliver';return 'entire report '+step;
   },undefined,()=>at,{chats,notify:async(t,running)=>{notices.push(running?'running':t.history[0].summary);},
      dismiss:async()=>{notices.push('dismiss');}});
   await tasks.load();tasks.foreground(true);return {tasks,chats};
 };
 let {tasks,chats}=await open();const initial=await chats.create();
 try{
   const id=await tasks.save({...draft(),enabled:false,delivery:'on_change',session:'dedicated',progress:true});
   await tasks.run(id);const first=tasks.snapshot().tasks[0];
   assert.deepEqual(notices,['running','dismiss']);assert.equal(chats.selectedId,initial);
   assert.equal(chats.get(first.dedicatedId!)?.archived,true);
   tasks.foreground(false);({tasks,chats}=await open());
   assert.equal(tasks.snapshot().tasks[0].memo,'cursor 1');
   await tasks.run(id);assert.equal(notices.at(-1),'summary 2');
   assert.deepEqual(chats.get(first.dedicatedId!)?.turns.map(t=>t.reply),['entire report 1','entire report 2']);
   await tasks.save({...tasks.snapshot().tasks[0],delivery:'silent',session:'isolated',progress:false});
   await tasks.run(id);await tasks.run(id);assert.equal(notices.length,5);
   const [last,prior]=tasks.snapshot().tasks[0].history;
   assert.notEqual(last.conversationId,prior.conversationId);assert.notEqual(last.conversationId,first.dedicatedId);
   assert.equal(chats.selectedId,initial);
 }finally{tasks.foreground(false);}
});
test('Wi-Fi is event-only, exact network, no history of other networks, cooldown survives restart, charging does not block manual runs',async()=>{
 let now=at,calls=0,charging=false,listening=0;
 const store=memory(),open=()=>new ScheduledTasks(store,()=>'wifi',async()=>String(++calls),undefined,()=>now,
   {charging:()=>charging,listen:()=>{listening++;return ()=>{listening--;};}});
 let svc=open();await svc.load();svc.foreground(true);
 try{
   assert.equal(listening,0);
   const id=await svc.save({...draft(),schedule:{...draft().schedule,kind:'wifi',ssid:'Office',charging:true,cooldown:15}});
   assert.equal(listening,1);assert.equal(svc.snapshot().tasks[0].next,null);
   await svc.wifiConnected('Private');assert.equal(store.value.includes('Private'),false);
   await svc.wifiConnected('Office');assert.equal(svc.snapshot().tasks[0].history[0].status,'skipped');
   await svc.run(id);assert.equal(calls,1);
   charging=true;await svc.wifiConnected('Office');assert.equal(calls,2);
   svc.foreground(false);assert.equal(listening,0);svc=open();await svc.load();svc.foreground(true);
   now+=14*60000;await svc.wifiConnected('Office');assert.equal(calls,2);
   now+=60000;await svc.wifiConnected('Office');assert.equal(calls,3);
   await svc.toggle(id,false);assert.equal(listening,0);
 }finally{svc.foreground(false);}
});
test('task tools intersect host capabilities and consume typed report and memo, following current model',async()=>{
 const repo=new ProfileRepository(memory(),{async get(){return '';},async put(){},async remove(){}},()=> 'default-profile');
 await repo.save({id:'',baseUrl:'https://example.invalid',name:'Test',model:'current',models:['current'],streaming:false,allowInsecureHttp:false,screenshots:false},'fixture-secret',false);
 let index=0,calls=0,closed=false;
 const svc=new ScheduledTasks(memory(),()=>'id',textTaskRunner(repo,()=>({cancel(){},async post(url,headers,body){
   const wire=JSON.parse(body);
   assert.equal(wire.model,'current');assert.deepEqual(wire.tools.map((t:{function:{name:string}})=>t.function.name),
     ['web_search','scheduled_task_update_memo','scheduled_task_report']);
   if(index++===0){
     const call=(id:string,name:string,args:object)=>({id,type:'function',function:{name,arguments:JSON.stringify(args)}});
     return JSON.stringify({choices:[{message:{role:'assistant',content:null,tool_calls:[call('1','web_search',{}),
       call('2','scheduled_task_update_memo',{content:'cursor fixture-secret'}),
       call('3','scheduled_task_report',{outcome:'no_change',summary:'unchanged'})]},finish_reason:'tool_calls'}]});
   }
   assert.equal(wire.messages.at(-1).role,'tool');
   return JSON.stringify({choices:[{message:{role:'assistant',content:'final'},finish_reason:'stop'}]});
 }}),{tools:async()=>({definitions:['web_search','file_read','mcp_any'].map(n=>tool(n,n,{},[])),
    device:{invalidate:()=>{closed=true;},execute:async()=>{calls++;return {ok:true};}}})}),undefined,()=>at);
 await svc.load();svc.foreground(true);
 try{
   const id=await svc.save({...draft(),webTools:true,followDefault:true,delivery:'on_change'});
   await svc.run(id);const t=svc.snapshot().tasks[0];
   assert.equal(t.history[0].status,'completed');assert.equal(t.history[0].model,'current');assert.equal(t.history[0].outcome,'no_change');
   assert.equal(t.history[0].summary,'unchanged');assert.equal(t.history[0].output,'final');
   assert.match(t.memo!,/cursor/);assert.ok(!JSON.stringify(t).includes('fixture-secret'));
   assert.equal(calls,1);assert.equal(closed,true);
 }finally{svc.foreground(false);}
});

test('rendered task templates match the Android fixture and create independent unsaved drafts',()=>{
 const rows:{name:string;value:string}[]=JSON.parse(readFileSync('entry/src/main/resources/base/element/pang_line_tasks.json','utf8')).string;
 for(const [key,text] of Object.entries(scheduleSamples))assert.equal(rows.find(row=>row.name===key)?.value,text);
 for(const key of schedulePresets){
   assert.equal(schedulePreset('preset:'+key),key);
   const t=presetDraft(key,scheduleSamples['scheduled_preset_'+key+'_name'],scheduleSamples['scheduled_preset_'+key+'_prompt']);
   assert.ok(t.name&&t.prompt);assert.equal(t.id,'');assert.equal(t.schedule.minute,0);
   if(key==='weekly_review')assert.deepEqual(t.schedule.days,[7]);
   if(key==='evening_briefing'){assert.equal(t.schedule.hour,22);assert.equal(t.session,'dedicated');}
   if(key==='web_watcher')assert.equal(t.delivery,'on_change');
 }
 assert.equal(schedulePreset('preset:arbitrary'),'');
});

test('stopping while a progress notice is pending never sends the prompt; denied permission still saves',async()=>{
 const log:string[]=[];let started!:()=>void,calls=0;
 const begin=new Promise<void>(resolve=>{started=resolve;});
 const store=memory(),svc=new ScheduledTasks(store,()=>'pending',async()=>String(++calls),undefined,()=>at,
   {permission:async()=>false,log:stage=>log.push(stage),notify:async()=>{started();await new Promise<void>(()=>{});}});
 await svc.load();svc.foreground(true);
 try{
   const id=await svc.save({...draft(),progress:true});
   assert.ok(log.includes('scheduled.notification.disabled'));
   assert.ok(store.value.includes('pending'));
   const running=svc.run(id);await begin;svc.foreground(false);await running;
   assert.equal(calls,0);assert.equal(svc.snapshot().tasks[0].history[0].status,'stopped');
 }finally{svc.foreground(false);}
});

test('a failed archive reports the exact stage, retains full task output, and never exposes platform errors',async()=>{
 const store=memory(),chats=new ConversationRepository({read:async()=>'',write:async()=>{throw Error('internal contents');}},()=>'chat');
 const log:string[]=[];await chats.load();
 const svc=new ScheduledTasks(store,()=>'id',async()=> 'report '.repeat(80),undefined,()=>at,{chats,log:s=>log.push(s)});
 await svc.load();svc.foreground(true);
 try{
   await svc.run(await svc.save(draft()));
   const state=svc.snapshot();
   assert.equal(state.tasks[0].history[0].output,'report '.repeat(80));
   assert.ok(log.includes('scheduled.archive'));assert.ok(!JSON.stringify(state).includes('internal contents'));
 }finally{svc.foreground(false);}
});

test('a notification tap includes the application URI accepted by EntryAbility and opens schedules',()=>{
  const read=(path:string)=>readFileSync('entry/src/main/ets/'+path+'.ets','utf8');
  const environment=read('platform/ScheduledEnvironment'),entry=read('entryability/EntryAbility'),host=read('platform/FoundationHost');
  const open=environment.match(/uri:'([^']+)',\s*parameters:\{openSchedules:true\}/);
  assert.ok(open&&entry.includes("want.uri === '"+open[1]+"'"));
  assert.match(host,/openSchedules===true\)\{this\.controller\.openLinePage\('ScheduledTasks'\)/);
});

test('task detail memo clear persists independently of schedule, run status and duration',async()=>{
 const store=memory();let now=at;
 const open=async()=>{
   const svc=new ScheduledTasks(store,()=>'id',async(_t,_p,_c,_abort,report)=>{
     report.memo='one-time cursor';report.progress?.('partial');
     now+=2170;return 'answer';
   },undefined,()=>now);
   await svc.load();svc.foreground(true);return svc;
 };
 let svc=await open();
 try{
   const id=await svc.save({...draft(),enabled:false});
   const live:string[]=[];
   const off=svc.observe(()=>{const row=svc.snapshot();if(row.progress)live.push(row.progress);});
   await svc.run(id);off();
   const row=svc.snapshot().tasks[0];
   assert.deepEqual(live,['partial','partial']);assert.equal(svc.snapshot().progress,'');
   assert.equal(row.memo,'one-time cursor');assert.equal(row.history[0].duration,2170);
   assert.ok(!store.value.includes('partial'));
   await svc.clearMemo(id);svc.foreground(false);svc=await open();
   assert.deepEqual(svc.snapshot().tasks[0],{...row,memo:''});
   await assert.rejects(svc.clearMemo('deleted'),/任务已删除/);
 }finally{svc.foreground(false);}
});

test('removing on reservation stops before dispatch and clears referencing chains', {timeout:3000},async()=>{
 const store=memory();let n=0,dispatched=0;
 const svc=new ScheduledTasks(store,()=>String(++n),async()=>{dispatched++;return 'unreachable';},undefined,()=>at);
 await svc.load();svc.foreground(true);
 try{
   const id=await svc.save({...draft(),enabled:false});
   const previous=await svc.save({...draft(),enabled:false,name:'Before',then:id});
   let removed:Promise<void>|undefined;
   const off=svc.observe(()=>{if(!removed&&svc.snapshot().active===id)removed=svc.stopAndRemove(id);});
   await svc.run(id);assert.ok(removed);await removed;off();
   assert.equal(dispatched,0);assert.deepEqual(svc.snapshot().tasks.map(t=>[t.id,t.then]),[[previous,'']]);
 }finally{svc.foreground(false);}
});

test('schedule hints persist once and system notification changes refresh on resume without requesting access',async()=>{
 const store=memory(),issues:string[]=[];
 let seen=false,enabled=false,attempts=0,visits=0;
 const open=async()=>{
   const svc=new ScheduledTasks(store,()=>'id',async()=>'ok',undefined,()=>at,{
     firstVisit(){visits++;const first=!seen;seen=true;return first;},
     notificationsEnabled:()=>enabled,
     openNotifications:async()=>{attempts++;if(attempts===1)throw Error('denied');enabled=true;},
     log:key=>issues.push(key)
   });
   await svc.load();svc.foreground(true);return svc;
 };
 let svc=await open();
 try{
   assert.equal(svc.firstVisit(),true);assert.equal(svc.firstVisit(),false);
   assert.equal(visits,1);assert.equal(attempts,0);assert.equal(svc.snapshot().notificationsOff,true);
   await svc.openNotifications();assert.equal(svc.snapshot().notificationsOff,true);
   assert.deepEqual(issues,['scheduled.notification.settings']);
   await svc.openNotifications();assert.equal(svc.snapshot().notificationsOff,false);
   svc.foreground(false);enabled=false;svc.foreground(true);assert.equal(svc.snapshot().notificationsOff,true);
   svc.foreground(false);svc=await open();
   assert.equal(svc.firstVisit(),false);assert.equal(visits,2);assert.equal(attempts,2);
 }finally{svc.foreground(false);}
});
