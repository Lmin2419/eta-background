import { utf8Bytes } from './Utf8';
import { fileIo as fs, picker } from '@kit.CoreFileKit';
import { common } from '@kit.AbilityKit';
import { ConversationStorage } from '../core/conversations';

async function writeComplete(fd: number, text: string): Promise<void> {
  const bytes = utf8Bytes(text);
  let offset = 0;
  while (offset < bytes.byteLength) {
    const count = await fs.write(fd,bytes.buffer.slice(bytes.byteOffset+offset,bytes.byteOffset+bytes.byteLength));
    if (!Number.isInteger(count) || count <= 0 || count > bytes.byteLength-offset) throw new Error('会话写入不完整');
    offset += count;
  }
}

export class FileConversationStorage implements ConversationStorage {
  private path: string;
  constructor(filesDir: string) { this.path=filesDir+'/conversations.json'; }
  async read(): Promise<string> {
    if (!await fs.access(this.path)) return '';
    if ((await fs.stat(this.path)).size>8_000_000) throw new Error('会话文件过大，已保留原文件');
    return await fs.readText(this.path);
  }
  async write(text: string): Promise<void> {
    const temp=this.path+'.tmp';
    const file=await fs.open(temp,fs.OpenMode.CREATE|fs.OpenMode.WRITE_ONLY|fs.OpenMode.TRUNC);
    try { await writeComplete(file.fd,text);await fs.fsync(file.fd); }
    finally { await fs.close(file); }
    await fs.rename(temp,this.path);
  }
}

export async function exportConversation(context: common.UIAbilityContext, title: string, markdown: string): Promise<boolean> {
  const safeName=title.replace(/[\\/:*?"<>|\r\n]/g,'_').slice(0,48)||'会话';
  const documentPicker=new picker.DocumentViewPicker(context);
  const uris=await documentPicker.save({newFileNames:[safeName+'.md']});
  if (!uris.length) return false;
  const file=await fs.open(uris[0],fs.OpenMode.WRITE_ONLY|fs.OpenMode.CREATE|fs.OpenMode.TRUNC);
  try { await writeComplete(file.fd,markdown);await fs.fsync(file.fd); }
  finally { await fs.close(file); }
  return true;
}
