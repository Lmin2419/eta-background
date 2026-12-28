// Ported from agent/browser/{BrowserDocumentState,BrowserScriptReceipt}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {RunControl} from '../../types';

export class BrowserDocumentState {
  private current=0;
  private dom=-1;
  private paint=-1;
  private pending=new Set<()=>void>();
  get generation():number{return this.current;}
  get domReady():boolean{return this.dom===this.current;}
  get visualReady():boolean{return this.paint===this.current;}
  navigationStarted():number{
    this.current++;
    this.dom=-1;
    this.invalidateVisual();
    for(const changed of this.pending)changed();
    return this.current;
  }
  markDomReady(observed:number):boolean{
    if(observed!==this.current)return false;
    this.dom=observed;return true;
  }
  markVisualReady(observed:number):boolean{
    if(observed!==this.current||!this.domReady)return false;
    this.paint=observed;return true;
  }
  invalidateVisual():void{this.paint=-1;}
  // A late result never authorizes a second mutation or changes the current navigation.
  async receipt<T>(submit:()=>Promise<T>,control:RunControl,timeout=8000):Promise<T>{
    control.check();
    const observed=this.current;
    let stop=()=>{},changed=()=>{},timer:ReturnType<typeof setTimeout>|undefined;
    try{
      const revoked=new Promise<never>((_,reject)=>{
        changed=()=>reject(Error('DOCUMENT_CHANGED'));
        this.pending.add(changed);
        stop=control.onStop(()=>reject(Error('CANCELLED')));
        timer=setTimeout(()=>reject(Error('TIMEOUT')),timeout);
      });
      const result=await Promise.race([submit(),revoked]);
      control.check();
      if(observed!==this.current)throw Error('DOCUMENT_CHANGED');
      return result;
    }finally{
      this.pending.delete(changed);
      stop();clearTimeout(timer);
    }
  }
}
