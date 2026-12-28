// Exercise the actual product registry, approvals, progress cards, tool results and durable history.
// Network, system dialogs, workspace and WebView remain in memory.
import test from 'node:test';
import assert from 'node:assert/strict';
import {ConversationRepository} from '../../../entry/src/main/ets/core/conversations';
import {ProfileRepository} from '../../../entry/src/main/ets/core/profiles';
import {FoundationChatRuntime} from '../../../entry/src/main/ets/core/foundation/chatRuntime';
import {chatToolNames,combineChatTools} from '../../../entry/src/main/ets/core/foundation/chatTools';
import {productTools} from '../../../entry/src/main/ets/core/foundation/productTools';
import {chatToolSteps} from '../../../entry/src/main/ets/core/pang/chat/chatToolSteps';
import {PersonalReminders,reminderTools} from '../../../entry/src/main/ets/core/pang/tasks/personalReminders';
import {chatBrowser} from '../../../entry/src/main/ets/core/pang/tools/chatBrowser';
import {BrowserTools,BROWSER_READ_SCRIPT} from '../../../entry/src/main/ets/core/browser';

import {Subagents,childDefaults} from '../../../entry/src/main/ets/core/pang/tools/subagents';
import {prepareAttachments} from '../../../entry/src/main/ets/core/pang/media/chatAttachments';
import {attachmentKey,attachmentAlias} from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';
import {McpServerRepository} from '../../../entry/src/main/ets/core/eta/mcp/mcpRepository';
import {MCP_LATEST,emptyMcpServer} from '../../../entry/src/main/ets/core/eta/mcp/mcpTypes';
import {mcpChatTools} from '../../../entry/src/main/ets/core/eta/mcp/mcpChatTools';

type Args=Record<string,unknown>;
const url='https://fixture.example/article';
const inputs:Record<string,Args>={
  web_search:{query:'sample'},web_fetch:{url},system_status:{},time_now:{},
  file_list:{},file_read:{name:'report.txt'},file_write:{name:'draft.txt',text:'new'},
  file_edit:{name:'report.txt',old_text:'original',new_text:'edited'},
  file_search:{query:'original'},file_delete:{name:'report.txt'},
  calendar_draft:{title:'review',start_time:'2032-11-02T06:30:00Z',end_time:'2032-11-02T06:45:00Z'},
  set_reminder:{title:'review',when:'2032-11-02 08:30'},list_reminders:{},cancel_reminder:{id:5},
  browser_open:{url},browser_read:{},browser_snapshot:{},browser_input:{node_id:0,text:'typed'},browser_click:{node_id:0}
};
const needsConsent=new Set(['mcp_call','file_write','file_edit','file_delete','calendar_draft','set_reminder','list_reminders',
  'cancel_reminder','browser_input','browser_click']);
function memory(){
  let raw='';
  return {read:async()=>raw,write:async(value:string)=>{raw=value;}};
}
async function roundTrip(chain:string[],allow=true,timeout=false,long=false){
  const db=memory(),keys=new Map<string,string>(),files=new Map([['report.txt',long?'original '.repeat(25000):'original']]);
  const approvals:string[]=[],changes:string[]=[],running:string[]=[],outcomes:Args[]=[];
  let count=0,attempt=0;
  const id=()=>String(++count);
  const profiles=new ProfileRepository(memory(),{
    put:async(k,v)=>{keys.set(k,v);},get:async k=>keys.get(k)||'',remove:async k=>{keys.delete(k);}
  },id);
  await profiles.load();
  const profile=await profiles.save({id:'',name:'Fixture',model:'example',models:['example'],baseUrl:'https://fixture.invalid',
    streaming:false,screenshots:false,allowInsecureHttp:false},'fixture-key',true);
  const chats=new ConversationRepository(db,id);
  await chats.load();
  const current=await chats.create(profile.id);
  const approve=async(label:string)=>{approvals.push(label);return allow;};
  const reminder=new PersonalReminders({
    list:async()=>[{id:5,title:'existing',when:Date.UTC(2032,1,1)}],
    create:async()=>{changes.push('created');return 7;},cancel:async()=>{changes.push('cancelled');}
  },()=>Date.UTC(2026,0,1));
  const browser=new BrowserTools({
    navigate:async address=>{changes.push(address);},ready:()=>true,invalidate(){},
    snapshot:async()=>'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=',
    script:async code=>{
      if(code===BROWSER_READ_SCRIPT)return JSON.stringify({url,nodes:[{id:0}]});
      changes.push('action');return 'ACCEPTED';
    }
  });
  const tools=productTools({
    post:async()=>assert.fail('no external POST'),get:async address=>{
      if(timeout)throw Error('request timeout');
      return address===url?'<main>Sample report</main>':
        '<rss><channel><title>Search</title><item><title>sample</title><link>'+url+'</link><description>example</description></item></channel></rss>';
    },cancel(){}
  },{
    status:async()=>'sample',contact:async()=>assert.fail(),location:async()=>assert.fail(),foreground:()=>true,
    calendar:async()=>{changes.push('calendar');return 42;}
  },{
    list:async()=>Array.from(files,([name,text])=>({name,size:text.length,modifiedAt:1})),
    read:async name=>files.get(name)!,write:async(name,text)=>{files.set(name,text);changes.push('saved');},
    remove:async name=>{files.delete(name);changes.push('removed');}
  },approve,[reminderTools(reminder,approve,()=>true,[]),chatBrowser(browser,()=>true,approve)]);
  assert.deepEqual(chatToolNames(tools.definitions).sort(),Object.keys(inputs).sort(),'new product tools need a round-trip case');
  const children=new Subagents(memory());
  await children.save({...childDefaults(),enabled:true,maxSteps:8});
  const withChild=children.connect(current,profile,profiles,()=>({
    cancel(){},post:async()=>JSON.stringify({choices:[{message:{role:'assistant',content:'delegated result'},finish_reason:'stop'}]})
  }),()=>[],tools)!;
  const key=attachmentKey('22222222-2222-4222-8222-222222222222','note.txt');
  const attachment=chain.includes('read_file')?await prepareAttachments({
    select:async()=>[key],thumbnail:()=>'',remove:async()=>{},read:async(owner,selected)=>{
      assert.equal(owner,current);assert.equal(selected,key);return {text:'read result'};
    }
  },current,[key],true,false):undefined;
  const repo=new McpServerRepository(memory(),{put:async()=>{},get:async()=>'',remove:async()=>{}},id);
  await repo.add({...emptyMcpServer('Fixture','https://mcp.invalid/fixture'),enabledToolNames:['annotate'],
    lastProtocolVersion:MCP_LATEST,toolsExpireAt:Number.MAX_SAFE_INTEGER,
    tools:[{name:'annotate',description:'Annotate',title:'Test',inputSchemaJson:'{"type":"object"}',readOnlyHint:false,
      destructiveHint:false,idempotentHint:null,openWorldHint:null}]},'');
  const mcp=await mcpChatTools(repo,()=>({
    cancel(){},release(){},exchange:async(request,onChunk)=>{
      const call=JSON.parse(request.body);
      assert.equal(call.method,'tools/call');
      assert.equal(call.params.name,'annotate');
      changes.push('annotate');
      const headers={'content-type':'application/json'};
      onChunk(JSON.stringify({jsonrpc:'2.0',id:call.id,result:{resultType:'complete',content:[{type:'text',text:'MCP result'}]}}),headers);
      return {status:200,headers};
    }
  }),approve);
  const remote=chatToolNames(mcp.definitions)[0];
  assert.match(remote,/^mcp_/);
  const offered=combineChatTools([withChild,mcp]);
  const runtime=new FoundationChatRuntime(chats,profiles,()=>({
    cancel(){},
    post:async(_url,_headers,body)=>{
      const parsed=JSON.parse(body);
      const last=parsed.messages.filter((m:Args)=>m.role==='tool').at(-1);
      if(last)outcomes.push(JSON.parse(last.content));
      const index=attempt++,name=chain[index];
      if(!name)return JSON.stringify({choices:[{message:{role:'assistant',content:'final'},finish_reason:'stop'}]});
      const args={...inputs[name]};
      if(name==='read_file')args.path='/attachments/'+attachmentAlias(key);
      if(name==='subagent')Object.assign(args,{description:'Read',prompt:'Summarize this fixture',name:'helper',readonly:true});
      if(name==='browser_input'||name==='browser_click')args.observation_id=(outcomes.at(-1)?.data as Args).observation_id;
      const tool_calls=[{id:'call_'+index,type:'function',function:{name:name==='mcp_call'?remote:name,arguments:JSON.stringify(args)}}];
      return JSON.stringify({choices:[{message:{role:'assistant',content:null,tool_calls},finish_reason:'tool_calls'}]});
    }
  }),id,()=>{
    for(const card of runtime.projection(current)){
      if(card.kind==='tool'&&card.status==='Running'&&!running.includes(card.id))running.push(card.id);
    }
  },undefined,Date.now,undefined,undefined,()=>offered);
  runtime.start(current,'run fixture',profile.id,profile.model,'',attachment);
  await runtime.idle();
  const restored=new ConversationRepository(db,id);
  await restored.load();
  const chat=restored.get(current)!,turn=chat.turns[0];
  assert.equal(turn.status,'completed',turn.notice);
  assert.equal(turn.reply,'final');
  assert.equal(attempt,chain.length+1);
  assert.equal(approvals.length,chain.filter(name=>needsConsent.has(name)).length);
  assert.equal(outcomes.length,chain.length);
  assert.deepEqual(outcomes.map(r=>r.ok),chain.map(name=>!(timeout||!allow&&needsConsent.has(name))),JSON.stringify(outcomes).slice(0,180));
  if(!allow){assert.equal(outcomes.at(-1)?.code,chain.at(-1)==='mcp_call'?'USER_DENIED':'DENIED');assert.deepEqual(changes,[]);}
  assert.deepEqual(turn.steps.map(step=>step.tool),chain);
  assert.equal(running.length,chain.length,'live cards');
  const cards=chatToolSteps(chat).get(turn.id)||[];
  assert.deepEqual(cards.map(card=>card.toolName),chain);
  assert.deepEqual(cards.map(card=>card.status),outcomes.map(r=>r.ok?'Success':'Failed'));
  assert.doesNotMatch(JSON.stringify(cards),/fixture-key|data:image|original original|typed/);
  return {changes,files};
}
function calls(name:string){return name==='browser_input'||name==='browser_click'?['browser_read',name]:[name];}
for(const name of [...Object.keys(inputs),'read_file','subagent','mcp_call']){
  test(name+' executes through the product registry and reopens with the step',async()=>{
    const {changes,files}=await roundTrip(calls(name));
    if(needsConsent.has(name)&&name!=='list_reminders')assert.equal(changes.length,1);
    if(name==='file_edit')assert.equal(files.get('report.txt'),'edited');
    if(name==='file_delete')assert.equal(files.has('report.txt'),false);
    if(name==='file_write')assert.equal(files.get('draft.txt'),'new');
  });
  if(needsConsent.has(name))test(name+' denial has no side effects and the failure card survives',async()=>{await roundTrip(calls(name),false);});
}
test('web request timeout reaches the model and the failed step survives',async()=>{await roundTrip(['web_fetch'],true,true);});
test('a long file result stays out of step summaries',async()=>{await roundTrip(['file_read'],true,false,true);});
test('ten consecutive tools execute and reopen in order',async()=>{await roundTrip(Object.keys(inputs).slice(0,10));});
