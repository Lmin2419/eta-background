// AgentChatFileAttachments.kt, DocumentIntake.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { AttachmentPage, AttachmentUnavailableError } from '../media/chatAttachments';

export interface ReceiptReader {
  attachmentBytes(key:string):Promise<number>;
  previewAttachment(key:string,offset?:number,query?:undefined,active?:()=>boolean):Promise<AttachmentPage>;
}
export interface DocumentReceipt {
  status:'reading'|'ready'|'opaque'|'unavailable'|'invalid';
  bytes?:number;
  unit?:'pages'|'lines'|'paragraphs';
  count?:number;
}
export function receiptFor(page:AttachmentPage):DocumentReceipt{
  if(page.opaque)return {status:'opaque'};
  const unit=page.unit==='Page'||page.unit==='Slide'?'pages':page.unit==='Paragraph'?'paragraphs':
    page.unit==='Line'||page.unit==='Row'?'lines':undefined;
  if(!unit||page.count===undefined||!Number.isSafeInteger(page.count)||page.count<0)return {status:'ready'};
  return {status:'ready',unit,count:page.count};
}

/** Visible history may contain several large files. Read their headers in order,
 * drop work for cards already removed, and never retain the preview text or image. */
export class DocumentReceipts {
  private pending:Promise<void>=Promise.resolve();
  inspect(reader:ReceiptReader,key:string,active:()=>boolean,show:(value:DocumentReceipt)=>void):Promise<void>{
    const job=this.pending.then(async()=>{
      if(!active())return;
      let bytes=-1;
      try{
        bytes=await reader.attachmentBytes(key);
        if(!active())return;
        if(bytes>0)show({status:'reading',bytes});
        const page=await reader.previewAttachment(key,0,undefined,active);
        if(active())show(receiptFor(page));
      }catch(error){
        if(active())show({status:error instanceof AttachmentUnavailableError||bytes<0?'unavailable':'invalid'});
      }
    });
    this.pending=job.catch(()=>{});
    return job;
  }
}
