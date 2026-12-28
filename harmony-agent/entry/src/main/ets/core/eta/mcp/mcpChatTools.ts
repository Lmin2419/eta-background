// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/mcp/McpRunContext.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ChatTools } from '../../foundation/chatTools';
import { ContentPart, RunControl, ToolResult, UnknownToolOutcomeError } from '../../types';
import { JsonObject, array, object, string } from '../protocol/providerTypes';
import { utf8Size } from '../searchSuggestionsBudget';
import { MCP_LATEST, McpServer, activeMcpTools } from './mcpTypes';
import { McpServerRepository } from './mcpRepository';
import { McpHttpClient, McpTransport, applyMcpDiscovery } from './mcpHttpClient';
import { RunTool, CALL, SEARCH, DIRECT_LIMIT, bounded, definitions, search, resolveTargets } from './mcpChatCatalog';

export interface McpChatTools extends ChatTools {close():void;}
type Approval=(label:string,args:JsonObject)=>Promise<boolean>;

// Only revisit servers with at least one tool enabled. A slow or temporarily
// offline server must not hold up the model or other enabled tools.
async function refresh(repo:McpServerRepository,server:McpServer,transport:()=>McpTransport,deadline:number):Promise<McpServer>{
  const now=Date.now();
  if(server.lastProtocolVersion&&(server.lastProtocolVersion!==MCP_LATEST||(server.toolsExpireAt||0)>now))return server;
  if(now>=deadline)return server;
  const token=await repo.chatToken(server);
  const client=new McpHttpClient(server,token,transport());
  let timer:ReturnType<typeof setTimeout>|undefined;
  try{
    const timeout=new Promise<never>((_,reject)=>{
      timer=setTimeout(()=>reject(Error('MCP_TIMEOUT')),Math.max(1,deadline-Date.now()));
    });
    const discovered=await Promise.race([client.discoverCatalog(),timeout]);
    const updated=applyMcpDiscovery(server,discovered,Date.now());
    if(token&&JSON.stringify(updated.tools).includes(token))throw Error('MCP_INVALID_CATALOG');
    await repo.saveDiscovery(server,updated);
    return updated;
  }catch(_){
    // As on Android, use the last valid catalog if refresh failed. The execution
    // path rechecks configuration before sending any arguments.
    return server;
  }finally{clearTimeout(timer);client.close();}
}

function failure(code:string,message:string):ToolResult{return {ok:false,code,message};}

function adapt(t:RunTool,result:JsonObject):ToolResult {
  if(result.resultType==='input_required')return failure('MCP_INPUT_REQUIRED_UNSUPPORTED','当前版本暂不支持 MCP 工具在执行中请求补充输入');
  if(t.server.lastProtocolVersion===MCP_LATEST&&result.resultType!=='complete')return failure('MCP_RESULT_TYPE_UNSUPPORTED','MCP 工具返回了不支持的结果类型');
  const content:string[]=[], images:ContentPart[]=[];
  let left=65536,omitted=0,truncated=false,imageBytes=0;
  for(const part of array(result.content)){
    const item=object(part);
    if(!item)continue;
    let text='';
    if(item.type==='text')text=string(item.text);
    else if(item.type==='resource')text=string(object(item.resource)?.text);
    else if(item.type==='resource_link'&&item.uri){
      const label=string(item.name)||string(item.title);
      text=(label?label+': ':'')+string(item.uri);
    }else if(item.type==='image'){
      const mime=string(item.mimeType),data=string(item.data);
      if(/^image\/[a-z0-9.+-]+$/i.test(mime)&&data.length%4===0&&/^[A-Za-z0-9+/]+={0,2}$/.test(data)&&imageBytes+data.length*0.75<=2097152){
        imageBytes+=data.length*0.75;
        images.push({type:'image_url',image_url:{url:'data:'+mime+';base64,'+data}});
      }else omitted++;
      continue;
    }
    if(!text){omitted++;continue;}
    const value=bounded(text,left);
    if(value){content.push(value);left-=utf8Size(value);}
    if(value.length<text.length)truncated=true;
  }
  const data:JsonObject={server:t.server.name,tool:t.tool.name,content};
  if(result.structuredContent!=null){
    if(utf8Size(JSON.stringify(result.structuredContent))<=65536)data.structured_content=result.structuredContent;
    else truncated=true;
  }
  if(truncated)data.truncated=true;
  if(omitted)data.omitted_items=omitted;
  return result.isError===true?{ok:false,code:'MCP_TOOL_ERROR',message:'MCP 工具返回错误',data,images}
    :{ok:true,message:t.server.name+' · '+t.tool.name,data,images};
}

export async function mcpChatTools(repo:McpServerRepository,transport:()=>McpTransport,approve:Approval):Promise<McpChatTools>{
  const tools:RunTool[]=[], clients=new Set<McpHttpClient>();
  // invalidate() is also called on pause, resume and at the start of a run.
  // Discard pending approvals without closing a fresh run's executor.
  let closed=false,generation=0;
  const invalidate=():void=>{generation++;for(const client of clients)client.close();clients.clear();};
  const close=():void=>{closed=true;invalidate();};
  const stopped=():ToolResult=>failure('MCP_EXECUTOR_CLOSED','当前 MCP 操作已停止，请重新发起');
  let servers:McpServer[]=[];
  try{servers=await repo.list();}catch(_){return {close,definitions:[],device:{invalidate,execute:async()=>failure('MCP_STORAGE_INVALID','无法读取 MCP 服务器')}};}
  const deadline=Date.now()+3000;
  let truncated=false;
  for(const configured of servers){
    if(tools.length>=4096){if(activeMcpTools(configured).length)truncated=true;continue;}
    if(!activeMcpTools(configured).length)continue;
    try{
      const server=await refresh(repo,configured,transport,deadline);
      const token=await repo.chatToken(server);
      const prefix=server.id.replace(/[^A-Za-z0-9]/g,'').slice(0,8)||'server';
      const counts=new Map<string,number>();
      server.tools.forEach(item=>counts.set(item.name,(counts.get(item.name)||0)+1));
      if(server.discoveryTruncation)truncated=true;
      for(const tool of activeMcpTools(server)){
        if(tools.length>=4096){truncated=true;break;}
        if(!tool.name.trim()||/[\r\n\0]/.test(tool.name)||counts.get(tool.name)!==1)continue;
        if(token&&JSON.stringify(tool).includes(token))continue;
        const slug=tool.name.replace(/[^A-Za-z0-9_-]/g,'_').replace(/^_+|_+$/g,'').slice(0,30)||'tool';
        // Aliases live for this run only. Ordinals disambiguate normalized names.
        tools.push({alias:'mcp_'+prefix+'_'+slug+'_'+tools.length,server,tool});
      }
    }catch(_){continue;} // This server was removed or its credential is unavailable.
  }

  const catalog=tools.length>DIRECT_LIMIT;
  return {close,definitions:definitions(tools),device:{
    invalidate,
    execute:async(name:string,args:JsonObject,control:RunControl):Promise<ToolResult>=>{
      control.check();
      if(closed)return stopped();
      const start=generation;
      if(catalog&&name===SEARCH){
        const data=search(tools,args);
        if(truncated){data.snapshot_truncated=true;data.truncated=true;}
        return {ok:true,data};
      }
      let target:RunTool|undefined,params=args;
      if(catalog&&name===CALL){
        const matches=resolveTargets(tools,string(args.tool).trim(),string(args.server).trim());
        if(matches.length>1)return {ok:false,code:'AMBIGUOUS_MCP_TOOL',message:'多个 MCP 服务器存在同名工具，请使用精确 tool 标识或指定 server',
          data:{candidates:matches.slice(0,8).map(t=>({tool:t.alias,server:t.server.name}))}};
        target=matches[0];
        if(args.arguments!=null&&!object(args.arguments))return failure('INVALID_ARGUMENT','参数 arguments 必须是 JSON object');
        params=object(args.arguments)||{};
      }else if(!catalog)target=tools.find(t=>t.alias===name);
      if(!target)return failure('UNKNOWN_MCP_TOOL','MCP 工具未在本次运行中启用');

      const {server,tool}=target;
      const readOnly=tool.readOnlyHint===true&&tool.destructiveHint!==true;
      if(!readOnly&&!await approve('MCP · '+server.name+' · '+tool.name,params))return failure('USER_DENIED','用户未批准执行 MCP 工具');
      control.check();
      if(start!==generation)return stopped();
      let token:string,client:McpHttpClient;
      try{
        token=await repo.chatToken(server);
        control.check();
        if(start!==generation)return stopped();
        client=new McpHttpClient(server,token,transport());
      }catch(_){control.check();return failure('MCP_UNAVAILABLE','请检查 MCP 服务器设置和授权');}
      clients.add(client);
      const unlisten=control.onStop(close);
      try{
        const result=await client.callTool(tool,params,readOnly);
        control.check();
        // Never put an echoed credential into tool history or a model request.
        if(token&&JSON.stringify(result).includes(token))return failure('MCP_INVALID_RESULT','MCP 工具返回了敏感信息');
        return adapt(target,result);
      }catch(_){
        control.check();
        if(!readOnly)throw new UnknownToolOutcomeError('远程工具结果未知，任务已停止且不会自动重放');
        return failure('MCP_CALL_FAILED','MCP 工具调用失败');
      }finally{unlisten();clients.delete(client);client.close();}
    }
  }};
}
