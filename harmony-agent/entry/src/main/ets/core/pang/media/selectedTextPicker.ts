// Read only the one fresh user-chosen document; never takes a URI or arbitrary path.
import { ATTACHMENT_PREFIX_BYTES, AttachmentPreviewSelection } from '../../attachment/selectedAttachmentPreview';
import { LocalTextPage, PRODUCT_TEXT_MAX_BYTES, prepareProductSelectedTextPages } from './selectedTextPreview';

export interface SelectedTextStamp {
  regular:boolean; size:number; ino:string; mtime:number; ctime:number;
}
export interface SelectedTextHandle {
  readonly name:string;
  stat():Promise<SelectedTextStamp>;
  read(buffer:ArrayBuffer,offset:number):Promise<number>;
  close():Promise<void>;
}
export interface SelectedTextPickerPort {
  selectOpen(stillCurrent:()=>boolean):Promise<SelectedTextHandle|null>;
}
export interface SelectedTextReadResult {
  status:'opened'|'cancelled'|'invalid'|'close-failed';
  pages:readonly LocalTextPage[];
}
const empty:readonly LocalTextPage[]=[];
function result(status:SelectedTextReadResult['status'],pages:readonly LocalTextPage[]=empty):SelectedTextReadResult{return {status,pages};}
export function textMime(name:string):string {
  if(!name||name.length>120||name.trim()!==name||name.startsWith('.')||/[\\/:\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/.test(name))return '';
  if(/\.txt$/i.test(name))return 'text/plain';
  if(/\.md$/i.test(name))return 'text/markdown';
  return '';
}
function valid(s:SelectedTextStamp):boolean{return s.regular&&Number.isSafeInteger(s.size)&&s.size>0&&s.size<=PRODUCT_TEXT_MAX_BYTES;}
function same(a:SelectedTextStamp,b:SelectedTextStamp):boolean{return valid(b)&&a.size===b.size&&a.ino===b.ino&&a.mtime===b.mtime&&a.ctime===b.ctime;}

/** Content is literal read-only text, not an attachment to conversation or model.
 * No partial file, stale owner, malformed buffer or failed close can produce pages.
 */
export async function chooseSelectedText(port:SelectedTextPickerPort,stillCurrent:()=>boolean):Promise<SelectedTextReadResult>{
  let handle:SelectedTextHandle|null=null,bytes:Uint8Array|null=null;
  let answer=result('cancelled');
  try{
    if(!stillCurrent())return answer;
    handle=await port.selectOpen(stillCurrent);
    if(!handle)return answer;
    if(!stillCurrent())return answer;
    const mime=textMime(handle.name);
    const before=await handle.stat();
    if(!mime||!valid(before))throw new Error('invalid selection');
    bytes=new Uint8Array(before.size);
    let offset=0;
    while(offset<before.size){
      if(!stillCurrent())return answer;
      const buffer=new ArrayBuffer(before.size-offset);
      try{
        const n=await handle.read(buffer,offset);
        if(!Number.isSafeInteger(n)||n<=0||n>buffer.byteLength)throw new Error('incomplete selection');
        bytes.set(new Uint8Array(buffer,0,n),offset);offset+=n;
      }finally{new Uint8Array(buffer).fill(0);}
    }
    if(!stillCurrent())return answer;
    if(!same(before,await handle.stat()))throw new Error('changed selection');
    if(!stillCurrent())return answer;
    // Reject known binary/structured signatures even when a file is misnamed.
    if(bytes.length>=5&&bytes[0]===37&&bytes[1]===80&&bytes[2]===68&&bytes[3]===70&&bytes[4]===45)throw new Error('invalid text');
    const selection=new AttachmentPreviewSelection(),generation=selection.begin();
    if(selection.complete(generation,[{displayName:handle.name,mimeType:mime,sizeBytes:before.size,header:bytes.slice(0,ATTACHMENT_PREFIX_BYTES)}])!=='accepted')throw new Error('invalid selection');
    const pages=prepareProductSelectedTextPages({candidate:selection.snapshot()[0],bytes});
    if(!pages)throw new Error('invalid text');
    answer=result('opened',pages);
  }catch(_){answer=stillCurrent()?result('invalid'):result('cancelled');}
  finally{
    if(bytes)bytes.fill(0);
    if(handle){try{await handle.close();}catch(_){return result('close-failed');}}
  }
  return stillCurrent()?answer:result('cancelled');
}
