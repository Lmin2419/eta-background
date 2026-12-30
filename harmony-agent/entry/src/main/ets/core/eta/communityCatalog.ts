// Ported from app/src/main/kotlin/io/github/mangi/eta/data/provider/CommunityCatalog.kt,
// data/repository/CommunityCatalogRepository.kt, ui/app/CommunityCatalogStore.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { utf8Size } from './searchSuggestionsBudget';
import { ModelDraft, emptyModelDraft } from '../modelForm';
import { ModelProtocol, protocolName } from '../protocols';
import { ModelReasoningCapabilities, REASONING_EFFORTS } from './protocol/providerTypes';
import { catalogReasoningField, safeChatBaseUrl, sameCatalogOrigin } from './catalogRouting';
export { safeChatBaseUrl } from './catalogRouting';
export type CommunityCatalogSource='snapshot'|'cache'|'online';
export interface CommunityCatalogModel {modelId:string;displayName:string;protocolOverride?:ModelProtocol;baseUrlOverride?:string;maxOutputTokens?:number;reasoningCapabilities?:ModelReasoningCapabilities;reasoningField?:string;contextWindow:number;inputModalities:string[];releaseDate:string|null;reasoning:boolean;structuredOutput:boolean|null;supportsTemperature:boolean|null}
export interface CommunityCatalogProvider {id:string;name:string;baseUrl:string;protocol:ModelProtocol;models:CommunityCatalogModel[]}
export interface CommunityCatalog {providers:CommunityCatalogProvider[];source:CommunityCatalogSource;fetchedAt:number|null}
function object(value:unknown):Record<string,unknown>|null{return value!==null&&typeof value==='object'&&!Array.isArray(value)?value as Record<string,unknown>:null;}
function strings(value:unknown):string[]{return Array.isArray(value)?value.filter(v=>typeof v==='string'&&v.trim()).map(v=>(v as string).toLowerCase()):[];}
function string(value:unknown):string{return typeof value==='string'?value:'';}
function npmProtocol(npm:string):ModelProtocol|undefined{
  switch(npm.trim()){
    case '@ai-sdk/openai':return 'responses';
    case '@ai-sdk/anthropic':return 'anthropic';
    case '@ai-sdk/openai-compatible':return 'chat_completions';
    case '@ai-sdk/google':return 'gemini';
    default:return undefined;
  }
}
function positive(value:unknown):number|undefined{
  return typeof value==='number'&&Number.isInteger(value)&&value>0&&value<=2147483647?value:undefined;
}
function reasoningOptions(raw:unknown,protocol:ModelProtocol):ModelReasoningCapabilities|undefined{
  if(!Array.isArray(raw))return undefined;
  let canDisable=false,supportsBudget=false,maxBudgetTokens:number|null=null;
  const efforts=new Set<string>();
  for(const item of raw){
    const option=object(item);if(!option)continue;
    switch(string(option.type).trim().toLowerCase()){
      case 'toggle':canDisable=true;break;
      case 'effort':
        for(const e of strings(option.values).map(v=>v.trim())){
          if(e==='none'||e==='off')canDisable=true;
          else if(e!=='default'&&!(protocol==='anthropic'&&e==='minimal'))efforts.add(['x-high','extra_high','extra-high'].includes(e)?'xhigh':e);
        }
        break;
      case 'budget_tokens':
        supportsBudget=true;
        const max=positive(option.max);if(max)maxBudgetTokens=Math.max(maxBudgetTokens||0,max);
        break;
    }
  }
  return {supportedEfforts:REASONING_EFFORTS.filter(e=>efforts.has(e)),defaultEnabled:true,canDisable,mandatory:!canDisable,supportsBudget,maxBudgetTokens};
}
export function catalogProtocols(provider:CommunityCatalogProvider|null):ModelProtocol[]{
  if(!provider)return [];
  const used=new Set(provider.models.map(m=>m.protocolOverride||provider.protocol));
  const protocols:ModelProtocol[]=[provider.protocol,'chat_completions','responses','anthropic','gemini'];
  return protocols.filter((p,i)=>used.has(p)&&protocols.indexOf(p)===i);
}
export function catalogProtocolNames(provider:CommunityCatalogProvider|null):string{
  return catalogProtocols(provider).map(p=>protocolName(p)).join(' · ');
}
export function catalogProtocolLabel(protocol:ModelProtocol):string{
  return {chat_completions:'Chat',responses:'Responses',anthropic:'Messages',gemini:'Gemini'}[protocol];
}
export function protocolCount(provider:CommunityCatalogProvider|null,protocol:ModelProtocol):number{
  return provider?.models.filter(m=>(m.protocolOverride||provider.protocol)===protocol).length||0;
}
export function parseCommunityCatalog(raw:string,source:CommunityCatalogSource,fetchedAt:number|null=null):CommunityCatalog{
  const root=object(JSON.parse(raw));if(!root)throw Error('目录格式无效');const providers:CommunityCatalogProvider[]=[];
  for(const [id,value]of Object.entries(root)){
    const item=object(value);if(!item||!/^[a-z0-9][a-z0-9_-]{0,79}$/.test(id))continue;
    const pinned=id==='xai'?'https://api.x.ai/v1':id==='mistral'?'https://api.mistral.ai/v1':'';
    const protocol=id==='xai'?'responses':id==='mistral'?'chat_completions':npmProtocol(string(item.npm));
    const baseUrl=safeChatBaseUrl(pinned||string(item.api));if(!baseUrl||!protocol)continue;
    const sourceModels=object(item.models);if(!sourceModels)continue;const models:CommunityCatalogModel[]=[];
    for(const [modelId,v]of Object.entries(sourceModels)){
      const row=object(v);if(!row||!modelId.trim()||modelId.length>200||/[\u0000-\u001f\u007f-\u009f]/.test(modelId))continue;
      let effective=protocol,baseUrlOverride:string|undefined;
      if('provider' in row){
        const override=object(row.provider);if(!override)continue;
        const npm=string(override.npm).trim(),api=string(override.api).trim(),shape=string(override.shape).trim().toLowerCase();
        if(npm){const candidate=npmProtocol(npm);if(!candidate)continue;effective=candidate;}
        if(effective==='chat_completions'||effective==='responses'){
          if(shape==='responses')effective='responses';
          if(shape==='completions')effective='chat_completions';
        }
        if(api){
          const target=safeChatBaseUrl(api);
          if(pinned||!target||!sameCatalogOrigin(baseUrl,target))continue;
          if(target!==baseUrl)baseUrlOverride=target;
        }
      }
      if(['alpha','deprecated','retired','removed'].includes(string(row.status).toLowerCase())||row.tool_call!==true)continue;
      const modes=object(row.modalities),limit=object(row.limit);if(!modes||!limit)continue;
      const input=strings(modes.input),output=strings(modes.output),context=limit.context;
      if(!input.includes('text')||output.length!==1||output[0]!=='text'||typeof context!=='number'||!Number.isInteger(context)||context<1||context>2147483647)continue;
      const date=string(row.release_date);models.push({modelId,
        protocolOverride:effective!==protocol?effective:undefined,baseUrlOverride,maxOutputTokens:positive(limit.output),
        reasoningCapabilities:row.reasoning===true?reasoningOptions(row.reasoning_options,effective):undefined,
        reasoningField:catalogReasoningField(object(row.interleaved)?.field),displayName:string(row.name).trim().slice(0,120)||modelId,contextWindow:context,inputModalities:input,releaseDate:/^\d{4}-\d{2}(-\d{2})?$/.test(date)?date:null,reasoning:row.reasoning===true,structuredOutput:typeof row.structured_output==='boolean'?row.structured_output:null,supportsTemperature:typeof row.temperature==='boolean'?row.temperature:null});
    }
    const compare=(a:string,b:string)=>a<b?-1:a>b?1:0;models.sort((a,b)=>compare(b.releaseDate||'',a.releaseDate||'')||compare(a.displayName,b.displayName));
    if(models.length)providers.push({id,protocol,name:string(item.name).trim().slice(0,120)||id,baseUrl,models});
  }
  providers.sort((a,b)=>a.name<b.name?-1:a.name>b.name?1:a.id<b.id?-1:a.id>b.id?1:0);
  if(!providers.length)throw Error('目录中没有可导入的对话提供商');return {providers,source,fetchedAt};
}
export function newCommunityProvider(selection:CommunityCatalogProvider,modelIds:string[]):ModelDraft{
  const ids=new Set(modelIds);if(!ids.size)throw Error('请至少选择一个模型');const models=selection.models.filter(m=>ids.has(m.modelId));if(models.length!==ids.size)throw Error('选中的模型已不在目录中，请重新选择');
  return {...emptyModelDraft(),name:selection.name,baseUrl:selection.baseUrl,protocol:selection.protocol,geminiGenerateContent:selection.protocol==='gemini'?true:undefined,isEnabled:false,apiKey:'',model:models[0].modelId,models:models.map(m=>m.modelId),metadata:models.map((m,sortOrder)=>({
    id:m.modelId,name:m.displayName,contextWindow:m.contextWindow,vision:m.inputModalities.includes('image'),source:'catalog',sortOrder,
    protocolOverride:m.protocolOverride,baseUrlOverride:m.baseUrlOverride,geminiGenerateContent:(m.protocolOverride||selection.protocol)==='gemini'?true:undefined,maxOutputTokens:m.maxOutputTokens,
    inputModalities:m.inputModalities.slice(),toolCall:true,reasoning:m.reasoning,reasoningField:m.reasoningField,
    reasoningCapabilities:m.reasoningCapabilities,structuredOutput:m.structuredOutput??undefined,supportsTemperature:m.supportsTemperature??undefined
  }))};
}
export interface CatalogCache {raw:string;fetchedAt:number}
export interface CommunityCatalogPort {readCache():Promise<CatalogCache|null>;readSnapshot():Promise<string>;fetch():Promise<string>;writeCache(cache:CatalogCache):Promise<void>;cancel():void;}
// CommunityCatalogRepository.kt applies the same byte budget to the inflated
// asset, the cache and a network response. Harmony's HTTP default is smaller.
export const CATALOG_JSON_BYTES=16*1024*1024;
export type CatalogFailureKind='http'|'timeout'|'host'|'ssl'|'size'|'format'|'io'|'generic';
export class CatalogFailure extends Error {
  kind:CatalogFailureKind;
  status:number;
  constructor(kind:CatalogFailureKind,status=0){
    super('catalog '+kind);this.kind=kind;this.status=status;
  }
}
export function catalogNetworkFailure(code:number):CatalogFailure{
  switch(code){
    case 2300006: return new CatalogFailure('host');
    case 2300028: return new CatalogFailure('timeout');
    case 2300035: case 2300058: case 2300059: case 2300060: case 2300077: case 2300090:
      return new CatalogFailure('ssl');
    case 2300063: return new CatalogFailure('size');
    default:return new CatalogFailure(code>=2300000&&code<2400000?'io':'generic');
  }
}
function readCatalog(raw:string,source:CommunityCatalogSource,at:number|null):CommunityCatalog{
  if(raw.length>CATALOG_JSON_BYTES||raw.length>CATALOG_JSON_BYTES/3&&utf8Size(raw)>CATALOG_JSON_BYTES)
    throw new CatalogFailure('size');
  try{return parseCommunityCatalog(raw,source,at);}
  catch(_){throw new CatalogFailure('format');}
}
function catalogIssue(error:unknown,otherwise:CatalogFailureKind):CatalogFailure{
  return error instanceof CatalogFailure?error:new CatalogFailure(otherwise);
}
export class CommunityCatalogRepository {
  constructor(private port:CommunityCatalogPort,private now:()=>number=Date.now,
      private report:(stage:string,detail:string)=>void=()=>{}){}
  private fail(stage:string,e:unknown,fallback:CatalogFailureKind):CatalogFailure{
    const issue=catalogIssue(e,fallback);
    this.report(stage,issue.kind+(issue.status?' '+String(issue.status):''));
    return issue;
  }
  async loadLocal():Promise<CommunityCatalog>{
    try{
      const cache=await this.port.readCache();
      if(cache)return readCatalog(cache.raw,'cache',cache.fetchedAt);
    }catch(e){this.fail('catalog.cache.read',e,'io');}
    try{return readCatalog(await this.port.readSnapshot(),'snapshot',null);}
    catch(e){throw this.fail('catalog.snapshot.read',e,'io');}
  }
  async refresh():Promise<CommunityCatalog>{
    let raw:string;
    try{raw=await this.port.fetch();}
    catch(e){throw this.fail('catalog.online.fetch',e,'generic');}
    const at=this.now();
    let value:CommunityCatalog;
    try{value=readCatalog(raw,'online',at);}
    catch(e){throw this.fail('catalog.online.parse',e,'format');}
    try{await this.port.writeCache({raw,fetchedAt:at});}
    catch(e){throw this.fail('catalog.cache.write',e,'io');}
    return value;
  }
  cancel():void{this.port.cancel();}
}
export interface CatalogInfo {source:CommunityCatalogSource;fetchedAt:number|null;providerCount:number}
export interface CommunityCatalogState {info?:CatalogInfo;catalog:CommunityCatalog|null;loading:boolean;refreshing:boolean;loadError:boolean;loadFailure?:CatalogFailureKind;refreshError:string;failureKind?:CatalogFailureKind;httpStatus?:number;importing:boolean;query:string;modelQuery:string;protocolFilter?:ModelProtocol;selectedIds:string[];selection:CommunityCatalogProvider|null;importError:string;importIssue?:'expired'|'busy'|'write'}
export function emptyCatalogState():CommunityCatalogState{return{catalog:null,loading:false,refreshing:false,loadError:false,refreshError:'',importing:false,query:'',modelQuery:'',selectedIds:[],selection:null,importError:''};}
export class CommunityCatalogStore {
  state=emptyCatalogState();private loadJob:Promise<void>|undefined;private refreshJob:Promise<void>|undefined;private lastAutomaticAttempt:number|null=null;
  constructor(private repository:CommunityCatalogRepository,private add:(draft:ModelDraft)=>Promise<string>,private changed:()=>void,private now:()=>number=Date.now){}
  snapshot():CommunityCatalogState{
    const catalog=this.state.catalog;
    const info:CatalogInfo|undefined=catalog?{source:catalog.source,fetchedAt:catalog.fetchedAt,providerCount:catalog.providers.length}:undefined;
    return {...this.state,info,selectedIds:this.state.selectedIds.slice()};
  }
  beginVisit():void{
    // Android keeps the query on the current route, not on the shared catalog.
    this.state.query='';
    this.resetSelection(null);
  }
  async openCatalog():Promise<void>{
    await this.ensureLoaded();
    const now=this.now(),c=this.state.catalog;
    const stale=!c||c.source==='snapshot'||c.fetchedAt===null||c.fetchedAt>now||now-c.fetchedAt>=86400000;
    if(stale&&(this.lastAutomaticAttempt===null||now<this.lastAutomaticAttempt||now-this.lastAutomaticAttempt>=3600000)){
      this.lastAutomaticAttempt=now;void this.refresh();
    }
  }
  async ensureLoaded():Promise<void>{
    if(this.state.catalog)return;
    if(this.loadJob)return this.loadJob;
    this.loadJob=(async()=>{
      this.state.loading=true;this.state.loadError=false;this.state.loadFailure=undefined;this.changed();
      try{
        const local=await this.repository.loadLocal();
        if(!this.state.catalog)this.state.catalog=local;
      }catch(e){
        if(!this.state.catalog){this.state.loadError=true;this.state.loadFailure=catalogIssue(e,'io').kind;}
      }finally{this.state.loading=false;this.loadJob=undefined;this.changed();}
    })();
    return this.loadJob;
  }
  async refresh():Promise<void>{
    if(this.refreshJob)return this.refreshJob;
    this.refreshJob=(async()=>{
      this.state.refreshing=true;this.state.refreshError='';this.state.failureKind=undefined;
      this.state.httpStatus=undefined;this.changed();
      try{
        this.state.catalog=await this.repository.refresh();this.state.loadError=false;this.state.loadFailure=undefined;
      }catch(e){
        const issue=catalogIssue(e,'generic');
        this.state.failureKind=issue.kind;this.state.httpStatus=issue.status;
        this.state.refreshError=this.state.catalog?'在线目录更新失败，仍可使用当前目录':'在线目录更新失败';
      }finally{this.state.refreshing=false;this.refreshJob=undefined;this.changed();}
    })();
    return this.refreshJob;
  }
  search(query:string):void{this.state.query=query;this.changed();}
  providers():CommunityCatalogProvider[]{const q=this.state.query.trim().toLowerCase();return this.state.catalog?.providers.filter(p=>[p.name,p.id,p.baseUrl,catalogProtocolNames(p),...catalogProtocols(p).map(catalogProtocolLabel)].some(v=>v.toLowerCase().includes(q)))||[];}
  private resetSelection(provider:CommunityCatalogProvider|null):void{
    this.state.selection=provider;this.state.selectedIds=[];this.state.modelQuery='';
    this.state.protocolFilter=undefined;this.state.importIssue=undefined;this.state.importError='';this.changed();
  }
  choose(id:string):void{
    const p=this.state.catalog?.providers.find(p=>p.id===id);
    this.resetSelection(p?{...p,models:p.models.map(m=>({...m,inputModalities:m.inputModalities.slice()}))}:null);
  }
  filterProtocol(value?:ModelProtocol):void{
    if(this.state.importing||value&&!catalogProtocols(this.state.selection).includes(value))return;
    this.state.protocolFilter=value;this.changed();
  }
  searchModels(query:string):void{this.state.modelQuery=query;this.changed();}
  models():CommunityCatalogModel[]{const q=this.state.modelQuery.trim().toLowerCase();return this.state.selection?.models.filter(m=>(!this.state.protocolFilter||(m.protocolOverride||this.state.selection?.protocol)===this.state.protocolFilter)&&[m.displayName,m.modelId].some(v=>v.toLowerCase().includes(q)))||[];}
  toggle(id:string):void{if(this.state.importing)return;this.state.selectedIds=this.state.selectedIds.includes(id)?this.state.selectedIds.filter(x=>x!==id):this.state.selectedIds.concat(id);this.changed();}
  selectVisible():void{if(this.state.importing)return;this.state.selectedIds=[...new Set([...this.state.selectedIds,...this.models().map(m=>m.modelId)])];this.changed();}
  clear():void{if(this.state.importing)return;this.state.selectedIds=[];this.changed();}
  async importProvider():Promise<string|null>{
    if(this.state.importing){
      this.state.importIssue='busy';this.state.importError='目录导入正在进行';this.changed();return null;
    }
    const selected=this.state.selection,ids=this.state.selectedIds.slice();
    if(!selected||!ids.length||ids.some(id=>!selected.models.some(model=>model.modelId===id))){
      this.state.importIssue='expired';this.state.importError='模型选择已失效，请重新选择';this.changed();return null;
    }
    this.state.importing=true;this.state.importIssue=undefined;this.state.importError='';this.changed();
    try{
      const id=await this.add(newCommunityProvider(selected,ids));
      // A new visit creates a new selection even if it uses the same provider id.
      if(this.state.selection!==selected)return null;
      this.state.importIssue=undefined;this.state.importError='';return id;
    }
    catch(_){
      if(this.state.selection===selected){this.state.importIssue='write';this.state.importError='保存提供商失败，请重试';}
      return null;
    }finally{
      this.state.importing=false;this.changed();
    }
  }
}

/** Restore the newer model records omitted by the original Chat Completions-only asset.
 * Both inputs are bundled files from the same pinned models.dev source, never user content. */
export function completeCatalogSnapshot(legacy:string,updates:string):string{
  const providers=JSON.parse(legacy),rows=JSON.parse(updates);
  for(const id of Object.keys(rows)){
    const p=rows[id];
    const models={...providers[id]?.models};
    for(const name of Object.keys(p.models))models[name]={...models[name],...p.models[name]};
    providers[id]={...p,models};
  }
  return JSON.stringify(providers);
}
