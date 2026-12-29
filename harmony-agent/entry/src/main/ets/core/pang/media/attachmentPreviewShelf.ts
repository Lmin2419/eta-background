// Synthetic picker for FoundationPreview. No URI grants or production storage.
import { attachmentPath,folderReference,folderManifest,isFolderReference,AttachmentShelf,documentSlice } from './chatAttachments';
import {readDelimited} from './tableReader';
import { attachmentExt,attachmentKey,isChatImage } from './attachmentKeys';
import { decodeBase64 } from '../../backup';
import { readOffice, OfficeCodec } from './officeReader';
import { wordPreviewBase64 } from './wordPreviewFixture';

class PreviewWordCodec implements OfficeCodec {
  decode(bytes:Uint8Array):string {
    let value='';
    for(let i=0;i<bytes.length;i++)value+=String.fromCharCode(bytes[i]);
    return value;
  }
  async inflateRaw(_data:Uint8Array,_expected:number):Promise<Uint8Array>{
    throw Error('The preview document uses ZIP_STORED');
  }
}

export function attachmentPreviewShelf():AttachmentShelf {
  const image='data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+s9uoAAAAASUVORK5CYII=';
  const users=new Map<string,string>();const branches=new Set<string>();
  const owns=(owner:string,key:string):boolean=>users.get(key)===owner||branches.has(owner+'/'+key);let serial=0;
  return {
    async fork(from,to,key){
      if(!owns(from,key)||owns(to,key))throw Error('Missing fixture');
      branches.add(to+'/'+key);
    },
    async selectPath(owner,request){
      if(request!==null&&!attachmentPath(request))throw Error('Invalid path');
      if(request!==null&&request!=='/workspace/notes.md'&&request!=='/workspace')throw Error('Missing fixture file');
      const uuid='00000000-0000-0000-0000-'+String(++serial).padStart(12,'0');
      const key=request==='/workspace/notes.md'?attachmentKey(uuid,'notes.md'):folderReference(uuid,'workspace');
      users.set(key,owner);return [key];
    },
    async bytes(owner,key){
      if(!owns(owner,key))throw Error('Missing fixture');
      return 26;
    },
    async select(owner,kind){
      serial++;
      const name=serial===2?'data.csv':serial===3?'pages.docx':serial===4?'bad.docx':'demo.txt';
      const key=attachmentKey('00000000-0000-0000-0000-'+String(serial).padStart(12,'0'),kind==='file'?name:kind+'.png');
      users.set(key,owner);return [key];
    },
    thumbnail(owner,key){return owns(owner,key)?image:'';},
    async read(owner,key,offset,budget,_imageLimit,query){
      if(!owns(owner,key))throw Error('Missing fixture');
      if(isFolderReference(key))return documentSlice(folderManifest('workspace',[{name:'notes.md',directory:false,bytes:26}]),offset,budget);
      if(attachmentExt(key)==='docx'){
        const bytes=decodeBase64(wordPreviewBase64);
        return readOffice(key.endsWith('~bad.docx')?bytes.slice(0,12):bytes,'docx',query||{},offset,budget,new PreviewWordCodec());
      }
      if(attachmentExt(key)==='csv')return readDelimited('Name,Count\nAlpha,1\nBeta,2\nC,3\nD,4\nE,5\nF,6\nG,7\nLast,8','csv',query||{},offset,budget);
      return isChatImage(key)?{image,text:''}:documentSlice('Synthetic attachment text.',offset,budget);
    },
    async remove(owner,key){if(users.get(key)===owner)users.delete(key);branches.delete(owner+'/'+key);}
  };
}
