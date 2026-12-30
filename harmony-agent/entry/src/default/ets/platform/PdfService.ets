// HarmonyOS PDF Kit adapter for PageReader.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { pdfService } from '@kit.PDFKit';
import { image } from '@kit.ImageKit';
import { util } from '@kit.ArkTS';
import { DocumentIssue } from '../../../main/ets/core/pang/media/documentIssue';
import { PdfSource,PdfPageSource,renderSize } from '../../../main/ets/core/pang/media/pdfPages';
class DevicePdfPage implements PdfPageSource {
  private source:pdfService.PdfPage;
  constructor(source:pdfService.PdfPage){this.source=source;}
  text(append:(part:string)=>boolean):void{
    renderSize(this.source.getWidth(),this.source.getHeight());
    for(const item of this.source.getGraphicsObjects()){
      if(item.type!==pdfService.GraphicsObjectType.OBJECT_TEXT)continue;
      const value=(item as pdfService.TextObject).text;
      if(value&&!append(value))break;
    }
  }
  async jpeg(budget:number):Promise<string>{
    const size=renderSize(this.source.getWidth(),this.source.getHeight());
    const matrix=new pdfService.PdfMatrix();
    matrix.x=0;matrix.y=0;matrix.rotate=0;matrix.width=size[0];matrix.height=size[1];
    const pixels=this.source.getCustomPagePixelMap(matrix,false,true);
    try{
      const packer=image.createImagePacker();
      try{
        const bytes=await packer.packToData(pixels,{format:'image/jpeg',quality:86});
        if(!bytes.byteLength)throw Error('PDF 页面渲染失败');
        if(bytes.byteLength>budget)throw Error('PDF 页面图像过大');
        return 'data:image/jpeg;base64,'+await new util.Base64Helper().encodeToString(new Uint8Array(bytes));
      }finally{await packer.release();}
    }finally{await pixels.release();}
  }
  release():void{this.source.release();}
}
class DevicePdf implements PdfSource {
  count:number;
  private document:pdfService.PdfDocument;
  constructor(document:pdfService.PdfDocument){this.document=document;this.count=document.getPageCount();}
  page(index:number):PdfPageSource{return new DevicePdfPage(this.document.getPage(index));}
  close():void{this.document.releaseDocument();}
}
export function openPdf(path:string):PdfSource|undefined{
  const document=new pdfService.PdfDocument();
  try{
    const result=document.loadDocument(path);
    if(result===pdfService.ParseResult.PARSE_ERROR_PASSWORD)throw new DocumentIssue('encrypted');
    if(result!==pdfService.ParseResult.PARSE_SUCCESS)throw Error('PDF 打开失败');
    return new DevicePdf(document);
  }catch(error){
    document.releaseDocument();throw error as Error;
  }
}
