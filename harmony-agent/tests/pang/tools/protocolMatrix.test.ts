// Exercise the production chat runtime and four SSE adapters with deterministic model streams.
import test from 'node:test';
import assert from 'node:assert/strict';
import {ConversationRepository} from '../../../entry/src/main/ets/core/conversations';
import {ProfileRepository} from '../../../entry/src/main/ets/core/profiles';
import {FoundationChatRuntime} from '../../../entry/src/main/ets/core/foundation/chatRuntime';
import {ChatTools} from '../../../entry/src/main/ets/core/foundation/chatTools';
import {HttpTransport} from '../../../entry/src/main/ets/core/model';
import {ModelProtocol} from '../../../entry/src/main/ets/core/protocols';
import {WEB_TOOLS} from '../../../entry/src/main/ets/core/webTools';
import {event,latch} from '../../eta/support/providerHttpFixture';

const protocols:ModelProtocol[]=['chat_completions','responses','anthropic','gemini'];
const png='iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=';
const sse=(data:object):string=>'data: '+JSON.stringify(data)+'\n\n';
const gemini=(event_type:string,data:object):string=>sse({event_type,...data});
const toolName='web_search';
function wire(protocol:ModelProtocol,round=0,partial=false):string{
  const text=partial?'first chunk':'answer ✓';
  const id='call_'+round,args={query:'city '+round},name=toolName;
  if(protocol==='chat_completions'){
    const delta=round?{tool_calls:[{index:0,id,type:'function',function:{name,arguments:JSON.stringify(args)}}]}:{content:text};
    const begin=sse({choices:[{index:0,delta,finish_reason:null}]});
    return partial?begin:begin+sse({choices:[{index:0,delta:{},finish_reason:round?'tool_calls':'stop'}]})+'data: [DONE]\n\n';
  }
  if(protocol==='responses'){
    const output=round?[{type:'function_call',id:'fc_'+round,call_id:id,name,arguments:JSON.stringify(args)}]:
      [{type:'message',id:'m',content:[{type:'output_text',text}]}];
    const begin=round?event('response.output_item.added',{output_index:0,item:output[0]}):event('response.output_text.delta',{delta:text});
    return partial?begin:begin+event('response.completed',{response:{status:'completed',output}});
  }
  if(protocol==='anthropic'){
    const content_block=round?{type:'tool_use',id,name,input:args}:{type:'text',text};
    const begin=event('content_block_start',{index:0,content_block});
    return partial?begin:begin+event('content_block_stop',{index:0})+
      event('message_delta',{delta:{stop_reason:round?'tool_use':'end_turn'}})+event('message_stop',{});
  }
  const step=round?{type:'function_call',id,name,arguments:args}:{type:'model_output',content:[{type:'text',text}]};
  const begin=gemini('step.start',{index:0,step});
  return partial?begin:begin+gemini('step.stop',{index:0})+
    gemini('interaction.completed',{interaction:{status:round?'requires_action':'completed'}});
}
function memory(){
  let raw='';
  return {read:async()=>raw,write:async(value:string)=>{raw=value;}};
}

type Cell='text'|'image'|'tool'|'multi-tool'|'stop'|'retry';
async function exercise(protocol:ModelProtocol,cell:Cell){
  const storage=memory(),keys=new Map<string,string>(),entered=latch();
  let counter=0,cancel=()=>{};
  const id=()=>String(++counter);
  const profiles=new ProfileRepository(memory(),{
    put:async(k,v)=>{keys.set(k,v);},get:async k=>keys.get(k)||'',remove:async k=>{keys.delete(k);}
  },id);
  await profiles.load();
  const model=protocol==='gemini'?'gemini-3.8-flash':'fixture-model';
  const profile=await profiles.save({id:'',protocol,name:protocol,model,models:[model],baseUrl:'https://model.invalid',
    streaming:true,screenshots:false,allowInsecureHttp:false},'fixture-only',true);
  const chats=new ConversationRepository(storage,id);
  await chats.load();
  const conversation=await chats.create(profile.id);
  const requests:string[]=[],calls:unknown[]=[];
  const rounds=cell==='multi-tool'?3:cell==='tool'?1:0;
  const tools:ChatTools={
    definitions:WEB_TOOLS.filter(t=>(t.function as {name:string}).name===toolName),
    device:{invalidate(){},execute:async(name,args)=>{
      calls.push([name,args]);
      return {ok:true,message:'fixture-result-'+calls.length};
    }}
  };
  const transport=():HttpTransport=>({
    post:async()=>{throw Error('expected SSE');},
    stream:async(_url,_headers,body,push,status)=>{
      requests.push(body);
      const n=requests.length;
      status?.(200);
      if(cell==='retry'&&n===1){push('data: {malformed}\n\n');return;}
      const payload=wire(protocol,n<=rounds?n:0,cell==='stop');
      // Split inside an SSE field. Transport cancellation must keep the partial text.
      push(payload.slice(0,7));push(payload.slice(7));
      if(cell==='stop')await new Promise<void>((_,reject)=>{
        cancel=()=>reject(Error('CANCELLED'));entered.done();
      });
    },
    cancel:()=>cancel()
  });
  const runtime=new FoundationChatRuntime(chats,profiles,transport,id,()=>{},undefined,Date.now,undefined,undefined,()=>rounds?tools:undefined);
  const request='matrix question';
  runtime.start(conversation,request,profile.id,model,'',cell==='image'?{
    keys:['photo.png'],parts:[{type:'image_url',image_url:{url:'data:image/png;base64,'+png}}]
  }:undefined);
  if(cell==='stop'){await entered.wait();runtime.stop(conversation);}
  await runtime.idle();
  let retried='';
  if(cell==='retry'){
    const failed=chats.get(conversation)!.turns[0];
    assert.equal(failed.status,'failed');
    assert.ok(failed.notice);
    assert.equal(requests.length,1);
    retried=failed.id;
    runtime.start(conversation,request,profile.id,model,failed.id);
    await runtime.idle();
  }
  const reopened=new ConversationRepository(storage,id);
  await reopened.load();
  const turns=reopened.get(conversation)!.turns;
  assert.equal(turns.length,1);
  const turn=turns[0];
  assert.equal(turn.status,cell==='stop'?'stopped':'completed',turn.notice);
  assert.equal(turn.request,request);
  assert.equal(turn.reply,cell==='stop'?'first chunk':'answer ✓');
  assert.equal(requests.length,rounds+(cell==='retry'?2:1));
  assert.match(requests[0],/matrix question/);
  if(retried)assert.equal(turn.revisionOf,retried);
  if(cell==='image'){
    assert.ok(requests[0].includes(png));
    const imageType={chat_completions:'image_url',responses:'input_image',anthropic:'image',gemini:'image'}[protocol];
    assert.ok(requests[0].includes('"type":"'+imageType+'"'));
    assert.deepEqual(turn.attachments,['photo.png']);
  }
  assert.equal(calls.length,rounds);
  assert.equal(turn.steps.length,rounds);
  for(let n=1;n<=rounds;n++){
    assert.deepEqual(calls[n-1],[toolName,{query:'city '+n}]);
    assert.equal(turn.steps[n-1].tool,toolName);
    assert.equal(turn.steps[n-1].status,'completed');
    assert.ok(requests[n].includes('call_'+n));
    assert.ok(requests[n].includes('fixture-result-'+n));
  }
}
const cells:Cell[]=['text','image','tool','multi-tool','stop','retry'];
for(const protocol of protocols)for(const cell of cells){
  test(protocol+' / '+cell+' through the chat runtime and reopen',()=>exercise(protocol,cell));
}
