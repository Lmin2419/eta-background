// Adapted from ui/widget/ChatWidget.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
@Entry
@Component
struct ChatCard {
  @LocalStorageProp('large') large:boolean=false;
  @LocalStorageProp('voice') voice:boolean=false;
  @LocalStorageProp('active') active:number=0;
  @LocalStorageProp('task') task:string='';
  @LocalStorageProp('firstId') firstId:string='';
  @LocalStorageProp('firstTitle') firstTitle:string='';
  @LocalStorageProp('secondId') secondId:string='';
  @LocalStorageProp('secondTitle') secondTitle:string='';
  @LocalStorageProp('thirdId') thirdId:string='';
  @LocalStorageProp('thirdTitle') thirdTitle:string='';
  private launch(action:string,id:string=''):void {
    postCardAction(this,{action:'router',abilityName:'EntryAbility',params:{pangLaunch:action,pangConversation:id}});
  }
  @Builder private recent(id:string,title:string) {
    Row({space:8}){
      Image($r('app.media.ic_rounded_history')).width(18).height(18).fillColor($r('app.color.pang_text_secondary'))
      Text(title||$r('app.string.hig_widget_untitled')).fontSize(15).fontColor($r('app.color.pang_text_primary'))
        .layoutWeight(1).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
    }.width('100%').height(44).padding({left:8,right:8}).onClick(()=>{this.launch('recent',id);})
  }
  build(){
    Column({space:4}){
      Row({space:8}){
        Row({space:6}){
          Image($r('app.media.ic_rounded_edit_note')).width(20).height(20).fillColor($r('app.color.pang_text_primary'))
          Text($r('app.string.widget_compose')).layoutWeight(1).fontSize(15).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
            .fontColor($r('app.color.pang_text_primary'))
        }.layoutWeight(1).height(44).backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(18)
          .padding({left:10,right:6}).onClick(()=>{this.launch('new_chat');})
        if(this.voice){
          Row(){
            Image($r('app.media.ic_rounded_mic')).width(22).height(22).fillColor($r('app.color.pang_text_primary'))
          }.width(44).height(44).justifyContent(FlexAlign.Center).borderRadius(22).backgroundColor($r('app.color.pang_surface_sunken'))
            .accessibilityText($r('app.string.voice_tap_to_speak')).onClick(()=>{this.launch('voice');})
        }
      }.width('100%')
      Row(){
        Text(this.active>0?$r('app.string.widget_running',this.active):$r('app.string.widget_idle'))
          .layoutWeight(1).fontSize(14).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
          .fontColor(this.active>0?$r('app.color.miuix_primary'):$r('app.color.pang_text_secondary'))
      }.width('100%').layoutWeight(1).padding({left:8,right:8}).onClick(()=>{this.launch('tasks',this.task);})
      if(this.large){
        if(this.firstId){this.recent(this.firstId,this.firstTitle)}
        if(this.secondId){this.recent(this.secondId,this.secondTitle)}
        if(this.thirdId){this.recent(this.thirdId,this.thirdTitle)}
      }
    }.width('100%').height('100%').padding(12).borderRadius(24).backgroundColor($r('app.color.pang_surface'))
  }
}
