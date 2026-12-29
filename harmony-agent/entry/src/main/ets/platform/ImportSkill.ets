// Ported from agent/skill/SkillTransferSource.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { skillImage,skillImageLink } from '../core/eta/skills/skillSource';
import { readQrImage } from './OfflineQrReader';
import { skillUtf8 } from '../core/eta/skills/skillUtf8';
import { common } from '@kit.AbilityKit';
import { fileIo as fs,picker } from '@kit.CoreFileKit';
import { SKILL_LIMITS } from '../core/eta/skills/skillTypes';
import { readSkill,ImportedSkill,reviewSkillLink } from '../core/pang/tools/userSkills';
import { DocumentCodec } from './pang/media/ChatAttachmentStore';

export class SkillCodec extends DocumentCodec {
  decode(bytes:Uint8Array):string{return skillUtf8(bytes);}
}

export async function importSkill(context:common.UIAbilityContext):Promise<ImportedSkill|null>{
  const options=new picker.DocumentSelectOptions();
  options.maxSelectNumber=1;
  options.fileSuffixFilters=['ZIP, PNG, JPEG|.zip,.png,.jpg,.jpeg'];
  let bytes:Uint8Array;
  let problem='SKILL_FILE_UNAVAILABLE';
  try{
    const selected=await new picker.DocumentViewPicker(context).select(options);
    if(!selected.length)return null;
    if(selected.length!==1||!selected[0]?.trim()){
      problem='SKILL_BAD_SELECTION';throw Error(problem);
    }
    const file=await fs.open(selected[0],fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
    try{
      const before=await fs.stat(file.fd);
      const size=before.size;
      if(size>SKILL_LIMITS.maxArchiveBytes){problem='ARCHIVE_TOO_LARGE';throw Error(problem);}
      if(!Number.isSafeInteger(size)||size<=0){problem='INVALID_ARCHIVE';throw Error(problem);}
      bytes=new Uint8Array(size);
      const chunk=new ArrayBuffer(Math.min(size,256*1024));
      let pos=0;
      while(pos<size){
        const n=await fs.read(file.fd,chunk);
        if(!Number.isSafeInteger(n)||n<=0||n>chunk.byteLength||pos+n>size)throw Error('READ_ERROR');
        bytes.set(new Uint8Array(chunk,0,n),pos);pos+=n;
      }
      const after=await fs.stat(file.fd);
      if(after.size!==size||before.mtime!==after.mtime){
        problem='PACKAGE_CHANGED';
        throw Error(problem);
      }
    }finally{await fs.close(file);}
  }catch(_){
    // The picker and file manager can include the selected URI in exceptions.
    // A failed close must not leave a pending confirmation in settings.
    throw Error(problem);
  }
  if(skillImage(bytes)){
    const link=await skillImageLink(bytes,readQrImage);
    return reviewSkillLink(link,new SkillCodec());
  }
  return readSkill(bytes,new SkillCodec(),true);
}
