// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/browser/ChatBrowserDockStage.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type DockPreference='auto'|'expanded'|'collapsed'|'dismissed';
export type DockMode='hidden'|'capsule'|'expanded';
export interface DockState {
  available:boolean;
  userControlling:boolean;
  needsAttention:boolean;
  agentActive:boolean;
  streaming:boolean;
  usedInTurn:boolean;
  settled:boolean;
  yielded:boolean;
  keyboard:boolean;
  deckConflict:boolean;
  companion:boolean;
  preference:DockPreference;
}

export function resolveBrowserDockMode(s:DockState):DockMode{
  if(!s.available||s.companion)return 'hidden';
  const conflict=s.keyboard||s.deckConflict;
  if(s.needsAttention)return conflict?'capsule':'expanded';
  if(!s.agentActive&&!s.userControlling&&s.preference!=='expanded'&&(s.streaming?!s.usedInTurn:!s.settled))return 'hidden';
  if(s.preference==='dismissed'&&!s.agentActive)return 'hidden';
  if(conflict)return 'capsule';
  if(s.preference==='expanded')return 'expanded';
  if(s.preference==='auto'&&(!s.yielded||s.agentActive))return 'expanded';
  return 'capsule';
}

export function stageCanvasHeight(desktop:boolean,width:number,windowHeight:number):number{
  const regular=desktop?Math.min(224,Math.max(168,width/1.6)):176;
  return windowHeight>0&&windowHeight<600?Math.min(regular,Math.max(88,windowHeight*0.25)):regular;
}

// Deadlines are measured from the transition, not the latest streaming token.
// Keeping the mount for 90 seconds lets an explicit reopen reuse this page.
export class BrowserDockTimeline{
  preference:DockPreference='expanded';
  private used=false;
  private agent=false;
  private running=false;
  private reply=false;
  private explicit=true;
  private yieldAt=0;
  private settleUntil=0;
  private pauseAt=0;
  private releaseAt=0;
  private cancelExit():void{this.pauseAt=0;this.releaseAt=0;this.settleUntil=0;}
  choose(preference:DockPreference):void{
    this.preference=preference;
    this.explicit=preference==='expanded'||preference==='collapsed'&&!this.used;
    if(this.explicit)this.cancelExit();
  }
  onAgent():void{
    if(this.explicit&&this.preference==='expanded'&&!this.used||this.preference==='dismissed')this.choose('auto');
    else if(this.preference==='collapsed')this.explicit=false;
    this.used=true;this.agent=true;this.yieldAt=0;this.cancelExit();
  }
  update(running:boolean,reply:boolean,now:number):void{
    if(running&&!this.running){
      this.cancelExit();
      this.yieldAt=0;
      if(!this.agent)this.used=false;
    }
    if(running&&reply&&(!this.reply||this.agent)){
      this.agent=false;
      this.yieldAt=now+1200;
    }
    if(running&&!reply)this.yieldAt=0;
    if(!running&&this.running){
      this.agent=false;
      if(!this.explicit){
        this.settleUntil=this.used&&this.preference==='auto'?now+900:0;
        this.pauseAt=Math.max(now,this.settleUntil)+280;
        this.releaseAt=this.pauseAt+90000;
      }
    }
    this.running=running;this.reply=reply;
  }
  mode(now:number,userControlling:boolean,needsAttention:boolean,keyboard:boolean,deckConflict:boolean):DockMode{
    return resolveBrowserDockMode({available:true,userControlling:userControlling||this.explicit,needsAttention,
      agentActive:this.agent,streaming:this.running,usedInTurn:this.used,settled:this.settleUntil>now,
      yielded:this.yieldAt>0&&now>=this.yieldAt,keyboard,deckConflict,companion:false,preference:this.preference});
  }
  get agentActive():boolean{return this.agent;}
  shouldPause(now:number):boolean{return this.pauseAt>0&&now>=this.pauseAt;}
  shouldRelease(now:number):boolean{return this.releaseAt>0&&now>=this.releaseAt;}
  next(now:number):number{
    const future=[this.yieldAt,this.settleUntil,this.pauseAt,this.releaseAt].filter(n=>n>now);
    return future.length?Math.min(...future)-now:0;
  }
}

// ChatBrowserDockStage.kt uses a shorter upward pull to open a capsule.
// Keep the gesture in vp, including the 32dp threshold on high-density screens.
export type DockRelease='none'|'collapse'|'expand'|'dismiss'|'full';
export function dockDrag(offset:number):number{
  return Number.isFinite(offset)?Math.min(68,Math.max(-36,offset*.52)):0;
}
export function dockRelease(mode:DockMode,offset:number,cancelled:boolean):DockRelease{
  if(cancelled||mode==='hidden')return 'none';
  const dy=dockDrag(offset);
  if(dy>32)return mode==='expanded'?'collapse':'dismiss';
  if(mode==='expanded'&&dy< -32)return 'full';
  if(mode==='capsule'&&dy< -32*.65)return 'expand';
  return 'none';
}
