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
  const selected=await new picker.DocumentViewPicker(context).select(options);
  if(!selected.length)return null;
  const file=await fs.open(selected[0],fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
  try{
    const size=(await fs.stat(file.fd)).size;
    if(size<=0||size>SKILL_LIMITS.maxArchiveBytes)throw Error('INVALID_ARCHIVE');
    const bytes=new Uint8Array(size),chunk=new ArrayBuffer(Math.min(size,256*1024));
    let pos=0;
    while(pos<size){
      const n=await fs.read(file.fd,chunk);
      if(!n||pos+n>size)throw Error('READ_ERROR');
      bytes.set(new Uint8Array(chunk,0,n),pos);pos+=n;
    }
    return await readSkill(bytes,new SkillCodec(),true);
  }finally{await fs.close(file);}
}
