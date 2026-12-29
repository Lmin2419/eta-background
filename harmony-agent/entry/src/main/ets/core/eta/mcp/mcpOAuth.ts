// McpOAuthClient.kt / McpOAuthManager.kt @ bc970716. Public native client, authorization code with PKCE.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { SecretStorage } from '../../profiles';
import { JsonObject, object } from '../protocol/providerTypes';
import { validateMcpEndpoint } from './mcpHttpClient';

export const oauthRedirect='harmonyagent://assistant/mcp/oauth';
export interface OAuthGrant {
  resource:string;issuer:string;tokenUrl:string;clientId:string;access:string;refresh:string;expiresAt:number;scope?:string;
}
export interface OAuthPort {
  random():string;
  challenge(verifier:string):Promise<string>;
  json(url:string,body?:string,form?:boolean):Promise<string>;
  open(url:string):Promise<void>;
}
function invalid():never{throw Error('MCP_OAUTH_FAILED');}
function field(value:unknown):string{
  if(typeof value!=='string'||!value.trim()||/[\r\n\0]/.test(value))invalid();
  return value.trim();
}
// RFC 6749 §3.3. Keep scope order and reject control characters rather than
// changing the permission requested by the user.
function normalizeScope(value:unknown):string{
  if(typeof value!=='string'||/[^\x20\x21\x23-\x5b\x5d-\x7e]/.test(value))invalid();
  return Array.from(new Set(value.split(' ').filter(Boolean))).join(' ');
}
function secure(value:unknown):string{
  const url=field(value);
  if(!/^https:\/\/(?:[a-z0-9.-]+|\[[a-f0-9:]+\])(?::\d+)?(?:\/|$)/i.test(url)||url.includes('#'))invalid();
  validateMcpEndpoint(url);return url;
}
function parts(url:string):{origin:string;path:string}{
  const parsed=/^(https:\/\/[^/?#]+)([^?#]*)/.exec(secure(url));
  if(!parsed)invalid();
  return {origin:parsed[1],path:parsed[2].replace(/\/$/,'')};
}
function params(values:Record<string,string>):string{
  return Object.keys(values).map(k=>encodeURIComponent(k)+'='+encodeURIComponent(values[k])).join('&');
}
function body(raw:string):JsonObject{const json=object(JSON.parse(raw));if(!json||json.error)invalid();return json;}
function callback(uri:string,state:string,issuer:string,issuerRequired:boolean):string{
  if(!uri.startsWith(oauthRedirect+'?')||uri.includes('#'))invalid();
  const fields=new Map<string,string>();
  for(const pair of uri.slice(oauthRedirect.length+1).split('&')){
    const split=pair.indexOf('=');
    if(split<1)invalid();
    const name=decodeURIComponent(pair.slice(0,split));
    if(fields.has(name))invalid();
    fields.set(name,decodeURIComponent(pair.slice(split+1).replace(/\+/g,' ')));
  }
  if(fields.has('error')||fields.get('state')!==state||((issuerRequired||fields.has('iss'))&&fields.get('iss')!==issuer))invalid();
  return field(fields.get('code'));
}
export class McpOAuthClient {
  private generation=0;
  private waiting?:{resolve:(uri:string)=>void;reject:()=>void};
  constructor(private io:OAuthPort,private now:()=>number=Date.now){}
  cancel():void{this.generation++;this.waiting?.reject();this.waiting=undefined;}
  handle(uri:string):boolean{
    if(!uri.startsWith(oauthRedirect+'?'))return false;
    this.waiting?.resolve(uri);this.waiting=undefined;return true;
  }
  private async metadata(urls:string[]):Promise<JsonObject|null>{
    for(const url of new Set(urls)){
      try{return body(await this.io.json(url));}catch{ /* fallback to another well-known location */ }
    }
    return null;
  }
  private async exchange(grant:OAuthGrant,fields:Record<string,string>):Promise<OAuthGrant>{
    const result=body(await this.io.json(secure(grant.tokenUrl),params({...fields,client_id:grant.clientId,resource:grant.resource}),true));
    if(field(result.token_type).toLowerCase()!=='bearer')invalid();
    const lifetime=result.expires_in===undefined?0:Number(result.expires_in);
    if(!Number.isFinite(lifetime)||lifetime<0)invalid();
    const scope=result.scope===undefined?grant.scope:normalizeScope(result.scope);
    const access=field(result.access_token);
    const refresh=result.refresh_token===undefined?grant.refresh:field(result.refresh_token);
    if(scope&&(scope.includes(access)||(refresh&&scope.includes(refresh))))invalid();
    return {...grant,scope,access,refresh,
      expiresAt:result.expires_in===undefined?0:this.now()+lifetime*1000};
  }
  async renew(grant:OAuthGrant):Promise<OAuthGrant>{
    if(!grant.expiresAt||grant.expiresAt>this.now()+30000)return grant;
    if(!grant.refresh){if(grant.expiresAt>this.now())return grant;invalid();}
    return this.exchange(grant,{grant_type:'refresh_token',refresh_token:grant.refresh});
  }
  async authorize(url:string,configuredId='',requestedScope='',waiting?:()=>void):Promise<OAuthGrant>{
    this.cancel();
    const generation=this.generation,check=()=>{if(generation!==this.generation)invalid();};
    const resource=secure(url).split('?')[0],where=parts(resource);
    const location=where.origin+'/.well-known/oauth-protected-resource';
    const protectedMeta=await this.metadata([location+where.path,location]);
    check();
    if(protectedMeta&&secure(protectedMeta.resource).replace(/\/$/,'')!==resource.replace(/\/$/,''))invalid();
    const servers=protectedMeta?.authorization_servers;
    const issuer=Array.isArray(servers)&&servers.length?secure(servers[0]):where.origin;
    if(issuer.includes('?'))invalid();
    const site=parts(issuer);
    const server=await this.metadata([site.origin+'/.well-known/oauth-authorization-server'+site.path,
      site.origin+'/.well-known/openid-configuration'+site.path,site.origin+site.path+'/.well-known/openid-configuration']);
    check();
    if(!server||server.issuer!==issuer)invalid();
    const auth=secure(server.authorization_endpoint),tokenUrl=secure(server.token_endpoint);
    const pkce=server.code_challenge_methods_supported;
    if(pkce!==undefined&&(!Array.isArray(pkce)||!pkce.includes('S256')))invalid();
    const issuerSupport=server.authorization_response_iss_parameter_supported;
    if(issuerSupport!==undefined&&typeof issuerSupport!=='boolean')invalid();
    // Native public client. Do not register or open a browser for a flow that requires client secrets.
    const methods=server.token_endpoint_auth_methods_supported;
    if(methods!==undefined&&(!Array.isArray(methods)||!methods.includes('none')))invalid();
    let clientId=configuredId.trim();
    if(!clientId){
      const registration=body(await this.io.json(secure(server.registration_endpoint),JSON.stringify({
        client_name:'PANG',redirect_uris:[oauthRedirect],grant_types:['authorization_code','refresh_token'],
        response_types:['code'],token_endpoint_auth_method:'none',application_type:'native'
      })));
      check();
      if(registration.client_secret)invalid();
      clientId=field(registration.client_id);
    }
    const state=this.io.random(),verifier=this.io.random(),challenge=await this.io.challenge(verifier);
    check();
    const args:Record<string,string>={response_type:'code',client_id:clientId,redirect_uri:oauthRedirect,state,resource,
      code_challenge:challenge,code_challenge_method:'S256'};
    const scope=normalizeScope(requestedScope);
    const scopes=protectedMeta?.scopes_supported;
    if(scope)args.scope=scope;
    else if(Array.isArray(scopes)&&scopes.length)args.scope=normalizeScope(scopes.map(field).join(' '));
    const link=auth+(auth.includes('?')?'&':'?')+params(args);
    let timer:ReturnType<typeof setTimeout>|undefined;
    try{
      const uri=await new Promise<string>((resolve,reject)=>{
        const fail=()=>reject(Error('MCP_OAUTH_CANCELLED'));
        this.waiting={resolve,reject:fail};
        timer=setTimeout(fail,300000);
        waiting?.();
        if(!this.waiting)return;
        void this.io.open(link).catch(fail);
      });
      check();
      const code=callback(uri,state,issuer,issuerSupport===true);
      const result=await this.exchange({resource,issuer,tokenUrl,clientId,access:'',refresh:'',expiresAt:0,scope:args.scope},
        {grant_type:'authorization_code',code,code_verifier:verifier,redirect_uri:oauthRedirect});
      check();return result;
    }finally{clearTimeout(timer);if(this.generation===generation)this.waiting=undefined;}
  }
}

// ASSET holds at most 1024 bytes per entry. Publish the manifest last.
// A grant is never part of a server entity, backup, log or UI state.
export class OAuthAssets {
  constructor(private secrets:SecretStorage,private uuid:()=>string){}
  private alias(id:string):string{return 'pang_mcp_grant_'+id;}
  private async readIndex(id:string):Promise<{key:string;count:number}>{
    const m=JSON.parse(await this.secrets.get(this.alias(id)));
    if(typeof m.key!=='string'||!/^pang_mcp_part_[a-zA-Z0-9_-]+$/.test(m.key)||!Number.isSafeInteger(m.count)||m.count<1)invalid();
    return {key:m.key,count:m.count};
  }
  private async forget(prefix:string,count:number):Promise<void>{
    for(let i=0;i<count;i++)await this.secrets.remove(prefix+'_'+i).catch(()=>{});
  }
  async get(id:string,url:string):Promise<OAuthGrant>{
    const head=await this.readIndex(id);
    const raw:string[]=[];
    for(let i=0;i<head.count;i++)raw.push(await this.secrets.get(head.key+'_'+i));
    const grant=JSON.parse(decodeURIComponent(raw.join(''))) as OAuthGrant;
    if(grant.resource!==secure(url).split('?')[0])invalid();
    field(grant.access);secure(grant.tokenUrl);return grant;
  }
  async put(id:string,value:OAuthGrant,replace:boolean):Promise<void>{
    const previous=replace?await this.readIndex(id):undefined;
    const key='pang_mcp_part_'+this.uuid(),raw=encodeURIComponent(JSON.stringify(value));
    if(previous?.key===key)invalid();
    let count=0;
    try{
      for(let i=0;i<raw.length;i+=1024){
        await this.secrets.put(key+'_'+count,raw.slice(i,i+1024));count++;
      }
      await this.secrets.put(this.alias(id),JSON.stringify({key,count}));
    }catch(error){await this.forget(key,count);throw error;}
    if(previous)await this.forget(previous.key,previous.count);
  }
  async remove(id:string):Promise<void>{
    const old=await this.readIndex(id);
    await this.secrets.remove(this.alias(id));await this.forget(old.key,old.count);
  }
}
