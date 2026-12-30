// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentWorkProcess.kt,
// AgentWorkSteps.kt and AgentToolActivity.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { SubagentActivityRow } from '../../pang/library/SubagentActivityRow';
import { Subagents } from '../../../core/pang/tools/subagents';
import { pendingReplyId } from '../../../core/pang/chat/pendingReply';
import { PendingReplyIndicator } from '../../pang/chat/PendingReplyIndicator';
import { PlanStatus, PlanStep, planForWork, planDone } from '../../../core/pang/chat/planTool';
import { browserReceiptAction } from '../../../core/eta/browser/browserStrip';
import { BrowserReceiptStrip } from '../../pang/chat/BrowserReceiptStrip';
import { settingText } from '../../pang/shell/SettingText';
import { FoundationController } from '../../../core/foundation/controller';
import { activeSubagents,browserAction,exitCodeBadge } from '../../../core/pang/chat/agentToolActivity';
import { TaskEvidence } from '../../../core/pang/tasks/taskEvidence';
import { WorkspaceActivity } from '../../../core/pang/chat/fileActivity';
import { FileActivityPreview } from '../../pang/chat/FileActivityPreview';
import { AgentChatMessageUi, ThinkingMessageUi, ToolActivityMessageUi } from '../../../core/eta/model/conversation';
import { AgentWorkStep, WorkToolGroup, AgentWorkSummary, toWorkSteps, workSummary, outcomeLine } from '../../../core/eta/agentWorkSteps';
import { MarkdownRenderStore } from '../../../core/eta/markdown/markdownRendering';
import { EtaComponentSizes as S, MiuixFontSizes as F, EtaMessageDefaults as C } from '../../../core/eta/tokens';
import { toolLabel,toolIcon } from './ToolResources';
import { MarkdownCopyButton } from '../markdown/MarkdownContent';
import { EtaFontFamilies } from '../../../platform/EtaFonts';
import { ThinkingRow } from './ChatMessageItem';
import { syncSlots } from '../../../core/eta/renderKey';
import { recordedThinkingCount } from '../../../core/pang/chat/recordedThinking';
// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentWorkProcess.kt @ bc970716.
function androidToolName(name:string):string {
  switch(name){
    case 'mcp_search_tools':
    case 'mcp_call_tool':return 'mcp_call';
    case 'browser_input':
    case 'browser_click':
    case 'browser_open':
    case 'browser_snapshot':
    case 'browser_read':return 'browser_use';
    case 'generate_image':return 'image_generation';
    case 'web_fetch':return 'fetch_url';
    case 'system_status':return 'device_status';
    case 'calendar_draft':return 'search_calendar_events';
    case 'file_list':return 'list_directory';
    case 'file_search':return 'grep_files';
    case 'file_read':return 'read_file';
    case 'file_write':return 'write_file';
    case 'file_edit':return 'edit_file';
    default:return name;
  }
}
function workToolLabel(name:string):ResourceStr {
  if(name==='update_plan')return $r('app.string.tool_update_plan');
  switch(name){
    case 'character_memory_get':return $r('app.string.ui_misc_tool_character_memory_get');
    case 'character_memory_write':return $r('app.string.ui_misc_tool_character_memory_write');
    case 'set_reminder':return $r('app.string.port_reminder_create');
    case 'list_reminders':return $r('app.string.port_reminder_list');
    case 'cancel_reminder':return $r('app.string.port_reminder_cancel');
    case 'generate_image':return $r('app.string.image_gen_settings_title');
    case 'subagent':return $r('app.string.ui_misc_route_subagents');
    case 'time_now':return $r('app.string.time_now');
    case 'file_delete':return $r('app.string.action_delete');
    case 'calendar_draft':return $r('app.string.tool_ui_calendar_events_970349');
    case 'mcp_search_tools':return $r('app.string.trace_arg_mcp_search_tools');
    case 'mcp_call_tool':return $r('app.string.trace_arg_mcp_call_tool');
    case 'mcp_call':return $r('app.string.route_mcp_servers');
    default:return toolLabel(androidToolName(name));
  }
}
function workIcon(name:string):Resource {return name==='update_plan'?$r('app.media.ic_rounded_checklist'):toolIcon(androidToolName(name));}
function localTimeStatus(tool:ToolActivityMessageUi):ResourceStr{
  if(tool.toolName!=='time_now'||tool.argumentsSummary||tool.command||tool.resultSummary)return '';
  return tool.status==='Running'?$r('app.string.tool_status_running'):tool.status==='Success'?$r('app.string.tool_status_success'):tool.status==='Failed'?$r('app.string.tool_status_failed'):$r('app.string.tool_status_unknown');
}
// Steps and grouped calls keep their views (and each row's expanded state) while a run updates them:
// ForEach does not rebuild a child whose key is unchanged, so content is replaced inside observed slots.
@Observed
class WorkStepSlot {
  value:AgentWorkStep;
  last:boolean=false;
  constructor(value:AgentWorkStep){this.value=value;}
}
@Observed
class ToolCallSlot {
  value:ToolActivityMessageUi;
  constructor(value:ToolActivityMessageUi){this.value=value;}
}
@Component
struct ToolActivityRow {
  @Prop chat:string='';
  private browser():boolean{return browserAction(this.tool.toolName)&&!!this.controller&&!!this.chat;}
  private openBrowser():void{
    const owner=this.controller;
    if(!owner?.canConfirmTool(this.chat)||owner.browserAvailable(this.chat))return;
    owner.toggleBrowser();
  }
  controller?:FoundationController;
  evidence?:TaskEvidence;
  @State private activity:WorkspaceActivity|undefined=undefined;
  private release?:()=>void;
  private serial:number=0;
  private owner:string='';
  aboutToAppear():void{this.syncActivity();}
  private syncActivity():void{
    const ref=this.tool.workspace,next=ref?JSON.stringify([ref.owner,ref.turn,ref.step]):'';
    if(this.owner===next)return;
    this.serial++;this.owner=next;this.release?.();this.release=undefined;this.activity=undefined;
    if(ref)this.release=this.evidence?.observe(()=>{void this.loadActivity();});
  }
  aboutToDisappear():void{this.serial++;this.owner='';this.release?.();this.release=undefined;this.activity=undefined;}
  private async loadActivity():Promise<void>{
    const n=++this.serial,ref=this.tool.workspace;
    if(!ref||!this.evidence)return;
    try{const item=await this.evidence.activity(ref);if(this.serial===n)this.activity=item;}
    catch(_){if(this.serial===n)this.activity=undefined;}
  }
  @Prop @Watch('syncActivity') tool:ToolActivityMessageUi={kind:'tool',id:'',toolName:'',status:'Unknown',argumentsSummary:'',command:null,resultSummary:null,imageCount:0};
  @State private expanded:boolean=false;
  private browserReceipt():boolean{return this.tool.status==='Success'&&!!browserReceiptAction(this.tool.toolName);}
  private details():boolean {return this.browserReceipt()||this.browser()||!!this.tool.command||!!this.tool.resultSummary&&this.tool.resultSummary.trim()!==outcomeLine(this.tool);}
  build(){
    if(this.activity){FileActivityPreview({entry:this.activity})}
    else{Column(){Row(){Column(){Text(this.tool.argumentsSummary||workToolLabel(this.tool.toolName)).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface'));if(outcomeLine(this.tool)){Text(outcomeLine(this.tool)||'').fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))}else if(localTimeStatus(this.tool)){Text(localTimeStatus(this.tool)).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))}}.layoutWeight(1).alignItems(HorizontalAlign.Start)
    if(exitCodeBadge(this.tool)!==undefined){
      Text($r('app.string.terminal_exit_code_badge',exitCodeBadge(this.tool)??0)).fontSize(F.Footnote1).fontColor($r('app.color.miuix_error'))
    }
    if(this.details()){Image($r('app.media.ic_rounded_chevron_right')).width(S.Dp14).height(S.Dp14).rotate({angle:this.expanded?C.ChevronExpandedDegrees:S.Dp0}).fillColor($r('app.color.eta_message_chevron'))}
  }.width('100%').constraintSize({minHeight:S.Dp48}).padding({top:S.Dp6,bottom:S.Dp6,right:S.Dp8}).accessibilityGroup(true)
      .id(this.browserReceipt()?'browser-step-'+this.tool.toolName:'')
      .accessibilityDescription(this.details()?settingText(this.getUIContext(),this.expanded?'tool_details_collapse':'tool_details_expand'):'')
      .onClick(this.details()?()=>{this.expanded=!this.expanded;}:undefined)
    if(this.expanded){Column({space:S.Dp8}){
      if(this.browserReceipt()){BrowserReceiptStrip({ownerId:this.tool.id})}
      if(this.browser()){
        Button($r('app.string.ui_open_current_browser_58358e')).constraintSize({minHeight:44}).fontSize(F.Body2)
          .id('tool-open-browser').onClick(()=>this.openBrowser())
      }
      if(this.tool.command){Column(){Row(){Text(this.tool.argumentsSummary||$r('app.string.shell_command')).fontSize(F.Footnote2).layoutWeight(1);MarkdownCopyButton({command:true,text:this.tool.command})};Scroll(){Text(this.tool.command).fontFamily(EtaFontFamilies.Normal).fontSize(F.Footnote2).copyOption(CopyOptions.LocalDevice)}.scrollable(ScrollDirection.Horizontal)}.padding(S.Dp12).backgroundColor($r('app.color.miuix_surface_container')).borderRadius(S.Dp10)}if(this.tool.resultSummary){Text(this.tool.resultSummary).fontColor($r('app.color.miuix_on_surface_variant_summary')).fontSize(F.Footnote2).maxLines(S.Dp12).textOverflow({overflow:TextOverflow.Ellipsis}).copyOption(CopyOptions.LocalDevice).width('100%').padding({left:S.Dp12,right:S.Dp12,top:S.Dp10,bottom:S.Dp10}).backgroundColor($r('app.color.miuix_surface_container')).borderRadius(S.Dp10)}}.width('100%').alignItems(HorizontalAlign.Start).padding({top:S.Dp2,bottom:S.Dp8,right:S.Dp4})}
  }.width('100%')}
  }
}
@Component
struct ToolGroupRow {
  subagents?:Subagents;
  @Prop chat:string='';
  store?:MarkdownRenderStore;
  controller?:FoundationController;
  evidence?:TaskEvidence;
  @Prop @Watch('syncCalls') group:WorkToolGroup={kind:'group',key:'',toolName:'',calls:[],running:false,failedCount:0};
  @State private manual:boolean|undefined=undefined;
  private subagent():boolean{return this.group.toolName==='subagent';}
  private isExpanded():boolean{return this.manual??(this.subagent()&&this.group.running);}
  @State private calls:ToolCallSlot[]=[];
  aboutToAppear():void {this.syncCalls();}
  private syncCalls():void {this.calls=syncSlots<ToolActivityMessageUi,ToolCallSlot>(this.calls,this.group.calls,(tool:ToolActivityMessageUi)=>tool.id,(tool:ToolActivityMessageUi)=>new ToolCallSlot(tool));}
  build(){Column(){Row(){Column(){
    if(this.subagent()){
      Text(this.group.running?$r('app.string.subagent_group_running',this.group.calls.length):
        $r('app.string.subagent_group_completed',this.group.calls.length)).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface'))
        .id('child-group-title')
    }else{
      Row(){Text(workToolLabel(this.group.toolName)).fontSize(F.Body2);Text($r('app.plural.tool_group_calls',this.group.calls.length,this.group.calls.length)).fontSize(F.Body2)}
    }
    if(this.subagent()&&this.group.running){
      Text($r('app.string.subagent_group_active_count',activeSubagents(this.group.calls))).fontSize(F.Footnote2)
        .fontColor($r('app.color.miuix_on_surface_variant_summary')).id('child-group-count')
    }else if(this.group.running){Text(this.group.calls[this.group.calls.length-1]?.argumentsSummary||'').fontSize(F.Footnote2).maxLines(1)}
    else if(this.group.failedCount>0){Text($r('app.plural.work_summary_failed',this.group.failedCount,this.group.failedCount)).fontSize(F.Footnote2).fontColor($r('app.color.miuix_error'))}
  }.layoutWeight(1).alignItems(HorizontalAlign.Start)
    Image($r('app.media.ic_rounded_chevron_right')).width(S.Dp14).height(S.Dp14).rotate({angle:this.isExpanded()?C.ChevronExpandedDegrees:S.Dp0}).fillColor($r('app.color.eta_message_chevron'))
  }.width('100%').constraintSize({minHeight:S.Dp48}).padding({top:S.Dp6,bottom:S.Dp6}).accessibilityGroup(true)
      .accessibilityDescription(this.isExpanded()?$r('app.string.tool_details_collapse'):$r('app.string.tool_details_expand'))
      .id(this.subagent()?'child-group-details':'group-details-'+this.group.key)
      .onClick(()=>{this.manual=!this.isExpanded();})
    if(this.isExpanded()){Column(){ForEach(this.calls,(slot:ToolCallSlot)=>{ToolCallView({subagents:this.subagents,chat:this.chat,store:this.store,controller:this.controller,evidence:this.evidence,slot})},(slot:ToolCallSlot)=>slot.value.id)}.padding({bottom:S.Dp4})}
  }.width('100%')}
}
@Component
struct ToolCallView {
  subagents?:Subagents;
  @Prop chat:string='';
  store?:MarkdownRenderStore;
  controller?:FoundationController;
  evidence?:TaskEvidence;
  @ObjectLink slot:ToolCallSlot;
  build(){Row(){Row(){}.width(S.Dp5).height(S.Dp5).borderRadius(S.Dp5/2).backgroundColor(this.slot.value.status==='Failed'?$r('app.color.miuix_error'):$r('app.color.miuix_primary')).margin({top:S.Dp13,right:S.Dp8});
    if(this.slot.value.toolName==='subagent'&&this.subagents){
      SubagentActivityRow({tool:this.slot.value,service:this.subagents,chat:this.chat,store:this.store}).layoutWeight(1)
    }else{
      ToolActivityRow({chat:this.chat,controller:this.controller,evidence:this.evidence,tool:this.slot.value}).layoutWeight(1)
    }}.alignItems(VerticalAlign.Top)}
}
@Component
struct PlanChecklist {
  @Prop items:PlanStep[]=[];
  private label(status:PlanStatus):Resource{
    if(status==='done')return $r('app.string.plan_status_done');
    if(status==='doing')return $r('app.string.plan_status_doing');
    return status==='skipped'?$r('app.string.plan_status_skipped'):$r('app.string.plan_status_todo');
  }
  private tint(status:PlanStatus):Resource{
    return status==='doing'?$r('app.color.miuix_primary'):$r('app.color.pang_text_secondary');
  }
  @Builder private marker(status:PlanStatus){
    Stack(){
      if(status==='done'){
        Image($r('app.media.pang_symbol_check_circle')).width(S.Dp16).height(S.Dp16).fillColor(this.tint(status))
      }else{
        Image($r('app.media.ic_rounded_radio_button_unchecked')).width(S.Dp16).height(S.Dp16).fillColor(this.tint(status))
        if(status==='doing'){Image($r('app.media.ic_rounded_play_arrow')).width(S.Dp12).height(S.Dp12).fillColor(this.tint(status))}
        if(status==='skipped'){Row(){}.width(S.Dp8).height(S.Dp2).backgroundColor(this.tint(status))}
      }
    }.width(S.Dp16).height(S.Dp16).accessibilityLevel('yes').accessibilityText(this.label(status))
  }
  build(){
    Column({space:S.Dp4}){
      Text($r('app.string.plan_header',planDone(this.items),this.items.length)).fontSize(F.Footnote1)
        .fontColor($r('app.color.pang_text_secondary')).id('pane-plan-header')
      ForEach(this.items,(item:PlanStep,index:number)=>{
        Row({space:S.Dp8}){
          this.marker(item.status)
          Text(item.text).fontSize(F.Body2).layoutWeight(1)
            .fontColor(item.status==='done'||item.status==='skipped'?$r('app.color.pang_text_secondary'):$r('app.color.pang_text_primary'))
            .decoration({type:item.status==='skipped'?TextDecorationType.LineThrough:TextDecorationType.None})
        }.width('100%').id('pane-plan-step-'+index)
      },(item:PlanStep,index:number)=>String(index)+'-'+item.status+'-'+item.text)
    }.width('100%').alignItems(HorizontalAlign.Start).padding({top:S.Dp4,bottom:S.Dp4})
  }
}
@Component
struct WorkStepView {
  controller?:FoundationController;
  evidence?:TaskEvidence;
  subagents:Subagents|undefined=undefined;
  @Prop chat:string='';
  @ObjectLink slot:WorkStepSlot;
  store:MarkdownRenderStore|undefined=undefined;
  private failed():boolean {const step=this.slot.value;return step.kind==='group'?step.failedCount>0:step.message.kind==='tool'&&step.message.status==='Failed';}
  @Builder private content(){
    if(planForWork(this.slot.value).length){PlanChecklist({items:planForWork(this.slot.value)})}
    else if(this.slot.value.kind==='group'){ToolGroupRow({subagents:this.subagents,chat:this.chat,store:this.store,controller:this.controller,evidence:this.evidence,group:this.slot.value})}
    else if(this.slot.value.message.kind==='thinking'){ThinkingRow({message:this.slot.value.message as ThinkingMessageUi,store:this.store})}
    else if(this.slot.value.message.kind==='tool'&&this.slot.value.message.toolName==='subagent'&&this.subagents){
      SubagentActivityRow({tool:this.slot.value.message as ToolActivityMessageUi,service:this.subagents,chat:this.chat,store:this.store})
    }
    else if(this.slot.value.message.kind==='tool'){ToolActivityRow({chat:this.chat,controller:this.controller,evidence:this.evidence,tool:this.slot.value.message as ToolActivityMessageUi})}
    else if(this.slot.value.message.kind==='toolSummary'){Text(this.slot.value.message.tools.join(' · ')).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary'))}
  }
  build(){
      Row(){Stack({alignContent:Alignment.Top}){
        // A 100% height divider measures against the chat viewport and would
        // push the next tool below the composer. Paint the connector instead.
        Stack(){Image(this.slot.value.kind==='single'&&this.slot.value.message.kind==='thinking'?$r('app.media.ic_rounded_lightbulb'):this.slot.value.kind==='group'?workIcon(this.slot.value.toolName):this.slot.value.message.kind==='tool'?workIcon(this.slot.value.message.toolName):$r('app.media.ic_rounded_build')).width(S.Dp12).height(S.Dp12).fillColor(this.failed()?$r('app.color.miuix_error'):$r('app.color.miuix_primary'))}.width(C.WorkNodeSize).height(C.WorkNodeSize).borderRadius(C.WorkNodeSize).backgroundColor($r('app.color.miuix_secondary_container')).margin({top:(S.Dp48-C.WorkNodeSize)/2})
      }.width(C.WorkGutterWidth).alignSelf(ItemAlign.Stretch).margin({right:C.WorkGutterGap})
        .linearGradient({angle:90,colors:[
          [Color.Transparent,(C.WorkGutterWidth-S.Dp1)/(2*C.WorkGutterWidth)],
          [this.slot.last?Color.Transparent:$r('app.color.eta_markdown_divider'),(C.WorkGutterWidth-S.Dp1)/(2*C.WorkGutterWidth)],
          [this.slot.last?Color.Transparent:$r('app.color.eta_markdown_divider'),(C.WorkGutterWidth+S.Dp1)/(2*C.WorkGutterWidth)],
          [Color.Transparent,(C.WorkGutterWidth+S.Dp1)/(2*C.WorkGutterWidth)]
        ]})
      Column(){this.content()}.layoutWeight(1)
      }.width('100%').alignItems(VerticalAlign.Top)
  }
}
@Component
export struct AgentWorkProcess {
  controller?:FoundationController;
  evidence?:TaskEvidence;
  subagents:Subagents|undefined=undefined;
  @Prop chat:string='';
  @Prop @Watch('syncSteps') messages:AgentChatMessageUi[]=[];
  @State private steps:WorkStepSlot[]=[];
  @Consume('pangFoldFinished') private foldFinished:boolean=true;
  @Prop foldedTurn:boolean|undefined=undefined;
  @Prop active:boolean=false;
  @Prop identity:string='';
  onUserExpansion:(key:string,expanded:boolean)=>void=()=>{};
  store:MarkdownRenderStore|undefined=undefined;
  @State private expansionRevision:number=0;
  @State private localExpanded:boolean|undefined=undefined;
  @State private runningName:string='';
  @State private runningArgs:string='';
  @State private seconds:number=0;
  @State private recordedSummary:AgentWorkSummary={thinkingCount:0,toolCount:0,failedCount:0};
  aboutToAppear():void {this.syncSteps();}
  private syncSteps():void {
    const steps=syncSlots<AgentWorkStep,WorkStepSlot>(this.steps,toWorkSteps(this.messages),(step:AgentWorkStep)=>step.key,(step:AgentWorkStep)=>new WorkStepSlot(step));
    steps.forEach((slot:WorkStepSlot,index:number)=>{const last=index===steps.length-1;if(slot.last!==last)slot.last=last;});
    this.steps=steps;
    let name='',args='';
    for(const message of this.messages){
      if(message.kind==='tool'&&message.status==='Running'){
        name=message.toolName;
        args=message.argumentsSummary;
      }
    }
    this.runningName=name;
    this.runningArgs=args;
    let seconds=0;
    for(const item of this.messages){
      if(item.kind==='thinking'&&item.elapsedSeconds&&item.elapsedSeconds>0)seconds+=item.elapsedSeconds;
    }
    if(this.seconds!==seconds)this.seconds=seconds;
    const summary=workSummary(this.messages);
    this.recordedSummary={thinkingCount:recordedThinkingCount(this.messages),toolCount:summary.toolCount,failedCount:summary.failedCount};
  }
  private showToolCount():boolean {
    if(this.foldedTurn!==undefined)return false;
    // A child has its own step history. The parent counts the delegation once,
    // including when a tool inside that child failed.
    return this.recordedSummary.failedCount===0||
      this.messages.some((message:AgentChatMessageUi)=>message.kind==='tool'&&message.toolName==='subagent');
  }
  private expandByDefault():boolean {return !this.active&&!this.foldFinished;}
  private expanded():boolean {
    if(this.foldedTurn!==undefined)return this.foldedTurn;
    return this.expansionRevision>=0&&(this.store?.get(this.identity).thinkingExpanded(this.expandByDefault())??
      this.localExpanded??this.expandByDefault());
  }
  private toggle():void{
    // Notify before layout grows. Replaying saved steps must not pause a stream.
    this.onUserExpansion(this.identity,!this.expanded());
    if(this.foldedTurn!==undefined)return;
    if(this.store)this.store.get(this.identity).toggleWork(this.expandByDefault());else this.localExpanded=!this.expanded();
    this.expansionRevision++;
  }
  private headerIcon():Resource {
    if(this.runningName)return workIcon(this.runningName);
    if(this.active)return $r('app.media.ic_rounded_lightbulb');
    return this.recordedSummary.failedCount>0?$r('app.media.ic_rounded_error_outline'):$r('app.media.ic_rounded_checklist');
  }
  private headerTint():Resource {
    if(this.runningName||this.active)return $r('app.color.miuix_primary');
    return this.recordedSummary.failedCount>0?$r('app.color.miuix_error'):$r('app.color.miuix_on_surface_variant_summary');
  }
  @Builder private completedSummary(){
    Text(){
      Span($r('app.string.eta_turn_process'))
      if(this.recordedSummary.failedCount>0){
        Span(' · ')
        Span($r('app.plural.work_summary_failed',this.recordedSummary.failedCount,this.recordedSummary.failedCount))
          .fontColor($r('app.color.pang_danger'))
      }
      if(this.recordedSummary.thinkingCount>0){
        Span(' · ')
        Span($r('app.plural.work_summary_thinking',this.recordedSummary.thinkingCount,this.recordedSummary.thinkingCount))
      }
      if(this.recordedSummary.toolCount>0){
        Span(' · ')
        Span(this.showToolCount()?
          $r('app.plural.work_summary_tools',this.recordedSummary.toolCount,this.recordedSummary.toolCount):
          $r('app.plural.work_summary_steps',this.recordedSummary.toolCount,this.recordedSummary.toolCount))
      }
      if(this.seconds>0){
        Span(' · ')
        Span(this.seconds>=60?$r('app.string.eta_turn_duration_min_sec',Math.floor(this.seconds/60),this.seconds%60):
          $r('app.string.eta_turn_duration_sec',this.seconds))
      }
    }.fontSize(F.Footnote1).letterSpacing(this.foldedTurn!==undefined?-0.25:0).fontColor($r('app.color.pang_text_tertiary')).flexShrink(1)
      .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
  }
  build(){Column(){
    if(pendingReplyId(this.active,this.messages)){
      PendingReplyIndicator({identity:pendingReplyId(this.active,this.messages)})
    }else{
    Row(){Stack(){Image(this.headerIcon()).width(S.Dp15).height(S.Dp15).fillColor(this.headerTint()).margin({right:S.Dp0})}.width(S.Dp24).margin({right:C.WorkGutterGap})
      if(this.runningName){
        Text(){
          Span(this.runningName.includes('search')?$r('app.string.completion_searching'):$r('app.string.completion_working'))
          Span(' · ')
          Span(this.runningArgs||workToolLabel(this.runningName))
        }.fontSize(F.Footnote1).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).fontColor($r('app.color.miuix_on_surface_variant_summary')).layoutWeight(1)
      }else if(this.active){Text($r('app.string.completion_thinking')).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary')).layoutWeight(1)}else{this.completedSummary()}
      Image($r('app.media.ic_rounded_chevron_right')).width(S.Dp14).height(S.Dp14).margin({left:S.Dp4}).rotate({angle:this.expanded()?-90:90}).fillColor($r('app.color.miuix_on_surface_variant_summary'))
    }.width('100%').constraintSize({minHeight:this.active?S.Dp48:30}).padding({right:S.Dp8}).id('pang-work-process-header').onClick(()=>this.toggle()).accessibilityText(this.expanded()?$r('app.string.work_collapse'):$r('app.string.work_expand'))
    if(this.foldedTurn===undefined&&this.expanded()){Column(){ForEach(this.steps,(slot:WorkStepSlot)=>{WorkStepView({controller:this.controller,subagents:this.subagents,chat:this.chat,evidence:this.evidence,slot,store:this.store})},(slot:WorkStepSlot)=>slot.value.key)}.padding({bottom:S.Dp6})}
    }
  }.width('100%').padding({left:pendingReplyId(this.active,this.messages)?0:S.Dp16,
    right:pendingReplyId(this.active,this.messages)?0:S.Dp16,top:S.Dp4,bottom:S.Dp8})}
}
