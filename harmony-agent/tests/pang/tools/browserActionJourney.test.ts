import test from 'node:test';
import assert from 'node:assert/strict';
import vm from 'node:vm';
import {ConversationRepository} from '../../../entry/src/main/ets/core/conversations';
import {ProfileRepository} from '../../../entry/src/main/ets/core/profiles';
import {FoundationChatRuntime} from '../../../entry/src/main/ets/core/foundation/chatRuntime';
import {chatToolNames,combineChatTools} from '../../../entry/src/main/ets/core/foundation/chatTools';
import {chatToolSteps} from '../../../entry/src/main/ets/core/pang/chat/chatToolSteps';
import {BrowserTools} from '../../../entry/src/main/ets/core/browser';
import {chatBrowser} from '../../../entry/src/main/ets/core/pang/tools/chatBrowser';
import {chatBrowserActions} from '../../../entry/src/main/ets/core/pang/tools/chatBrowserActions';

function memory(){
  let raw='';
  return {read:async()=>raw,write:async(value:string)=>{raw=value;}};
}
test('readable, scroll and batch run only on the selected page and reopen as live then completed cards',async()=>{
  const db=memory();let count=0,step=0,approvals=0;
  const id=()=>String(++count),approve=async()=>{approvals++;return true;};
  const profiles=new ProfileRepository(memory(),{put:async()=>{},get:async()=>'fixture',remove:async()=>{}},id);
  await profiles.load();
  const profile=await profiles.save({id:'',name:'Fixture',baseUrl:'https://model.example/v1',model:'example',models:['example'],
    streaming:false,screenshots:false,allowInsecureHttp:false},'fixture',true);
  const chats=new ConversationRepository(db,id);await chats.load();
  const current=await chats.create(profile.id);
  const url='https://fixture.test/';
  const page={scrollTop:0,scrollHeight:1200,clientHeight:400,scrollTo(options:{top:number}){this.scrollTop=options.top;}};
  const env={URL,getComputedStyle:()=>({}),document:{baseURI:url,scrollingElement:page,querySelector:()=>null,
    body:{nodeType:1,tagName:'MAIN',firstChild:{nodeType:3,nodeValue:'visible test text'}}}};
  const tools=new BrowserTools({ready:()=>true,invalidate(){},navigate:async()=>{},script:async code=>vm.runInNewContext(code,env)});
  const single=chatBrowser(tools,()=>true,approve);
  const extra=chatBrowserActions(tools,single,()=>true,approve,()=>url);
  const combined=combineChatTools([single,extra])!;
  const calls=[
    {name:'browser_readable',args:{}},
    {name:'browser_scroll',args:{direction:'down',amount:400}},
    {name:'browser_batch',args:{actions:[{action:'scroll',direction:'up',amount:400},{action:'get_readable'}]}}
  ];
  const running=new Set<string>();
  const runtime:FoundationChatRuntime=new FoundationChatRuntime(chats,profiles,()=>({
    cancel(){},post:async(_url,_headers,body)=>{
      const request=JSON.parse(body);
      assert.deepEqual(chatToolNames(request.tools).slice(-3),calls.map(c=>c.name));
      const last=request.messages.at(-1);
      if(step>0){
        assert.equal(last.role,'tool');
        const result=JSON.parse(last.content);
        assert.equal(result.ok,true);
        if(step===1)assert.equal(result.data.text,'visible test text');
        if(step===2)assert.equal(result.data.after,400);
        if(step===3){assert.equal(result.data.text,'visible test text');assert.equal(result.data.completed_count,2);}
      }
      const call=calls[step++];
      if(!call)return JSON.stringify({choices:[{message:{role:'assistant',content:'done'},finish_reason:'stop'}]});
      const tool_calls=[{id:'call_'+step,type:'function',function:{name:call.name,arguments:JSON.stringify(call.args)}}];
      return JSON.stringify({choices:[{message:{role:'assistant',content:null,tool_calls},finish_reason:'tool_calls'}]});
    }
  }),id,()=>{
    for(const card of runtime.projection(current))if(card.kind==='tool'&&card.status==='Running')running.add(card.id);
  },undefined,Date.now,undefined,undefined,()=>combined);
  runtime.start(current,'read selected page',profile.id,profile.model,'');
  await runtime.idle();
  const restored=new ConversationRepository(db,id);await restored.load();
  const row=restored.get(current)!,turn=row.turns[0];
  assert.equal(turn.status,'completed',turn.notice);assert.equal(turn.reply,'done');
  assert.equal(running.size,3);assert.equal(approvals,2);assert.equal(page.scrollTop,0);
  const cards=chatToolSteps(row).get(turn.id)||[];
  assert.deepEqual(cards.map(card=>card.toolName),calls.map(c=>c.name));
  assert.ok(cards.every(card=>card.status==='Success'));
  assert.doesNotMatch(await db.read(),/visible test text/);
});
