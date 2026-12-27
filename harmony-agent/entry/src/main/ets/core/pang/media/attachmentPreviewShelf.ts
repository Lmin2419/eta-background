// Synthetic picker for FoundationPreview. No URI grants or production storage.
import { AttachmentShelf,documentSlice } from './chatAttachments';
import {readDelimited} from './tableReader';
import { attachmentExt,attachmentKey,isChatImage } from './attachmentKeys';
export function attachmentPreviewShelf():AttachmentShelf {
  const image='data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+s9uoAAAAASUVORK5CYII=';
  const users=new Map<string,string>();let serial=0;
  return {
    async select(owner,kind){
      const key=attachmentKey('00000000-0000-0000-0000-'+String(++serial).padStart(12,'0'),kind==='file'?(serial===2?'data.csv':'demo.txt'):kind+'.png');
      users.set(key,owner);return [key];
    },
    thumbnail(owner,key){return users.get(key)===owner?image:'';},
    async read(owner,key,offset,budget,_imageLimit,query){
      if(users.get(key)!==owner)throw Error('Missing fixture');
      if(attachmentExt(key)==='csv')return readDelimited('Name,Count\nAlpha,1\nBeta,2\nC,3\nD,4\nE,5\nF,6\nG,7\nLast,8','csv',query||{},offset,budget);
      return isChatImage(key)?{image,text:''}:documentSlice('Synthetic attachment text.',offset,budget);
    },
    async remove(_owner,key){users.delete(key);}
  };
}
