// Single explicitly selected top-level local Download PNG. No URI/path input
// from a caller: the only source is the current native picker transaction.
import { AttachmentPreviewSelection, ATTACHMENT_PREFIX_BYTES } from '../../attachment/selectedAttachmentPreview';
import { SelectedPngBytes, checkedStaticPng } from './selectedPngPreview';
const DOWNLOAD='file://docs/storage/Users/currentUser/Download/';
const LIMIT=4_000_000;
export interface LocalPngStamp { regular:boolean;localOnly:boolean;ino:bigint;size:number;mtime:number;ctime:number;mtimeNs:bigint|undefined;ctimeNs:bigint|undefined; }
export interface LocalPngHandle { stat():Promise<LocalPngStamp>;read(buffer:ArrayBuffer):Promise<number>;close():Promise<void>; }
export interface LocalPngPickerPort {
  select():Promise<string[]>;
  isRemote(uri:string):boolean;
  canReadLocal(uri:string):Promise<boolean>;
  openReadOnly(uri:string):Promise<LocalPngHandle>;
}
export type LocalPngResult = {status:'opened';selection:SelectedPngBytes}|{status:'invalid'|'cancelled'|'busy'|'close-failed'};
/** Validate the picker return without converting it into a filesystem path.
 * The decoded final segment is a display name only and is never used to open. */
export function selectedLocalPngName(uri:string):string|null {
  if(typeof uri!=='string'||uri.length>512||!uri.startsWith(DOWNLOAD))return null;
  const tail=uri.slice(DOWNLOAD.length);
  if(!tail||/[\\/?#\u0000-\u0020\u007f]/.test(tail))return null;
  let name:string;try{name=decodeURIComponent(tail);}catch(_){return null;}
  if(!name||name!==name.trim()||name.length>120||name.startsWith('.')||!name.toLowerCase().endsWith('.png')||/[\\/:? #%\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/.test(name.replace(/ /g,'')))return null;
  return name;
}
function valid(stamp:LocalPngStamp):boolean {
  return stamp.regular===true&&stamp.localOnly===true&&typeof stamp.ino==='bigint'&&stamp.ino>0n&&Number.isSafeInteger(stamp.size)&&stamp.size>=45&&stamp.size<=LIMIT&&
    Number.isSafeInteger(stamp.mtime)&&stamp.mtime>=0&&Number.isSafeInteger(stamp.ctime)&&stamp.ctime>=0&&typeof stamp.mtimeNs==='bigint'&&stamp.mtimeNs>=0n&&typeof stamp.ctimeNs==='bigint'&&stamp.ctimeNs>=0n;
}
function same(a:LocalPngStamp,b:LocalPngStamp):boolean{return valid(b)&&a.ino===b.ino&&a.size===b.size&&a.mtime===b.mtime&&a.ctime===b.ctime&&a.mtimeNs===b.mtimeNs&&a.ctimeNs===b.ctimeNs;}
/** Exactly one system picker transaction at a time. A failed FD close permanently
 * blocks this session. No re-open or retry to make a partial read appear successful. */
export class LocalPngPickerSession {
  private generation=0;private inFlight=false;private broken=false;
  constructor(private port:LocalPngPickerPort){}
  cancel():void{this.generation++;}
  async choose(stillCurrentForeground:()=>boolean):Promise<LocalPngResult>{
    if(this.broken)return {status:'close-failed'};if(this.inFlight)return {status:'busy'};
    const own=++this.generation;const current=():boolean=>{try{return own===this.generation&&stillCurrentForeground()===true;}catch(_){return false;}};
    if(!current())return {status:'cancelled'};
    this.inFlight=true;let handle:LocalPngHandle|null=null;let result:LocalPngResult={status:'invalid'};
    try{
      const picked=await this.port.select();
      if(!current()||picked.length===0)return {status:'cancelled'};
      if(picked.length!==1)return {status:'invalid'};const uri=picked[0],name=selectedLocalPngName(uri);
      if(!name||this.port.isRemote(uri)!==false)return {status:'invalid'};
      if(!current()||!await this.port.canReadLocal(uri))return {status:'invalid'};
      if(!current())return {status:'cancelled'};
      handle=await this.port.openReadOnly(uri);
      if(current()){
        const before=await handle.stat();
        if(current()&&valid(before)){
          const buffer=new ArrayBuffer(before.size),count=await handle.read(buffer);
          if(current()&&count===before.size){
            const after=await handle.stat();
            if(current()&&same(before,after)){
              const bytes=new Uint8Array(buffer);const preflight=new AttachmentPreviewSelection(),generation=preflight.begin();
              if(preflight.complete(generation,[{displayName:name,mimeType:'image/png',sizeBytes:before.size,header:bytes.slice(0,ATTACHMENT_PREFIX_BYTES)}])==='accepted'&&checkedStaticPng(bytes)){
                const candidate=preflight.snapshot()[0];if(candidate)result={status:'opened',selection:{candidate,bytes}};
              }
            }
          }
        }
      }
    }catch(_){result={status:'invalid'};}
    finally{
      if(handle){try{await handle.close();}catch(_){this.broken=true;result={status:'close-failed'};}}
      this.inFlight=false;
    }
    if(this.broken)return {status:'close-failed'};
    return current()?result:{status:'cancelled'};
  }
}
