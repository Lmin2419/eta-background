// User-selected JSON or external conversation archive, using the public system DocumentViewPicker.
// https://developer.huawei.com/consumer/en/doc/harmonyos-guides/select-user-file/
import { picker, fileIo as fs } from '@kit.CoreFileKit';
import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { ConversationImportSource, ImportTextPreview } from '../core/import/conversationPreview';
import { PangTextReader } from '../core/import/pangTextReader';
import { MAX_BACKUP_BYTES } from '../core/pang/data/backupEncryption';
import { ETA_TEXT_IMPORT } from '../core/conversations';
import { CHAT_ARCHIVE_BYTES,externalArchivePages,ExternalChatSelection } from '../core/import/externalChatArchive';
import { DocumentCodec } from './pang/media/ChatAttachmentStore';

// A document provider can return short reads and exceptions containing a private URI.
async function readPart(fd:number,offset:number,bytes:number):Promise<Uint8Array>{
  const buffer=new ArrayBuffer(bytes);
  let count:number;
  try{count=await fs.read(fd,buffer,{offset:offset});}catch(_){throw Error('Unable to read document');}
  if(!Number.isSafeInteger(count)||count<=0||count>bytes)throw Error('Unable to read document');
  return new Uint8Array(buffer,0,count);
}

export async function chooseLocalConversationJson(context:common.UIAbilityContext,
  stillCurrent:()=>boolean,archive:boolean,source:ConversationImportSource|'auto'):Promise<ImportTextPreview[]|null> {
  const options=new picker.DocumentSelectOptions();
  options.maxSelectNumber=1;
  options.fileSuffixFilters=source==='auto'?['.zip','.json']:archive?['.zip']:['.json'];
  let selected:string[];
  try{selected=await new picker.DocumentViewPicker(context).select(options);}
  catch(_){throw Error('Unable to read document');}
  if(!stillCurrent())return null;
  if(!Array.isArray(selected))throw Error('Unable to read document');
  if(selected.length===0)return null;
  if(selected.length!==1||typeof selected[0]!=='string'||!selected[0].startsWith('file://')||
    !selected[0].slice('file://'.length).trim())throw Error('Unable to read document');
  // Use only the exact URI returned by this picker. Never take an arbitrary path.
  let file:fs.File;
  try{file=await fs.open(selected[0],fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);}
  catch(_){throw Error('Unable to read document');}
  try{
    let before:fs.Stat;
    try{before=await fs.stat(file.fd);}catch(_){throw Error('Unable to read document');}
    const size=before.size;
    if(!before.isFile()||!Number.isSafeInteger(size)||size<0)throw Error('Unable to read document');
    if(size===0)throw Error('Invalid external chat file');
    if(size>(source==='pang'?MAX_BACKUP_BYTES:CHAT_ARCHIVE_BYTES))throw Error('Export too large');
    if(source==='auto'){
      const sig=new Uint8Array(4);
      const length=Math.min(size,sig.length);
      let offset=0;
      while(offset<length){
        if(!stillCurrent())return null;
        const part=await readPart(file.fd,offset,length-offset);
        sig.set(part,offset);offset+=part.length;
      }
      archive=length===4&&sig[0]===80&&sig[1]===75&&(sig[2]===3||sig[2]===5||sig[2]===7)&&sig[3]===sig[2]+1;
    }
    if(archive&&source==='pang')throw Error('INVALID_BACKUP');
    const pang=source==='pang'?new PangTextReader():undefined;
    const selection=!archive&&source!=='pang'?new ExternalChatSelection(source,ETA_TEXT_IMPORT):undefined;
    const reader=selection?.framer();
    const decoder=util.TextDecoder.create('utf-8',{fatal:true});
    const bytes=new Uint8Array(reader||pang?0:size);
    let at=0;
    while(at<size){
      if(!stillCurrent())return null;
      const part=await readPart(file.fd,at,Math.min(size-at,65536));
      if(!stillCurrent())return null;
      const n=part.byteLength;
      if(pang)await pang.feed(decoder.decodeToString(part,{stream:at+n<size}),n);
      else if(reader){
        let text:string;
        try{text=decoder.decodeToString(part,{stream:at+n<size});}
        catch(_){throw Error('Invalid external chat file');}
        reader.feed(text);
      }
      else bytes.set(part,at);
      at+=n;
    }
    let after:fs.Stat;
    try{after=await fs.stat(file.fd);}catch(_){throw Error('Unable to read document');}
    if(!after.isFile()||after.size!==size||after.mtime!==before.mtime)throw new Error('文件已变化，请重新选择。');
    if(!stillCurrent())return null;
    const decode=(data:Uint8Array):string=>util.TextDecoder.create('utf-8',{fatal:true}).decodeToString(data);
    if(reader&&selection){reader.finish();return selection.pages();}
    if(source==='pang'){
      if(!pang)throw Error('INVALID_BACKUP');
      return pang.pages();
    }
    const codec=new DocumentCodec();
    const member=(data:Uint8Array,consume:(text:string)=>void):void=>{
      const utf8=util.TextDecoder.create('utf-8',{fatal:true});
      for(let offset=0;offset<data.length;offset+=65536){
        if(!stillCurrent())throw Error('CANCELLED');
        const end=Math.min(data.length,offset+65536);
        consume(utf8.decodeToString(data.subarray(offset,end),{stream:end<data.length}));
      }
    };
    return await externalArchivePages(bytes,{decode:decode,decodeMember:member,
      inflateRaw:(data:Uint8Array,size:number)=>codec.inflateRaw(data,size)},stillCurrent,source,ETA_TEXT_IMPORT);
  } finally {
    try{await fs.close(file);}catch(_){throw Error('Unable to close document');}
  }
}
