// Adapted from ui/widget/ChatWidget.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
@Entry
@Component
struct ChatCard {
  @LocalStorageProp('large') large:boolean=false;
  @LocalStorageProp('voice') voice:boolean=false;
  @LocalStorageProp('active') active:number=0;
  @LocalStorageProp('task') task:string='';
  @LocalStorageProp('taskTitle') taskTitle:string='';
  @LocalStorageProp('finished') finished:string='';
  @LocalStorageProp('needsSetup') needsSetup:boolean=false;
  @LocalStorageProp('step') step:number=0;
  @LocalStorageProp('total') total:number=0;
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
  private status():Resource{
    if(this.needsSetup)return $r('app.string.onboarding_step_model_title');
    if(this.finished==='success')return $r('app.string.eta_tasks_completed');
    if(this.finished==='failed')return $r('app.string.task_visual_failed');
    if(this.finished==='attention')return $r('app.string.task_public_needs_you');
    if(this.active===0)return $r('app.string.widget_idle');
    if(this.step>0&&this.total>=this.step)return $r('app.string.widget_step',this.step,this.total);
    return $r('app.string.widget_running',this.active);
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
      Row({space:8}){
        if(this.finished){
          Image(this.finished==='success'?$r('app.media.pang_symbol_check_circle'):$r('app.media.ic_rounded_error_outline'))
            .width(20).height(20).fillColor(this.finished==='success'?$r('app.color.miuix_primary'):$r('app.color.pang_text_primary'))
        }else if(this.active>0){
          Progress({value:this.total>0?this.step:96,total:this.total>0?this.total:360,type:ProgressType.Ring})
            .width(20).height(20).color($r('app.color.miuix_primary'))
        }
        Column(){
          if(this.taskTitle&&this.large){
            Text(this.taskTitle).fontSize(15).fontWeight(FontWeight.Medium).width('100%')
              .fontColor($r('app.color.pang_text_primary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
          }
          Text(this.status()).width('100%').fontSize(14).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
            .fontColor($r('app.color.pang_text_secondary'))
        }.layoutWeight(1)
      }.width('100%').layoutWeight(1).padding({left:12,right:12}).onClick(()=>{
        if(this.task)this.launch('recent',this.task);
        else if(this.needsSetup)this.launch('new_chat');
        else this.launch('tasks');
      })
      if(this.large){
        if(this.firstId){this.recent(this.firstId,this.firstTitle)}
        if(this.secondId){this.recent(this.secondId,this.secondTitle)}
        if(this.thirdId){this.recent(this.thirdId,this.thirdTitle)}
      }
    }.width('100%').height('100%').padding(12).borderRadius(24).backgroundColor($r('app.color.pang_surface'))
  }
}
