// Adapted from ui/export/LongImageText.kt and ConversationLongImage.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { parseLocalChart } from '../../eta/presentation/localArtifactCatalog';
import { MarkdownBlock } from '../../eta/markdown/markdownModel';
import { StreamingGfmParserSession } from '../../eta/markdown/streamingGfmParser';
import { splitGraphemes } from '../../eta/markdown/vendor/unicode-segmenter/grapheme.js';
import { LongImageTextBlock } from './selectedLongImageText';

export type PrintStyle='body'|'heading'|'code'|'quote'|'row'|'cell';
export interface ArticleLine { text:string; style:PrintStyle; indent:number; font:string; gapBefore?:number }
export type ArticleMeasure=(text:string,font:string)=>number;
const fonts:Record<PrintStyle,string>={
  body:'13.12px sans-serif',heading:'bold 15.75px sans-serif',code:'11px monospace',
  quote:'13.12px sans-serif',row:'bold 13.12px sans-serif',cell:'13.12px sans-serif'
};

// Layout is expressed on a 320 vp article. Canvas font strings use physical
// pixels, including in measureText, even when canvas coordinates use vp.
export function canvasArticleFont(font:string,density:number):string{
  if(!(density>0&&Number.isFinite(density)))throw Error('Invalid article density');
  const size=/([0-9.]+)px/.exec(font);
  if(!size)throw Error('Missing article font size');
  return font.replace(size[0],String(Math.round(Number(size[1])*density*100)/100)+'px');
}

/** Artifact.read @ bc970716. Only complete fenced cards become labels.
 * Incomplete HTML and SVG fragments are code, never loaded as documents. */
function artifactLabel(language:string,value:string):string|null{
  const body=value.trim();
  if(!body)return null;
  if(language==='csv'||language==='tsv'){
    const rows=value.replace(/^[\r\n]+|[\r\n]+$/g,'').split(/\r\n|\r|\n/,9);
    return rows.length===9&&rows.every(row=>/[,\t]/.test(row))?rows[0].slice(0,64):null;
  }
  if(language==='chart'){
    const chart=parseLocalChart(body);
    return chart?chart.title||language:null;
  }
  if((language==='html'||language==='htm')&&/^(?:<!doctype\s+html\s*>\s*)?<html(?:\s|>)/i.test(body)&&/<\/html>$/i.test(body)||
      language==='svg'&&/^<svg(?:\s|>)/i.test(body)&&/<\/svg>$/i.test(body)){
    return /<title\b[^>]*>([^<]{1,180})<\/title\s*>/i.exec(body)?.[1]?.trim().slice(0,64)||language;
  }
  return null;
}

/** Use the chat's GFM parser for answers only. The original selection and user
 * text never change. Code stays literal. Android prints narrow tables as
 * key/value lines, and wide tables as a row heading with labelled fields. */
export function articleText(block:LongImageTextBlock):ArticleLine[] {
  const rows:ArticleLine[]=[];
  function add(text:string,style:PrintStyle='body',indent=0):void{
    for(const part of text.split(/\r\n|\r|\n/)){
      rows.push({text:part.replace(/\t/g,'    '),style,indent:Math.min(96,indent),font:fonts[style]});
    }
  }
  function print(blocks:MarkdownBlock[],depth:number,indent:number,quoted:boolean):void{
    for(const item of blocks){
      const before=rows.length;
      switch(item.kind){
        case 'paragraph':add(item.text.text,quoted?'quote':'body',indent);break;
        case 'heading':add(item.text.text,'heading',indent);break;
        case 'quote':
        case 'alert':print(item.blocks,depth,indent+16,true);break;
        case 'list':
          for(const entry of item.items){
            const prefix=entry.checked!==null?(entry.checked?'✓ ':'○ '):entry.number!==null?
              String(entry.number)+'. ':depth%2===0?'• ':'– ';
            const start=rows.length;
            print(entry.blocks,depth+1,indent+16,quoted);
            if(rows.length>start){
              rows[start].text=prefix+rows[start].text;
              rows[start].indent=Math.min(indent,96);
            }
          }
          break;
        case 'code':{
          const language=(item.language||'').toLowerCase();
          const label=artifactLabel(language,item.text.text);
          if(label)add('['+label+']','quote',indent+16);
          else add(item.text.text,'code',indent+16);
          break;
        }
        case 'table':{
          const labels=item.header.map(h=>h.text.text.trim());
          if(!item.rows.length)add(labels.join('　'),'row',indent);
          for(const row of item.rows){
            const first=rows.length;
            const cells=row.map(cell=>cell.text.text.trim());
            if(cells.length===2){add(cells[0]+'：'+cells[1],'row',indent);continue;}
            if(cells[0])add(cells[0],'row',indent);
            for(let i=1;i<cells.length;i++)add((labels[i]?labels[i]+'：':'')+cells[i],'cell',indent+16);
            if(first>before&&first<rows.length)rows[first].gapBefore=11;
          }
          break;
        }
        case 'rule':break;
      }
      // LongImageText.gap(2) uses a half line between paragraphs, but never
      // inserts a blank line before each list item or wrapped continuation.
      if(!depth&&before>0&&before<rows.length)rows[before].gapBefore=11;
    }
  }
  if(block.speaker==='user')add(block.text);
  else print(new StreamingGfmParserSession().parse(block.text,true).document.blocks,0,0,false);
  return rows;
}

/** Shape whole candidates, never split a grapheme cluster. Exponential search
 * plus bisection bounds native calls for long unbroken paragraphs. */
export function articleLines(block:LongImageTextBlock,width:number,measure:ArticleMeasure):ArticleLine[]|null {
  const lines:ArticleLine[]=[];
  for(const row of articleText(block)){
    const text=row.text,available=width-row.indent;
    if(!text){lines.push(row);continue;}
    if(available<=0||/[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f]/.test(text))return null;
    const boundaries=[0];
    for(const segment of splitGraphemes(text))boundaries.push(boundaries[boundaries.length-1]+segment.length);
    let start=0;
    const end=boundaries.length-1;
    const fits=(to:number):boolean=>{
      const candidate=text.slice(boundaries[start],boundaries[to]);
      const size=measure(candidate,row.font);
      if(!Number.isFinite(size)||size<0||(!size&&candidate.trim()))throw Error('无法测量文字');
      return size<=available;
    };
    while(start<end){
      let lower=start,upper=Math.min(start+16,end);
      while(fits(upper)){
        lower=upper;
        if(lower===end)break;
        upper=Math.min(start+2*(upper-start),end);
      }
      while(upper-lower>1){
        const mid=Math.floor((lower+upper)/2);
        if(fits(mid))lower=mid;else upper=mid;
      }
      if(lower===start)return null;
      if(lower<end && row.style!=='code'){
        let breakAt=lower;
        while(breakAt>start&&text[boundaries[breakAt]-1]!==' ')breakAt--;
        if(breakAt>start && text.slice(boundaries[start],boundaries[breakAt]).trim())lower=breakAt;
      }
      lines.push({...row,gapBefore:start===0?row.gapBefore:0,text:text.slice(boundaries[start],boundaries[lower])});
      start=lower;
    }
  }
  return lines.length&&lines.some(line=>line.text.trim())?lines:null;
}
