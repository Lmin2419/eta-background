// Ported from DesktopSessionSheets.kt and DesktopChatProjector.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { DeskMessage } from '../../../core/pang/desktop/desktopClient';
import { DisplayTool, TurnData } from '../../../core/pang/desktop/desktopSession';
import { compactDesktopCount, desktopRate, exactDesktopCount } from '../../../core/pang/desktop/desktopInspect';
import { PangSpacing as S, PangTypography as T, PangShapes as R } from '../../../core/eta/pangTokens';
import { sessionElapsed } from './DesktopUsageDetails';

export function desktopToolLabel(tool:DisplayTool):ResourceStr{
  switch(tool.kind){
    case 'read':return $r('app.string.desktop_tool_read',tool.target);
    case 'edit':return $r('app.string.desktop_tool_edit',tool.target);
    case 'write':return $r('app.string.desktop_tool_write',tool.target);
    case 'create':return $r('app.string.desktop_tool_create',tool.target);
    case 'patch':
      if((tool.count??0)>1)return $r('app.plural.desktop_changes_files',tool.count,tool.count);
      return tool.target?$r('app.string.desktop_tool_patch',tool.target):'apply_patch';
    case 'grep':return $r('app.string.desktop_tool_grep',tool.target);
    case 'glob':return $r('app.string.desktop_tool_glob',tool.target);
    case 'fetch':return $r('app.string.desktop_tool_fetch',tool.target);
    case 'search':return $r('app.string.desktop_tool_search',tool.target);
    case 'skill':return $r('app.string.desktop_tool_skill',tool.target);
    case 'todo':return $r('app.string.desktop_tool_todo',tool.done??0,tool.count??0);
    case 'job':return $r('app.string.desktop_tool_job',tool.target);
    case 'schedule':return $r('app.string.desktop_tool_schedule',tool.target);
    case 'terminal':return $r('app.string.desktop_tool_terminal',tool.target);
    case 'present':return $r('app.string.desktop_tool_present',tool.target);
    case 'workflow':return $r('app.string.desktop_workflow_tool',tool.target);
    default:return tool.target;
  }
}
export function desktopTrigger(kind:string):Resource{
  switch(kind){
    case 'subagent-settled':return $r('app.string.desktop_trigger_subagent_settled');
    case 'agent-message':return $r('app.string.desktop_trigger_agent_message');
    case 'schedule':return $r('app.string.desktop_trigger_schedule');
    case 'goal':
    case 'tool-goal':return $r('app.string.desktop_trigger_goal');
    case 'team':
    case 'team-message':return $r('app.string.desktop_trigger_team');
    case 'webhook':return $r('app.string.desktop_trigger_webhook');
    case 'skill-catalog':return $r('app.string.desktop_trigger_skill_catalog');
    case 'plan-mode':return $r('app.string.desktop_trigger_plan_mode');
    case 'tool-jobs':return $r('app.string.desktop_trigger_jobs');
    case 'user-approval':return $r('app.string.desktop_trigger_approval');
    case 'user-question-reply':return $r('app.string.desktop_trigger_question_reply');
    case 'model-selection':return $r('app.string.desktop_trigger_model');
    case 'working-directory':return $r('app.string.desktop_trigger_cwd');
    case 'skill-invocation':return $r('app.string.desktop_trigger_skill');
    case 'agent-instructions':return $r('app.string.desktop_trigger_instructions');
    case 'session-reference':return $r('app.string.desktop_trigger_session_reference');
    case 'plugin-reference':return $r('app.string.desktop_trigger_plugin_reference');
    case 'session-auto-resume':return $r('app.string.desktop_trigger_auto_resume');
    case 'im':return $r('app.string.desktop_trigger_im');
    case 'hooks-claude-code':
    case 'hooks-codex':return $r('app.string.desktop_trigger_hook');
    default:return $r('app.string.desktop_trigger_other');
  }
}

@Component
export struct DesktopTurn {
  @Prop turn:TurnData;
  @Prop sequence:number=0;
  @Prop canFork:boolean=false;
  fork:(sequence:number)=>void=()=>{};
  @State private expanded:boolean=false;
  private promptTokens():number{return this.turn.input+this.turn.read+this.turn.write;}
  private clock(stamp:number):string{
    const d=new Date(stamp),today=new Date();
    const prefix=d.toDateString()===today.toDateString()?'':(d.getMonth()+1)+'/'+d.getDate()+' ';
    return prefix+String(d.getHours()).padStart(2,'0')+':'+String(d.getMinutes()).padStart(2,'0');
  }
  @Builder private note(text:ResourceStr){
    Text(text).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight).fontColor($r('app.color.pang_text_secondary'))
      .width('100%').copyOption(CopyOptions.InApp)
  }
  @Builder private details(){
    if(this.turn.models.length){this.note($r('app.string.desktop_model_line',this.turn.models.join('，')))}
    if(this.turn.hasUsage){
      Text(){
        Span($r('app.string.desktop_usage_input',exactDesktopCount(this.turn.input)))
        Span(' · ')
        Span($r('app.string.desktop_usage_cache_read',exactDesktopCount(this.turn.read)))
        if(this.turn.write){
          Span(' · ')
          Span($r('app.string.desktop_usage_cache_write',exactDesktopCount(this.turn.write)))
        }
        Span(' · ')
        Span($r('app.string.desktop_usage_output',exactDesktopCount(this.turn.output)))
        if(this.turn.reasoning){Span($r('app.string.desktop_usage_reasoning',exactDesktopCount(this.turn.reasoning)))}
      }.fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight).fontColor($r('app.color.pang_text_secondary')).width('100%')
    }
    if(this.turn.response||this.turn.speed||this.turn.tools){
      Text(){
        if(this.turn.response){
          Span($r('app.string.desktop_speed_ttft',''))
          Span(sessionElapsed(this.turn.response))
        }
        if(this.turn.speed){
          if(this.turn.response){Span(' · ')}
          Span(desktopRate(this.turn.speed)+' tok/s')
        }
        if(this.turn.tools){
          if(this.turn.response||this.turn.speed){Span(' · ')}
          Span($r('app.string.desktop_speed_tools',''))
          Span(sessionElapsed(this.turn.tools))
        }
      }.fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
    }
    if(this.turn.started>=0){this.note($r('app.string.desktop_time_line',this.clock(this.turn.started),this.turn.steps))}
    if(this.canFork){
      Button($r('app.string.desktop_action_branch_latest')).id('desktop-branch-at-'+this.sequence)
        .constraintSize({minHeight:S.MinTouchTarget}).backgroundColor($r('app.color.pang_surface_sunken'))
        .fontColor($r('app.color.pang_text_primary')).onClick(()=>this.fork(this.sequence))
    }
  }
  build(){
    Column({space:S.Sm}){
      Text(){
        Span($r('app.string.desktop_turn'))
        if(this.turn.started>=0&&this.turn.ended>=this.turn.started){
          Span(' · ')
          Span(sessionElapsed(this.turn.ended-this.turn.started))
        }
        if(this.turn.hasUsage){
          Span(' · '+compactDesktopCount(this.promptTokens()+this.turn.output)+' tok')
          if(this.promptTokens()>0){
            Span(' · ')
            Span($r('app.string.desktop_cache_hit',Math.round(this.turn.read*100/this.promptTokens())))
          }
        }
      }.fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary')).textAlign(TextAlign.Center)
        .constraintSize({minHeight:S.MinTouchTarget}).width('100%').id('desktop-turn-'+this.sequence)
        .accessibilityRole(AccessibilityRoleType.BUTTON).onClick(()=>{this.expanded=!this.expanded;})
      if(this.expanded){this.details()}
    }.width('100%').padding({left:S.Md,right:S.Md}).borderRadius(R.Md)
      .backgroundColor(this.expanded?$r('app.color.pang_surface'):Color.Transparent)
  }
}
