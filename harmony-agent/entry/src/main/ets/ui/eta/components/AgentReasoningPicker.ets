// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentChatInputBar.kt (reasoning controls) @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// PANG Harmony 40 B5: native menu for supported conversation-level reasoning settings.
// Only the controller determines capabilities, locking, persistence and protocol behavior.
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { ReasoningEffort } from '../../../core/eta/protocol/providerTypes';
import { EtaChatDefaults as C, EtaComponentSizes as S } from '../../../core/eta/tokens';
@Component
export struct AgentReasoningPicker {
  @Prop @Watch('sync') state:ShellState=emptyShellState();
  controller:FoundationController|undefined=undefined;
  @State private efforts:ReasoningEffort[]=[];
  @State private override:ReasoningEffort|null=null;
  @State private locked:boolean=true;
  @State private menuVisible:boolean=false;
  private openedId:string='';
  private openedProfile:string='';
  private openedModel:string='';
  aboutToAppear():void{this.sync();}
  private sync():void{
    const id=this.state.chat.id,choices=this.controller?.reasoningChoices(id);
    this.efforts=choices?.efforts||[];
    this.override=choices?.override??null;
    this.locked=!choices||choices.locked||this.state.busy||this.state.chat.active;
    if(this.locked||!this.efforts.length||this.openedId!==id||this.openedProfile!==this.state.chat.profileId||this.openedModel!==this.state.chat.model)this.menuVisible=false;
  }
  private label(effort:ReasoningEffort|null):Resource{
    switch(effort){
      case null:return $r('app.string.pang_reasoning_inherit');
      case 'off':return $r('app.string.pang_reasoning_off');
      case 'default':return $r('app.string.pang_reasoning_default');
      case 'minimal':return $r('app.string.pang_reasoning_minimal');
      case 'low':return $r('app.string.pang_reasoning_low');
      case 'medium':return $r('app.string.pang_reasoning_medium');
      case 'high':return $r('app.string.pang_reasoning_high');
      case 'xhigh':return $r('app.string.pang_reasoning_xhigh');
      case 'max':return $r('app.string.pang_reasoning_max');
    }
  }
  private currentLabel():string{return this.getUIContext().getHostContext()!.resourceManager.getStringSync(this.label(this.override).id);}
  private open():void{
    const owner=this.controller;if(!owner)return;
    const state=owner.snapshot(),choices=owner.reasoningChoices(state.chat.id);
    if(!state.chat.id||state.busy||state.chat.active||choices.locked||!choices.efforts.length)return;
    this.openedId=state.chat.id;this.openedProfile=state.chat.profileId;this.openedModel=state.chat.model;
    this.efforts=choices.efforts;this.override=choices.override;this.menuVisible=true;
  }
  private choose(effort:ReasoningEffort|null):void{
    const owner=this.controller;this.menuVisible=false;if(!owner)return;
    const state=owner.snapshot();
    if(state.chat.id!==this.openedId||state.chat.profileId!==this.openedProfile||state.chat.model!==this.openedModel||state.busy||state.chat.active)return;
    const choices=owner.reasoningChoices(state.chat.id);
    if(choices.locked||!choices.efforts.length||(effort!==null&&!choices.efforts.includes(effort)))return;
    if(choices.override!==effort)void owner.setConversationReasoning(state.chat.id,effort);
  }
  @Builder private menu(){
    Menu(){
      MenuItem({content:this.label(null)}).selected(this.override===null).onClick(()=>this.choose(null))
      ForEach(this.efforts,(effort:ReasoningEffort)=>{
        MenuItem({content:this.label(effort)}).selected(this.override===effort).onClick(()=>this.choose(effort))
      },(effort:ReasoningEffort)=>effort)
    }
  }
  build(){
    if(!this.locked&&this.efforts.length>0){
      Button({type:ButtonType.Normal}){
        Image($r('app.media.ic_atom')).width(C.ThinkingIconSize).height(C.ThinkingIconSize)
          .fillColor(this.override===null?$r('app.color.miuix_on_surface_variant_actions'):$r('app.color.miuix_on_surface'))
      }.width(C.ActionSize).height(C.ActionSize).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
        .id('pang-reasoning-picker').accessibilityText($r('app.string.chat_reasoning_effort',this.currentLabel()))
        .onClick(()=>this.open()).bindMenu(this.menuVisible,this.menu,{placement:Placement.TopLeft,onDisappear:()=>{this.menuVisible=false;}})
    }
  }
}
