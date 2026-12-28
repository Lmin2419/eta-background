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

export async function chooseLocalConversationJson(context:common.UIAbilityContext,
  stillCurrent:()=>boolean,archive:boolean,source:ConversationImportSource):Promise<ImportTextPreview[]|null> {
  const options=new picker.DocumentSelectOptions();
  options.maxSelectNumber=1;
  options.fileSuffixFilters=archive?['.zip']:['.json'];
  const selected=await new picker.DocumentViewPicker(context).select(options);
  if(!stillCurrent()||selected.length===0)return null;
  if(selected.length!==1||!selected[0].startsWith('file://'))throw new Error('请选择一个本地 JSON 文件。');
  // Use only the exact URI returned by this picker. Never take an arbitrary path.
  const file=await fs.open(selected[0],fs.OpenMode.READ_ONLY|fs.OpenMode.NOFOLLOW);
  try{
    const before=await fs.stat(file.fd),size=before.size;
    if(!before.isFile()||!Number.isSafeInteger(size)||size<=0||size>(source==='pang'?MAX_BACKUP_BYTES:CHAT_ARCHIVE_BYTES))throw new Error('文件为空或过大。');
    if(archive&&source==='pang')throw Error('INVALID_BACKUP');
    const pang=source==='pang'?new PangTextReader():undefined;
    const selection=!archive&&source!=='pang'?new ExternalChatSelection(source,ETA_TEXT_IMPORT):undefined;
    const reader=selection?.framer();
    const decoder=util.TextDecoder.create('utf-8',{fatal:true});
    const bytes=new Uint8Array(reader||pang?0:size);
    let at=0;
    while(at<size){
      if(!stillCurrent())return null;
      const buffer=new ArrayBuffer(Math.min(size-at,65536));
      const n=await fs.read(file.fd,buffer,{offset:at});
      if(n<=0||n>buffer.byteLength)throw new Error('文件读取不完整。');
      const part=new Uint8Array(buffer,0,n);
      if(pang)await pang.feed(decoder.decodeToString(part,{stream:at+n<size}),n);
      else if(reader)reader.feed(decoder.decodeToString(part,{stream:at+n<size}));
      else bytes.set(part,at);
      at+=n;
    }
    const after=await fs.stat(file.fd);
    if(after.size!==size||after.mtime!==before.mtime)throw new Error('文件已变化，请重新选择。');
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
  } finally { await fs.close(file); }
}
