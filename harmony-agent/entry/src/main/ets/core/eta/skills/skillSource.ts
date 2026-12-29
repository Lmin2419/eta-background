// Ported from agent/skill/SkillTransferSource.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { readSkillLink } from './skillTransfer';

export function skillImage(bytes:Uint8Array):boolean{
  return (bytes.length>=8&&[137,80,78,71,13,10,26,10].every((v,i)=>bytes[i]===v))||
    bytes.length>=3&&bytes[0]===255&&bytes[1]===216&&bytes[2]===255;
}

// A QR code is a carrier for the whole reviewed archive, never an address to visit.
export async function skillImageLink(bytes:Uint8Array,read:(data:Uint8Array)=>Promise<string|null>):Promise<string>{
  if(!skillImage(bytes)||bytes.length>16*1024*1024)throw Error('INVALID_SKILL_IMAGE');
  const value=await read(bytes);
  if(!value||!readSkillLink(value))throw Error('INVALID_SKILL_IMAGE');
  return value;
}
