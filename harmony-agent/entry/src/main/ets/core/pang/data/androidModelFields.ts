// Ported from data/db/ProviderEntities.kt (ProviderJson), data/model/{CustomBody,ApiProtocol,Reasoning}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { JsonObject, object, REASONING_EFFORTS, ReasoningEffort } from '../../eta/protocol/providerTypes';
import { catalogReasoningField, sameCatalogOrigin } from '../../eta/catalogRouting';
import { parseBoundedLocalJson } from '../../import/boundedLocalJson';
import type { ModelMetadata } from '../../modelMetadata';
import type { ModelProtocol } from '../../protocols';
import { bodyChunks, parseBody, RequestBodies } from '../model/customBody';

export const BODY_FAILURE='BACKUP_REQUEST_BODY_UNSUPPORTED';
export const OVERRIDE_FAILURE='BACKUP_MODEL_OVERRIDE_UNSUPPORTED';
function incompatible():never{throw Error(OVERRIDE_FAILURE);}
function field(raw:unknown,empty:string):unknown{
  if(raw===undefined||raw===null)return JSON.parse(empty);
  if(typeof raw!=='string')return incompatible();
  return parseBoundedLocalJson(raw,25000);
}
function verifyNumbers(value:unknown):void{
  if(typeof value==='number'&&(!Number.isFinite(value)||(Number.isInteger(value)&&!Number.isSafeInteger(value))))throw Error(BODY_FAILURE);
  if(value&&typeof value==='object')for(const child of Object.values(value))verifyNumbers(child);
}
/** Android serializes a List<CustomBody> inside a string. Values are JSON elements, not quoted JSON. */
function decodeBody(raw:unknown):string{
  const entries=field(raw,'[]');
  if(!Array.isArray(entries))throw Error(BODY_FAILURE);
  const values=new Map<string,unknown>();
  for(const entry of entries){
    const item=object(entry);
    if(!item||typeof item.key!=='string'||values.has(item.key)||!Object.prototype.hasOwnProperty.call(item,'value'))throw Error(BODY_FAILURE);
    verifyNumbers(item.value);
    values.set(item.key,item.value);
  }
  if(!values.size)return '';
  const json=JSON.stringify(Object.fromEntries(values));
  parseBody(json);return json;
}
export function encodeBody(raw?:string):string{
  try{
    const entries=Object.entries(parseBody(raw)).map(([key,value])=>({key,value}));
    const encoded=JSON.stringify(entries);
    // A successful export must be accepted by the same Android and Harmony decoders.
    decodeBody(encoded);return encoded;
  }catch(_){throw Error(BODY_FAILURE);}
}
export function stageBodies(provider:JsonObject,models:JsonObject[],secrets:Map<string,string>,uuid:()=>string):RequestBodies & {bodyRefs?:string[]}{
  try{
    const customBody=decodeBody(provider.customBodyJson);
    const modelBodies=models.map(m=>({id:m.modelId as string,json:decodeBody(m.customBodyJson)})).filter(m=>!!m.json);
    const chunks=bodyChunks({customBody,modelBodies});
    if(!chunks.length)return {};
    const prefix='model-body-'+uuid()+'-';
    const bodyRefs=chunks.map((text,index)=>{
      const alias=prefix+index;
      if(secrets.has(alias))throw Error(BODY_FAILURE);
      secrets.set(alias,text);return alias;
    });
    return {customBody,modelBodies,bodyRefs};
  }catch(_){throw Error(BODY_FAILURE);}
}
const wire:Record<ModelProtocol,string>={chat_completions:'openai_chat_completions',responses:'openai_responses',
  anthropic:'anthropic_messages',gemini:'gemini_generate_content'};
function apiProtocol(value:unknown):ModelProtocol|undefined{
  if(value==null||value==='')return undefined;
  if(typeof value!=='string')return incompatible();
  const api=(Object.keys(wire) as ModelProtocol[]).find(key=>wire[key]===value.trim().toLowerCase());
  return api||incompatible();
}
function effort(value:unknown):ReasoningEffort{
  if(typeof value!=='string')return incompatible();
  const raw=value.trim().toLowerCase();
  if(raw==='none')return 'off';
  if(['extra_high','extra-high','x-high'].includes(raw))return 'xhigh';
  return REASONING_EFFORTS.find(e=>e===raw)||incompatible();
}
function capabilities(raw:unknown):JsonObject|undefined{
  const decoded=field(raw,'null');if(decoded===null)return undefined;
  const result=object(decoded);if(!result)return incompatible();
  const options=result.supportedEfforts??[];
  if(!Array.isArray(options))return incompatible();
  for(const name of ['mandatory','canDisable','supportsBudget','supportsMaxTokens','defaultEnabled']){
    if(result[name]!=null&&typeof result[name]!=='boolean')return incompatible();
  }
  return {...result,supportedEfforts:options.map(effort),defaultEffort:result.defaultEffort==null?result.defaultEffort:effort(result.defaultEffort)};
}
export function androidModelFields(m:JsonObject,baseUrl:string,generateContent:boolean):JsonObject{
  try{
    const headers=field(m.customHeadersJson,'[]');
    if(!Array.isArray(headers)||headers.length)return incompatible();
    const protocolOverride=apiProtocol(m.apiProtocolOverride)??(generateContent?'gemini':undefined);
    const baseUrlOverride=m.baseUrlOverride||undefined;
    if(baseUrlOverride&&(typeof baseUrlOverride!=='string'||!sameCatalogOrigin(baseUrl,baseUrlOverride)))return incompatible();
    if(m.reasoningField&&!catalogReasoningField(m.reasoningField))return incompatible();
    for(const key of ['contextWindowOverride','maxOutputTokensOverride']){
      const n=m[key];
      if(n!=null&&(typeof n!=='number'||!Number.isInteger(n)||n<=0||n>2147483647))return incompatible();
    }
    if(m.reasoningOverride!=null&&typeof m.reasoningOverride!=='boolean')return incompatible();
    return {protocolOverride,geminiGenerateContent:protocolOverride==='gemini',baseUrlOverride,
      contextWindow:m.contextWindowOverride??m.contextWindow,catalogContextWindow:m.contextWindow,
      contextWindowOverride:m.contextWindowOverride,
      reasoningCapabilities:capabilities(m.reasoningCapabilitiesJson),
      reasoningCapabilitiesOverride:capabilities(m.reasoningCapabilitiesOverrideJson)};
  }catch(_){return incompatible();}
}
export function exportModelFields(m:ModelMetadata|undefined,baseUrl:string,generateContent:boolean):JsonObject{
  if(m?.baseUrlOverride&&!sameCatalogOrigin(baseUrl,m.baseUrlOverride))return incompatible();
  if(m?.protocolOverride==='gemini'&&m.geminiGenerateContent!==true)return incompatible();
  const override=!!m?.contextWindowOverride||!!m?.catalogContextWindow&&m.catalogContextWindow!==m.contextWindow;
  return {contextWindow:m?.catalogContextWindow??(override?null:m?.contextWindow??null),contextWindowOverride:override?m?.contextWindow??null:null,
    maxOutputTokens:m?.maxOutputTokens??null,maxOutputTokensOverride:m?.maxOutputTokensOverride??null,
    apiProtocolOverride:generateContent&&m?.protocolOverride==='gemini'?null:m?.protocolOverride?wire[m.protocolOverride]:null,baseUrlOverride:m?.baseUrlOverride??null,
    reasoningCapabilitiesJson:JSON.stringify(m?.reasoningCapabilities??null),
    reasoningCapabilitiesOverrideJson:JSON.stringify(m?.reasoningCapabilitiesOverride??null),reasoningField:m?.reasoningField??null};
}
