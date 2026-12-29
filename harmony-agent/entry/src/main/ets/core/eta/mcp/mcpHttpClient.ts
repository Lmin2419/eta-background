// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/mcp/McpHttpClient.kt, McpServerManager.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11). No model registration; transport owns native cancellation and session release.
import {JsonObject,object,array,string,copy} from '../protocol/providerTypes';import {utf8Size} from '../searchSuggestionsBudget';
import {CatalogLimit,McpServer,McpTool,MCP_LATEST,MCP_LEGACY,MCP_LEGACY_VERSIONS} from './mcpTypes';import {McpToolHeaders,encodeMcpHeaderValue} from './mcpToolHeaders';
export interface McpWireRequest {url:string;method:'POST'|'DELETE';headers:Record<string,string>;body:string;}
export interface McpWireResponse {status:number;headers:Record<string,string>;}
export interface McpTransport {exchange(request:McpWireRequest,onChunk:(chunk:string,headers:Record<string,string>)=>boolean):Promise<McpWireResponse>;cancel():void;release(request:McpWireRequest):void;}
interface ToolList {tools:McpTool[];cacheTtlMs:number|null;truncation?:CatalogLimit}
export interface McpDiscovery extends ToolList {protocolVersion:string;}
// Match the auth scheme at a challenge boundary, never inside a quoted realm.
// Only the boolean leaves the HTTP layer. Never follow an unverified metadata URL.
export function bearerChallenge(header:string):boolean{
  let start=0,quoted=false,escape=false;
  for(let i=0;i<=header.length;i++){
    const c=header[i];
    if(escape){escape=false;continue;}
    if(quoted&&c==='\\'){escape=true;continue;}
    if(c==='"'){quoted=!quoted;continue;}
    if(!quoted&&(i===header.length||c===','||c==='\n')){
      if(/^Bearer(?:[ \t]+(?![ \t]*=)|$)/i.test(header.slice(start,i).trim()))return true;
      start=i+1;
    }
  }
  return false;
}
export class McpHttpError extends Error {constructor(readonly code:number,readonly jsonRpcCode:number|null,readonly browserChallenge=false){super('MCP_HTTP_'+code);}}
export class McpJsonRpcError extends Error {constructor(readonly code:number){super('MCP_JSON_RPC_'+code);}}
class McpCompatibilityError extends Error {}
export function validateMcpEndpoint(raw:string):string{const value=raw.trim(),m=/^(https?):\/\/([^/?#]+)([^#]*)?(?:#.*)?$/.exec(value);if(!m||/[\s\\\0-\x1f\x7f]/.test(value)||value.length>4096)throw Error('MCP_ENDPOINT_INVALID');const authority=m[2],at=authority.lastIndexOf('@'),host=at>=0?authority.slice(at+1):authority;if(at>=0&&authority.slice(0,at).includes(':'))throw Error('MCP_URL_PASSWORD_UNSUPPORTED');if(!/^(?:[^\s:@\[\]]+|\[[0-9a-fA-F:]+\])(?::\d{1,5})?$/.test(host))throw Error('MCP_ENDPOINT_INVALID');const port=/:([0-9]+)$/.exec(host);if(port&&(Number(port[1])<1||Number(port[1])>65535))throw Error('MCP_ENDPOINT_INVALID');return m[1]+'://'+authority+(m[3]||'/');}
export function mcpHeaders(raw:object):Record<string,string>{const result:Record<string,string>={};for(const [key,value] of Object.entries(raw))if(typeof value==='string')result[key.toLowerCase()]=value;return result;}
class WireCollector {
 private raw='';private line='';private data:string[]=[];private bytes=0;private sse=false;private selected:JsonObject|null=null;
 constructor(private expected:number|null){}
 feed(chunk:string,headers:Record<string,string>):boolean{if(this.selected)return false;this.bytes+=utf8Size(chunk);if(this.bytes>1048576)throw Error('MCP_RESPONSE_TOO_LARGE');this.sse=(headers['content-type']||'').toLowerCase().includes('text/event-stream');if(!this.sse){this.raw+=chunk;return true;}this.line+=chunk;let end:number;while((end=this.line.indexOf('\n'))>=0){const line=this.line.slice(0,end).replace(/\r$/,'');this.line=this.line.slice(end+1);if(!this.consumeLine(line))return false;}return true;}
 private consumeLine(line:string):boolean{if(!line)return this.event();if(line.startsWith('data:'))this.data.push(line.slice(5).replace(/^ /,''));return true;}
 private event():boolean{if(!this.data.length)return true;let value:JsonObject|null=null;try{value=object(JSON.parse(this.data.join('\n')));}catch(_){}this.data=[];if(value&&(this.expected===null||string(value.id)===String(this.expected))){this.selected=value;return false;}return true;}
 finish():JsonObject|null{if(this.selected)return this.selected;if(this.sse){if(this.line)this.consumeLine(this.line.replace(/\r$/,''));this.event();return this.selected;}return this.raw.trim()?object(JSON.parse(this.raw)):null;}
}
export class McpHttpClient {
 private endpoint:string;private ids=1;private closed=false;private active=false;private version:string|null=null;private session:string|null=null;private headerBindings=new Map<string,McpToolHeaders>();
 constructor(private server:McpServer,private token:string|null,private transport:McpTransport){this.endpoint=validateMcpEndpoint(server.url);if(token&&(/[\r\n\0]/.test(token)||token.length>65536))throw Error('MCP_TOKEN_INVALID');}
 private auth():Record<string,string>{return this.token?.trim()?{Authorization:'Bearer '+this.token.trim()}:{};}
 /** Compatibility entry for the original bounded preview. Product UI and chats request the full catalog. */
 discoverTools():Promise<McpDiscovery>{return this.discover(false);}
 discoverCatalog():Promise<McpDiscovery>{return this.discover(true);}
 private async discover(full:boolean):Promise<McpDiscovery>{
  if(this.server.protocolMode===MCP_LEGACY)return this.legacy(full);
  if(this.server.protocolMode===MCP_LATEST)return this.latest(full);
  try{return await this.latest(full);}
  catch(error){if(!(error instanceof McpCompatibilityError))throw error;return this.legacy(full);}
 }
 private async latest(full:boolean):Promise<McpDiscovery>{
  this.version=MCP_LATEST;
  try{return {protocolVersion:MCP_LATEST,...await this.list(MCP_LATEST,null,full)};}
  catch(error){
   if(error instanceof McpHttpError&&[400,404,405].includes(error.code)&&![-32601,-32020,-32021,-32022].includes(error.jsonRpcCode??0)||
     error instanceof McpJsonRpcError&&error.code===-32600)throw new McpCompatibilityError();
   throw error;
  }
 }
 private async legacy(full:boolean):Promise<McpDiscovery>{
  const listed=await this.legacyRetry(session=>this.list(this.version!,session,full));
  return {protocolVersion:this.version!,...listed,cacheTtlMs:null};
 }
 private async legacyRetry<T>(action:(session:string|null)=>Promise<T>):Promise<T>{await this.initialize();const session=this.session;try{return await action(session);}catch(error){if(!(error instanceof McpHttpError)||error.code!==404||session===null)throw error;this.session=null;this.version=null;await this.initialize();return action(this.session);}}
 private async initialize():Promise<string>{if(MCP_LEGACY_VERSIONS.includes(this.version||'')&&this.session!==null)return this.version!;const response=await this.request('initialize',{protocolVersion:MCP_LEGACY,capabilities:{},clientInfo:{name:'随身助手',version:'1'}},MCP_LEGACY,null),result=this.unwrap(response.json),version=string(result.protocolVersion);if(!MCP_LEGACY_VERSIONS.includes(version))throw Error('MCP_VERSION_UNSUPPORTED');if(this.closed){if(response.session)this.release(response.session,version);throw Error('MCP_CLOSED');}this.session=response.session;await this.notification('notifications/initialized',version,this.session);this.version=version;return version;}
 // Android McpHttpClient.kt @ bc970716. A cursor is opaque, including an empty string.
 private async list(version:string,session:string|null,full:boolean):Promise<ToolList>{
  const tools:McpTool[]=[],seen=new Set<string>();
  const pageLimit=full?64:8,toolLimit=full?2048:128;
  let cursor:string|null=null,cacheTtlMs:number|null=null,chars=0;
  for(let page=0;page<pageLimit;page++){
   const result=this.unwrap((await this.request('tools/list',cursor===null?{}:{cursor},version,session)).json);
   if(version===MCP_LATEST){
    if(result.resultType===undefined||result.resultType===null)throw new McpCompatibilityError();
    if(result.resultType!=='complete')throw Error('MCP_RESULT_TYPE_UNSUPPORTED');
    const value=typeof result.ttlMs==='number'||typeof result.ttlMs==='string'?Math.trunc(Number(result.ttlMs)):0;
    const pageTtl=Number.isFinite(value)?Math.max(0,Math.min(Number.MAX_SAFE_INTEGER,value)):0;
    cacheTtlMs=cacheTtlMs===null?pageTtl:Math.min(cacheTtlMs,pageTtl);
   }
   for(const raw of array(result.tools)){
    const source=object(raw);
    if(!source)continue;
    if(tools.length>=toolLimit)return full?{tools,cacheTtlMs,truncation:'TOOL_LIMIT'}:{tools,cacheTtlMs};
    const tool=this.parseTool(source);
    chars+=tool.name.length+tool.title.length+tool.description.length+tool.inputSchemaJson.length+128;
    if(full&&tools.length&&chars>2000000)return {tools,cacheTtlMs,truncation:'SIZE_LIMIT'};
    tools.push(tool);
   }
   if(!full){
    cursor=string(result.nextCursor).trim()||null;
    if(cursor===null||tools.length>=toolLimit)return {tools,cacheTtlMs};
   }else{
    if(result.nextCursor==null)return {tools,cacheTtlMs};
    cursor=String(result.nextCursor);
    if(seen.has(cursor))return {tools,cacheTtlMs,truncation:'CURSOR_LOOP'};
    seen.add(cursor);
   }
  }
  return full?{tools,cacheTtlMs,truncation:'PAGE_LIMIT'}:{tools,cacheTtlMs};
 }
 private parseTool(source:JsonObject):McpTool{const annotations=object(source.annotations),flag=(name:string):boolean|null=>annotations&&annotations[name]!==undefined&&annotations[name]!==null?annotations[name]===true||annotations[name]==='true':null;return {name:string(source.name).trim(),title:(string(source.title).trim()?string(source.title):string(annotations?.title)).slice(0,160),description:string(source.description).slice(0,2000),inputSchemaJson:JSON.stringify(object(source.inputSchema)||{}),readOnlyHint:flag('readOnlyHint'),destructiveHint:flag('destructiveHint'),idempotentHint:flag('idempotentHint'),openWorldHint:flag('openWorldHint')};}
 async callTool(tool:McpTool,args:JsonObject,retryExpiredSession=true):Promise<JsonObject>{const configured=this.server.lastProtocolVersion||this.server.protocolMode;const version=this.version||(MCP_LEGACY_VERSIONS.includes(configured)?await this.initialize():(this.version=MCP_LATEST));let headers:Record<string,string>={};if(version===MCP_LATEST){let binding=this.headerBindings.get(tool.name);if(!binding){binding=new McpToolHeaders(object(JSON.parse(tool.inputSchemaJson))||{});this.headerBindings.set(tool.name,binding);}headers=binding.extract(args);}const invoke=async(session:string|null)=>this.unwrap((await this.request('tools/call',{name:tool.name,arguments:args},version,session,tool.name,headers)).json);return MCP_LEGACY_VERSIONS.includes(version)&&retryExpiredSession?this.legacyRetry(invoke):invoke(this.session);}
 private request(method:string,params:JsonObject,version:string,session:string|null,name?:string,additional:Record<string,string>={}):Promise<{json:JsonObject|null;session:string|null}>{const id=this.ids++,decorated=copy(params);if(version===MCP_LATEST)decorated._meta={...(object(decorated._meta)||{}),'io.modelcontextprotocol/protocolVersion':version,'io.modelcontextprotocol/clientInfo':{name:'随身助手',version:'1'},'io.modelcontextprotocol/clientCapabilities':{}};const headers:Record<string,string>={'Content-Type':'application/json; charset=utf-8',Accept:'application/json, text/event-stream','MCP-Protocol-Version':version,'Mcp-Method':method,...this.auth(),...additional};if(session!==null)headers['Mcp-Session-Id']=session;if(name!==undefined)headers['Mcp-Name']=version===MCP_LATEST?encodeMcpHeaderValue(name):name;return this.execute({url:this.endpoint,method:'POST',headers,body:JSON.stringify({jsonrpc:'2.0',id,method,params:decorated})},id);}
 private async notification(method:string,version:string,session:string|null):Promise<void>{const headers:Record<string,string>={'Content-Type':'application/json; charset=utf-8',Accept:'application/json, text/event-stream','MCP-Protocol-Version':version,'Mcp-Method':method,...this.auth()};if(session!==null)headers['Mcp-Session-Id']=session;await this.execute({url:this.endpoint,method:'POST',headers,body:JSON.stringify({jsonrpc:'2.0',method,params:{}})},null);}
 private async execute(request:McpWireRequest,id:number|null):Promise<{json:JsonObject|null;session:string|null}>{if(this.closed)throw Error('MCP_CLOSED');if(this.active)throw Error('MCP_BUSY');this.active=true;const collector=new WireCollector(id);try{const response=await this.transport.exchange(request,(chunk,headers)=>collector.feed(chunk,headers));const session=mcpHeaders(response.headers)['mcp-session-id']||null;if(session&&/[\r\n\0]/.test(session))throw Error('MCP_SESSION_INVALID');if(response.status>=200&&response.status<300&&id===null)return {json:null,session};let json:JsonObject|null=null;try{json=collector.finish();}catch(error){if(response.status>=200&&response.status<300)throw Error('MCP_RESPONSE_INVALID');}const error=object(json?.error),rpc=typeof error?.code==='number'?Math.trunc(error.code):null;if(response.status<200||response.status>=300)throw new McpHttpError(response.status,rpc,response.status===401&&bearerChallenge(mcpHeaders(response.headers)['www-authenticate']||''));if(this.closed){const version=string(object(json?.result)?.protocolVersion);if(request.headers['Mcp-Method']==='initialize'&&session&&MCP_LEGACY_VERSIONS.includes(version))this.release(session,version);throw Error('MCP_CLOSED');}if(!json||string(json.id)!==String(id))throw Error('MCP_RESPONSE_ID_INVALID');if(error)throw new McpJsonRpcError(rpc||0);return {json,session};}finally{this.active=false;}}
 private unwrap(json:JsonObject|null):JsonObject{const result=object(json?.result);if(!result)throw Error('MCP_RESULT_MISSING');return result;}
 private release(session:string,version:string):void{this.transport.release({url:this.endpoint,method:'DELETE',headers:{'MCP-Protocol-Version':version,'Mcp-Session-Id':session,...this.auth()},body:''});}
 close():void{if(this.closed)return;this.closed=true;this.transport.cancel();const session=this.session;this.session=null;if(session!==null&&MCP_LEGACY_VERSIONS.includes(this.version||''))this.release(session,this.version!);}
}
export function applyMcpDiscovery(server:McpServer,discovery:McpDiscovery,now:number):McpServer{const names=new Set(discovery.tools.map(t=>t.name));return {...copy(server),discoveryTruncation:discovery.truncation,tools:copy(discovery.tools),enabledToolNames:server.enabledToolNames.filter(n=>names.has(n)),lastRefreshedAt:now,lastProtocolVersion:discovery.protocolVersion,toolsExpireAt:discovery.cacheTtlMs===null?null:Math.min(Number.MAX_SAFE_INTEGER,now+discovery.cacheTtlMs)};}
