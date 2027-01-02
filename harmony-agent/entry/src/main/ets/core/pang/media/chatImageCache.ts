// Ported from ui/components/ChatImageCache.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export const THUMBNAIL_PX=768,THUMBNAIL_SHORT_PX=360,IMAGE_CACHE_BYTES=20*1024*1024;

export function imageSamplingFactor(width:number,height:number,maxDimensionPx:number):number{
  if(![width,height,maxDimensionPx].every(n=>Number.isSafeInteger(n)&&n>0))throw Error('INVALID_SIZE');
  const limit=Math.max(256,maxDimensionPx);
  const short=maxDimensionPx===THUMBNAIL_PX?THUMBNAIL_SHORT_PX:0;
  let sample=1;
  while(Math.floor(Math.max(width,height)/sample)>limit){
    if(Math.floor(Math.min(width,height)/(sample*2))<short&&Math.floor(Math.max(width,height)/sample)<=1600)break;
    sample*=2;
  }
  return sample;
}
export interface DecodedImage<T>{pixels:T;bytes:number;}
export interface DisplayImage<T>{pixels:T;shared:boolean;}
interface Entry<T>{source:string;size:number;cost:number;pixels:T;}

// Retain the existing source string once, never construct a concatenated
// data URI as a key. The same source may have a 768 and a 1600 pixel version.
export class ChatImageCache<T>{
  private bySource=new Map<string,Map<number,Entry<T>>>();
  private lru=new Set<Entry<T>>();
  private cost=0;
  private generation=0;
  private waiting:(()=>void)[]=[];
  private running=0;
  get bytes():number{return this.cost;}
  clear():void{this.generation++;this.bySource.clear();this.lru.clear();this.cost=0;}
  private eligible(source:string,size:number):boolean{
    return size<=1600&&source.length<=2*1024*1024&&!source.startsWith('dsh-image:');
  }
  get(source:string,size:number):DisplayImage<T>|undefined{
    if(!this.eligible(source,size))return;
    const item=this.bySource.get(source)?.get(size);
    if(!item)return;
    this.lru.delete(item);this.lru.add(item);
    return {pixels:item.pixels,shared:true};
  }
  private remove(item:Entry<T>):void{
    const versions=this.bySource.get(item.source);
    versions?.delete(item.size);
    if(!versions?.size)this.bySource.delete(item.source);
    // A visible Image may still have a reference. It is unsafe to release
    // shared pixels on eviction, even if the cache itself is cleared.
    this.lru.delete(item);this.cost-=item.cost;
  }
  private keep(source:string,size:number,decoded:DecodedImage<T>):boolean{
    const cost=decoded.bytes+source.length;
    if(!this.eligible(source,size)||!Number.isSafeInteger(cost)||decoded.bytes<=0||cost>IMAGE_CACHE_BYTES)return false;
    const old=this.bySource.get(source)?.get(size);
    if(old)this.remove(old);
    while(this.cost+cost>IMAGE_CACHE_BYTES){
      const oldest=this.lru.values().next().value;
      if(!oldest)break;
      this.remove(oldest);
    }
    const entry:Entry<T>={source,size,cost,pixels:decoded.pixels};
    const versions=this.bySource.get(source)||new Map<number,Entry<T>>();
    versions.set(size,entry);this.bySource.set(source,versions);this.lru.add(entry);this.cost+=cost;
    return true;
  }
  async open(source:string,size:number,active:()=>boolean,decode:()=>Promise<DecodedImage<T>>):Promise<DisplayImage<T>|undefined>{
    if(!active())return;
    const hit=this.get(source,size);if(hit)return hit;
    const generation=this.generation;
    if(this.running>=2)await new Promise<void>(resolve=>{this.waiting.push(resolve);});
    else this.running++;
    try{
      if(!active())return;
      const ready=this.get(source,size);if(ready)return ready;
      const decoded=await decode();
      const shared=active()&&generation===this.generation&&this.keep(source,size,decoded);
      return {pixels:decoded.pixels,shared};
    }finally{
      const next=this.waiting.shift();
      if(next)next();else this.running--;
    }
  }
}
