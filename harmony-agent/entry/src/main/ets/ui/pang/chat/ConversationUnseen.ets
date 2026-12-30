// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/HomeBackgroundTasks.kt
// and HomeConversationTopBar.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { UnseenLevel } from '../../../core/pang/chat/finishedUnseen';

@Component
export struct ConversationUnseen {
  @Prop level:UnseenLevel='Done';
  @Prop target:string='';
  build(){
    Row(){}.width(8).height(8).borderRadius(4).flexShrink(0)
      .backgroundColor(this.level==='Attention'?$r('app.color.pang_attention'):
        this.level==='Failed'?$r('app.color.pang_danger'):$r('app.color.pang_accent'))
      .id(this.target+'-unseen-'+this.level).accessibilityLevel('no').hitTestBehavior(HitTestMode.None)
  }
}

@Component
export struct HistoryUnseen {
  controller?:FoundationController;
  @State private level:UnseenLevel|undefined=undefined;
  private releaseLocal?:()=>void;
  private releaseRemote?:()=>void;
  aboutToAppear():void{
    const owner=this.controller;
    if(!owner)return;
    let desktopUnread=false,pending=false;
    const update=():void=>{
      const value=owner.historyNotice(desktopUnread,pending);
      if(this.level!==value)this.level=value;
    };
    this.releaseLocal=owner.subscribe(update);
    this.releaseRemote=owner.ports.desktop?.observeHistoryStatus((unread:boolean,attention:boolean)=>{
      desktopUnread=unread;pending=attention;update();
    });
    update();
  }
  aboutToDisappear():void{this.releaseLocal?.();this.releaseRemote?.();}
  build(){
    if(this.level){
      ConversationUnseen({level:this.level,target:'history'}).margin({top:2,right:2})
    }
  }
}
