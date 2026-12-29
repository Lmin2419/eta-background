// Ported from agent/skill/SkillTransfer.kt and SkillPackageInstaller.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {SKILL_LIMITS} from './skillTypes';
import {readSkillLink,skillLink,SKILL_LINK_BYTES} from './skillTransfer';

// Stored separately from the public link. Android limits a text link to
// 12 KiB, but the reviewed ZIP itself may be larger. Keep the precise bytes
// including opaque assets. Pieces are never exposed as individual links.
export function keepSkillZip(bytes:Uint8Array):string[]{
  if(!bytes.length||bytes.length>SKILL_LIMITS.maxArchiveBytes)throw Error('INVALID_ARCHIVE');
  const pieces:string[]=[];
  for(let i=0;i<bytes.length;i+=SKILL_LINK_BYTES){
    const piece=skillLink(bytes.subarray(i,i+SKILL_LINK_BYTES));
    if(!piece)throw Error('INVALID_ARCHIVE');
    pieces.push(piece);
  }
  return pieces;
}
export function restoreSkillZip(parts:string[]):Uint8Array{
  if(!Array.isArray(parts)||!parts.length||parts.length>Math.ceil(SKILL_LIMITS.maxArchiveBytes/SKILL_LINK_BYTES))throw Error('INVALID_ARCHIVE');
  const tail=readSkillLink(parts[parts.length-1]);
  if(!tail)throw Error('INVALID_ARCHIVE');
  const size=(parts.length-1)*SKILL_LINK_BYTES+tail.length;
  if(size>SKILL_LIMITS.maxArchiveBytes)throw Error('INVALID_ARCHIVE');
  const output=new Uint8Array(size);
  for(let i=0;i<parts.length-1;i++){
    const piece=readSkillLink(parts[i]);
    if(!piece||piece.length!==SKILL_LINK_BYTES)throw Error('INVALID_ARCHIVE');
    output.set(piece,i*SKILL_LINK_BYTES);
  }
  output.set(tail,size-tail.length);
  return output;
}
