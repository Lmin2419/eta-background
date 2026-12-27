// CharacterCardPng.chunks @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { crc32 } from '../../backup';

export const MAX_AVATAR_BYTES=32*1024*1024;
const signature=[137,80,78,71,13,10,26,10];

/** Check the Android character PNG contract before handing bytes to the image
 * decoder. CRC covers the chunk type and data, excluding length and trailer. */
export function validAvatarPng(bytes:Uint8Array):boolean{
  if(bytes.length>MAX_AVATAR_BYTES||!signature.every((b,i)=>bytes[i]===b))return false;
  const view=new DataView(bytes.buffer,bytes.byteOffset,bytes.byteLength);
  let offset=8,hasImage=false;
  while(bytes.length-offset>=12){
    const length=view.getUint32(offset,false);
    if(length>bytes.length-offset-12)return false;
    const start=offset+8,end=start+length;
    if(crc32(bytes.subarray(offset+4,end))!==view.getUint32(end,false))return false;
    const type=String.fromCharCode(bytes[offset+4],bytes[offset+5],bytes[offset+6],bytes[offset+7]);
    if(offset===8&&type!=='IHDR')return false;
    if(type==='IHDR'){
      if(length!==13||offset!==8)return false;
      const width=view.getUint32(start,false),height=view.getUint32(start+4,false);
      if(!width||!height||width*height>64000000)return false;
      const depth=bytes[start+8],color=bytes[start+9];
      const allowed=color===0?[1,2,4,8,16]:color===3?[1,2,4,8]:[2,4,6].includes(color)?[8,16]:[];
      if(!allowed.includes(depth)||bytes[start+10]||bytes[start+11]||bytes[start+12]>1)return false;
    }
    if(type==='IDAT')hasImage=true;
    if(type==='IEND')return hasImage&&length===0;
    offset=end+4;
  }
  return false;
}
