// Local read-only subset of Android TasksScreen.CompletedTaskRow @ bc970716.
// Explicit local conversation navigation is delegated to the host; never dispatch work.
import { CompletedLocalChatRecord, localChatElapsedLabel, localChatRecordRenderKey } from '../../../core/pang/tasks/completedChatRecords';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
@Component
struct CompletedTaskRow {
  @Prop row:CompletedLocalChatRecord={conversationId:'',runId:'',title:'',status:'failed',completedAt:null,durationMs:null};
  @Prop rowsEnabled:boolean=false;
  formatTime:(time:number)=>string=()=>'';
  onOpen:(row:CompletedLocalChatRecord)=>void=()=>{};
  private statusLabel():Resource{return this.row.status==='completed'?$r('app.string.task_visual_success'):$r('app.string.task_visual_failed');}
  private timeLabel():string{return this.row.completedAt===null?'':this.formatTime(this.row.completedAt);}
  private elapsedLabel():string|null{return localChatElapsedLabel(this.row.durationMs);}
  @Builder private subtitle(){
    Row({space:S.Dp4}){
      if(this.timeLabel()!==''){Text(this.timeLabel()+(this.elapsedLabel()===null?'':' ·')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).maxLines(1)}
      if(this.elapsedLabel()!==null){Text($r('app.string.eta_task_elapsed',this.elapsedLabel()??'')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).maxLines(1)}
      if(this.timeLabel()===''&&this.elapsedLabel()===null){Text(this.statusLabel()).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).maxLines(1)}
    }.width('100%')
  }
  build(){Row({space:S.Dp12}){
    Stack(){
      Row(){}.width(S.Dp16).height(S.Dp16).borderRadius(S.Dp16/2).backgroundColor(this.row.status==='completed'?$r('app.color.eta_status_success'):$r('app.color.eta_status_error'))
      Image(this.row.status==='completed'?$r('app.media.ic_rounded_check'):$r('app.media.ic_rounded_close')).width(S.Dp12).height(S.Dp12).fillColor($r('app.color.miuix_on_primary')).accessibilityLevel('no')
    }.width(S.Dp16).height(S.Dp16).accessibilityText(this.statusLabel())
    Column(){
      Text(this.row.title||$r('app.string.eta_tasks')).fontSize(F.Body1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).width('100%')
      this.subtitle()
    }.layoutWeight(1).alignItems(HorizontalAlign.Start)
  }.width('100%').padding({top:S.Dp12,bottom:S.Dp12}).constraintSize({minHeight:S.Dp44}).enabled(this.rowsEnabled)
    .onClick(()=>{if(this.rowsEnabled)this.onOpen(this.row);})}
}
@Component
export struct CompletedTaskList {
  // null differs from authoritative no completed records. Do not show false empty state.
  @Prop rows:CompletedLocalChatRecord[]|null=null;
  @Prop busy:boolean=true;
  formatTime:(time:number)=>string=()=>'';
  onOpen:((row:CompletedLocalChatRecord)=>void)|undefined=undefined;
  build(){Column({space:S.Dp12}){
    if(this.rows){
      if(this.rows.length===0){
        Column(){Image($r('app.media.pang_paw')).width(S.Dp48).height(S.Dp48)
          Text($r('app.string.eta_tasks_no_completed')).fontSize(F.Headline1).fontColor($r('app.color.miuix_on_surface')).margin({top:S.Dp16})
        }.width('100%').padding({top:S.Dp32,bottom:S.Dp32}).alignItems(HorizontalAlign.Center)
      }
      ForEach(this.rows,(row:CompletedLocalChatRecord)=>{
        CompletedTaskRow({row:row,rowsEnabled:!this.busy&&this.onOpen!==undefined,formatTime:this.formatTime,onOpen:(record:CompletedLocalChatRecord)=>{if(!this.busy)this.onOpen?.(record);}})
      },(row:CompletedLocalChatRecord)=>localChatRecordRenderKey(row))
    }
  }.id('pang-completed-task-list').width('100%').padding({left:S.Dp16,right:S.Dp16})}
}
