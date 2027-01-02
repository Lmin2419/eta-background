// Adapted from ui/components/SubagentActivitySheet.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { sheetBodyLimit, usesMeasuredSheet } from '../../../core/pang/shell/sheetViewport';
import { window } from '@kit.ArkUI';
import { ChildActivity,ChildStep,childActive } from '../../../core/pang/tools/childActivity';
import { Subagents } from '../../../core/pang/tools/subagents';
import { ToolActivityMessageUi,toolActivityMessage } from '../../../core/eta/model/conversation';
import { MarkdownRenderStore } from '../../../core/eta/markdown/markdownRendering';
import { syncSlots } from '../../../core/eta/renderKey';
import { EtaComponentSizes as S,MiuixFontSizes as F } from '../../../core/eta/tokens';
import { PangSpacing as G,PangShapes as R } from '../../../core/eta/pangTokens';
import { StreamingMarkdown } from '../../eta/markdown/StreamingMarkdown';
import { toolIcon,toolLabel } from '../../eta/components/ToolResources';
import { MarkdownCopyButton } from '../../eta/markdown/MarkdownContent';

@Observed
class ChildStepSlot {
  value:ChildStep;
  constructor(value:ChildStep){this.value=value;}
}
@Component
struct ActivityStep {
  @ObjectLink slot:ChildStepSlot;
  @State private expanded:boolean=false;
  aboutToAppear():void{
    this.expanded=this.slot.value.kind==='thinking'&&this.slot.value.status==='running';
  }
  private title():ResourceStr{
    const step=this.slot.value;
    if(step.kind==='thinking')return $r('app.string.subagent_i18n_step_thinking');
    return step.title||toolLabel(step.tool)||step.tool||$r('app.string.subagent_step_fallback');
  }
  private color():ResourceColor{
    if(this.slot.value.status==='failed')return $r('app.color.pang_danger');
    if(this.slot.value.status==='running')return $r('app.color.pang_accent');
    return $r('app.color.pang_text_secondary');
  }
  build(){
    Column(){
      Row({space:G.Sm}){
        Image(this.slot.value.kind==='thinking'?$r('app.media.ic_rounded_lightbulb'):toolIcon(this.slot.value.tool))
          .width(S.Dp14).height(S.Dp14).fillColor(this.color())
        Text(this.title()).fontSize(F.Body2).fontColor(this.color()).layoutWeight(1)
        if(this.slot.value.detail){
          Image($r('app.media.ic_rounded_chevron_right')).width(S.Dp14).height(S.Dp14)
            .fillColor($r('app.color.pang_text_secondary')).rotate({angle:this.expanded?90:0})
        }
      }.width('100%').constraintSize({minHeight:S.Dp32}).id('child-step-'+this.slot.value.id)
        .onClick(()=>{if(this.slot.value.detail)this.expanded=!this.expanded;})
      if(this.expanded&&this.slot.value.detail){
        Text(this.slot.value.detail).fontSize(F.Footnote2).fontFamily(this.slot.value.kind==='tool'?'monospace':'sans-serif')
          .fontColor($r('app.color.pang_text_secondary')).copyOption(CopyOptions.LocalDevice)
          .padding({left:S.Dp22,bottom:G.Sm}).width('100%').id('child-detail-'+this.slot.value.id)
      }
    }.width('100%')
  }
}

@Component
export struct SubagentActivityRow {
  @Prop tool:ToolActivityMessageUi=toolActivityMessage('','subagent','Unknown');
  @Prop @Watch('connect') chat:string='';
  service:Subagents|undefined=undefined;
  store:MarkdownRenderStore|undefined=undefined;
  @State private current:ChildActivity|undefined=undefined;
  @State private slots:ChildStepSlot[]=[];
  @State private showing:boolean=false;
  @State private seconds:number=0;
  @Consume('pangViewportVp') private windowWidth:number=0;
  @State private windowHeight:number=0;
  @State private sheetHeight:number=0;
  private detach:()=>void=()=>{};
  private ticker:number=-1;

  aboutToAppear():void{this.connect();}
  aboutToDisappear():void{this.detach();clearInterval(this.ticker);this.ticker=-1;this.showing=false;}
  private connect():void{
    this.detach();clearInterval(this.ticker);this.ticker=-1;this.current=undefined;this.slots=[];
    const id=this.tool.id;
    if(!this.service||!this.chat||!id)return;
    this.detach=this.service.activity.subscribe(this.chat,id,(item:ChildActivity|undefined)=>{
      if(!item){this.current=undefined;return;}
      this.update(this.showing&&!childActive(item)?this.service?.activity.get(this.chat,id,true)||item:item);
    });
  }
  private tick():void{
    const now=this.current;
    if(!now)return;
    this.seconds=Math.max(0,Math.floor(((now.ended||Date.now())-now.started)/1000));
  }
  private update(item:ChildActivity):void{
    this.current=item;
    if(this.showing)this.slots=syncSlots<ChildStep,ChildStepSlot>(this.slots,item.steps,
      (step:ChildStep)=>step.id,(step:ChildStep)=>new ChildStepSlot(step));
    this.tick();
    if(childActive(item)&&this.ticker===-1)this.ticker=setInterval(()=>this.tick(),1000);
    if(!childActive(item)){clearInterval(this.ticker);this.ticker=-1;}
  }
  private inspect():void{
    // A percentage on a Scroll inside FIT_CONTENT feeds its own measured
    // height back as the constraint. Resolve against the window just once.
    this.windowHeight=0;
    try{
      const ui=this.getUIContext(),name=ui.getWindowName();
      if(name){
        const height=ui.px2vp(window.findWindow(name).getWindowProperties().windowRect.height);
        if(Number.isFinite(height)&&height>0)this.windowHeight=height;
      }
    }catch(_){}
    this.showing=true;
    const item=this.service?.activity.get(this.chat,this.tool.id,true);
    if(item)this.update(item);
  }
  private running():boolean{return this.current?childActive(this.current):this.tool.status==='Running';}
  private status():ResourceStr{
    const item=this.current;
    if(item?.status==='queued')return $r('app.string.subagent_status_queued');
    if(this.running()){
      if(item?.output)return $r('app.string.subagent_i18n_action_summarizing');
      if(item?.count)return $r('app.string.subagent_steps_executed',item.count);
      return $r('app.string.subagent_status_running');
    }
    if(item?.status==='cancelled'||!item&&this.tool.status==='Unknown')return item?.count?
      $r('app.string.subagent_stopped_with_tools',item.count):$r('app.string.subagent_status_stopped');
    if(item?.status==='failed'||!item&&this.tool.status==='Failed')return $r('app.string.subagent_status_incomplete');
    if(item?.count)return $r('app.string.subagent_completed_with_tools',item.count);
    return $r('app.string.subagent_status_completed');
  }
  private failure():Resource{
    if(this.current?.error==='CHILD_TOOL_DENIED')return $r('app.string.pang_child_tool_denied');
    if(this.current?.error==='CHILD_MODEL_UNAVAILABLE')return $r('app.string.pang_child_model_unavailable');
    if(this.current?.error==='CHILD_BAD_ARGUMENTS')return $r('app.string.pang_child_bad_arguments');
    if(this.current?.error==='EMPTY_SUBAGENT_RESULT')return $r('app.string.pang_empty_subagent_result');
    if(this.current?.error==='CHILD_STEP_LIMIT')return $r('app.string.pang_child_step_limit');
    return $r('app.string.pang_subagent_failed');
  }
  private mode():Resource{
    if(this.current?.forked)return this.current.readonly?$r('app.string.subagent_mode_fork_readonly'):$r('app.string.subagent_mode_fork');
    return this.current?.readonly?$r('app.string.subagent_mode_readonly'):$r('app.string.subagent_mode_general');
  }
  private title():ResourceStr{return this.current?.description||this.tool.argumentsSummary||$r('app.string.ui_misc_route_subagents');}
  private tint():ResourceColor{
    if(this.current?.status==='failed'||!this.current&&this.tool.status==='Failed')return $r('app.color.pang_danger');
    return this.running()?$r('app.color.pang_accent'):$r('app.color.pang_text_secondary');
  }
  @Builder private badge(){
    Text(this.mode()).fontSize(F.Footnote2).fontColor(this.tint())
      .backgroundColor(this.running()?$r('app.color.pang_accent_soft'):$r('app.color.pang_control_fill'))
      .padding({left:S.Dp6,right:S.Dp6,top:G.Xxs,bottom:G.Xxs}).borderRadius(R.Xs).id('child-mode')
  }
  @Builder private header(){
    Row({space:G.Sm}){
      Row(){}.width(7).height(7).borderRadius(G.Xs).backgroundColor(this.tint())
      this.badge()
      Text(this.current?.name||'').fontFamily('monospace').fontSize(F.Footnote2).fontColor($r('app.color.pang_text_secondary'))
        .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).flexShrink(1)
      Text(this.current?.model||'').fontSize(F.Footnote2).fontColor($r('app.color.pang_text_secondary'))
        .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).layoutWeight(1)
      if(this.running()&&this.current){
        Button($r('app.string.subagent_action_stop')).fontSize(F.Footnote1).id('child-stop')
          .constraintSize({minHeight:S.Dp44}).padding({left:G.Md,right:G.Md,top:G.Xs,bottom:G.Xs})
          .fontColor($r('app.color.pang_danger')).backgroundColor($r('app.color.eta_transparent'))
          .onClick(()=>{this.service?.activity.stop(this.chat,this.tool.id);})
      }
    }.width('100%')
  }
  @Builder private usage(){
    Flex({wrap:FlexWrap.Wrap}){
      if((this.current?.usage?.input||0)>0){
        Text($r('app.string.subagent_usage_input',String(this.current?.usage?.promptTokens||this.current?.usage?.input||0)))
          .fontSize(F.Footnote2).fontColor($r('app.color.pang_text_tertiary')).margin({right:G.Sm}).id('child-input')
      }
      if((this.current?.usage?.cachedTokens||0)>0){
        Text($r('app.string.subagent_usage_cached',String(this.current?.usage?.cachedTokens||0)))
          .fontSize(F.Footnote2).fontColor($r('app.color.pang_text_tertiary')).margin({right:G.Sm}).id('child-cache')
      }
      if((this.current?.usage?.output||0)>0){
        Text($r('app.string.subagent_usage_output',String(this.current?.usage?.output||0)))
          .fontSize(F.Footnote2).fontColor($r('app.color.pang_text_tertiary')).id('child-output-count')
      }
    }.width('100%')
  }
  @Builder private details(){
    Scroll(){
      Column({space:G.Lg}){
        Text(this.title()).fontSize(F.Body1).fontWeight(FontWeight.Bold).fontColor($r('app.color.pang_text_primary'))
          .width('100%').padding({right:S.Dp48}).id('child-inspector')
        this.header()
        if(this.current?.prompt){
          Column({space:G.Xs}){
            Row(){
              Text(this.current?.resumed?$r('app.string.subagent_prompt_resumed_label'):$r('app.string.subagent_prompt_label'))
                .fontSize(F.Footnote2).fontColor($r('app.color.pang_text_secondary')).layoutWeight(1)
              MarkdownCopyButton({text:this.current?.prompt||''})
            }.width('100%')
            Text(this.current?.prompt||'').fontSize(F.Body2).fontColor($r('app.color.pang_text_secondary'))
              .width('100%').copyOption(CopyOptions.LocalDevice).id('child-prompt')
          }.width('100%')
        }
        if(this.slots.length||this.running()){
          Column(){
            if((this.current?.omitted||0)>0){
              Text($r('app.string.subagent_omitted_steps',this.current?.omitted||0)).fontSize(F.Footnote2)
                .fontColor($r('app.color.pang_text_secondary')).width('100%')
            }
            ForEach(this.slots,(slot:ChildStepSlot)=>{ActivityStep({slot})},(slot:ChildStepSlot)=>slot.value.id)
            if(this.running()&&!this.slots.some((slot:ChildStepSlot)=>slot.value.status==='running')){
              Text(this.status()).fontSize(F.Body2).fontColor(this.tint()).width('100%')
                .constraintSize({minHeight:S.Dp32}).id('child-progress')
            }
          }.width('100%')
        }
        if(this.current?.status==='failed'||this.current?.status==='cancelled'||!this.current){
          Text(this.status()).fontSize(F.Body2).fontColor(this.tint()).width('100%').id('child-status')
          if(this.current?.error&&this.current?.status==='failed'){
            Text(this.failure()).id('child-error').fontSize(F.Footnote2).fontColor(this.tint()).copyOption(CopyOptions.LocalDevice)
          }
        }
        if(this.current?.output||!this.current&&this.tool.resultSummary){
          Column({space:G.Xs}){
            Row(){
              Text(this.running()?$r('app.string.subagent_output_streaming_label'):$r('app.string.subagent_output_summary_label'))
                .fontSize(F.Footnote2).fontColor($r('app.color.pang_text_secondary')).layoutWeight(1).id('child-output-label')
              MarkdownCopyButton({text:this.current?.output||this.tool.resultSummary||''})
            }.width('100%')
            if(this.store){
              StreamingMarkdown({content:this.current?.output||this.tool.resultSummary||'',streaming:this.running(),
                session:this.store.get(this.tool.id+'-summary')})
            }else{
              Text(this.current?.output||this.tool.resultSummary||'').fontSize(F.Body2).fontColor($r('app.color.pang_text_primary'))
                .width('100%').copyOption(CopyOptions.LocalDevice)
            }
          }.width('100%')
        }
        if(this.current?.usage){this.usage()}
      }.width('100%').alignItems(HorizontalAlign.Start).padding({left:G.Lg,right:G.Lg,top:G.Sm,bottom:G.Xxl})
    }.constraintSize({maxHeight:sheetBodyLimit(this.windowHeight,usesMeasuredSheet(this.windowWidth)?this.sheetHeight:0,0.76)}).width('100%')
  }
  build(){
    Row(){
      Column({space:G.Xxs}){
        Row({space:S.Dp6}){
          this.badge()
          Text(this.title()).fontSize(F.Body2).fontColor($r('app.color.pang_text_primary')).layoutWeight(1).id('child-title')
        }.width('100%')
        Text(this.status()).fontSize(F.Footnote2).fontColor(this.tint()).maxLines(1)
          .textOverflow({overflow:TextOverflow.Ellipsis}).width('100%').id('child-summary')
      }.layoutWeight(1)
      if(this.seconds>=3){
        Text($r('app.string.tool_elapsed_seconds',this.seconds)).fontSize(F.Footnote2)
          .fontColor($r('app.color.pang_text_secondary')).margin({left:G.Sm})
      }
      Image($r('app.media.ic_rounded_chevron_right')).width(S.Dp14).height(S.Dp14).margin({left:S.Dp6,right:G.Sm})
        .fillColor($r('app.color.pang_text_secondary'))
    }.width('100%').padding({top:S.Dp6,bottom:S.Dp6}).constraintSize({minHeight:S.Dp32})
      .id('child-activity-'+this.tool.id).accessibilityText($r('app.string.subagent_view_details'))
      .onClick(()=>this.inspect())
      .bindSheet($$this.showing,this.details,{
        height:usesMeasuredSheet(this.windowWidth)?SheetSize.LARGE:SheetSize.FIT_CONTENT,
        onHeightDidChange:(h:number)=>{this.sheetHeight=h;},showClose:true,backgroundColor:$r('app.color.pang_surface')})
  }
}
