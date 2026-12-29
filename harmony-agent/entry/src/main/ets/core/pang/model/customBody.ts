// Ported from agent/model/CustomBodyFilter.kt, ui/pages/providers/ProviderModelsTab.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { utf8Size } from '../../eta/searchSuggestionsBudget';
import { object, JsonObject, CustomBody } from '../../eta/protocol/providerTypes';
import type { ModelSettings } from '../../model';
import type { SecretStorage } from '../../profiles';

const protectedKeys=new Set(['model','stream','messages','input','contents','instructions','system','system_instruction',
  'systemInstruction','tools','tool_choice','toolConfig','store','previous_response_id','stream_options',
  'previous_interaction_id','background','__proto__','constructor','prototype']);
const thinkingKeys=new Set(['thinking','thinking_budget','thinking_level','thinking_summaries','reasoning','reasoning_effort',
  'reasoning_budget','reasoning_max_tokens','enable_thinking','thinkingconfig','thinking_config']);
function thinking(key:string):boolean{return thinkingKeys.has(key.trim().toLowerCase().replace(/-/g,'_'));}
// CustomBodyFilter traverses both JSON arrays and maps. Inspect parsed
// values, never free text. Request filtering only touches the fresh parse.
function walkThinking(body:JsonObject,remove:boolean):boolean{
  let found=false;
  const pending:unknown[]=[body];
  while(pending.length){
    const item=pending.pop();
    if(Array.isArray(item)){for(const value of item)pending.push(value);continue;}
    const row=object(item);
    if(!row)continue;
    for(const key of Object.keys(row)){
      if(thinking(key)){
        found=true;
        if(!remove)return true;
        delete row[key];
      }else pending.push(row[key]);
    }
  }
  return found;
}
export interface ModelBody{id:string;json:string}
export interface RequestBodies{customBody?:string;modelBodies?:ModelBody[]}
type BodyIssueKind='size'|'json'|'object'|'blank'|'protected'|'number';
export class BodyIssue extends Error {
  readonly kind:BodyIssueKind;
  readonly key:string;
  constructor(kind:BodyIssueKind,message:string,key:string=''){
    super(message);
    this.kind=kind;
    this.key=key;
  }
}
export function parseBody(raw=''):JsonObject{
  if(typeof raw!=='string')throw new BodyIssue('json','自定义请求体不是合法的 JSON');
  const value=raw.trim();if(!value)return {};
  if(utf8Size(value)>16*1024)throw new BodyIssue('size','自定义请求体不能超过 16 KB');
  let parsed:unknown;
  try{parsed=JSON.parse(value);}catch(_){throw new BodyIssue('json','自定义请求体不是合法的 JSON');}
  const body=object(parsed);if(!body)throw new BodyIssue('object','自定义请求体必须是 JSON 对象（{...}）');
  for(const key of Object.keys(body)){
    if(!key.trim())throw new BodyIssue('blank','自定义请求体包含空字段名');
    if(protectedKeys.has(key.trim()))throw new BodyIssue('protected','字段“'+key.trim()+'”由系统管理，不能自定义',key.trim());
  }
  // The Android limit applies to the UTF-8 size of each JSON object.
  // Use a work list to validate numbers without consuming the call stack.
  const pending:unknown[]=[body];
  while(pending.length){
    const node=pending.pop();
    if(typeof node==='number'&&!Number.isFinite(node))throw new BodyIssue('number','自定义请求体中的数值超出范围');
    if(node&&typeof node==='object')for(const item of Object.values(node))pending.push(item);
  }
  return body;
}
export interface RequestBodySummary {count:number;issue?:BodyIssue;thinking:boolean}
export function requestBodySummary(raw:string):RequestBodySummary{
  try{
    const body=parseBody(raw);
    return {count:Object.keys(body).length,thinking:walkThinking(body,false)};
  }catch(error){
    return {count:0,thinking:false,issue:error instanceof BodyIssue?error:new BodyIssue('json','自定义请求体不是合法的 JSON')};
  }
}
export function customBodyError(raw:string):string{try{parseBody(raw);return '';}catch(e){return (e as Error).message;}}
export function hasThinkingKeys(raw:string):boolean{return requestBodySummary(raw).thinking;}
export function formattedBody(raw:string):string{
  const body=parseBody(raw),pretty=JSON.stringify(body,null,2);
  return !Object.keys(body).length?'':utf8Size(pretty)<=16384?pretty:raw;
}
export function outputOverride(value:string,baseline?:number):number|undefined{
  if(!value.trim())return undefined;
  const n=Number(value);
  if(!/^\d+$/.test(value.trim())||!Number.isSafeInteger(n)||n<=0||n>2147483647)throw Error('最大输出长度必须是正整数');
  return n===baseline?undefined:n;
}
export function requestBody(settings:ModelSettings):CustomBody[]{
  if(settings.purpose&&settings.purpose!=='chat')return [];
  const model=settings.modelBodies?.find(row=>row.id===settings.model);
  const merged={...parseBody(settings.customBody),...parseBody(model?.json)};
  const allow=settings.thinkingEnabled!==false&&(!settings.reasoningEffort||settings.reasoningEffort==='default');
  if(!allow)walkThinking(merged,true);
  const result:CustomBody[]=[];
  for(const [key,value] of Object.entries(merged))result.push({key,value});
  return result;
}
/** Extension values live in ASSET, like custom headers. Avoid splitting surrogate pairs between records. */
export function bodyChunks(values:RequestBodies):string[]{
  const customBody=values.customBody?.trim()||'',modelBodies:ModelBody[]=[];
  parseBody(customBody);
  for(const row of values.modelBodies||[]){
    if(!row.id||typeof row.id!=='string'||typeof row.json!=='string')throw Error('模型请求体无效');
    parseBody(row.json);if(row.json.trim())modelBodies.push({id:row.id,json:row.json.trim()});
  }
  if(!customBody&&!modelBodies.length)return [];
  const chunks:string[]=[];let part='',length=0;
  for(const character of JSON.stringify({customBody,modelBodies})){
    const size=utf8Size(character);
    if(length+size>1024){chunks.push(part);length=0;part='';}
    part+=character;length+=size;
  }
  if(part)chunks.push(part);return chunks;
}
export function bodyReferences(value:unknown):string[]|undefined{
  if(value===undefined)return undefined;
  if(!Array.isArray(value)||!value.length||value.some(ref=>typeof ref!=='string'||!/^model-body-[a-zA-Z0-9_-]+$/.test(ref)))throw Error('请求体安全引用无效');
  return value.slice();
}
export async function readBodies(secrets:SecretStorage,refs:string[]):Promise<RequestBodies>{
  try{
    let joined='';
    for(const ref of refs){const text=await secrets.get(ref);if(!text||utf8Size(text)>1024)throw Error();joined+=text;}
    const draft=JSON.parse(joined) as RequestBodies;
    if(!Array.isArray(draft.modelBodies)||typeof draft.customBody!=='string')throw Error();
    bodyChunks(draft);return {customBody:draft.customBody,modelBodies:draft.modelBodies};
  }catch(_){throw Error('无法读取安全存储里的自定义请求体');}
}
