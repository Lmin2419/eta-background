// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/MessageCitation.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { FormulaSpan } from './inlineFormula';
import type { CitationSource } from './messageSources';
import { sourceDisplayHost } from './messageSources';

export interface CitationSpan extends FormulaSpan {
  number?:number;
  destination?:string;
}

// A citation has to match a source stored with this answer. Never promote a
// user-written link or a marker in code, math, a hidden suffix or another link.
export function inlineCitationSpans(spans:FormulaSpan[],sources:CitationSource[]):CitationSpan[]{
  if(!sources.length)return spans;
  const out:CitationSpan[]=[];
  for(const span of spans){
    if(!span.visible||span.code||span.source!==undefined){out.push(span);continue;}
    let cursor=0;
    const add=(number:number,start:number,end:number):void=>{
      const source=sources[number-1];
      if(!source||!sourceDisplayHost(source.url))return;
      if(start>cursor)out.push({...span,key:JSON.stringify([span.key,cursor]),text:span.text.slice(cursor,start)});
      out.push({...span,key:JSON.stringify([span.key,start,number,source.url,source.title]),url:'',number,
        destination:source.url,source:span.text.slice(start,end),text:'\u2002'+number+'\u2002'});
      cursor=end;
    };
    if(span.url){
      const number=sources.findIndex(source=>source.url===span.url)+1;
      if(number&&(span.url===span.text||span.text==='['+number+']'))add(number,0,span.text.length);
    }else{
      const marker=/\[([1-9]\d{0,3})\]/g;
      let match:RegExpExecArray|null;
      while((match=marker.exec(span.text)))add(Number(match[1]),match.index,marker.lastIndex);
    }
    if(!cursor)out.push(span);
    else if(cursor<span.text.length)out.push({...span,key:JSON.stringify([span.key,cursor]),text:span.text.slice(cursor)});
  }
  return out;
}

export function currentCitation(span:CitationSpan,spans:CitationSpan[],sources:CitationSource[]):CitationSource|undefined{
  if(!span.number||!span.destination||!span.visible||!spans.some(item=>item.key===span.key&&item.destination===span.destination))return;
  const source=sources[span.number-1];
  return source?.url===span.destination&&sourceDisplayHost(source.url)?source:undefined;
}
