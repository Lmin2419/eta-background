// Ported from agent/mcp/McpRunContextTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {mcpChatTools} from '../../entry/src/main/ets/core/eta/mcp/mcpChatTools';
import {McpServerRepository} from '../../entry/src/main/ets/core/eta/mcp/mcpRepository';
import {MCP_LATEST,emptyMcpServer} from '../../entry/src/main/ets/core/eta/mcp/mcpTypes';
import {chatToolNames} from '../../entry/src/main/ets/core/foundation/chatTools';
import {RunControl} from '../../entry/src/main/ets/core/types';
import {fixture,respond,FetchMcpTransport} from './mcpFixture';

function repository(){
  let raw='',id=0;
  const keys=new Map<string,string>();
  return new McpServerRepository({async read(){return raw;},async write(data){raw=data;}},
    {async put(k,v){keys.set(k,v);},async get(k){return keys.get(k)||'';},async remove(k){keys.delete(k);}},()=>String(++id));
}
const tool=(name:string,description='',schema={})=>({name,title:'',description,inputSchemaJson:JSON.stringify({type:'object',...schema}),
  readOnlyHint:true,destructiveHint:false,idempotentHint:true,openWorldHint:false});
function synthetic(name:string,count:number,make=(i:number)=>tool(name+'_'+i),url='https://example.test/mcp'){
  const tools=Array.from({length:count},(_,i)=>make(i));
  return {...emptyMcpServer(name,url),tools,enabledToolNames:tools.map(t=>t.name),lastProtocolVersion:MCP_LATEST,toolsExpireAt:Number.MAX_SAFE_INTEGER};
}
const search='mcp_search_tools',call='mcp_call_tool';
const noRequest=()=>assert.fail('No outbound calls expected');
const refuse=async()=>false;

test('snapshotUsesFrozenTokenAndReportsTruncatedOrUnsupportedContent',async()=>{
  const f=await fixture((r,res)=>respond(res,200,{jsonrpc:'2.0',id:r.body.id,result:{resultType:'complete',content:[
    {type:'resource_link',name:'Docs',uri:'https://example.test/docs'},{type:'audio',mimeType:'audio/wav',data:'AA=='},
    {type:'text',text:'x'.repeat(70000)}]}}));
  try{
    const repo=repository();
    const server=await repo.add({...synthetic('Test',1,()=>tool('search'),f.url),authorizationType:'bearer'},'synthetic-local-value');
    const chat=await mcpChatTools(repo,()=>new FetchMcpTransport(),refuse);
    const [name]=chatToolNames(chat.definitions);
    const result=await chat.device.execute(name,{},new RunControl());
    assert.equal(f.received[0].headers.authorization,'Bearer synthetic-local-value');
    assert.equal(result.ok,true);assert.equal(result.data?.truncated,true);assert.equal(result.data?.omitted_items,1);
    assert.match((result.data?.content as string[])[0],/https:\/\/example.test\/docs/);
    assert.doesNotMatch(JSON.stringify([result,chat.definitions]),/synthetic-local-value/);
    // A changed owner configuration must be re-approved on the next run.
    await repo.setEnabled(server.id,false);
    assert.equal((await chat.device.execute(name,{},new RunControl())).code,'MCP_UNAVAILABLE');
    assert.equal(f.received.length,1);
  }finally{await f.close();}
});

test('closedExecutorDoesNotStartFirstRemoteCall',async()=>{
  const repo=repository();
  await repo.add(synthetic('Test',1),'');
  let requests=0;
  const chat=await mcpChatTools(repo,()=>{requests++;return new FetchMcpTransport();},refuse);
  chat.close();
  const result=await chat.device.execute(chatToolNames(chat.definitions)[0],{},new RunControl());
  assert.equal(result.code,'MCP_EXECUTOR_CLOSED');assert.equal(requests,0);
});
test('late approval cannot start a tool after its run was invalidated',async()=>{
  const repo=repository();
  await repo.add(synthetic('Test',1,()=>({...tool('write'),readOnlyHint:false})),'');
  let approvals=0,requests=0;
  const chat=await mcpChatTools(repo,()=>{requests++;return new FetchMcpTransport();},async()=>{
    approvals++;
    chat.device.invalidate();
    return true;
  });
  const result=await chat.device.execute(chatToolNames(chat.definitions)[0],{},new RunControl());
  assert.equal(result.code,'MCP_EXECUTOR_CLOSED');assert.equal(requests,0);assert.equal(approvals,1);
});
test('upToDirectLimitProjectsAllToolsDirectlyWithoutCatalogMetaTools',async()=>{
  const repo=repository();
  await repo.add(synthetic('Alpha',64),'');
  const chat=await mcpChatTools(repo,noRequest,refuse);
  const names=chatToolNames(chat.definitions);
  assert.equal(names.length,64);assert.equal(new Set(names).size,64);
  assert.ok(!names.includes(call)&&!names.includes(search));
});

test('exceedingDirectLimitSwitchesToCatalogModeAndKeepsTailToolsReachable',async()=>{
  const f=await fixture((r,res)=>respond(res,200,{jsonrpc:'2.0',id:r.body.id,result:{resultType:'complete',content:[{type:'text',text:'extracted ok'}]}}));
  try{
    const repo=repository(),control=new RunControl();
    for(const [name,n] of [['RemoteA',5],['RemoteB',9],['RemoteC',3]] as const)await repo.add(synthetic(name,n),'');
    await repo.add(synthetic('LocalMT',67,i=>i===65?tool('mt_zip_extract','Extract files from a zip archive'):
      i===66?tool('mt_file_transfer_cancel'):tool('mt_tool_'+i),f.url),'');
    const chat=await mcpChatTools(repo,()=>new FetchMcpTransport(),refuse);
    chat.device.invalidate(); // normal start of a run
    assert.deepEqual(chatToolNames(chat.definitions),[search,call]);
    const description=(chat.definitions[0].function as {description:string}).description;
    assert.ok(description.includes('84'));assert.ok(description.includes('LocalMT（67 个）'));
    const data=(await chat.device.execute(search,{server:'LocalMT',query:'zip extract'},control)).data!;
    assert.equal(data.total_enabled,84);assert.equal(data.matched,1);
    const [entry]=data.tools as Record<string,unknown>[];
    assert.equal(entry.name,'mt_zip_extract');assert.deepEqual(entry.input_schema,{type:'object'});
    const args={path:'/tmp/demo.zip'};
    const invoke=await chat.device.execute(call,{tool:entry.tool,arguments:args},control);
    assert.equal(invoke.ok,true);assert.deepEqual(invoke.data?.content,['extracted ok']);
    assert.equal((await chat.device.execute(call,{tool:'mt_file_transfer_cancel'},control)).ok,true);
    const [first,last]=f.received.map(item=>item.body.params as Record<string,unknown>);
    assert.equal(first.name,'mt_zip_extract');assert.deepEqual(first.arguments,args);
    assert.equal(last.name,'mt_file_transfer_cancel');
  }finally{await f.close();}
});

test('catalogSearchPaginatesRespectsByteBudgetAndDisambiguatesDuplicateNames',async()=>{
  const repo=repository(),control=new RunControl();
  await repo.add(synthetic('ServerA',35,i=>tool(i?'alpha_'+i:'shared_ping','',i>0&&i<=4?{description:'x'.repeat(20000)}:{})),'');
  await repo.add(synthetic('ServerB',35,i=>tool(i?'beta_'+i:'shared_ping')),'');
  const chat=await mcpChatTools(repo,noRequest,refuse);
  const lookup=async(args:Record<string,unknown>)=>(await chat.device.execute(search,args,control)).data!;
  const big=await lookup({server:'ServerA',offset:1,limit:10});
  assert.equal(big.truncated,true);assert.equal(big.has_more,true);assert.equal(big.returned,2);assert.equal(big.next_offset,3);
  const compact=await lookup({limit:20,include_schema:false});
  assert.equal(compact.returned,20);
  assert.ok((compact.tools as object[]).every(t=>!('input_schema' in t)));
  const shared=await lookup({query:'shared-ping',include_schema:false});
  assert.equal(shared.matched,2);assert.equal((shared.tools as {name:string}[])[0].name,'shared_ping');
  const ambiguous=await chat.device.execute(call,{tool:'shared_ping'},control);
  assert.equal(ambiguous.code,'AMBIGUOUS_MCP_TOOL');assert.equal((ambiguous.data?.candidates as object[]).length,2);
  const only=await lookup({server:'ServerB',query:'shared_ping'});
  assert.equal(only.matched,1);assert.equal((only.tools as {server:string}[])[0].server,'ServerB');
  assert.equal((await chat.device.execute(call,{tool:'alpha_1',arguments:'not-object'},control)).code,'INVALID_ARGUMENT');
});

test('include_schema moves an oversized schema to the next page before marking it omitted',async()=>{
  const repo=repository();
  await repo.add(synthetic('Example',65,i=>tool('t'+i,'',i===1?{description:'界'.repeat(17000)}:{})),'');
  const chat=await mcpChatTools(repo,noRequest,refuse);
  const first=await chat.device.execute(search,{limit:2},new RunControl());
  assert.equal(first.data?.next_offset,1);assert.equal(first.data?.truncated,true);
  const second=await chat.device.execute(search,{offset:1,limit:1},new RunControl());
  const row=(second.data?.tools as {schema_omitted?:boolean;input_schema?:object}[])[0];
  assert.equal(row.schema_omitted,true);assert.equal(row.input_schema,undefined);
});
