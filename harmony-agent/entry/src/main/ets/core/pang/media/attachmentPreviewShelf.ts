// Synthetic picker for FoundationPreview. No URI grants or production storage.
import { AttachmentShelf,documentSlice } from './chatAttachments';
import { attachmentKey,isChatImage } from './attachmentKeys';
export function attachmentPreviewShelf():AttachmentShelf {
  const image='data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+s9uoAAAAASUVORK5CYII=';
  const users=new Map<string,string>();let serial=0;
  return {
    async select(owner,kind){
      const key=attachmentKey('00000000-0000-0000-0000-'+String(++serial).padStart(12,'0'),kind==='file'?'demo.txt':kind+'.png');
      users.set(key,owner);return [key];
    },
    thumbnail(owner,key){return users.get(key)===owner?image:'';},
    async read(owner,key,offset,budget){
      if(users.get(key)!==owner)throw Error('Missing fixture');
      return isChatImage(key)?{image,text:''}:documentSlice('Synthetic attachment text.',offset,budget);
    },
    async remove(_owner,key){users.delete(key);}
  };
}
