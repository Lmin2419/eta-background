// Ported from agent/mcp/server/{McpHttpServer,McpServerDispatcher,McpServerHostSettings}.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { localTools,toCallToolResult } from '../../eta/mcp/mcpToolPolicy';
import { MCP_HEADER_BYTES,MCP_BODY_BYTES } from './localMcpRequest';
import { utf8Size as bytes } from '../../eta/searchSuggestionsBudget';
import { ProfileStorage, SecretStorage } from '../../profiles';
interface Config {enabled:boolean;port:number;alias:string;}
export interface LocalCall {time:number;name:string;ok:boolean;client?:string;duration?:number;code?:string;}
interface ClientSession {until:number;client:string}
interface ClientInfo {name?:string}
function clientName(info:unknown,secret:string):string{
  const name=(info as ClientInfo|null)?.name;
  if(typeof name!=='string'||!name.trim()||name.includes(secret)||/bearer |authorization|api[_-]?key|[\x00-\x1f\x7f]/i.test(name))return 'unknown';
  return name.trim().slice(0,80);
}
interface HostState extends Config {calls:LocalCall[];basic?:boolean;}
export type ClientFormat='json'|'command'|'token';
export interface ServerBinding {close():Promise<void>;}
export interface LocalSocket {bind(port:number,handle:(request:string)=>Promise<string>):Promise<ServerBinding>;}
const versions=['2026-07-28','2025-11-25','2025-06-18','2025-03-26'];
const info={name:'PANG',version:'1.0'};
const capabilities={tools:{listChanged:false}};
const instructions='Read the current device status and local time.';
function response(code:number,data?:object,session=''):string{
  const body=data?JSON.stringify(data):'';
  return 'HTTP/1.1 '+code+' '+(code===200?'OK':code===202?'Accepted':'Error')+'\r\nConnection: close\r\nContent-Type: application/json\r\nCache-Control: no-store\r\n'+
    (session?'Mcp-Session-Id: '+session+'\r\n':'')+'Content-Length: '+bytes(body)+'\r\n\r\n'+body;
}
export function completeRequest(raw:string):boolean{
  if(raw.length>MCP_HEADER_BYTES+MCP_BODY_BYTES)return true;
  const split=raw.indexOf('\r\n\r\n');
  if(split<0)return raw.length>MCP_HEADER_BYTES;
  const length=/\r\nContent-Length: *(\d+) *\r\n/i.exec(raw.slice(0,split+2));
  return !length||Number(length[1])>MCP_BODY_BYTES||bytes(raw.slice(split+4))>=Number(length[1]);
}
export class LocalMcp {
  private doc:HostState={enabled:false,port:8790,alias:'',calls:[]};
  private readFailed=false;
  get settingsUnavailable():boolean{return this.readFailed;}
  private binding?:ServerBinding;
  private token='';
  private visible=true;
  private generation=0;
  private writes=Promise.resolve();
  private listener=Promise.resolve();
  private visibilityChange=0;
  private observers=new Set<(visible:boolean)=>void>();
  private configuration=Promise.resolve();
  private sessions=new Map<string,ClientSession>();
  constructor(private storage:ProfileStorage,private secrets:SecretStorage,private random:()=>string,private socket:LocalSocket,
    private status:()=>Promise<string>,private now:()=>number=Date.now,
    private disabled:()=>readonly string[]=()=>[]){}
  private published(){return this.doc.basic===false?[]:localTools(this.disabled());}
  toolNames():string[]{return this.published().map(t=>t.name);}
  basicEnabled():boolean{return this.doc.basic!==false;}
  async setBasic(value:boolean):Promise<void>{
    await this.update(doc=>({...doc,basic:value}));
    this.publishActivity();
  }
  active():boolean{return !!this.binding&&this.visible;}
  settings():Config{return {enabled:this.doc.enabled,port:this.doc.port,alias:this.doc.alias};}
  calls():LocalCall[]{return this.doc.calls.filter(c=>c.time>=this.now()-86400000).map(c=>({...c}));}
  private update(fn:(doc:HostState)=>HostState):Promise<void>{
    const task=this.writes.then(async()=>{
      if(this.readFailed)throw Error('LOCAL_SETTINGS_UNAVAILABLE');
      const doc=fn(this.doc);await this.storage.write(JSON.stringify(doc));this.doc=doc;
    });
    this.writes=task.catch(()=>{});return task;
  }
  // ArkTS can notify foreground while the previous close or bind is still
  // pending. Keep one listener transition in flight, even after an I/O failure.
  private ordered(action:()=>Promise<void>):Promise<void>{
    const task=this.listener.then(action);
    this.listener=task.catch(()=>{});
    return task;
  }
  private async stop():Promise<void>{
    ++this.generation;this.sessions.clear();this.token='';
    const old=this.binding;this.binding=undefined;
    await this.ordered(async()=>{if(old)await old.close();});
  }
  private async readSettings():Promise<boolean>{
    this.readFailed=true;
    const raw=await this.storage.read();
    if(raw===''){this.readFailed=false;return false;}
    const doc=JSON.parse(raw) as HostState;
    if(!Number.isInteger(doc.port)||doc.port<1024||doc.port>65535||typeof doc.enabled!=='boolean'||!Array.isArray(doc.calls)||
      (doc.alias&&!/^pang-local-mcp-[a-z0-9-]+$/i.test(doc.alias)))throw Error('INVALID_HOST');
    if(doc.basic!==undefined&&typeof doc.basic!=='boolean')throw Error('INVALID_HOST');
    if(!doc.calls.every(c=>c&&Number.isFinite(c.time)&&typeof c.name==='string'&&typeof c.ok==='boolean'&&
      (c.duration===undefined||Number.isFinite(c.duration))&&(c.code===undefined||typeof c.code==='string')&&
      (c.client===undefined||typeof c.client==='string')))throw Error('INVALID_HOST');
    this.doc=doc;this.readFailed=false;return true;
  }
  async load():Promise<void>{
    if(await this.readSettings())await this.start();
  }
  async retrySettingsRead():Promise<void>{
    // A settings-page retry only reloads the local document.
    if(this.readFailed)await this.readSettings();
  }
  observeActivity(listener:(visible:boolean)=>void):()=>void{
    this.observers.add(listener);
    return ()=>{this.observers.delete(listener);};
  }
  private publishActivity():void{
    for(const listener of this.observers){
      try{listener(this.visible);}catch(_){/* A disappearing view cannot interrupt listener cleanup. */}
    }
  }
  async foreground(visible:boolean):Promise<void>{
    const change=++this.visibilityChange;
    this.visible=visible;
    if(!visible){
      const closing=this.stop();
      this.publishActivity();
      await closing;
      return;
    }
    // A settings change first releases the old port, then saves the selected
    // port. Resuming between those steps must not open the old listener.
    try{
      await this.configuration;
      if(change===this.visibilityChange)await this.start();
    }finally{
      if(change===this.visibilityChange)this.publishActivity();
    }
  }
  private async start():Promise<void>{
    if(!this.visible||!this.doc.enabled||this.binding)return;
    const generation=++this.generation;
    await this.ordered(()=>this.listen(generation));
  }
  private async listen(generation:number):Promise<void>{
    if(generation!==this.generation||!this.visible||!this.doc.enabled||this.binding)return;
    const token=await this.secrets.get(this.doc.alias);
    if(!token||token.length<32)throw Error('MISSING_TOKEN');
    if(generation!==this.generation)return;
    const binding=await this.socket.bind(this.doc.port,raw=>this.receive(raw,generation));
    if(generation!==this.generation){await binding.close();return;}
    this.token=token;this.binding=binding;
  }
  async configure(enabled:boolean,port:number,rotate=false):Promise<void>{
    if(this.readFailed)throw Error('LOCAL_SETTINGS_UNAVAILABLE');
    if(!Number.isInteger(port)||port<1024||port>65535)throw Error('INVALID_PORT');
    const change=this.configuration.then(()=>this.applyConfig(enabled,port,rotate));
    this.configuration=change.catch(()=>{});
    await change;
  }
  private async applyConfig(enabled:boolean,port:number,rotate:boolean):Promise<void>{
    await this.stop();
    const old=this.doc.alias;
    const alias=rotate||(enabled&&!old)?'pang-local-mcp-'+this.random():old;
    if(alias!==old)await this.secrets.put(alias,this.random()+this.random());
    try{await this.update(doc=>({...doc,enabled,port,alias}));}
    catch(e){if(alias!==old)await this.secrets.remove(alias);throw e;}
    if(alias!==old&&old)await this.secrets.remove(old).catch(()=>{});
    await this.start();
  }
  clientConfig(format:ClientFormat='json'):string{
    if(!this.active()||!this.token)throw Error('NOT_RUNNING');
    if(format==='token')return this.token;
    if(format==='command'){
      // Only our generated local token is valid in a command argument.
      if(!/^[a-zA-Z0-9_-]+$/.test(this.token))throw Error('INVALID_FORMAT');
      return 'claude mcp add --transport http pang http://127.0.0.1:'+this.doc.port+'/mcp --header "Authorization: Bearer '+this.token+'"';
    }
    return JSON.stringify({mcpServers:{pang:{type:'http',url:'http://127.0.0.1:'+this.doc.port+'/mcp',headers:{Authorization:'Bearer '+this.token}}}},null,2);
  }
  private async receive(raw:string,generation:number):Promise<string>{
    if(!this.active()||this.generation!==generation)return response(503);
    const split=raw.indexOf('\r\n\r\n');
    if(split<0||split>MCP_HEADER_BYTES||raw.length>MCP_HEADER_BYTES+MCP_BODY_BYTES)return response(400);
    const lines=raw.slice(0,split).split('\r\n');
    if(lines.shift()!=='POST /mcp HTTP/1.1')return response(405);
    const headers=new Map<string,string>();
    for(const line of lines){
      const pair=/^([A-Za-z0-9-]+): *(.*)$/.exec(line);
      if(!pair||headers.has(pair[1].toLowerCase()))return response(400);
      headers.set(pair[1].toLowerCase(),pair[2].trim());
    }
    if(headers.get('host')!=='127.0.0.1:'+this.doc.port||headers.has('origin'))return response(403);
    if(!this.token||headers.get('authorization')!=='Bearer '+this.token)return response(401);
    const data=raw.slice(split+4);
    if(headers.has('transfer-encoding')||headers.get('content-length')!==String(bytes(data))||bytes(data)>MCP_BODY_BYTES||
      headers.get('content-type')?.split(';')[0]!=='application/json')return response(400);
    try{
      const msg=JSON.parse(data) as {id?:number|string;jsonrpc:string;method:string;params?:{protocolVersion?:string;name?:string;arguments?:unknown;clientInfo?:ClientInfo;_meta?:Record<string,unknown>}};
      if(msg.jsonrpc!=='2.0'||typeof msg.method!=='string')return response(400);
      const id=msg.id,params=msg.params,method=msg.method;
      const modern=params?._meta?.['io.modelcontextprotocol/protocolVersion'];
      const version=headers.get('mcp-protocol-version');
      const ok=(result:object,token=''):string=>response(200,{jsonrpc:'2.0',id,result:modern
        ?{...result,resultType:'complete',_meta:{'io.modelcontextprotocol/serverInfo':info}}:result},token);
      const error=(status:number,code:number,message:string):string=>response(status,{jsonrpc:'2.0',id,error:{code,message}});
      if(modern){
        if(modern!==version||headers.get('mcp-method')!==method||
          (method==='tools/call'&&(!params?.name||headers.get('mcp-name')!==params.name)))
          return error(400,-32020,'MCP header mismatch');
        if(modern!==versions[0])return response(400,{jsonrpc:'2.0',id,error:{code:-32022,message:'Unsupported protocol version',
          data:{requested:modern,supported:versions}}});
      }else if(method==='initialize'){
        if(this.sessions.size>=64)this.sessions.delete(Array.from(this.sessions.keys())[0]);
        const sid=this.random();
        this.sessions.set(sid,{until:this.now()+3600000,client:clientName(params?.clientInfo,this.token)});
        const protocolVersion=versions.slice(1).find(v=>v===params?.protocolVersion)||versions[1];
        return ok({protocolVersion,serverInfo:info,capabilities,instructions},sid);
      }else if((this.sessions.get(headers.get('mcp-session-id')||'')?.until||0)<=this.now()||
        (version&&!versions.slice(1).includes(version)))return response(404);
      if(id===undefined)return response(202);
      if(method==='ping')return ok({});
      if(modern&&method==='server/discover')return ok({supportedVersions:versions,capabilities,instructions,ttlMs:300000,cacheScope:'private'});
      if(method==='tools/list')return ok({...(modern?{ttlMs:30000,cacheScope:'private'}:{}),tools:this.published()});
      const name=params?.name;
      if(method!=='tools/call')return error(modern?404:200,-32601,'Unknown method');
      if(!name||!this.toolNames().includes(name))return error(200,-32602,'Unknown tool');
      const args=params?.arguments;
      if(args!=null&&(typeof args!=='object'||Array.isArray(args)))return error(200,-32602,'Tool arguments must be an object');
      const client=modern?clientName(params?._meta?.['io.modelcontextprotocol/clientInfo'],this.token):
        this.sessions.get(headers.get('mcp-session-id')||'')?.client||'unknown';
      const started=this.now();
      let text='',success=true;
      try{text=name==='time_now'?new Date(this.now()).toString():await this.status();}
      catch(_){text='Unavailable';success=false;}
      if(generation!==this.generation)return response(503);
      if(!this.toolNames().includes(name))return error(200,-32602,'Unknown tool');
      const result=toCallToolResult(text,[],!success);
      const time=this.now();
      const call:LocalCall={time,name,ok:!result.isError,client,duration:Math.max(0,time-started),code:result.isError?'ERROR':undefined};
      await this.update(doc=>({...doc,calls:[call,...this.calls()].slice(0,200)}));
      if(generation!==this.generation)return response(503);
      if(!this.toolNames().includes(name))return error(200,-32602,'Unknown tool');
      this.publishActivity();
      return ok(result);
    }catch(_){return response(400);}
  }
}
