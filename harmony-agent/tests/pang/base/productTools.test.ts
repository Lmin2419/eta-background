import test from 'node:test';
import assert from 'node:assert/strict';
import { productTools } from '../../../entry/src/main/ets/core/foundation/productTools';
import { chatToolNames } from '../../../entry/src/main/ets/core/foundation/chatTools';
import { RunControl } from '../../../entry/src/main/ets/core/types';
import { ModelProtocol } from '../../../entry/src/main/ets/core/protocols';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';

function fixture(confirm:()=>Promise<boolean>){
  const files = new Map<string,string>();
  let events=0;
  const tools=productTools({post:async()=>'',get:async()=>'<p>example-page</p>',cancel(){}},
    {foreground:()=>true,calendar:async()=>++events,status:async()=>'battery',contact:async()=>'',location:async()=>''},
    {read:async n=>files.get(n)!,write:async(n,s)=>{files.set(n,s);},list:async()=>[],remove:async n=>{files.delete(n);}},confirm);
  return {files,tools,events:()=>events};
}
test('read-only tools, approval per mutation, rejection and stop while confirming',async()=>{
  let ok=false,count=0;
  const control=new RunControl();
  const f=fixture(async()=>{if(++count===7)control.stop();return ok;});
  const execute=(name:string,args:Record<string,unknown>)=>f.tools.device.execute(name,args,control);
  const file={name:'report.txt',text:'hello'},event={title:'meeting',start_time:'2026-03-01T12:00Z',end_time:'2026-03-01T13:00Z'};
  assert.equal(chatToolNames(f.tools.definitions).some(n=>/contact|location|memory|tap/.test(n)),false);
  assert.ok((await execute('system_status',{})).ok);assert.equal(count,0);
  assert.equal((await execute('file_write',file)).ok,false);assert.equal(f.files.size,0);
  assert.equal((await execute('calendar_draft',event)).ok,false);assert.equal(f.events(),0);
  ok=true;
  await execute('file_write',file);await execute('file_edit',{name:file.name,old_text:'hello',new_text:'hi'});
  assert.equal(f.files.get(file.name),'hi');
  await execute('calendar_draft',event);assert.equal(f.events(),1);
  await execute('file_delete',file);assert.equal(f.files.size,0);
  await assert.rejects(execute('file_write',file),/CANCELLED/);assert.equal(f.files.size,0);
});
const memory=()=>{let raw='';return {read:async()=>raw,write:async(value:string)=>{raw=value;}};};
const evt=(type:string,fields:object={})=>'event: '+type+'\ndata: '+JSON.stringify({type,event_type:type,...fields})+'\n\n';
function replies(protocol:ModelProtocol){
  const args={url:'https://example.test/'},name='web_fetch',id='call_a',text='answer';
  const call={type:'function_call',id,name,arguments:args};
  if(protocol==='gemini'){
    const step=(step:object,status:string)=>evt('step.start',{index:0,step})+evt('step.stop',{index:0})+evt('interaction.completed',{interaction:{status}});
    return [step(call,'requires_action'),step({type:'model_output',content:[{type:'text',text}]},'completed')];
  }
  if(protocol==='anthropic'){
    const block=(content_block:object,stop_reason:string)=>evt('content_block_start',{index:0,content_block})+evt('content_block_stop',{index:0})+evt('message_delta',{delta:{stop_reason}})+evt('message_stop');
    return [block({type:'tool_use',id,name,input:args},'tool_use'),block({type:'text',text},'end_turn')];
  }
  if(protocol==='responses'){
    const done=evt('response.completed',{response:{status:'completed'}});
    return [evt('response.output_item.added',{output_index:0,item:{...call,call_id:id,arguments:JSON.stringify(args)}})+done,evt('response.output_text.delta',{delta:text})+done];
  }
  return [JSON.stringify({choices:[{message:{role:'assistant',content:null,tool_calls:[{id,type:'function',function:{name,arguments:JSON.stringify(args)}}]},finish_reason:'tool_calls'}]}),
    JSON.stringify({choices:[{message:{role:'assistant',content:text},finish_reason:'stop'}]})];
}
async function run(protocol:ModelProtocol,toolCall?:boolean){
  const bodies:string[]=[],responses=replies(protocol),store=memory();
  if(toolCall===false)responses.shift();
  let next=0,discovered=0;
  const uuid=()=> 'uuid'+ ++next;
  const profiles=new ProfileRepository(memory(),{put:async()=>{},get:async()=>'example-key',remove:async()=>{}},uuid);
  await profiles.load();
  const p=await profiles.save({id:'',protocol,name:'Example',baseUrl:'https://model.example/v1',model:'example',models:['example'],metadata:[{id:'example',name:'example',source:'custom',toolCall}],streaming:false,screenshots:false,allowInsecureHttp:false},'example-key',true);
  const chats=new ConversationRepository(store,uuid),drafts=new DraftRepository(memory());
  const controller=new FoundationController({chats,drafts,profiles,uuid,load:async()=>{await chats.load();await drafts.load();},
    chatTools:async()=>{discovered++;return fixture(async()=>false).tools;},
    transport:()=>({get:async()=>'{}',post:async(_url,_headers,body)=>{bodies.push(body);return responses.shift()!;},
      async stream(_url,_headers,body,receive,status){bodies.push(body);status?.(200);receive(responses.shift()!);},cancel(){}})});
  await controller.initialize();
  const id=controller.snapshot().chat.id;
  controller.runtime.start(id,'阅读网页',p.id,'example');await controller.runtime.idle();
  const restored=new ConversationRepository(store,uuid);await restored.load();
  const turn=restored.get(id)!.turns[0];
  assert.equal(turn.status,'completed',turn.notice);assert.equal(turn.reply,'answer');
  if(toolCall===false){assert.equal(discovered,0);assert.ok(!JSON.parse(bodies[0]).tools?.length);return;}
  assert.match(bodies[0],/web_fetch/);assert.match(bodies[1],/example-page/);
  assert.deepEqual(turn.steps.map(step=>[step.tool,step.status]),[['web_fetch','completed']]);
}
for(const p of ['chat_completions','responses','anthropic','gemini'] as const)test(p+' runs a tool and reloads the result',()=>run(p));
test('explicit toolCall false suppresses discovery and tool definitions',()=>run('chat_completions',false));

for(const newPage of [false,true])for(const protocol of ['chat_completions','responses','anthropic','gemini'] as const){
  test((newPage?'B3 line page ':'B1/B2 create ' )+protocol+' in provider editor, select, send, use tool and reopen',async()=>{
    let n=0;
    const uuid=()=> 'provider'+ ++n,store=memory(),providerStore=memory(),draftStore=memory();
    const keys=new Map<string,string>();
    const secrets={put:async(id:string,key:string)=>{keys.set(id,key);},get:async(id:string)=>keys.get(id)||'',
      remove:async(id:string)=>{keys.delete(id);}};
    const bodies:string[]=[],urls:string[]=[],responses=replies(protocol);
    const receive=(url:string,body:string)=>{urls.push(url);bodies.push(body);return responses.shift()!;};
    async function open(){
      const profiles=new ProfileRepository(providerStore,secrets,uuid);
      const chats=new ConversationRepository(store,uuid),drafts=new DraftRepository(draftStore);
      const controller=new FoundationController({chats,drafts,profiles,uuid,
        load:async()=>{await profiles.load();await chats.load();await drafts.load();},
        chatTools:()=>fixture(async()=>false).tools,
        transport:()=>({cancel(){},post:async(url,_headers,body)=>receive(url,body),
          async stream(url,_headers,body,chunk,status){status?.(200);chunk(receive(url,body));}})});
      await controller.initialize();return controller;
    }
    const c=await open();
    c.navigate('providers');
    if(newPage){
      assert.equal(c.openLinePage('ModelProviderNew','invalid'),false);
      assert.equal(c.openLinePage('ModelProviderNew',protocol),true);
      assert.equal(c.snapshot().linePages.at(-1)?.name,'ModelProviderNew');
    }else{
      await c.openProvider('',protocol);assert.equal(c.snapshot().screen,'provider');
    }
    c.editor.text('name','Provider '+protocol);c.editor.text('baseUrl','https://model.example/v1');
    c.editor.text('apiKey','example-key');c.editor.flag('rememberKey',true);
    c.editor.flag('streaming',false);c.editor.addModel('example');
    await c.saveProvider();
    const draft=c.editor.snapshot().draft;
    assert.ok(draft.id,c.editor.snapshot().error);assert.equal(draft.protocol,protocol);
    c.back();c.back();assert.equal(c.snapshot().screen,'chat');
    await c.useModel({key:draft.id,profileId:draft.id,provider:draft.name,model:'example'});
    await c.flush();
    const reopened=await open();
    reopened.draft('阅读网页');await reopened.send();await reopened.runtime.idle();await reopened.flush();
    const state=(await open()).snapshot().chat;
    assert.equal(state.rows[0].resultStatus,'completed',state.rows[0].notice);
    assert.equal(state.rows[0].reply,'answer');
    assert.equal(bodies.length,2);assert.match(bodies[0],/web_fetch/);assert.match(bodies[1],/example-page/);
    assert.ok(urls.every(url=>url.startsWith('https://model.example/')));
  });
}

test('provider and catalog sizes survive saving beyond the old JSON limits',async()=>{
  let n=0;
  const data=memory(),secrets={put:async()=>{},get:async()=>'',remove:async()=>{}};
  const repository=()=>new ProfileRepository(data,secrets,()=> 'p'+ ++n);
  const profiles=repository();await profiles.load();
  const models=Array.from({length:5001},(_,i)=>'model'+i);
  for(let i=0;i<51;i++)await profiles.save({id:'',name:'custom-'+i,baseUrl:'https://model.example/v1',
    model:models[0],models:i===50?models:[models[0]],streaming:false,screenshots:false,allowInsecureHttp:false},'',false);
  const again=repository();await again.load();
  assert.equal(again.document.profiles.filter(p=>p.name.startsWith('custom-')).length,51);
  assert.deepEqual(again.document.profiles.find(p=>p.name==='custom-50')?.models,models);
});
