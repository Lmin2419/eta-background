// User-selected JSON or external conversation archive, using the public system DocumentViewPicker.
// https://developer.huawei.com/consumer/en/doc/harmonyos-guides/select-user-file/
import { picker, fileIo as fs } from '@kit.CoreFileKit';
import { common } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { CHAT_ARCHIVE_BYTES,externalChatJson } from '../core/import/externalChatArchive';
import { DocumentCodec } from './pang/media/ChatAttachmentStore';

const MAX_BYTES: number = 8000000;
export async function chooseLocalConversationJson(context:common.UIAbilityContext,
  stillCurrent:()=>boolean,archive:boolean=false):Promise<string|null> {
  const options=new picker.DocumentSelectOptions();
  options.maxSelectNumber=1;
  options.fileSuffixFilters=archive?['.zip']:['.json'];
  const selected=await new picker.DocumentViewPicker(context).select(options);
  if(!stillCurrent()||selected.length===0)return null;
  if(selected.length!==1||!selected[0].startsWith('file://'))throw new Error('请选择一个本地 JSON 文件。');
  // Use only the exact URI returned by this picker. Never take an arbitrary path.
  const file=fs.openSync(selected[0],fs.OpenMode.READ_ONLY);
  try{
    const size=fs.statSync(file.fd).size;
    if(!Number.isSafeInteger(size)||size<=0||size>(archive?CHAT_ARCHIVE_BYTES:MAX_BYTES))throw new Error('文件为空或过大。');
    const bytes=new Uint8Array(size);
    let at=0;
    while(at<size){
      if(!stillCurrent())return null;
      const buffer=new ArrayBuffer(Math.min(size-at,65536));
      const n=await fs.read(file.fd,buffer,{offset:at});
      if(n<=0||n>buffer.byteLength)throw new Error('文件读取不完整。');
      bytes.set(new Uint8Array(buffer,0,n),at);at+=n;
    }
    if(fs.statSync(file.fd).size!==size)throw new Error('文件已变化，请重新选择。');
    if(!stillCurrent())return null;
    const decode=(data:Uint8Array):string=>util.TextDecoder.create('utf-8',{fatal:true}).decodeToString(data);
    if(!archive)return decode(bytes);
    const codec=new DocumentCodec();
    return await externalChatJson(bytes,{decode:decode,
      inflateRaw:(data:Uint8Array,size:number)=>codec.inflateRaw(data,size)},stillCurrent);
  } finally { fs.closeSync(file); }
}
