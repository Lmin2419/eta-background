// HarmonyOS PDF Kit adapter for PageReader.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { openPdf } from '../../../default/ets/platform/PdfService';
import { readPdf } from '../core/pang/media/pdfPages';
import { DocumentQuery } from '../core/pang/media/tableReader';
import { AttachmentPage } from '../core/pang/media/chatAttachments';
export async function pdfAttachment(path:string,bytes:number,query:DocumentQuery,offset:number,budget:number,imageLimit:number):Promise<AttachmentPage>{
  const source=openPdf(path);
  if(!source)return {text:'',bytes:bytes,opaque:true};
  return await readPdf(source,query,offset,budget,imageLimit);
}
