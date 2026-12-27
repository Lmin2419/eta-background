// Bounded one-page article subset of Android ConversationLongImage.kt @ bc970716.
// Native measurement is injected; this pure layout never draws, clips, writes,
// loads images, reads paths, emits markup, or pretends to be an image.
import type { LongImageTextBlock } from './selectedLongImageText';
export const LONG_IMAGE_WIDTH=320,LONG_IMAGE_MAX_HEIGHT=1024,LONG_IMAGE_MAX_PIXELS=2_000_000;
export const LONG_IMAGE_BODY_FONT='14px sans-serif',LONG_IMAGE_LABEL_FONT='10px sans-serif';
export const LONG_IMAGE_MAX_BLOCKS=16,LONG_IMAGE_MAX_CHARS=6000;
const MARGIN=27,GAP=12,LINE=20,INSET=7;
export interface LongImageLayoutLine { text:string;x:number;y:number;width:number;height:number }
export interface LongImageLayoutBlock { speaker:'user'|'assistant';top:number;bottom:number;labelY:number;lines:LongImageLayoutLine[] }
export interface LongImageMemoryLayout { width:number;height:number;blocks:LongImageLayoutBlock[] }
export interface LongImageRgb { red:number;green:number;blue:number }
export function boundedBitmapDimensions(width:number,height:number):boolean{
  return Number.isSafeInteger(width)&&Number.isSafeInteger(height)&&width>0&&height>0&&width*height<=LONG_IMAGE_MAX_PIXELS;
}
function widthOf(text:string,measure:(text:string)=>number):number|null{
  if(!text)return 0;
  const width=measure(text);
  return Number.isFinite(width)&&width>=0&&(width>0||!text.trim())?width:null;
}
/** Whole-line native shaping is preserved for complex scripts. If a complex
 * line is too wide to fit, fail closed rather than break a grapheme/ligature
 * with an approximate client-side text breaker. The first article subset
 * wraps simple Latin, CJK, kana, Hangul and common punctuation at whitespace
 * or scalar boundaries; unsupported wide text is not truncated. */
export function wrapLongImageLiteral(text:string,maxWidth:number,measure:(text:string)=>number):string[]|null{
  if(typeof text!=='string'||!Number.isFinite(maxWidth)||maxWidth<=0||text.length>LONG_IMAGE_MAX_CHARS||/[\u0000-\u0009\u000b\u000c\u000e-\u001f\u007f]/.test(text))return null;
  const result:string[]=[];
  for(const paragraph of text.split(/\r\n|\r|\n/)){
    const measured=widthOf(paragraph,measure);if(measured===null)return null;
    if(measured<=maxWidth){result.push(paragraph);continue;}
    if(!/^[\u0020-\u007e\u00c0-\u024f\u3000-\u30ff\u3400-\u9fff\uac00-\ud7a3\uff00-\uffef]*$/.test(paragraph))return null;
    let at=0;
    while(at<paragraph.length){
      let end=at,space=-1;
      while(end<paragraph.length){
        const candidate=paragraph.slice(at,end+1),width=widthOf(candidate,measure);
        if(width===null)return null;
        if(width>maxWidth)break;
        end++;
        if(paragraph.charAt(end-1)===' ')space=end;
      }
      if(end===at)return null;
      if(end<paragraph.length&&space>at)end=space;
      result.push(paragraph.slice(at,end));at=end;
      if(result.length>64)return null;
    }
  }
  return result.length<=64?result:null;
}
export function layoutLongImageMemory(blocks:readonly LongImageTextBlock[],measure:(text:string)=>number):LongImageMemoryLayout|null{
  if(!blocks.length||blocks.length>LONG_IMAGE_MAX_BLOCKS||blocks.some(b=>!b.text.trim())||
    blocks.reduce((n,b)=>n+b.text.length,0)>LONG_IMAGE_MAX_CHARS)return null;
  let y=MARGIN;const placed:LongImageLayoutBlock[]=[];
  try{
    for(const block of blocks){
      if(block.speaker!=='user'&&block.speaker!=='assistant')return null;
      const lines=wrapLongImageLiteral(block.text,LONG_IMAGE_WIDTH-2*(MARGIN+INSET),measure);
      if(!lines)return null;
      const top=y,labelY=y+INSET;
      y=labelY+16;
      const body=lines.map(text=>{
        const line:LongImageLayoutLine={text,x:MARGIN+INSET,y,width:LONG_IMAGE_WIDTH-2*(MARGIN+INSET),height:LINE};
        y+=LINE;return line;
      });
      const bottom=y+INSET;placed.push({speaker:block.speaker,top,bottom,labelY,lines:body});y=bottom+GAP;
      if(y+MARGIN>LONG_IMAGE_MAX_HEIGHT)return null;
    }
  }catch(_){return null;}
  return {width:LONG_IMAGE_WIDTH,height:y-GAP+MARGIN,blocks:placed};
}
/** Native RGBA readback must show actual ink in every visible nonblank body
 * line, not just a colored background/card. Pure evidence check consumes only
 * a bounded memory buffer supplied by the native renderer. */
export function nativeLongImageHasInk(layout:LongImageMemoryLayout,pixels:Uint8ClampedArray,width:number,height:number,ink:LongImageRgb):boolean{
  if(!boundedBitmapDimensions(width,height)||pixels.length!==width*height*4||!layout.blocks.length)return false;
  const sx=width/layout.width,sy=height/layout.height;
  if(!Number.isFinite(sx)||!Number.isFinite(sy)||sx<=0||sy<=0)return false;
  for(const block of layout.blocks){
    for(const line of block.lines){
      if(!line.text.trim())continue;
      const left=Math.max(0,Math.floor(line.x*sx)),right=Math.min(width,Math.ceil((line.x+line.width)*sx));
      const top=Math.max(0,Math.floor(line.y*sy)),bottom=Math.min(height,Math.ceil((line.y+line.height)*sy));
      let count=0;
      for(let y=top;y<bottom&&count<3;y++)for(let x=left;x<right&&count<3;x++){
        const i=(y*width+x)*4;
        if(pixels[i+3]>=200&&Math.abs(pixels[i]-ink.red)<=24&&Math.abs(pixels[i+1]-ink.green)<=24&&Math.abs(pixels[i+2]-ink.blue)<=24)count++;
      }
      if(count<3)return false;
    }
  }
  return true;
}
