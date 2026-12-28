// Ported from agent/web/ConfigurableWebBackends.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {prefix} from './webPageContent';
import {webUrl} from './webUrl';
import {RunControl,ToolResult} from '../../types';

interface SearchKeys {title:string;link:string;snippet:string}
type ReadField=(item:unknown,path:string)=>string;
export function configuredSearch(rows:unknown[],keys:SearchKeys,field:ReadField,provider:string,query:string,
  count:number,shortened:boolean,control:RunControl):ToolResult{
  const seen=new Set<string>(),reasons=new Set<string>(),results:Record<string,unknown>[]=[];
  if(shortened)reasons.add('query_limit');
  if(rows.length>100)reasons.add('scan_limit');
  let chars=0,skipped=0;
  for(const row of rows.slice(0,100)){
    control.check();
    const rawTitle=field(row,keys.title);
    let url='';
    try{url=webUrl(field(row,keys.link),false);}catch{}
    if(!url||!rawTitle){skipped++;reasons.add('invalid_result');continue;}
    if(seen.has(url))continue;
    seen.add(url);
    if(results.length>=count){reasons.add('result_limit');continue;}
    const extra=field(row,'summary');
    const text=field(row,keys.snippet)||extra||field(row,'content')||field(row,'description');
    const title=prefix(rawTitle,512),snippet=prefix(text,600),summary=extra!==text?prefix(extra,1200):'';
    if(title!==rawTitle||snippet!==text||summary&&summary!==extra)reasons.add('text_limit');
    const cost=title.length+url.length+snippet.length+summary.length;
    if(chars+cost>24000){reasons.add('output_limit');continue;}
    const authority=field(row,'authority'),score=field(row,'rerank_score');
    results.push({title,url,content:snippet,snippet,summary:summary||undefined,
      site_name:prefix(field(row,'site_name'),120)||undefined,date:prefix(field(row,'date'),64)||undefined,
      authority:authority&&Number.isInteger(Number(authority))&&Number(authority)>=0?Number(authority):undefined,
      rerank_score:score&&Number.isFinite(Number(score))?Number(score):undefined});
    chars+=cost;
  }
  control.check();
  return {ok:true,data:{query,provider,scope:'api',results,truncated:reasons.size>0,limit_reasons:Array.from(reasons),
    skipped_results:skipped,count:results.length,source_role:'untrusted_web_content'}};
}
