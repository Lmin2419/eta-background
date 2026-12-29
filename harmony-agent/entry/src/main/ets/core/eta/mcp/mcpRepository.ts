// Ported from app/src/main/kotlin/io/github/mangi/eta/data/repository/McpServerRepository.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11). RDB document and ASSET are explicit atomic-storage ports.
import {ProfileStorage,SecretStorage} from '../../profiles';import {copy} from '../protocol/providerTypes';import {utf8Size} from '../searchSuggestionsBudget';
import {McpServer,decodeMcpServers,mcpToEntity} from './mcpTypes';
import { McpOAuthClient,OAuthAssets,OAuthGrant } from './mcpOAuth';
export interface McpAuthorizationStatus { id:string; reauth:boolean; scope:string }
export class McpServerRepository {
 private tail:Promise<void>=Promise.resolve();
 constructor(private storage:ProfileStorage,private secrets:SecretStorage,private uuid:()=>string,readonly oauth?:McpOAuthClient){}
 private get grants():OAuthAssets{return new OAuthAssets(this.secrets,this.uuid);}
 // Read-only UI projection. Opening a page must never contact the issuer or renew grants.
 authorizationStatus(servers:McpServer[],now:number):Promise<McpAuthorizationStatus[]>{
   return this.serial(async()=>{
     const statuses:McpAuthorizationStatus[]=[];
     for(const server of servers){
       if(server.authorizationType!=='oauth')continue;
       try{
         const value=await this.grants.get(server.id,server.url);
         const reauth=!!value.expiresAt&&value.expiresAt<=now&&!value.refresh;
         statuses.push({id:server.id,reauth,scope:reauth?'':value.scope||''});
       }catch(_){statuses.push({id:server.id,reauth:true,scope:''});}
     }
     return statuses;
   });
 }
 private async authorized(server:McpServer):Promise<string>{
   if(!this.oauth)throw Error('MCP_AUTH_UNSUPPORTED');
   const previous=await this.grants.get(server.id,server.url),grant=await this.oauth.renew(previous);
   if(grant!==previous)await this.grants.put(server.id,grant,true);
   return grant.access;
 }
 saveAuthorization(discovered:McpServer,grant:OAuthGrant,expected:McpServer|null):Promise<void>{
   return this.serial(async()=>{
     const values=await this.read(),id=expected?.id||this.uuid(),at=values.findIndex(s=>s.id===id);
     if(discovered.url.split('?')[0]!==grant.resource||!this.oauth||
       (expected?at<0||JSON.stringify(values[at])!==JSON.stringify(expected)||expected.url!==discovered.url:at>=0))
       throw Error('MCP_SETTINGS_CHANGED');
     const next={...copy(discovered),id,authorizationType:'oauth',sortOrder:expected?.sortOrder??values.reduce((n,s)=>Math.max(n,s.sortOrder),-1)+1};
     const previous=expected?.authorizationType==='oauth'?await this.grants.get(id,expected.url):null;
     await this.grants.put(id,grant,!!previous);
     if(at<0)values.push(next);else values[at]=next;
     try{await this.write(values);}
     catch{
       if(previous)await this.grants.put(id,previous,true);else await this.grants.remove(id);
       throw Error('MCP_SAVE_FAILED');
     }
     if(expected?.authorizationType==='bearer')await this.secrets.remove(this.alias(id));
   });
 }
 private serial<T>(action:()=>Promise<T>):Promise<T>{const p=this.tail.then(action);this.tail=p.then(()=>{},()=>{});return p;}
 private read():Promise<McpServer[]>{return this.storage.read().then(decodeMcpServers);}
 private write(values:McpServer[]):Promise<void>{return this.storage.write(JSON.stringify(values.map(mcpToEntity)));}
 private alias(id:string):string{return 'eta_mcp_'+id;}
 list():Promise<McpServer[]>{return this.serial(async()=>(await this.read()).sort((a,b)=>a.sortOrder-b.sortOrder));}
 token(id:string):Promise<string>{return this.serial(async()=>{const server=(await this.read()).find(s=>s.id===id);if(!server)throw Error('MCP_SERVER_MISSING');if(server.authorizationType==='oauth')return this.authorized(server);return server.authorizationType==='bearer'?this.secrets.get(this.alias(id)):'';});}
 // Bind the credential to the exact server the user configured. Never read a new
 // token for an old endpoint, or let a late discovery overwrite newer switches.
 chatToken(snapshot:McpServer):Promise<string>{
   return this.serial(async()=>{
     const current=(await this.read()).find(s=>s.id===snapshot.id);
     if(!current?.enabled||JSON.stringify(current)!==JSON.stringify(snapshot))throw Error('MCP_SETTINGS_CHANGED');
     if(current.authorizationType==='none')return '';
     if(current.authorizationType==='oauth')return this.authorized(current);
     if(current.authorizationType!=='bearer')throw Error('MCP_AUTH_UNSUPPORTED');
     const token=await this.secrets.get(this.alias(current.id));
     if(!token.trim())throw Error('MCP_SECRET_MISSING');
     return token;
   });
 }
 saveDiscovery(snapshot:McpServer,updated:McpServer):Promise<void>{
   return this.serial(async()=>{
     const values=await this.read(),at=values.findIndex(s=>s.id===snapshot.id);
     if(at<0||JSON.stringify(values[at])!==JSON.stringify(snapshot))throw Error('MCP_SETTINGS_CHANGED');
     values[at]=updated;
     await this.write(values);
   });
 }
 private secret(s:McpServer,token:string):Promise<void>{if(/[\r\n\0]/.test(token)||utf8Size(token)>1024)throw Error('MCP_TOKEN_INVALID');return s.authorizationType==='bearer'?this.secrets.put(this.alias(s.id),token):this.secrets.remove(this.alias(s.id));}
 add(server:McpServer,token:string):Promise<McpServer>{return this.serial(async()=>{const values=await this.read(),added={...copy(server),id:server.id||this.uuid(),sortOrder:values.reduce((n,s)=>Math.max(n,s.sortOrder),-1)+1};if(values.some(s=>s.id===added.id))throw Error('MCP_DUPLICATE_ID');await this.secret(added,token);try{await this.write([...values,added]);}catch(_){try{await this.secrets.remove(this.alias(added.id));}catch(_){}throw Error('MCP_SAVE_FAILED');}return copy(added);});}
 update(server:McpServer,token:string|null=null):Promise<void>{return this.serial(()=>this.updateUnlocked(server,token));}
 private async updateUnlocked(server:McpServer,token:string|null):Promise<void>{const values=await this.read(),at=values.findIndex(s=>s.id===server.id);if(at<0)throw Error('MCP_SERVER_MISSING');const previous=values[at],oldToken=previous.authorizationType==='bearer'?await this.secrets.get(this.alias(server.id)):'',changes=token!==null||server.authorizationType==='none',updated=token!==null?{...copy(server),lastProtocolVersion:null,toolsExpireAt:null}:copy(server);if(changes)await this.secret(updated,token||'');values[at]=updated;try{await this.write(values);}catch(_){if(changes)try{await this.secret(previous,oldToken);}catch(_){}throw Error('MCP_SAVE_FAILED');}
   if(previous.authorizationType==='oauth'&&server.authorizationType!=='oauth')await this.grants.remove(server.id);
 }
 setEnabled(id:string,enabled:boolean):Promise<void>{return this.serial(async()=>{const s=(await this.read()).find(s=>s.id===id);if(!s)throw Error('MCP_SERVER_MISSING');await this.updateUnlocked({...s,enabled},null);});}
 setToolEnabled(id:string,name:string,enabled:boolean):Promise<void>{return this.serial(async()=>{const s=(await this.read()).find(s=>s.id===id);if(!s||!s.tools.some(t=>t.name===name))throw Error('MCP_TOOL_MISSING');const names=new Set(s.enabledToolNames);if(enabled)names.add(name);else names.delete(name);await this.updateUnlocked({...s,enabledToolNames:[...names]},null);});}
 delete(id:string):Promise<void>{return this.serial(async()=>{const values=await this.read(),previous=values.find(s=>s.id===id);if(!previous)throw Error('MCP_SERVER_MISSING');const oldToken=previous.authorizationType==='bearer'?await this.secrets.get(this.alias(id)):'';await this.secrets.remove(this.alias(id));try{await this.write(values.filter(s=>s.id!==id));}catch(_){try{await this.secret(previous,oldToken);}catch(_){}throw Error('MCP_DELETE_FAILED');}
   if(previous.authorizationType==='oauth')await this.grants.remove(id);
 });}
}
