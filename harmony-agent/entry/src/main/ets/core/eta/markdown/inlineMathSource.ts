// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/markdown/MarkdownMathParser.kt @ bc970716 (source evidence only).
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// No equation rendering or execution. Never infer formula provenance from the displayed text.
import { InlineMathSourceRange, InlineSpan } from './markdownModel';

export interface InlineMathSourceProbe {
  original: string;
  sourceOffset: number;
  ranges: InlineMathSourceRange[];
}
interface PendingSingleDollar {
  localEnd: number;
  range: InlineMathSourceRange;
}
const MAX_LITERAL_INNER=256;
// Bound extra metadata memory independently of the ordinary Markdown output.
const MAX_LITERAL_RANGES=128;
function boundedInner(inner:string):boolean{
  return !!inner.trim()&&inner.length<=MAX_LITERAL_INNER&&!/[\r\n]/.test(inner);
}
function asciiWordOrDollar(char:string|undefined):boolean{
  return char!==undefined&&/[A-Za-z0-9_$]/.test(char);
}
function isEscaped(source:string,index:number):boolean{
  let count=0;
  for(let i=index-1;i>=0&&source[i]==='\\';i--)count++;
  return count%2===1;
}
function sourceRange(probe:InlineMathSourceProbe,delimiter:InlineMathSourceRange['delimiter'],
  localStart:number,localEnd:number,rawSource:string,latex:string,textStart:number,textEnd:number):InlineMathSourceRange {
  return {delimiter,sourceStart:probe.sourceOffset+localStart,sourceEnd:probe.sourceOffset+localEnd,
    rawSource,latex,textStart,textEnd};
}
/** Called only when the existing top-level inline parser consumed a real $$ pair. */
export function recordDoubleDollarSource(probe:InlineMathSourceProbe,source:string,start:number,end:number,
  textStart:number,textEnd:number):void{
  if(probe.ranges.length>=MAX_LITERAL_RANGES||source[start-1]==='$'||source[end]==='$'||isEscaped(source,start)||isEscaped(source,end-2))return;
  const inner=source.slice(start+2,end-2);
  if(!boundedInner(inner)||inner.includes('$'))return;
  const raw=probe.original.slice(start,end);
  let delimiter:InlineMathSourceRange['delimiter'];
  if(raw==='\\('+inner+'\\)'&&!isEscaped(probe.original,start))delimiter='paren';
  else if(raw==='$$'+inner+'$$'&&!isEscaped(probe.original,start)&&!isEscaped(probe.original,end-2))delimiter='doubleDollar';
  else return;
  probe.ranges.push(sourceRange(probe,delimiter,start,end,raw,inner,textStart,textEnd));
}
/** Android immediate-next-dollar and ASCII boundary rules. Do not skip an invalid
 * closer to find a later dollar (e.g. a currency mention followed by a formula).
 * For source evidence only, also reject pure numeric/currency-looking inner text.
 */
export function openSingleDollarSource(probe:InlineMathSourceProbe,source:string,index:number,
  textStart:number):PendingSingleDollar|null{
  if(probe.ranges.length>=MAX_LITERAL_RANGES||source[index]!=='$'||isEscaped(source,index)||asciiWordOrDollar(source[index-1])||
    !source[index+1]||source[index+1]==='$'||/\s/.test(source[index+1]))return null;
  const close=source.indexOf('$',index+1);
  if(close<0||close-index-1>MAX_LITERAL_INNER||source[close-1]==='$'||/\s/.test(source[close-1])||
    asciiWordOrDollar(source[close+1])||isEscaped(source,close))return null;
  const inner=source.slice(index+1,close),raw=source.slice(index,close+1);
  if(!boundedInner(inner)||!/[A-Za-z\\^_=+<>]/.test(inner)||probe.original.slice(index,close+1)!==raw)return null;
  return {localEnd:close+1,range:sourceRange(probe,'dollar',index,close+1,raw,inner,textStart,textStart+raw.length)};
}
/** Existing lexical rendering must have emitted the exact single-dollar source,
 * not transformed it through a code/link/emphasis or a collapsed-space branch.
 */
export function finishSingleDollarSource(probe:InlineMathSourceProbe,pending:PendingSingleDollar,
  index:number,text:string,spans:InlineSpan[]):void{
  const range=pending.range;
  if(index===pending.localEnd&&text.length===range.textEnd&&text.slice(range.textStart)===range.rawSource&&
    !spans.some(span=>span.start<range.textEnd&&span.end>range.textStart))probe.ranges.push(range);
}
