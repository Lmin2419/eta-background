// InlineMathSourceRange comes from the Markdown scanner, never from rendered text.
import { InlineMathSourceRange, MarkdownText } from '../../eta/markdown/markdownModel';
import { renderSpans, RenderSpan } from '../../eta/markdown/markdownRendering';
import { MathExpression, parseBoundedDisplayMath } from './boundedDisplayMath';

export interface FormulaSpan extends RenderSpan { source?:string }
function script(expr:MathExpression|null,upper:boolean):string {
  if(!expr)return '';
  const value=linear(expr);
  const from='0123456789+-=()';
  const to=upper?'⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾':'₀₁₂₃₄₅₆₇₈₉₊₋₌₍₎';
  if(!Array.from(value).every(c=>from.includes(c)))return (upper?'^':'_')+'('+value+')';
  return Array.from(value).map(c=>to[from.indexOf(c)]).join('');
}
function operand(expr:MathExpression):string {
  const value=linear(expr);
  return /^[0-9]+$/.test(value)||Array.from(value).length===1?value:'('+value+')';
}
function linear(expr:MathExpression):string {
  switch(expr.kind){
    case 'glyph':return expr.text;
    case 'sequence':return expr.children.map(linear).join('');
    case 'fraction':return operand(expr.numerator)+'⁄'+operand(expr.denominator);
    case 'scripts':return operand(expr.base)+script(expr.subscript,false)+script(expr.superscript,true);
  }
}

/** Keep the original reveal geometry until the whole paragraph is visible.
 * Existing style and link spans outside a formula are left intact. */
export function inlineFormulaSpans(value:MarkdownText,visible:number,ranges:InlineMathSourceRange[]):FormulaSpan[]{
  const spans=renderSpans(value,visible);
  if(!ranges.length||visible<value.text.length)return spans;
  const out:FormulaSpan[]=[];
  let index=0,position=0,cursor=0;
  const advance=(until:number,paint:boolean):void=>{
    while(index<spans.length&&position<until){
      const span=spans[index],end=cursor+span.text.length;
      const text=span.text.slice(position-cursor,Math.min(until,end)-cursor);
      if(paint&&text)out.push({...span,text,key:JSON.stringify([span.key,position,text])});
      position=Math.min(until,end);
      if(position===end){index++;cursor=end;}
    }
  };
  for(const r of ranges){
    if(r.textStart<position||r.textEnd<=r.textStart||r.textEnd>value.text.length)continue;
    const literal=value.text.slice(r.textStart,r.textEnd);
    if(r.delimiter==='dollar'?literal!==r.rawSource:literal.trim()!==r.latex.trim())continue;
    advance(r.textStart,true);
    const expr=parseBoundedDisplayMath(r.latex.trim());
    const text=expr?linear(expr):r.rawSource;
    out.push({key:JSON.stringify(['math',position,r.rawSource,text]),text,source:r.rawSource,italic:false,
      code:false,bold:false,strike:false,url:'',visible:true});
    advance(r.textEnd,false);
  }
  advance(value.text.length,true);
  return out;
}

/** A formula is one source unit even if the user selected only its exponent. */
export function formulaSelection(spans:FormulaSpan[],start:number,end:number,selected:string):string {
  if(start<0||start>=end||spans.map(s=>s.text).join('').slice(start,end)!==selected)return selected;
  let offset=0,result='';
  for(const span of spans){
    const to=offset+span.text.length;
    if(start<to&&end>offset)result+=span.source??span.text.slice(Math.max(0,start-offset),end-offset);
    offset=to;
    if(offset>=end)break;
  }
  return result;
}
