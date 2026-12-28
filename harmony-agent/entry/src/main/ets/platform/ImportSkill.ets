import { util } from '@kit.ArkTS';
import { common } from '@kit.AbilityKit';
import { fileIo as fs,picker } from '@kit.CoreFileKit';
import { SKILL_LIMITS } from '../core/eta/skills/skillTypes';
import { readSkill,ImportedSkill } from '../core/pang/tools/userSkills';
import { DocumentCodec } from './pang/media/ChatAttachmentStore';

export class SkillCodec extends DocumentCodec {
  decode(bytes:Uint8Array):string{return util.TextDecoder.create('utf-8',{fatal:true}).decodeToString(bytes);}
}

export async function importSkill(context:common.UIAbilityContext):Promise<ImportedSkill|null>{
  const options=new picker.DocumentSelectOptions();
  options.maxSelectNumber=1;
  options.fileSuffixFilters=['ZIP|.zip'];
  let bytes:Uint8Array;
  try{
    const selected=await new picker.DocumentViewPicker(context).select(options);
    if(!selected.length)return null;
    const file=await fs.open(selected[0],fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
    try{
      const size=(await fs.stat(file.fd)).size;
      if(!Number.isSafeInteger(size)||size<=0||size>SKILL_LIMITS.maxArchiveBytes)throw Error('INVALID_ARCHIVE');
      bytes=new Uint8Array(size);
      const chunk=new ArrayBuffer(Math.min(size,256*1024));
      let pos=0;
      while(pos<size){
        const n=await fs.read(file.fd,chunk);
        if(n<=0||pos+n>size)throw Error('READ_ERROR');
        bytes.set(new Uint8Array(chunk,0,n),pos);pos+=n;
      }
    }finally{await fs.close(file);}
  }catch(_){
    // The picker and file manager can include the selected URI in exceptions.
    // A failed close must not leave a pending confirmation in settings.
    throw Error('SKILL_FILE_UNAVAILABLE');
  }
  return readSkill(bytes,new SkillCodec(),true);
}
