// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/export/{LongImageGallerySave,LongImageGalleryActions}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { LongImageBitmap,validLongPng } from './longImageOutput';
import { boundedBitmapDimensions } from './longImageMemoryLayout';

export type GalleryState='saved'|'cancelled'|'stale'|'failed';
export interface GalleryReceipt {state:GalleryState;cleanupComplete:boolean;pages:number}
export interface GallerySource {uri:string;release:()=>void}
export interface AlbumPort {
  encode:(bitmap:LongImageBitmap)=>Promise<ArrayBuffer>;
  stage:(png:ArrayBuffer)=>Promise<GallerySource>;
  create:(uris:string[],offset:number)=>Promise<string[]>;
  copy:(source:string,target:string)=>Promise<void>;
  rollback:(targets:string[])=>Promise<void>;
}
export type ReadArticlePage=(index:number)=>LongImageBitmap;

// API 20 PhotoAccessHelper.showAssetsCreationDialog grants up to 100 new assets
// per dialog. Keep all receipts until the final copy succeeds, not just one batch.
const DIALOG_SIZE=100;
export async function saveArticle(total:number,page:ReadArticlePage,port:AlbumPort,
  current:()=>boolean,cancelled:()=>boolean):Promise<GalleryReceipt>{
  const batches:string[][]=[];
  const staged:GallerySource[]=[];
  const known=new Set<string>();
  let state:GalleryState='failed',clean=true;
  function check():void{
    if(cancelled()){state='cancelled';throw Error('cancelled');}
    if(!current()){state='stale';throw Error('stale');}
  }
  function release():void{
    for(const source of staged.splice(0))try{source.release();}catch(_){}
  }
  try{
    if(!Number.isSafeInteger(total)||total<1)throw Error('invalid page count');
    for(let offset=0;offset<total;offset+=DIALOG_SIZE){
      for(let i=offset;i<Math.min(total,offset+DIALOG_SIZE);i++){
        check();
        const bitmap=page(i);
        if(!boundedBitmapDimensions(bitmap.width,bitmap.height)||bitmap.data.length!==bitmap.width*bitmap.height*4)throw Error('invalid page');
        const png=await port.encode(bitmap);
        check();
        if(!validLongPng(png,bitmap.width,bitmap.height))throw Error('invalid output');
        const source=await port.stage(png);
        staged.push(source);
        if(!source.uri||!source.uri.trim())throw Error('staging failed');
      }
      check();
      const grant=await port.create(staged.map(file=>file.uri),offset);
      if(!grant.length){state='cancelled';throw Error('no album grant');}
      const created:string[]=[];
      batches.push(created);
      for(const uri of grant){
        if(!uri||!uri.trim()||known.has(uri)||staged.some(source=>source.uri===uri)){clean=false;continue;}
        known.add(uri);created.push(uri);
      }
      if(created.length!==staged.length||!clean)throw Error('incomplete grant');
      for(let i=0;i<staged.length;i++){
        check();
        await port.copy(staged[i].uri,created[i]);
      }
      release();
    }
    check();
    state='saved';
  }catch(_){
    for(const batch of batches.reverse()){
      if(batch.length)try{await port.rollback(batch);}catch(_){clean=false;}
    }
  }finally{release();}
  return {state,cleanupComplete:clean,pages:state==='saved'?total:0};
}
