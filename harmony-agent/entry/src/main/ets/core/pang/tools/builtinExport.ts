// Ported from agent/skill/SkillTransfer.kt and ui/screens/skills/SkillShareDialog.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { BUILTIN_SKILLS } from '../../eta/skills/builtinSkills';
import { SKILL_LIMITS } from '../../eta/skills/skillTypes';
import { skillCrc32,validateSkillRelativePath } from '../../eta/skills/skillZip';
import { skillLink } from '../../eta/skills/skillTransfer';
import { ImportedSkill } from './userSkills';

interface BundledMember { name:Uint8Array; data:Uint8Array; crc:number; offset:number }
export interface BuiltinExport {item:ImportedSkill; bytes:Uint8Array}

// Only original bundled files are eligible. A user-provided archive with the
// same id remains a conflict, even if its metadata claims a built-in source.
export function exportBuiltin(id:string,encode:(value:string)=>Uint8Array):BuiltinExport{
  const source=BUILTIN_SKILLS.find(item=>item.id===id);
  if(!source||!source.files.length||source.files.length>SKILL_LIMITS.maxEntries)throw Error('UNKNOWN_SKILL');
  const files:BundledMember[]=[];
  let length=22;
  for(const file of source.files){
    validateSkillRelativePath(file.path);
    const name=encode(id+'/'+file.path),data=encode(file.content);
    if(name.length>65535)throw Error('SKILL_PATH');
    length+=76+2*name.length+data.length;
    if(length>SKILL_LIMITS.maxArchiveBytes)throw Error('ARCHIVE_TOO_LARGE');
    files.push({name,data,crc:skillCrc32(data),offset:0});
  }
  const bytes=new Uint8Array(length),view=new DataView(bytes.buffer);
  let pos=0;
  const short=(v:number):void=>{view.setUint16(pos,v,true);pos+=2;};
  const word=(v:number):void=>{view.setUint32(pos,v,true);pos+=4;};
  const put=(v:Uint8Array):void=>{bytes.set(v,pos);pos+=v.length;};
  const header=(f:BundledMember):void=>{
    short(20);short(2048);short(0);short(0);short(33);
    word(f.crc);word(f.data.length);word(f.data.length);short(f.name.length);short(0);
  };
  for(const file of files){
    file.offset=pos;word(0x04034b50);header(file);put(file.name);put(file.data);
  }
  const central=pos;
  for(const file of files){
    word(0x02014b50);short(20);header(file);short(0);short(0);short(0);word(0);word(file.offset);put(file.name);
  }
  const size=pos-central;
  word(0x06054b50);short(0);short(0);short(files.length);short(files.length);word(size);word(central);short(0);
  const link=skillLink(bytes);
  const item:ImportedSkill={id,name:source.name,description:source.description,instructions:'',active:false};
  if(link)item.transferLink=link;
  return {item,bytes};
}
