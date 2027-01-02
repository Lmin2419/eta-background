// Ported from app/src/main/kotlin/io/github/mangi/eta/data/provider/GeminiModelCapabilities.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { geminiReasoningCapabilities,normalizedGeminiId } from './reasoningCapabilityResolver';
import type { ModelReasoningCapabilities } from './protocol/providerTypes';
import type { ModelMetadata } from '../modelMetadata';
import type { ModelSettings } from '../model';
export { geminiReasoningCapabilities,normalizedGeminiId };
export function validGeminiModelId(id:string):boolean{
  return /^[a-z0-9][a-z0-9._-]*$/.test(normalizedGeminiId(id));
}
export function geminiSupportsHostedSearch(id:string):boolean {return geminiReasoningCapabilities(id)!==null;}
export function geminiRequestReasoningCapabilities(id:string){return geminiReasoningCapabilities(id)||{supportedEfforts:[]};}

// GeminiGenerateContentRequest.buildThinkingConfig and ProtocolCompat @ 263f2bc56.
// The Vertex dialect never takes a numeric token budget.
export function generateContentCapabilities(id:string,m?:ModelMetadata):ModelReasoningCapabilities|null{
  if(m?.reasoningOverride===false||m?.reasoningOverride===undefined&&m?.reasoning===false)return null;
  const explicit=m?.reasoningCapabilitiesOverride||m?.reasoningCapabilities||geminiReasoningCapabilities(id);
  if(explicit)return explicit;
  const name=normalizedGeminiId(id);
  const pro=name.includes('2.5-pro');
  if(pro||name.includes('2.5-flash'))return {supportedEfforts:['minimal','low','medium','high'],
    defaultEnabled:true,mandatory:pro,canDisable:!pro,supportsBudget:true,maxBudgetTokens:pro?32768:24576};
  if(/gemma-?4/.test(name))return {supportedEfforts:[],defaultEnabled:true,canDisable:true};
  return m?.reasoningOverride||m?.reasoning?{supportedEfforts:[],defaultEnabled:true,mandatory:true}:null;
}
interface GeminiThinking {includeThoughts?:boolean;thinkingBudget?:number;thinkingLevel?:string}
export function geminiThinking(settings:ModelSettings):GeminiThinking|undefined{
  const effort=settings.reasoningEffort||'default';
  const model=normalizedGeminiId(settings.model);
  const caps=settings.reasoningCapabilities;
  if(settings.geminiVertex){
    if(effort==='default')return {includeThoughts:true};
    if(!['minimal','low','medium','high','xhigh'].includes(effort))throw Error('VERTEX_THINKING_UNSUPPORTED');
    return {includeThoughts:true,thinkingLevel:effort.toUpperCase()};
  }
  if(!settings.geminiGenerateContent)return undefined;
  if(effort==='default')return caps||settings.thinkingEnabled||geminiReasoningCapabilities(model)?{includeThoughts:true}:undefined;
  if(effort==='off'){
    if(caps?.mandatory)throw Error('GEMINI_THINKING_REQUIRED');
    return {thinkingBudget:0};
  }
  if(!['minimal','low','medium','high','xhigh','max'].includes(effort))throw Error('GEMINI_THINKING_UNSUPPORTED');
  if(!caps?.supportsBudget&&!/gemini-(?:1(?:\.\d+)?|2(?:\.\d+)?)\b/.test(model)){
    const level=effort==='max'?(!caps||caps.supportedEfforts.includes('xhigh')?'XHIGH':'HIGH'):effort.toUpperCase();
    return {includeThoughts:true,thinkingLevel:level};
  }
  const pro=model.includes('2.5-pro'),flash=model.includes('2.5-flash'),max=caps?.maxBudgetTokens||0;
  const large=pro?32768:flash?24576:effort==='high'?16384:max;
  const minimal=pro||flash&&!model.includes('2.5-flash-lite')?128:512;
  const budget=!pro&&!flash&&max<=0?-1:effort==='minimal'?minimal:effort==='low'?2048:effort==='medium'?8192:large;
  return {includeThoughts:true,thinkingBudget:max>0?Math.min(budget,max):budget};
}
