// Local Gallery-only lease. No file, network, model or navigation capability.
import type { Conversation } from '../../conversations';
import type { ShellState } from '../../foundation/controller';
import type { CatalogEntry } from '../../eta/presentation/localArtifactCatalog';
import { openSelectedCsvArtifact, SelectedCsvArtifact } from './selectedCsvArtifact';
export function canReadGalleryFull(state:ShellState,sameOwner:boolean,running:boolean):boolean {
  const top=state.linePages[state.linePages.length-1];
  const gallery=top?top.name==='ArtifactLibrary':state.screen==='gallery';
  return sameOwner===true&&running===false&&state.ready===true&&gallery&&state.busy===false&&state.drawer===false&&state.sheet==='none'&&state.localPanel===null&&state.paneMutation===null&&state.mutation===null;
}
export interface GalleryFullAccess {
  allowed:()=>boolean;
  read:(entry:CatalogEntry)=>SelectedCsvArtifact|null;
  release:()=>void;
}
interface GalleryOwner {allowed:()=>boolean;back:()=>boolean;sync:()=>void;}
/** One current mounted Gallery owner; stale controls cannot read or consume Back. */
export class GalleryFullOwner {
  private current:GalleryOwner|null=null;
  attach(guard:()=>boolean,readSelected:(id:string)=>Conversation|null,back:()=>boolean,sync:()=>void):GalleryFullAccess {
    const previous=this.current;
    const owner:GalleryOwner={allowed:guard,back,sync};this.current=owner;
    previous?.sync();
    const allowed=():boolean=>this.current===owner&&owner.allowed();
    return {allowed,read:(entry:CatalogEntry):SelectedCsvArtifact|null=>{
      if(!allowed()||entry.reference.kind!=='table')return null;
      const ref=entry.reference;
      if(!Number.isSafeInteger(ref.offset)||ref.offset<0||entry.id!==JSON.stringify([ref.conversationId,ref.turnId,ref.offset,ref.kind]))return null;
      return openSelectedCsvArtifact(readSelected(ref.conversationId),entry);
    },release:()=>{if(this.current===owner)this.current=null;}};
  }
  sync():void{this.current?.sync();}
  back():boolean {const current=this.current;return current!==null&&current.allowed()&&current.back();}
}
/** A nested full viewer always closes before its native table sample. */
export function galleryPreviewBack(hasFull:boolean,hasSample:boolean):'full'|'sample'|'gallery' {
  return hasFull?'full':hasSample?'sample':'gallery';
}
