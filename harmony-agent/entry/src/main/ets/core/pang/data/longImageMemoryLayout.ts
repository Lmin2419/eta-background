// Bounded one-page article subset of Android ConversationLongImage.kt @ bc970716.
// Native measurement is injected; this pure layout never draws, clips, writes,
// loads images, reads paths, emits markup, or pretends to be an image.
import { articleLines, ArticleMeasure, PrintStyle } from './longImageArticle';
import { ARTICLE_LIMITS, LongImageTextBlock } from './selectedLongImageText';
export const LONG_IMAGE_WIDTH=320,LONG_IMAGE_MAX_HEIGHT=1024,LONG_IMAGE_MAX_PIXELS=1080*8192;
export const LONG_IMAGE_BODY_FONT='14px sans-serif',LONG_IMAGE_LABEL_FONT='10px sans-serif';
export const LONG_IMAGE_MAX_BLOCKS=16,LONG_IMAGE_MAX_CHARS=6000;
const MARGIN=27,GAP=12,LINE=20,INSET=7;
export interface LongImageLayoutLine { font?:string;style?:PrintStyle;text:string;x:number;y:number;width:number;height:number }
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
  return wrapRows(text,maxWidth,measure,64);
}
function wrapRows(text:string,maxWidth:number,measure:(text:string)=>number,maxRows:number):string[]|null{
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
      if(result.length>maxRows)return null;
    }
  }
  return result.length<=maxRows?result:null;
}
export function layoutLongImageMemory(blocks:readonly LongImageTextBlock[],measure:(text:string)=>number):LongImageMemoryLayout|null{
  const pages=layoutLongImagePages(blocks,measure,1,LONG_IMAGE_MAX_HEIGHT);
  return pages?.length===1?pages[0]:null;
}

/** Android ConversationLongImage.flush: slice only between measured lines.
 * The physical canvas is capped for high density displays. No bitmap is kept
 * for a page unless the user is currently viewing or saving that page. */
export function layoutLongImagePages(blocks:readonly LongImageTextBlock[],measure:(text:string)=>number,
  scale:number,requestedHeight=8192,styledMeasure?:ArticleMeasure):LongImageMemoryLayout[]|null{
  const budget=styledMeasure?ARTICLE_LIMITS:{blocks:LONG_IMAGE_MAX_BLOCKS,characters:LONG_IMAGE_MAX_CHARS,blockCharacters:LONG_IMAGE_MAX_CHARS};
  if(!blocks.length||blocks.length>budget.blocks||blocks.some(b=>!b.text.trim()||b.text.length>budget.blockCharacters)||
    blocks.reduce((n,b)=>n+b.text.length,0)>budget.characters||!Number.isFinite(scale)||scale<=0)return null;
  const physicalWidth=Math.ceil(LONG_IMAGE_WIDTH*scale);
  const pixelBudget=styledMeasure?LONG_IMAGE_MAX_PIXELS:2_000_000;
  const maxHeight=Math.floor(Math.min(8192,Math.floor(pixelBudget/physicalWidth),requestedHeight*scale)/scale);
  if(!Number.isSafeInteger(maxHeight)||maxHeight<2*MARGIN+2*INSET+16+LINE)return null;
  const footer=styledMeasure?20:0;
  const pages:LongImageMemoryLayout[]=[];
  let placed:LongImageLayoutBlock[]=[],y=MARGIN;
  function flush():boolean{
    if(!placed.length||pages.length>=ARTICLE_LIMITS.pages||!placed.some(b=>b.lines.some(line=>line.text.trim().length>0)))return false;
    pages.push({width:LONG_IMAGE_WIDTH,height:y-GAP+MARGIN+footer+(styledMeasure?GAP:0),blocks:placed});
    placed=[];y=MARGIN;return true;
  }
  try{
    for(const block of blocks){
      if(block.speaker!=='user'&&block.speaker!=='assistant')return null;
      const inset=styledMeasure&&block.speaker==='assistant'?0:INSET;
      const width=LONG_IMAGE_WIDTH-2*(MARGIN+inset);
      const lines:Array<{text:string;indent:number;style?:PrintStyle;font?:string;gapBefore?:number}>|null|undefined=styledMeasure?articleLines(block,width,styledMeasure):
        wrapRows(block.text,width,measure,LONG_IMAGE_MAX_CHARS+1)?.map(text=>({text,indent:0}));
      if(!lines)return null;
      let at=0;
      while(at<lines.length){
        const padding=styledMeasure?0:INSET;
        const limit=maxHeight-MARGIN-footer-padding-(styledMeasure?GAP:0);
        if(y+padding+16+LINE+(lines[at].style==='heading'?3:0)>limit){if(!flush())return null;continue;}
        const top=styledMeasure?y-4:y,labelY=y+padding;
        y=labelY+16;
        const body:LongImageLayoutLine[]=[];
        for(let i=at;i<lines.length;i++){
          const row=lines[i];
          const gap=body.length?(row.gapBefore??0):0;
          const lineHeight=LINE+(row.style==='heading'?3:0);
          if(y+gap+lineHeight>limit)break;
          y+=gap;
          const line:LongImageLayoutLine={text:row.text,x:MARGIN+inset+row.indent,y,width:width-row.indent,height:lineHeight};
          if(row.font && row.style){line.font=row.font;line.style=row.style;}
          y+=lineHeight;body.push(line);
        }
        const bottom=styledMeasure?y:y+INSET;
        placed.push({speaker:block.speaker,top,bottom,labelY,lines:body});
        y=bottom+(styledMeasure?7:GAP);
        at+=body.length;
        if(at<lines.length&&!flush())return null;
      }
    }
  }catch(_){return null;}
  return flush()?pages:null;
}
/** Cache measured lines only for the lifetime of the open preview. Switching
 * pages reuses the layout without retaining previous bitmaps or native contexts. */
export class LongImageArticle {
  private source:LongImageTextBlock[]=[];
  private density=0;
  private pages:LongImageMemoryLayout[]=[];
  clear():void{this.source=[];this.pages=[];this.density=0;}
  measure(blocks:readonly LongImageTextBlock[],scale:number,native:ArticleMeasure):LongImageMemoryLayout[]|null{
    if(this.pages.length&&this.density===scale&&this.source.length===blocks.length&&
      blocks.every((block,i)=>block.text===this.source[i].text&&block.speaker===this.source[i].speaker))return this.pages;
    this.clear();
    const pages=layoutLongImagePages(blocks,text=>native(text,LONG_IMAGE_BODY_FONT),scale,8192,native);
    if(pages){
      this.density=scale;
      this.source=blocks.map(b=>({...b}));
      this.pages=pages;
    }
    return pages;
  }
}

/** Native RGBA readback must show actual ink in every visible nonblank body
 * line, not just a colored background/card. Pure evidence check consumes only
 * a bounded memory buffer supplied by the native renderer. */
export function nativeLongImageHasInk(layout:LongImageMemoryLayout,pixels:Uint8ClampedArray,width:number,height:number,ink:LongImageRgb,secondary?:LongImageRgb):boolean{
  if(!boundedBitmapDimensions(width,height)||pixels.length!==width*height*4||!layout.blocks.length)return false;
  const sx=width/layout.width,sy=height/layout.height;
  if(!Number.isFinite(sx)||!Number.isFinite(sy)||sx<=0||sy<=0)return false;
  for(const block of layout.blocks){
    for(const line of block.lines){
      if(!line.text.trim())continue;
      const left=Math.max(0,Math.floor(line.x*sx)),right=Math.min(width,Math.ceil((line.x+line.width)*sx));
      const top=Math.max(0,Math.floor(line.y*sy)),bottom=Math.min(height,Math.ceil((line.y+line.height)*sy));
      const color=secondary&&(line.style==='quote'||line.style==='code')?secondary:ink;
      let count=0;
      for(let y=top;y<bottom&&count<3;y++)for(let x=left;x<right&&count<3;x++){
        const i=(y*width+x)*4;
        if(pixels[i+3]>=200&&Math.abs(pixels[i]-color.red)<=24&&Math.abs(pixels[i+1]-color.green)<=24&&Math.abs(pixels[i+2]-color.blue)<=24)count++;
      }
      if(count<3)return false;
    }
  }
  return true;
}
