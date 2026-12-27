// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/document/PageReader.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type {AttachmentPage} from './chatAttachments';
import {DocumentQuery,checkedQuery,Excerpt} from './tableReader';
export interface PdfPageSource {
  text():string;
  jpeg(budget:number):Promise<string>;
  release():void;
}
export interface PdfSource {
  count:number;
  page(index:number):PdfPageSource;
  close():void;
}
export function renderSize(width:number,height:number):number[]{
  if(!Number.isFinite(width)||!Number.isFinite(height)||width<1||height<1)throw Error('PDF 页面大小无效');
  const scale=1440/Math.max(width,height);
  return [Math.max(1,Math.round(width*scale)),Math.max(1,Math.round(height*scale))];
}
/** User previews render the selected page. A model receives an image only
 * when the selected page has no text and the model supports image input. */
export async function readPdf(source:PdfSource,q:DocumentQuery,offset:number,budget:number,imageLimit:number):Promise<AttachmentPage>{
  try{
    const selection=checkedQuery(q),first=selection.page!,last=Math.min(selection.through!,source.count);
    if(!Number.isSafeInteger(source.count)||source.count<1||first>last)throw Error('PDF 页码无效');
    const out=new Excerpt(offset,budget);
    let image:string|undefined,through=first,scanned=false;
    for(let n=first;n<=last;n++){
      const page=source.page(n-1);
      try{
        through=n;
        const text=page.text().trim();
        if(text)out.append('P'+n+'\n'+text+'\n');
        else scanned=true;
        if(imageLimit<0||!text&&imageLimit>0){
          image=await page.jpeg(imageLimit<0?3670016:imageLimit);
          if(!image.startsWith('data:image/jpeg;base64,'))throw Error('PDF 页面渲染失败');
          break;
        }
      }finally{page.release();}
    }
    return {...out.result('Page',source.count,first,through),image,scanned};
  }finally{source.close();}
}
