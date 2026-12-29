// Ported from data/model/WebToolsSettings.kt and agent/web/ConfigurableWebBackends.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {prefix} from '../../eta/web/webPageContent';
import {configuredSearch} from '../../eta/web/configuredSearch';
import { ProfileRepository, ProfileStorage, SecretStorage } from '../../profiles';
import { resolveProviderSource } from '../../eta/providerSourceRegistry';
import { webUrl } from '../../eta/web/webUrl';
import { projectToolSections } from './toolCapabilities';
import { HttpTransport } from '../../model';
import { RunControl, ToolResult } from '../../types';
import { redactSecrets } from '../../conversations';

export type Backend='builtin'|'deepseek'|'custom';
export interface Endpoint {
  backend:Backend;url:string;key:string;headers:string;method:'GET'|'POST';body:string;
  path:string;title:string;link:string;snippet:string;
}
export interface ToolSettings {
  /** Independent group switch (AGENT_BROWSER_TOOLS). Absence means enabled for old documents. */
  browserToolsEnabled?:boolean;
  disabled:string[];search:Endpoint;fetch:Endpoint;deepKey:string;deepUrl:string;
}
function endpoint(search:boolean):Endpoint{
  return {backend:'builtin',url:'',key:'',headers:'',method:'POST',
    body:search?'{"query": {{query_json}}, "count": {{count}}}':'{"url": {{url_json}}}',
    path:search?'results':'content',title:'title',link:'url',snippet:'snippet'};
}
export function toolDefaults():ToolSettings{
  return {disabled:[],search:endpoint(true),fetch:endpoint(false),deepKey:'',deepUrl:'https://api.deepseek.com'};
}
function copy<T>(v:T):T{return JSON.parse(JSON.stringify(v));}
function validUrl(url:string):void{
  webUrl(url);
  if(!/^https:\/\/[^\s@/?#{}]+(?:[/?][^\s#]*)?$/.test(url)||/[\\\x00-\x1f]/.test(url))throw Error('INVALID_WEB_ENDPOINT');
}
function headers(e:Endpoint,key:string):Record<string,string>{
  const h:Record<string,string>={'Accept':'application/json','Content-Type':'application/json'};
  for(const line of e.headers.split(/\r?\n/)){
    if(!line.trim())continue;
    const i=line.indexOf(':'),k=line.slice(0,i).trim();
    if(i<=0||!/^[a-zA-Z0-9_-]+$/.test(k)||/^(host|content-length|connection|transfer-encoding|__proto__)$/i.test(k)||line.includes('\r'))throw Error('INVALID_HEADER');
    h[k]=line.slice(i+1).trim();
  }
  if(/[\r\n]/.test(key))throw Error('INVALID_KEY');
  if(key&&!Object.keys(h).some(k=>k.toLowerCase()==='authorization'))h.Authorization='Bearer '+key;
  return h;
}
function renderBody(e:Endpoint,value:string,count:number):string{
  const quoted=JSON.stringify(value);
  const rendered=e.body.replace(/{{(query_json|url_json|query|url|count)}}/g,(_,key)=>{
    if(key==='count')return String(count);
    return key==='query'||key==='url'?quoted.slice(1,-1):quoted;
  });
  JSON.parse(rendered);return rendered;
}
function customUrl(e:Endpoint,search:boolean,value:string,count:number):string{
  let url=e.url.trim();
  validUrl(url);
  const mark=search?/{{(query|raw_query|count)}}/g:/{{(url|raw_url)}}/g;
  let expanded=false;
  url=url.replace(mark,(_,key)=>{
    expanded=true;
    return key==='count'?String(count):key.startsWith('raw_')?value:encodeURIComponent(value);
  });
  if(!expanded&&e.method==='GET'){
    const param=search?'q':'url';
    if(!new RegExp('[?&]'+param+'(?:=|&|$)').test(url)){
      url+=(url.includes('?')?'&':'?')+param+'='+encodeURIComponent(value);
    }
  }
  validUrl(url);
  return url;
}
export type WebIssue='deepKey'|'deepUrl'|'searchRequired'|'searchUrl'|'searchHeaders'|'fetchRequired'|'fetchUrl'|'fetchHeaders'|'body'|'save';
export function webIssue(error:Error):WebIssue{
  switch(error.message){
    case 'deepKey':case 'deepUrl':case 'searchRequired':case 'searchUrl':case 'searchHeaders':
    case 'fetchRequired':case 'fetchUrl':case 'fetchHeaders':case 'body':return error.message;
    default:return 'save';
  }
}
const defaultDeep='https://api.deepseek.com';
function deepBase(raw:string):string{
  const base=(raw.trim()||defaultDeep).replace(/\/+$/,'').replace(/\/anthropic(?:\/v1)?$/i,'');
  validUrl(base);
  if(base.includes('?')||/[{}]/.test(base))throw Error('deepUrl');
  return base;
}
function usesDeep(settings:ToolSettings):boolean{
  return settings.search.backend==='deepseek'||settings.fetch.backend==='deepseek';
}
function validate(settings:ToolSettings,linked:boolean):void{
  if(settings.browserToolsEnabled!==undefined&&typeof settings.browserToolsEnabled!=='boolean')throw Error('INVALID_TOOL');
  if(!Array.isArray(settings.disabled)||!settings.disabled.every(n=>typeof n==='string'))throw Error('INVALID_TOOL');
  if(usesDeep(settings)){
    if(!settings.deepKey.trim()&&!linked)throw Error('deepKey');
    try{deepBase(settings.deepUrl);}catch(_){throw Error('deepUrl');}
    if(/[\r\n]/.test(settings.deepKey))throw Error('deepKey');
  }
  for(const e of [settings.search,settings.fetch]){
    if(!['builtin','deepseek','custom'].includes(e.backend))throw Error('INVALID_BACKEND');
    if(e.backend!=='custom')continue;
    const search=e===settings.search;
    if(!e.url.trim())throw Error(search?'searchRequired':'fetchRequired');
    try{customUrl(e,search,search?'eta':'https://example.com',5);}
    catch(_){throw Error(search?'searchUrl':'fetchUrl');}
    try{headers(e,e.key);}catch(_){throw Error(search?'searchHeaders':'fetchHeaders');}
    if(e.method==='POST'){
      try{renderBody(e,'example',5);}catch(_){throw Error('body');}
    }else if(e.method!=='GET')throw Error('INVALID_METHOD');
  }
}
interface DeepLink {base:string;key:string;}
function unavailableTools():string[]{
  return projectToolSections({reminders:true,images:true,memory:true,roles:true,workspace:true},true)
    .flatMap(section=>section.groups.flatMap(group=>group.entries.map(item=>item.name)));
}
export class ToolSettingsStore {
  private current=toolDefaults();
  credentialsLost=false;
  loadFailed=false;
  private alias='';
  private tail:Promise<void>=Promise.resolve();
  constructor(private storage:ProfileStorage,private secrets:SecretStorage,private uuid:()=>string,
    private profiles?:ProfileRepository){}
  // Read the current provider only for a selected DeepSeek service. Never copy a
  // provider secret into the settings document, UI, or a different service.
  private async linked(base:string):Promise<DeepLink|undefined>{
    const repo=this.profiles;
    if(!repo)return undefined;
    const rows=repo.document.profiles.filter(p=>p.isEnabled!==false&&
      resolveProviderSource(p.id,p.baseUrl,p.protocol)==='deepseek');
    rows.sort((a,b)=>Number(b.id==='builtin-deepseek')-Number(a.id==='builtin-deepseek'));
    for(const row of rows){
      try{
        const current=deepBase(row.baseUrl);
        if(!row.baseUrl.trim()||!row.hasApiKey&&!row.secretRef)continue;
        if(base.trim()&&base.trim()!==defaultDeep&&deepBase(base)!==current)continue;
        const ref=row.secretRef;
        const key=(await repo.key(row)).trim();
        if(!key||/[\r\n]/.test(key))continue;
        if(!repo.document.profiles.some(p=>p.id===row.id&&p.isEnabled!==false&&p.secretRef===ref&&
            p.baseUrl===row.baseUrl))continue;
        return {base:current,key};
      }catch(_){/* No cross-provider fallback to arbitrary destinations. */}
    }
    return undefined;
  }
  async hasProvider(base:string):Promise<boolean>{return !!await this.linked(base);}
  async resolvedRuntime():Promise<ToolSettings>{
    const config=this.runtime();
    if(!this.browserEnabled||!usesDeep(config)||config.deepKey.trim())return config;
    const provider=await this.linked(config.deepUrl);
    if(provider){config.deepKey=provider.key;config.deepUrl=provider.base;}
    else{
      if(config.search.backend==='deepseek')config.disabled.push('web_search');
      if(config.fetch.backend==='deepseek')config.disabled.push('web_fetch');
    }
    return config;
  }
  get browserEnabled():boolean{
    return !this.loadFailed&&!this.credentialsLost&&this.current.browserToolsEnabled!==false;
  }
  get webEnabled():boolean{
    return this.browserEnabled&&(!this.current.disabled.includes('web_search')||!this.current.disabled.includes('web_fetch'));
  }
  disabledTools():string[]{
    if(this.loadFailed)return unavailableTools();
    if(this.current.browserToolsEnabled!==false)return [...this.current.disabled];
    return [...new Set([...this.current.disabled,'web_search','web_fetch','browser_use'])];
  }
  // Forms always edit the user's individual choices, including while the whole group is switched off.
  snapshot():ToolSettings{
    const value=copy(this.current);
    if(this.loadFailed)value.disabled=unavailableTools();
    return value;
  }
  setBrowserEnabled(enabled:boolean):Promise<void>{
    const write=this.tail.then(async()=>{
      if(this.loadFailed||this.credentialsLost)throw Error('NOT_LOADED');
      const settings=copy(this.current);
      settings.browserToolsEnabled=enabled;
      // A group toggle must not resolve, rotate or overwrite the endpoint credentials.
      settings.deepKey=settings.search.key=settings.fetch.key=settings.search.headers=settings.fetch.headers='';
      await this.storage.write(JSON.stringify({alias:this.alias,settings}));
      this.current.browserToolsEnabled=enabled;
    });
    this.tail=write.catch(()=>{});return write;
  }
  runtime():ToolSettings{
    const copy=this.snapshot();
    copy.disabled=this.disabledTools();
    if(this.credentialsLost)copy.disabled=[...new Set([...copy.disabled,'web_search','web_fetch'])];
    return copy;
  }
  async load():Promise<void>{
    try{await this.read();this.loadFailed=false;}
    catch(error){this.loadFailed=true;throw error;}
  }
  private async read():Promise<void>{
    const raw=await this.storage.read();
    if(!raw){this.current=toolDefaults();this.alias='';this.credentialsLost=false;return;}
    const {alias,settings}=JSON.parse(raw) as {alias:string;settings:ToolSettings};
    if(alias){
      if(!/^pang-web-[a-z0-9-]+$/i.test(alias))throw Error('INVALID_ALIAS');
      let keys:string[]=[];
      try{keys=JSON.parse(await this.secrets.get(alias)) as string[];}catch(_){keys=[];}
      if(!Array.isArray(keys)||keys.length!==5||!keys.every(k=>typeof k==='string')){
        if(!Array.isArray(settings.disabled)||!settings.disabled.every(k=>typeof k==='string')||!settings.search||!settings.fetch)
          throw Error('INVALID_TOOL');
        settings.deepKey=settings.search.key=settings.fetch.key=settings.search.headers=settings.fetch.headers='';
        this.current=settings;this.credentialsLost=true;this.alias=alias;return;
      }
      [settings.deepKey,settings.search.key,settings.search.headers,settings.fetch.key,settings.fetch.headers]=keys;
    }
    // A provider may not be loaded yet at startup. Resolve its current key at use time.
    validate(settings,true);this.current=settings;this.alias=alias;this.credentialsLost=false;
  }
  save(value:ToolSettings):Promise<void>{
    const next=copy(value);
    const write=this.tail.then(async()=>{
      if(this.loadFailed)throw Error('NOT_LOADED');
      // An editor opened during a pending switch write can still hold the prior group value.
      if(this.current.browserToolsEnabled!==undefined)next.browserToolsEnabled=this.current.browserToolsEnabled;
      const linked=usesDeep(next)&&!next.deepKey.trim()&&await this.hasProvider(next.deepUrl);
      validate(next,linked);
      const settings=copy(next),previous=this.alias;
      const keys=[settings.deepKey,settings.search.key,settings.search.headers,settings.fetch.key,settings.fetch.headers];
      const alias=keys.some(Boolean)?'pang-web-'+this.uuid():'';
      settings.deepKey=settings.search.key=settings.search.headers=settings.fetch.key=settings.fetch.headers='';
      if(alias)await this.secrets.put(alias,JSON.stringify(keys));
      try{await this.storage.write(JSON.stringify({alias,settings}));}
      catch(error){if(alias)await this.secrets.remove(alias).catch(()=>{});throw error;}
      this.current=next;this.alias=alias;this.credentialsLost=false;
      if(previous)await this.secrets.remove(previous).catch(()=>{});
    });
    this.tail=write.catch(()=>{});return write;
  }
}
function resolve(root:unknown,path:string):unknown{
  let node=root;
  for(const part of path.replace(/^\$\.?/,'').split('.').filter(Boolean)){
    if(!node||typeof node!=='object'||!Object.prototype.hasOwnProperty.call(node,part))return undefined;
    node=(node as Record<string,unknown>)[part];
  }
  return node;
}
export async function remoteWeb(http:HttpTransport,settings:ToolSettings,kind:'search'|'fetch',value:string,count:number,control:RunControl):Promise<ToolResult>{
  const original=value;
  const search=kind==='search',deep=settings[kind].backend==='deepseek';
  const e=deep?endpoint(search):settings[kind];
  const key=deep?settings.deepKey:e.key;
  let url=e.url;
  if(deep){
    if(!key.trim())return {ok:false,code:'SEARCH_AUTH_FAILED',message:'请检查搜索服务凭据与授权'};
    const base=deepBase(settings.deepUrl);
    url=base.endsWith('/tools/'+kind)?base:base+(/\/tools$/.test(base)?'/':base.endsWith('/v1')?'/tools/':'/v1/tools/')+kind;
    if(search)value=prefix(value.trim(),128);
  }else{
    url=customUrl(e,search,value,count);
  }
  const h=headers(e,key.trim());validUrl(url);control.check();
  try{
    const raw=e.method==='GET'?await http.get!(url,h):await http.post(url,h,deep&&search?JSON.stringify({query:value,count,need_content:false}):renderBody(e,value,count));
    control.check();
    if(raw.length>2*1024*1024)throw Error('LIMIT');
    const root:unknown=JSON.parse(raw);
    const result=resolve(root,e.path);
    const secretValues=Object.values(h).concat(key).filter(Boolean);
    const clean=(v:unknown)=>typeof v==='string'?redactSecrets(v,secretValues):'';
    if(!search){
      const text=clean(result);if(!text.trim())throw Error('CONTENT');
      const title=clean(resolve(root,e.title)).trim();
      return {ok:true,data:{url:value,title:prefix(title,512),title_truncated:title.length>512,text}};
    }
    if(!Array.isArray(result))throw Error('RESULTS');
    return configuredSearch(result,e,(row,path)=>{
      const item=resolve(row,path);
      return typeof item==='number'?String(item):clean(item).trim();
    },deep?'deepseek':'custom',value,count,value!==original,control);
  }catch(error){
    control.check();
    if(search&&error instanceof Error&&/\bHTTP (401|403)\b/.test(error.message))return {ok:false,code:'SEARCH_AUTH_FAILED',message:'请检查搜索服务凭据与授权'};
    return {ok:false,code:'WEB_SERVICE_ERROR',message:'网页服务请求失败，请检查地址、凭据与返回字段'};
  }
}
