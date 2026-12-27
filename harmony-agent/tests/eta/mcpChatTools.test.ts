// Ported from app/src/test/kotlin/io/github/mangi/eta/agent/mcp/McpRunContextTest.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { mcpChatTools } from '../../entry/src/main/ets/core/eta/mcp/mcpChatTools';
import { McpServerRepository } from '../../entry/src/main/ets/core/eta/mcp/mcpRepository';
import { MCP_LATEST, MCP_LEGACY, emptyMcpServer } from '../../entry/src/main/ets/core/eta/mcp/mcpTypes';
import { RunControl, UnknownToolOutcomeError } from '../../entry/src/main/ets/core/types';
import { chatToolNames } from '../../entry/src/main/ets/core/foundation/chatTools';
import { FetchMcpTransport, fixture, initialize, modernResult, respond } from './mcpFixture';

function storage(){
  let raw='',id=0;
  const keys=new Map<string,string>();
  return ()=>new McpServerRepository({async read(){return raw;},async write(s){raw=s;}},
    {async put(k,v){keys.set(k,v);},async get(k){return keys.get(k)||'';},async remove(k){keys.delete(k);}},()=>String(++id));
}
const read={name:'read',title:'Read',description:'Query',inputSchemaJson:'{"type":"object","anyOf":[]}',readOnlyHint:true,destructiveHint:null,idempotentHint:null,openWorldHint:null};
const write={...read,name:'write',readOnlyHint:null};
const sample=(url:string)=>({...emptyMcpServer('Test',url),tools:[read,write],enabledToolNames:['read'],lastProtocolVersion:MCP_LATEST,toolsExpireAt:Number.MAX_SAFE_INTEGER});
const transport=()=>new FetchMcpTransport();
const reject=async()=>false;

test('MCP run reopens only enabled tools and returns bounded text, links, structured content and images',async()=>{
  const f=await fixture((r,res)=>respond(res,200,{jsonrpc:'2.0',id:r.body.id,result:{resultType:'complete',content:[
    {type:'resource_link',name:'Docs',uri:'https://example.com/docs'},{type:'audio'},{type:'image',mimeType:'image/png',data:'AA=='},{type:'text',text:'文'.repeat(32000)}
  ],structuredContent:{count:1}}}));
  try{
    const reopen=storage(),repo=reopen();
    await repo.add({...sample(f.url),authorizationType:'bearer'},'fixture-only-token');
    await repo.add({...sample(f.url),enabled:false,lastProtocolVersion:null},'');
    await repo.add({...sample(f.url),enabledToolNames:[],lastProtocolVersion:null},'');
    const chat=await mcpChatTools(reopen(),transport,reject);
    assert.equal(chat.definitions.length,1);
    assert.match(JSON.stringify(chat.definitions),/anyOf/);
    assert.doesNotMatch(JSON.stringify(chat.definitions),/fixture-only-token|write/);
    const result=await chat.device.execute(chatToolNames(chat.definitions)[0],{key:1},new RunControl());
    assert.equal(result.ok,true);
    assert.equal(result.data?.truncated,true);
    assert.equal(result.data?.omitted_items,1);
    assert.deepEqual(result.data?.structured_content,{count:1});
    assert.equal(result.images?.length,1);
    const content=result.data?.content as string[];
    assert.equal(content[0],'Docs: https://example.com/docs');
    assert.ok(Buffer.byteLength(content.join(''))<=65536);
    assert.equal(f.received.length,1);
    assert.equal(f.received[0].headers.authorization,'Bearer fixture-only-token');
  }finally{await f.close();}
});

test('MCP unknown and destructive tools require approval, cancellation and changes during approval prevent calls',async()=>{
  const repo=storage()();
  const server=await repo.add({...sample('https://example.com/mcp'),tools:[write,{...read,destructiveHint:true}],enabledToolNames:['read','write']},'');
  let approvals=0,connections=0;
  const create=()=>{connections++;return transport();};
  const chat=await mcpChatTools(repo,create,async()=>{approvals++;return false;});
  const names=chatToolNames(chat.definitions);
  for(const name of names)assert.equal((await chat.device.execute(name,{},new RunControl())).code,'USER_DENIED');
  assert.equal(approvals,2);
  const stopped=new RunControl();stopped.stop();
  await assert.rejects(chat.device.execute(names[0],{},stopped),/CANCELLED/);
  const changed=await mcpChatTools(repo,create,async()=>{await repo.setEnabled(server.id,false);return true;});
  assert.equal((await changed.device.execute(names[0],{},new RunControl())).code,'MCP_UNAVAILABLE');
  assert.equal(connections,0);
});

test('MCP approved legacy write never replays if its outcome is unknown',async()=>{
  const f=await fixture((r,res)=>{
    if(r.method==='DELETE')respond(res,200,'');
    else if(r.body.method==='initialize')initialize(res,r.body.id);
    else if(r.body.method==='notifications/initialized')respond(res,202,'');
    else respond(res,404,'expired');
  });
  const wire=transport();
  try{
    const repo=storage()();
    await repo.add({...sample(f.url),lastProtocolVersion:MCP_LEGACY,enabledToolNames:['write']},'');
    const chat=await mcpChatTools(repo,()=>wire,async()=>true);
    await assert.rejects(chat.device.execute(chatToolNames(chat.definitions)[0],{},new RunControl()),UnknownToolOutcomeError);
    await wire.releaseDone;
    assert.equal(f.received.filter(r=>r.body.method==='tools/call').length,1);
    assert.equal(f.received.at(-1)?.method,'DELETE');
  }finally{await f.close();}
});

test('MCP stale catalog refresh persists user choices and isolates an offline server',async()=>{
  const f=await fixture((r,res)=>respond(res,200,modernResult(r.body.id,[{name:'read',inputSchema:{type:'object'}},{name:'new'}])));
  const bad=await fixture((_,res)=>respond(res,503,'offline'));
  try{
    const repo=storage()();
    for(const url of [bad.url,f.url])await repo.add({...sample(url),toolsExpireAt:0},'');
    const chat=await mcpChatTools(repo,transport,reject);
    assert.equal(chat.definitions.length,2);
    const saved=(await repo.list())[1];
    assert.deepEqual(saved.tools.map(t=>t.name),['read','new']);
    assert.deepEqual(saved.enabledToolNames,['read']);
    assert.equal(f.received.length,1);
    assert.equal(bad.received.length,1);
  }finally{await f.close();await bad.close();}
});

test('MCP runs use direct tools through 64, then searchable pagination and unambiguous catalog calls',async()=>{
  const f=await fixture((r,res)=>respond(res,200,{jsonrpc:'2.0',id:r.body.id,result:{resultType:'complete',content:[{type:'text',text:'ok'}]}}));
  try{
    const repo=storage()();
    const list=Array.from({length:84},(_,index)=>({...read,name:index===83?'tail_query':'query_'+index}));
    const server=await repo.add({...sample(f.url),tools:list,enabledToolNames:list.slice(0,64).map(t=>t.name)},'');
    assert.equal((await mcpChatTools(repo,transport,reject)).definitions.length,64);
    await repo.update({...server,enabledToolNames:list.map(t=>t.name)});
    await repo.add({...sample(f.url),name:'Second',tools:[list[0]],enabledToolNames:['query_0']},'');
    const chat=await mcpChatTools(repo,transport,reject);
    assert.deepEqual(chatToolNames(chat.definitions),['mcp_search_tools','mcp_call_tool']);
    const control=new RunControl();
    const first=await chat.device.execute('mcp_search_tools',{offset:5,limit:3},control);
    assert.equal(first.data?.next_offset,8);
    const ambiguous=await chat.device.execute('mcp_call_tool',{tool:'query_0'},control);
    assert.equal(ambiguous.code,'AMBIGUOUS_MCP_TOOL');
    const found=await chat.device.execute('mcp_search_tools',{query:'tail query'},control);
    assert.equal(found.data?.matched,1);
    const tail=(found.data?.tools as {tool:string;input_schema:object}[])[0];
    assert.ok(tail.input_schema);
    assert.equal((await chat.device.execute('mcp_call_tool',{tool:tail.tool,arguments:{q:'demo'}},control)).ok,true);
    assert.equal((f.received[0].body.params as {name:string}).name,'tail_query');
    assert.equal(f.received.length,1);
  }finally{await f.close();}
});
