// Explicit user-selected local static PNG only. No URI, filesystem, upload or media generation.
import { AttachmentPreviewCandidate, AttachmentPreviewSelection, ATTACHMENT_PREFIX_BYTES } from '../../attachment/selectedAttachmentPreview';
export interface PngSize {width:number;height:number;}
export interface SelectedPngBytes {candidate:AttachmentPreviewCandidate;bytes:Uint8Array;}
export interface CheckedPng {id:string;size:PngSize;buffer:ArrayBuffer;}
const MAX_BYTES=4_000_000,MAX_AXIS=2048,MAX_PIXELS=4_000_000,MAX_CHUNKS=4096;
function u32(a:Uint8Array,i:number):number{return a[i]*16777216+a[i+1]*65536+a[i+2]*256+a[i+3];}
const CRC_TABLE:number[]=Array.from({length:256},(_unused,index)=>{let crc=index;for(let j=0;j<8;j++)crc=(crc>>>1)^((crc&1)?0xedb88320:0);return crc>>>0;});
function crc32(a:Uint8Array,start:number,end:number):number {
  let crc=0xffffffff;for(let i=start;i<end;i++)crc=(crc>>>8)^CRC_TABLE[(crc^a[i])&255];
  return (crc^0xffffffff)>>>0;
}
/** Conservative static non-interlaced 8-bit RGB/RGBA subset. Reject animation,
 * metadata with compressed payloads, unknown chunks, CRC/order/trailing bytes and
 * oversized dimensions before giving a bounded encoded buffer to the native decoder. */
export function checkedStaticPng(bytes:Uint8Array):PngSize|null {
  if(!(bytes instanceof Uint8Array)||bytes.length<45||bytes.length>MAX_BYTES||![137,80,78,71,13,10,26,10].every((v,i)=>bytes[i]===v))return null;
  let offset=8,count=0,w=0,h=0,started=false,idatBytes=0;const seen=new Set<string>();
  while(offset+12<=bytes.length&&++count<=MAX_CHUNKS){
    const len=u32(bytes,offset);if(len>bytes.length-offset-12)return null;
    const type=String.fromCharCode(bytes[offset+4],bytes[offset+5],bytes[offset+6],bytes[offset+7]);
    const data=offset+8,end=data+len;if(crc32(bytes,offset+4,end)!==u32(bytes,end))return null;
    if(count===1){
      if(type!=='IHDR'||len!==13)return null;w=u32(bytes,data);h=u32(bytes,data+4);
      if(w<1||h<1||w>MAX_AXIS||h>MAX_AXIS||w*h>MAX_PIXELS||bytes[data+8]!==8||![2,6].includes(bytes[data+9])||bytes[data+10]!==0||bytes[data+11]!==0||bytes[data+12]!==0)return null;
    }else if(type==='IDAT'){
      started=true;idatBytes+=len;
    }else if(type==='IEND'){
      if(!started||idatBytes===0||len!==0||end+4!==bytes.length)return null;
      return {width:w,height:h};
    }else{
      // Only fixed-size uncompressed common color/physical metadata, before IDAT.
      if(started)return null;
      if(seen.has(type))return null;
      if(!((type==='gAMA'&&len===4)||(type==='cHRM'&&len===32)||(type==='sRGB'&&len===1)||(type==='pHYs'&&len===9)))return null;
      seen.add(type);
    }
    offset=end+4;
  }
  return null;
}

/** Caller owns an explicit selection receipt and bytes from that same authorized handle.
 * Candidate metadata is not permission to read a path. Recheck existing preflight
 * against the exact supplied bytes, then copy once to avoid mutation during decode. */
export function prepareSelectedPng(input:SelectedPngBytes):CheckedPng|null {
  if(!input)return null;
  const c=input.candidate,b=input.bytes;
  if(!c||!c.id||c.status!=='preflight-only'||c.mimeType!=='image/png'||!(b instanceof Uint8Array)||b.length!==c.sizeBytes||b.length>MAX_BYTES)return null;
  const copy=new Uint8Array(b.length);copy.set(b);
  const preflight=new AttachmentPreviewSelection(),generation=preflight.begin();
  if(preflight.complete(generation,[{displayName:c.displayName,mimeType:c.mimeType,sizeBytes:c.sizeBytes,header:copy.slice(0,ATTACHMENT_PREFIX_BYTES)}])!=='accepted')return null;
  const size=checkedStaticPng(copy);if(!size)return null;
  return {id:c.id,size,buffer:copy.buffer};
}
export interface PreviewDecodedImage<T> {value:T;size:PngSize;release:()=>Promise<void>;}
export interface PngPreviewDecoder<T> {decode(buffer:ArrayBuffer,size:PngSize):Promise<PreviewDecodedImage<T>>;}
/** Explicit single selection/session; late or failed decoding cannot replace a newer view.
 * Held pixel ownership is released on close or before a subsequent explicit request. */
export class SelectedPngSession<T> {
  private generation=0;private held:PreviewDecodedImage<T>|null=null;private inFlight=false;
  constructor(private decoder:PngPreviewDecoder<T>){}
  private async release(value:PreviewDecodedImage<T>|null):Promise<void>{if(value)try{await value.release();}catch(_){} }
  async clear():Promise<void>{this.generation++;const old=this.held;this.held=null;await this.release(old);}
  async open(input:SelectedPngBytes):Promise<T|null>{
    // Only one decode at a time, including a cancelled decode until it actually settles.
    if(this.inFlight){await this.clear();return null;}
    const own=++this.generation;const old=this.held;this.held=null;this.inFlight=true;
    try{
      let checked:CheckedPng|null=null;try{checked=prepareSelectedPng(input);}catch(_){}
      await this.release(old);if(!checked||own!==this.generation)return null;
      const decoded=await this.decoder.decode(checked.buffer,checked.size);
      if(own!==this.generation||decoded.size.width!==checked.size.width||decoded.size.height!==checked.size.height){await this.release(decoded);return null;}
      this.held=decoded;return decoded.value;
    }catch(_){return null;}finally{this.inFlight=false;}
  }
}
