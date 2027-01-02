// Ported from ui/components/TaskCompletionCard.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {LengthMetrics} from '@kit.ArkUI';
import {FoundationController} from '../../../core/foundation/controller';
import {TaskCompletion} from '../../../core/pang/tasks/taskCompletion';
import {savedTaskLimit} from '../../../core/pang/tasks/savedTasks';
import {PangTypography as T,PangSpacing as S} from '../../../core/eta/pangTokens';
import {settingText} from '../shell/SettingText';
import {TaskEvidenceContent} from './TaskEvidenceContent';

@Component
export struct TaskCompletionCard {
  @Consume('pangCompletionViewport') private viewportHeight:number;
  // Keep the last answer and its controls visible together when the editor
  // leaves little space. Flex wraps the entire action for longer translations.
  private inlineDetails():boolean{
    return this.summary.outcome==='success'&&this.viewportHeight>0&&this.viewportHeight<320;
  }
  @Prop summary:TaskCompletion={turn:'',headline:'',failure:'',outcome:'success',tools:[],failed:0};
  @Prop actionsEnabled:boolean=false;
  controller?:FoundationController;
  @State private expanded:boolean=false;
  @State private failure:boolean=false;
  @State private busy:boolean=false;
  @State private result:ResourceStr='';
  private title():Resource{
    if(this.summary.outcome==='success')return $r('app.string.task_card_completed');
    return this.summary.outcome==='failed'?$r('app.string.task_card_failed'):$r('app.string.system_notice_stopped');
  }
  private tint():Resource{
    if(this.summary.outcome==='success')return $r('app.color.pang_success');
    return this.summary.outcome==='failed'?$r('app.color.pang_danger'):$r('app.color.pang_text_tertiary');
  }
  private async invoke(action:string):Promise<void>{
    const owner=this.controller;
    if(!owner||!this.actionsEnabled||this.busy)return;
    this.busy=true;this.result='';
    const id=this.summary.turn+'-assistant';
    try{
      if(action==='save'){
        const status=await owner.saveTurnTask(id);
        switch(status){
          case 'saved':this.result=$r('app.string.turn_saved_common');break;
          case 'full':this.result=$r('app.string.common_tasks_limit',savedTaskLimit);break;
          case 'missing':this.result=$r('app.string.turn_no_prompt');break;
          default:this.result=$r('app.string.common_tasks_save_failed');
        }
      }else if(action==='daily'){
        if(!owner.repeatTurnTask(id))this.result=$r('app.string.turn_no_prompt');
      }else{
        const prompt=settingText(this.getUIContext(),'turn_remember_prompt');
        if(!await owner.rememberTurn(id,prompt))this.result=$r('app.string.pang_completion_failed');
      }
    }catch(_){this.result=$r('app.string.pang_completion_failed');}
    finally{this.busy=false;}
  }
  private elapsed():string{
    const elapsed=this.summary.elapsedMs;
    if(elapsed===undefined)return settingText(this.getUIContext(),'pang_completion_time_unknown');
    return settingText(this.getUIContext(),'task_card_time').replace('%1$s',(elapsed/1000).toFixed(1));
  }
  @Builder private action(label:Resource,key:string){
    Button({type:ButtonType.Normal}){
      Text(label).fontSize(T.Footnote).fontColor($r('app.color.pang_text_primary'))
        .padding({left:14,right:14,top:9,bottom:9}).backgroundColor($r('app.color.pang_control_fill')).borderRadius(S.Xxl)
    }.constraintSize({minHeight:S.MinTouchTarget}).id('task-card-'+key).backgroundColor(Color.Transparent)
      .enabled(!this.busy&&this.actionsEnabled).accessibilityText(label).onClick(()=>{void this.invoke(key);})
  }
  @Builder private detailsButton(){
      Button(this.expanded?$r('app.string.completion_hide_details'):$r('app.string.completion_show_details'))
        .id('task-card-details').constraintSize({minHeight:S.MinTouchTarget,minWidth:S.MinTouchTarget})
        .padding({left:S.Sm,right:S.Sm}).fontSize(T.Footnote)
        .backgroundColor(Color.Transparent).fontColor($r('app.color.pang_text_secondary')).onClick(()=>{this.expanded=!this.expanded;})
  }
  build(){
    Column({space:S.Sm}){
      Row({space:S.Sm}){
        Image(this.summary.outcome==='success'?$r('app.media.pang_symbol_check_circle_filled'):
          this.summary.outcome==='failed'?$r('app.media.ic_rounded_warning'):$r('app.media.pang_symbol_close'))
          .width(S.Xl).height(S.Xl).fillColor(this.tint()).accessibilityText(this.title())
          .accessibilityLevel(this.summary.outcome==='stopped'?'no':'auto')
        Text(this.summary.headline||this.title()).id('task-card-title').layoutWeight(1).maxLines(3).fontSize(T.Title3)
          .textOverflow({overflow:TextOverflow.Ellipsis}).fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
      }.width('100%')
      TaskEvidenceContent({controller:this.controller,turn:this.summary.turn,success:this.summary.outcome==='success',
        headline:!!this.summary.headline,expanded:this.expanded})
      if(this.summary.outcome==='success'){
        Flex({wrap:FlexWrap.Wrap,space:{main:LengthMetrics.vp(S.Sm)}}){
          if(this.controller?.ports.savedTasks){this.action($r('app.string.turn_save_common'),'save')}
          if(this.controller?.ports.scheduled){this.action($r('app.string.turn_repeat_daily'),'daily')}
          if(this.inlineDetails()){this.detailsButton()}
        }.width('100%')
      }else if(this.summary.failure){
        Button($r('app.string.task_card_failure_details')).id('task-card-failure').constraintSize({minHeight:S.MinTouchTarget})
          .fontSize(T.Footnote).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_control_fill'))
          .onClick(()=>{this.failure=!this.failure;})
        if(this.failure){
          Text(this.summary.failure).width('100%').fontSize(T.Body).fontColor($r('app.color.pang_text_secondary'))
            .copyOption(CopyOptions.LocalDevice)
        }
      }
      if(!this.inlineDetails()){this.detailsButton()}
      if(this.expanded){
        if(this.summary.outcome==='success'&&this.controller?.ports.memory){
          this.action($r('app.string.turn_remember'),'remember')
        }
        Text(this.summary.tokens===undefined?this.elapsed():$r('app.string.run_performance_tokens',this.elapsed(),this.summary.tokens))
          .width('100%').fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
        Text($r('app.string.pang_completion_calls',this.summary.tools.length,this.summary.failed))
          .width('100%').fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
      }
      if(this.result){Text(this.result).width('100%').fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))}
    }.width('100%').padding({top:S.Sm,bottom:S.Sm}).alignItems(HorizontalAlign.Start).id('task-completion-'+this.summary.turn)
  }
}
