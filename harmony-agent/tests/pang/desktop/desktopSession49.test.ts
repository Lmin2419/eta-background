// DesktopSessionSheets.kt, DesktopChatProjector.kt and DesktopLinkSettings.kt @ bc970716.
import test from 'node:test';
import assert from 'node:assert/strict';
import {mergeDesktopMessages} from '../../../entry/src/main/ets/core/pang/desktop/desktopClient';
import {chatExample} from '../../../entry/src/main/ets/core/pang/desktop/desktopExample';
import {list} from '../../../entry/src/main/ets/core/pang/desktop/desktopControls';
import {childSessions,describeTool,sessionMarkdown} from '../../../entry/src/main/ets/core/pang/desktop/desktopSession';
import {DesktopReminders,linkPrefs,reminds,watchSession} from '../../../entry/src/main/ets/core/pang/desktop/desktopReminders';
import {ExportLabels} from '../../../entry/src/main/ets/core/eta/conversationMarkdownExporter';

test('the Android chat sample reconstructs a whole turn across pages, without counting replayed events twice',()=>{
 const events=list(chatExample.items);
 const newer=mergeDesktopMessages([],events.slice(5));
 assert.equal(newer.find(row=>row.seq===9)?.turn?.started,-1);
 const messages=mergeDesktopMessages(newer,events.slice(0,9));
 assert.deepEqual(messages.filter(row=>!row.hidden).map(row=>row.seq),[2,4,6,8,9,10]);
 const turn=messages.find(row=>row.seq===9)?.turn;
 assert.deepEqual(turn,{started:1794200000000,ended:1794200006200,steps:2,models:['deepseek / deepseek-v4-pro'],
   hasUsage:true,input:3200,read:18000,write:0,output:180,reasoning:0,response:700,speed:51.4,tools:800});
 assert.equal(messages.find(row=>row.seq===4)?.tools?.[0].target,'查看登录模块最近的提交');
 assert.equal(messages.at(-1)?.trigger,'subagent-settled');
 assert.equal(messages.at(-1)?.heading,'检查注册页 已完成');
 const labels:ExportLabels={user:'Sender',assistant:'Receiver',thinking:'Reasoning',toolLineFormat:'%1$s %2$s',
  toolsLineFormat:'%s',argumentsFormat:'arguments %s',resultFormat:'result %s',imagesFormat:'images %d',
  toolStatusRunning:'running',toolStatusSuccess:'ok',toolStatusFailed:'failed',toolStatusUnknown:'unknown',
  noticeStopped:'stopped',noticeEmptyResult:'empty',noticeModelRetry:'retry',noticeRuntimeFailed:'failed',noticeInterrupted:'interrupted'};
 const markdown=sessionMarkdown('Sample',messages,labels);
 assert.ok(markdown.includes('## Sender')&&markdown.includes('登录页点提交会崩')&&markdown.includes('validate()'));
 assert.ok(markdown.includes('a1b2c3')&&markdown.includes('查看登录模块最近的提交'));
});

test('command and tool results resolve earlier cards, including late pages and mixed Windows paths',()=>{
 const frames=[
   {seq:1,k:'notice',id:'q',code:'command',text:'/compact'},
   {seq:2,k:'assistant',blocks:[{type:'tool',id:'a',name:'write',args:JSON.stringify({file_path:'C:\\repo\\source\\main.ts'})},
      {type:'tool',id:'b',name:'apply_patch',args:'{}'}]},
   {seq:3,k:'tool_result',callId:'a',meta:{operation:'create'}},
   {seq:4,k:'tool_result',callId:'b',meta:{diffs:[{path:'a'},{path:'a'},{path:'b'}]}},
   {seq:5,k:'notice',id:'q',code:'command_done',kind:'error',text:'busy'},
   {seq:6,k:'trigger',kind:'todo-reminder',text:'internal rule'}
 ];
 const messages=mergeDesktopMessages(mergeDesktopMessages([],frames.slice(2)),frames.slice(0,2));
 assert.equal(messages[0].hidden,true);assert.equal(messages.at(-1)?.heading,'/compact');
 assert.equal(messages[1].tools?.[0].kind,'create');assert.equal(messages[1].tools?.[0].target,'source/main.ts');
 assert.equal(messages[1].tools?.[1].count,2);
 assert.equal(describeTool({name:'web_fetch',summary:{url:'https://www.example.invalid/page'}}).target,'example.invalid');
 assert.equal(describeTool({name:'read',args:'{broken'}).target,'read');
 assert.equal(describeTool({name:'todo_write',summary:{todos:[{status:'completed'},{status:'pending'}]}}).done,1);
 assert.deepEqual(childSessions({children:[{id:'a',mode:'external',label:'Task',title:'other'},{id:'a'},{id:''}]}).map(c=>[c.id,c.mode,c.title]),[['a','external','Task']]);
});

test('notification scope persists, mute outranks sending and global scope, failures remain retryable',async()=>{
 let raw='',allowed=false,failed=false;
 const log:string[]=[],shown:string[]=[];
 const port={read:async()=>raw,write:async(value:string)=>{if(failed)throw Error('private path');raw=value;},
  log:(stage:string)=>log.push(stage),request:async()=>allowed,
  show:async(kind:string,id:string,sound:boolean)=>{shown.push(kind+':'+id+':'+sound);}};
 let state=linkPrefs();
 const open=()=>new DesktopReminders(port,value=>{state=value;});
 const host=open();await host.load();
 assert.equal(await host.save(p=>watchSession(p,'a',true),true),'permission');
 assert.equal(reminds(state,'a'),false);allowed=true;
 await Promise.all([host.sent('a'),host.sent('b')]);
 assert.ok(reminds(state,'a')&&reminds(state,'b'));
 await host.save(p=>watchSession({...p,all:true},'a',false));await host.sent('a');
 assert.ok(!reminds(state,'a')&&reminds(state,'c'));
 const next=open();await next.load();
 await next.notify('approval','a');await next.notify('completed','b');
 assert.deepEqual(shown,['completed:b:false']);
 await next.event({t:'turn',reason:'completed',subagentsRunning:1,sessionId:'b'},'');
 await next.event({t:'turn',reason:'aborted',sessionId:'b'},'');
 await next.event({t:'turn',reason:'completed',sessionId:'b'},'b');
 await next.event({t:'question',sessionId:'b'},'b');
 assert.equal(shown.length,1);
 await next.event({t:'turn',reason:'error',sessionId:'b'},'');
 await next.event({t:'question',sessionId:'b'},'');
 assert.deepEqual(shown.slice(1),['error:b:false','question:b:false']);
 failed=true;assert.equal(await next.save(p=>({...p,sound:true})),'storage');
 assert.equal(state.sound,false);assert.equal(log.at(-1),'desktop.notifications.save');
 failed=false;assert.equal(await next.save(p=>({...p,sound:true})),'saved');
 assert.equal(state.sound,true);assert.ok(!JSON.stringify(log).includes('private path'));
});

import {changeLinkSetting,desktopServer,sessionTotals} from '../../../entry/src/main/ets/core/pang/desktop/desktopLink';

test('connection and notification settings survive reopen and respect scope, dismissal, disabled sync and denied requests',async()=>{
 let data='',request=false;
 const shown:string[]=[];
 const open=()=>new DesktopReminders({read:async()=>data,write:async value=>{data=value;},request:async()=>request,
   show:async(kind,id,sound)=>{shown.push([kind,id,String(sound)].join('/'));},log:()=>{}},()=>{});
 let prefs=open();
 await prefs.load();assert.equal(prefs.current.quiet,true);assert.equal(prefs.current.showStatus,true);
 assert.equal(await prefs.save(p=>changeLinkSetting(p,'sound',true),true),'permission');assert.equal(data,'');
 request=true;await prefs.save(p=>changeLinkSetting(p,'sound',true),true);
 await prefs.save(p=>changeLinkSetting(p,'all',true),true);
 await prefs.save(p=>changeLinkSetting(p,'showStatus',false));await prefs.save(p=>watchSession(p,'muted',false));
 await prefs.save(p=>changeLinkSetting(p,'approval',false));
 prefs=open();await prefs.load();assert.equal(prefs.current.showStatus,false);
 await prefs.notify('completed','muted');await prefs.notify('approval','other');await prefs.notify('completed','other');
 assert.deepEqual(shown,['completed/other/true']);
 await prefs.save(p=>changeLinkSetting(p,'enabled',false));prefs=open();await prefs.load();
 await prefs.notify('completed','other');assert.deepEqual(shown,['completed/other/true']);
});

test('desktop bridge diagnostics preserve old API absence, real runtime, events, tunnel and overlapping archived counts',()=>{
 assert.equal(desktopServer({}).api,undefined);
 const server=desktopServer({version:'0.5.0',runtime:'node',dsh:{version:null,api:['events']},tunnel:{state:'absent'}});
 assert.deepEqual(server,{version:'0.5.0',runtime:'node',dshVersion:'',api:['events'],tunnel:{state:'absent',message:'absent'}});
 const row={id:'a',title:'a',workspaceId:null,updatedAt:1,attention:false,busy:false,pinned:false,unread:false,blank:false,subagent:false,archived:false};
 assert.deepEqual(sessionTotals([row,{...row,archived:true,blank:true},{...row,subagent:true}]),{visible:1,archived:1,blank:1});
});
