// DesktopWait.kt and DesktopFilesSheet.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {DesktopFailure,desktopFailure} from './desktopFailure';

export const DESKTOP_WAIT_MS=10000;

// One read belongs to one open sheet and one query/page. The socket can carry
// writes, heartbeat and other reads at the same time, so it is never the cancel handle.
export class DesktopRead {
  private abort?:()=>void;
  cancelled=false;
  issue?:DesktopFailure;
  code='';
  bind(cancel:()=>void):void{
    if(this.cancelled)cancel();else this.abort=cancel;
  }
  cancel():void{
    this.cancelled=true;
    this.abort?.();
    this.abort=undefined;
  }
  settle():void{this.abort=undefined;}
  fail(code:string,message:string):void{
    this.settle();
    if(this.cancelled)return;
    this.code=code;
    this.issue=desktopFailure(code,message);
  }
}
