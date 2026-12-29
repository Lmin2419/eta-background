// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/model/{CitationFormatter,AgentLoop}.kt,
// ui/components/MessageSourcesSheet.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ToolResult } from '../../types';

export interface CitationSource {url:string;title:string;}
const record=(v:unknown):Record<string,unknown>=>v&&typeof v==='object'&&!Array.isArray(v)?v as Record<string,unknown>:{};
const list=(v:unknown):unknown[]=>Array.isArray(v)?v:[];

export function sourceDisplayHost(url:string):string{
  // Android openSourceUrl admits HTTP(S) with a host, never user info.
  // Explicitly reject control characters, backslashes and encoded authorities.
  const match=/^https?:\/\/(\[[0-9a-f:.]+\]|[^\s\/:?#@%\\]+)(?::([0-9]{1,5}))?(?:[/?#]|$)/i.exec(url);
  if(!match||/[\s\\\x00-\x1f\x7f]/.test(url)||match[2]&&(Number(match[2])<1||Number(match[2])>65535))return '';
  return match[1].replace(/^www\./i,'');
}
// Android CitationFormatter caps the source list at 64, URLs at 2048 UTF-16
// units and titles at 240. Keep the first URL order and fill missing titles.
export function normalizedSources(values:unknown):CitationSource[]{
  const seen=new Map<string,CitationSource>();
  for(const item of list(values)){
    if(seen.size>=64)break;
    const source=record(item);
    if(typeof source.url!=='string')continue;
    const url=source.url.trim();
    if(url.length>2048||!sourceDisplayHost(url))continue;
    const title=typeof source.title==='string'?source.title.replace(/\s+/g,' ').trim().slice(0,240).replace(/[\ud800-\udbff]$/,''):'';
    if(!seen.has(url)||!seen.get(url)?.title&&title)seen.set(url,{url,title});
  }
  return [...seen.values()];
}
export function sourceListFromJson(raw:unknown):CitationSource[]{
  if(typeof raw!=='string')return normalizedSources(raw);
  try{return normalizedSources(JSON.parse(raw));}catch{return [];}
}
export function toolSources(name:string,result:ToolResult):CitationSource[]{
  if(!result.ok||!result.data)return [];
  const data=result.data;
  if(name==='web_fetch'||name==='fetch_url'){
    return normalizedSources([{url:data.final_url||data.requested_url||data.url,title:data.title}]);
  }
  if(name==='web_search')return normalizedSources(data.results);
  if(name==='subagent')return normalizedSources(data.sources);
  return [];
}
// Extract only structured provider annotations. Neither arbitrary answer
// links nor tool arguments are authority for the sources sheet.
export function providerSources(items:unknown):CitationSource[]{
  const annotations:unknown[]=[];
  for(const row of list(items)){
    const step=record(row);
    if(!['message','model_output'].includes(String(step.type)))continue;
    for(const part of list(step.content)){
      for(const raw of list(record(part).annotations)){
        const annotation=record(raw);
        if(annotation.type==='url_citation'||record(annotation.url_citation).url){
          annotations.push(annotation.url_citation||annotation);
        }
      }
    }
  }
  return normalizedSources(annotations);
}
