// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/mcp/McpCatalogTools.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { JsonObject, integer, object, string } from '../protocol/providerTypes';
import { utf8Size } from '../searchSuggestionsBudget';
import { McpServer, McpTool } from './mcpTypes';

export interface RunTool { alias:string; server:McpServer; tool:McpTool; }
export const SEARCH='mcp_search_tools', CALL='mcp_call_tool', DIRECT_LIMIT=64;

export function bounded(value:string,bytes:number):string {
  let count=0, end=0;
  for(const char of value){
    count+=utf8Size(char);
    if(count>bytes)break;
    end+=char.length;
  }
  return value.slice(0,end);
}

function schema(tool:McpTool):JsonObject {
  try{return object(JSON.parse(tool.inputSchemaJson))||{type:'object'};}
  catch(_){return {type:'object'};}
}

function summaries(tools:RunTool[]):{name:string;tools:number}[]{
  const counts=new Map<string,number>();
  for(const t of tools)counts.set(t.server.name,(counts.get(t.server.name)||0)+1);
  return Array.from(counts,([name,count])=>({name,tools:count}));
}

export function definitions(tools:RunTool[]):JsonObject[]{
  if(tools.length<=DIRECT_LIMIT)return tools.map(t=>({
    type:'function',function:{name:t.alias,description:'MCP 服务器「'+t.server.name+'」提供的工具。 '+t.tool.description.trim(),parameters:schema(t.tool)}
  }));
  const servers=summaries(tools).slice(0,8).map(s=>s.name.replace(/[\r\n]+/g,' ').slice(0,40)+'（'+s.tools+' 个）').join('、');
  return [
    {type:'function',function:{name:SEARCH,description:'检索本次会话已启用的 MCP 工具目录并获取参数 Schema。当前共启用 '+tools.length+' 个 MCP 工具（已按目录模式加载，包含：'+servers+'）。调用前先按关键词或服务器名搜索，再将返回的 tool 名传入 '+CALL+' 执行。',
      parameters:{type:'object',properties:{
        query:{type:'string',description:'可选关键词（空格分词），按服务器名、工具名或说明过滤；省略则按顺序列出。'},
        server:{type:'string',description:'可选服务器名称，仅搜索指定 MCP 服务器的工具。'},
        limit:{type:'integer',minimum:1,maximum:25,description:'单次最多返回数量（1–25，默认 10）。'},
        offset:{type:'integer',minimum:0,description:'分页起始偏移，默认 0。'},
        include_schema:{type:'boolean',description:'是否返回参数 input_schema，默认 true；仅浏览名称列表时可设 false。'}
      }}}},
    {type:'function',function:{name:CALL,description:'调用已启用的 MCP 工具。优先传入 '+SEARCH+' 返回的 tool 标识，arguments 按其 input_schema 填写。',
      parameters:{type:'object',required:['tool'],properties:{
        tool:{type:'string',description:SEARCH+' 返回的 tool 标识，或唯一的原始工具名。'},
        server:{type:'string',description:'可选服务器名称，仅在传入原始工具名且跨服务器重名时用于消歧。'},
        arguments:{type:'object',description:'传给目标 MCP 工具的 JSON 参数对象；无参数时省略或传 {}。',additionalProperties:true}
      }}}}
  ];
}

export function search(tools:RunTool[],args:JsonObject):JsonObject {
  const server=string(args.server).trim().toLowerCase(),query=string(args.query).trim().toLowerCase();
  const terms=query.split(/[\s/_.:-]+/).filter(Boolean);
  let matches=tools;
  if(server){
    matches=tools.filter(t=>t.server.name.toLowerCase()===server);
    if(!matches.length)matches=tools.filter(t=>t.server.name.toLowerCase().includes(server));
  }
  if(terms.length){
    const rank=(t:RunTool):number=>{
      const name=t.tool.name.toLowerCase();
      return name===query||t.alias.toLowerCase()===query?0:terms.every(term=>name.includes(term))?1:2;
    };
    matches=matches.filter(t=>{
      const text=[t.server.name,t.alias,t.tool.name,t.tool.title,t.tool.description].join('\n').toLowerCase();
      return terms.every(term=>text.includes(term));
    }).sort((a,b)=>rank(a)-rank(b));
  }
  const offset=Math.max(0,integer(args.offset,0)),limit=Math.max(1,Math.min(25,integer(args.limit,10)));
  const entries:JsonObject[]=[];
  let used=0, truncated=false;
  for(const t of matches.slice(offset,offset+limit)){
    const entry:JsonObject={tool:t.alias,server:t.server.name,name:t.tool.name};
    if(t.tool.title)entry.title=t.tool.title;
    if(t.tool.description)entry.description=bounded(t.tool.description,1024);
    if(t.tool.readOnlyHint!==null)entry.read_only=t.tool.readOnlyHint;
    if(args.include_schema!==false)entry.input_schema=schema(t.tool);
    let bytes=utf8Size(JSON.stringify(entry));
    if(entries.length&&used+bytes>49152){truncated=true;break;}
    if(args.include_schema!==false&&bytes>32768){
      delete entry.input_schema;entry.schema_omitted=true;
      bytes=utf8Size(JSON.stringify(entry));
    }
    used+=bytes;
    entries.push(entry);
  }
  const next=offset+entries.length;
  const result:JsonObject={total_enabled:tools.length,matched:matches.length,offset,returned:entries.length,has_more:next<matches.length,servers:summaries(tools).slice(0,32),tools:entries};
  if(next<matches.length)result.next_offset=next;
  if(truncated)result.truncated=true;
  return result;
}

export function resolveTargets(tools:RunTool[],name:string,server:string):RunTool[]{
  const direct=tools.find(t=>t.alias===name);
  if(direct)return [direct];
  const raw=tools.filter(t=>t.tool.name===name&&(!server||server.toLowerCase()===t.server.name.toLowerCase()));
  if(raw.length||server)return raw;
  return tools.filter(t=>name===t.server.name+'/'+t.tool.name||name===t.server.name+':'+t.tool.name);
}
