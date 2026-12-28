// After 64 active tools Android exposes its search and call functions instead
// of per-tool aliases. Run that path from chat using synthetic in-memory ports.
import assert from 'node:assert/strict';
import test from 'node:test';
import {chatStepName} from '../../../entry/src/main/ets/core/toolSummary';
import {ConversationRepository} from '../../../entry/src/main/ets/core/conversations';
import {ProfileRepository} from '../../../entry/src/main/ets/core/profiles';
import {FoundationChatRuntime} from '../../../entry/src/main/ets/core/foundation/chatRuntime';
import {chatToolNames} from '../../../entry/src/main/ets/core/foundation/chatTools';
import {chatToolSteps} from '../../../entry/src/main/ets/core/pang/chat/chatToolSteps';
import {McpServerRepository} from '../../../entry/src/main/ets/core/eta/mcp/mcpRepository';
import {MCP_LATEST,emptyMcpServer} from '../../../entry/src/main/ets/core/eta/mcp/mcpTypes';
import {mcpChatTools} from '../../../entry/src/main/ets/core/eta/mcp/mcpChatTools';
import {CALL,SEARCH} from '../../../entry/src/main/ets/core/eta/mcp/mcpChatCatalog';

function memory(){
  let data='';
  return {read:async()=>data,write:async(value:string)=>{data=value;}};
}
function reply(name:string,args:object){
  const tool_calls=[{id:'id_'+name,type:'function',function:{name,arguments:JSON.stringify(args)}}];
  return JSON.stringify({choices:[{message:{role:'assistant',content:null,tool_calls},finish_reason:'tool_calls'}]});
}
for(const allow of [false,true]){
  test('MCP chat searches 84 entries, uses the last result and restores both cards after '+(allow?'approval':'denial'),async()=>{
    let sequence=0,approvals=0,calls=0,requests=0;
    const id=()=>String(++sequence);
    const db=memory();
    const profiles=new ProfileRepository(memory(),{put:async()=>{},get:async()=> 'fixture',remove:async()=>{}},id);
    await profiles.load();
    const profile=await profiles.save({id:'',name:'Fixture',model:'example',models:['example'],baseUrl:'https://example.invalid',
      streaming:false,screenshots:false,allowInsecureHttp:false},'fixture',true);
    const chats=new ConversationRepository(db,id);
    await chats.load();
    const current=await chats.create(profile.id);
    const repo=new McpServerRepository(memory(),{put:async()=>{},get:async()=>'',remove:async()=>{}},id);
    const tools=Array.from({length:84},(_,i)=>({name:i===83?'tail_annotation':'sample_'+i,title:'',description:'',
      readOnlyHint:false,destructiveHint:false,idempotentHint:null,openWorldHint:false,
      inputSchemaJson:JSON.stringify({type:'object',properties:{note:{type:'string'}}})}));
    await repo.add({...emptyMcpServer('Demo','https://mcp.invalid/fixture'),tools,enabledToolNames:tools.map(t=>t.name),
      lastProtocolVersion:MCP_LATEST,toolsExpireAt:Number.MAX_SAFE_INTEGER},'');
    const seen=new Set<string>(),note='synthetic annotation';
    const mcp=await mcpChatTools(repo,()=>({
      cancel(){},release(){},exchange:async(request,onChunk)=>{
        calls++;
        assert.equal(approvals,1);
        const call=JSON.parse(request.body);
        assert.equal(call.method,'tools/call');
        assert.equal(call.params.name,'tail_annotation');
        assert.deepEqual(call.params.arguments,{note});
        const headers={'content-type':'application/json'};
        onChunk(JSON.stringify({jsonrpc:'2.0',id:call.id,result:{
          resultType:'complete',content:[{type:'text',text:'annotation stored'}]
        }}),headers);
        return {status:200,headers};
      }
    }),async(label,args)=>{
      approvals++;
      assert.equal(label,'MCP · Demo · tail_annotation');
      assert.deepEqual(args,{note});
      assert.equal(calls,0);
      assert.equal(seen.size,2);
      return allow;
    });
    assert.deepEqual(chatToolNames(mcp.definitions),[SEARCH,CALL]);
    const runtime=new FoundationChatRuntime(chats,profiles,()=>({
      cancel(){},post:async(_address,_headers,body)=>{
        const payload=JSON.parse(body);
        requests++;
        if(requests===1)return reply(SEARCH,{query:'tail annotation'});
        const output=JSON.parse(payload.messages.filter((m:{role:string})=>m.role==='tool').at(-1).content);
        if(requests===2){
          assert.equal(approvals,0);assert.equal(calls,0);
          assert.equal(output.ok,true);
          assert.equal(output.data.matched,1);
          const [tail]=output.data.tools;
          assert.match(tail.tool,/^mcp_.*_tail_annotation_83$/);
          assert.equal(tail.input_schema.properties.note.type,'string');
          return reply(CALL,{tool:tail.tool,arguments:{note}});
        }
        assert.equal(requests,3);assert.equal(output.ok,allow);
        assert.equal(calls,allow?1:0);
        if(allow)assert.deepEqual(output.data.content,['annotation stored']);
        else assert.equal(output.code,'USER_DENIED');
        return JSON.stringify({choices:[{message:{role:'assistant',content:allow?'Stored':'Cancelled'},finish_reason:'stop'}]});
      }
    }),id,()=>{
      for(const card of runtime.projection(current))if(card.kind==='tool'&&card.status==='Running')seen.add(card.id);
    },undefined,Date.now,undefined,undefined,()=>mcp);
    runtime.start(current,'Catalogue fixture',profile.id,profile.model,'');
    await runtime.idle();
    mcp.close();
    const reopened=new ConversationRepository(db,id);
    await reopened.load();
    const chat=reopened.get(current)!,turn=chat.turns[0];
    assert.equal(turn.status,'completed',turn.notice);
    assert.equal(turn.reply,allow?'Stored':'Cancelled');
    assert.deepEqual([requests,approvals,calls,seen.size],[3,1,allow?1:0,2]);
    const cards=chatToolSteps(chat).get(turn.id)!;
    assert.deepEqual(cards.map(card=>card.toolName),[SEARCH,CALL]);
    assert.deepEqual(cards.map(card=>card.status),['Success',allow?'Success':'Failed']);
  });
}

test('only stable catalog names can appear verbatim in MCP progress history',()=>{
  assert.equal(chatStepName(SEARCH),SEARCH);
  assert.equal(chatStepName(CALL),CALL);
  for(const name of ['mcp_demo_tail_annotation_83','mcp_call_tool_1','mcp_search_tools_2']){
    assert.equal(chatStepName(name),'mcp_call');
  }
});
