// Ported from agent/mcp/{McpProtocolValidation,McpRunContext}Test.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {McpHttpClient,applyMcpDiscovery} from '../../entry/src/main/ets/core/eta/mcp/mcpHttpClient';
import {emptyMcpServer,MCP_LATEST,mcpFromEntity,mcpToEntity} from '../../entry/src/main/ets/core/eta/mcp/mcpTypes';
import {fixture,respond,FetchMcpTransport} from './mcpFixture';
import {McpServerRepository} from '../../entry/src/main/ets/core/eta/mcp/mcpRepository';
import {mcpChatTools} from '../../entry/src/main/ets/core/eta/mcp/mcpChatTools';
import {RunControl} from '../../entry/src/main/ets/core/types';

const tools=(count:number,start=0,description='')=>Array.from({length:count},(_,i)=>({name:'tool_'+(start+i),description,inputSchema:{type:'object'}}));
async function catalog(page:(index:number)=>Record<string,unknown>){
  const cursors:unknown[]=[];
  const f=await fixture((r,res)=>{
    const slice=page(cursors.length);
    cursors.push((r.body.params as Record<string,unknown>).cursor??null);
    respond(res,200,{jsonrpc:'2.0',id:r.body.id,result:{resultType:'complete',ttlMs:30000,...slice}});
  });
  const server=emptyMcpServer('Test',f.url),client=new McpHttpClient(server,null,new FetchMcpTransport());
  try{
    const data=await client.discoverCatalog();
    const restored=mcpFromEntity(mcpToEntity(applyMcpDiscovery(server,data,100)));
    assert.equal(restored.discoveryTruncation,data.truncation);
    assert.equal(restored.tools.length,data.tools.length);
    return {data,cursors};
  }finally{client.close();await f.close();}
}
test('discoveryExceedsLegacy128ToolAnd8PageLimitsAcrossSingleAndPaginatedResponses',async()=>{
  const single=await catalog(()=>({tools:tools(230)}));
  assert.equal(single.data.tools.length,230);assert.equal(single.data.truncation,undefined);
  const pages=await catalog(i=>({tools:tools(25,i*25),nextCursor:i===9?null:i===0?'':'page-'+(i+1),ttlMs:i===8?15000:30000}));
  assert.equal(pages.data.tools.length,250);assert.equal(pages.data.tools[249].name,'tool_249');
  assert.equal(pages.data.cacheTtlMs,15000);assert.equal(pages.data.truncation,undefined);
  assert.deepEqual(pages.cursors,[null,'','page-2','page-3','page-4','page-5','page-6','page-7','page-8','page-9']);
});
test('discoveryReportsExplicitTruncationForDuplicateCursorPageLimitAndToolLimit',async()=>{
  const loop=await catalog(i=>({tools:tools(2,i*2),nextCursor:'repeat'}));
  assert.equal(loop.data.tools.length,4);assert.equal(loop.data.truncation,'CURSOR_LOOP');assert.deepEqual(loop.cursors,[null,'repeat']);
  const pages=await catalog(i=>({tools:tools(1,i),nextCursor:'page-'+i}));
  assert.equal(pages.data.tools.length,64);assert.equal(pages.data.truncation,'PAGE_LIMIT');assert.equal(pages.cursors.length,64);
  const large=await catalog(()=>({tools:tools(2058)}));
  assert.equal(large.data.tools.length,2048);assert.equal(large.data.truncation,'TOOL_LIMIT');
  const exact=await catalog(()=>({tools:tools(2048)}));
  assert.equal(exact.data.tools.length,2048);assert.equal(exact.data.truncation,undefined);
});
test('product discovery treats cursors as opaque and reports the Android catalog budget independently',async()=>{
  const repeat=await catalog(i=>({tools:tools(20,i*20),nextCursor:'more',ttlMs:1000/(i+1)}));
  assert.equal(repeat.data.tools.length,40);assert.equal(repeat.data.cacheTtlMs,500);assert.equal(repeat.data.truncation,'CURSOR_LOOP');
  const large=await catalog(i=>({tools:tools(250,250*i,'x'.repeat(2000)),nextCursor:' '+i+' '}));
  assert.deepEqual(large.cursors,[null,' 0 ',' 1 ',' 2 ']);assert.equal(large.data.truncation,'SIZE_LIMIT');
  const cost=large.data.tools.reduce((n,t)=>n+t.name.length+t.title.length+t.description.length+t.inputSchemaJson.length+128,0);
  assert.ok(cost<=2000000);assert.ok(cost+2153>2000000);
});
test('snapshotFlagsTruncationAtSafetyUpperBound',async()=>{
  let raw='',id=0;
  const repo=new McpServerRepository({async read(){return raw;},async write(s){raw=s;}},
    {async put(){},async get(){return '';},async remove(){}},()=>String(++id));
  for(const [index,count] of [2048,2048,1].entries()){
    const items=tools(count,index*2048).map(t=>({...t,inputSchemaJson:'{}',title:'',readOnlyHint:true,
      destructiveHint:null,idempotentHint:null,openWorldHint:null}));
    await repo.add({...emptyMcpServer('Server '+index,'https://example.test/mcp/'+index),
      tools:items,enabledToolNames:items.map(t=>t.name),lastProtocolVersion:MCP_LATEST,toolsExpireAt:Number.MAX_SAFE_INTEGER},'');
    if(!index)continue;
    const chat=await mcpChatTools(repo,()=>assert.fail(),async()=>false);
    assert.equal(chat.definitions.length,2);
    const result=await chat.device.execute('mcp_search_tools',{offset:4095},new RunControl());
    assert.equal(result.data?.matched,4096);assert.equal(result.data?.snapshot_truncated,index===2?true:undefined);
    assert.equal((result.data?.tools as unknown[]).length,1);
  }
});
