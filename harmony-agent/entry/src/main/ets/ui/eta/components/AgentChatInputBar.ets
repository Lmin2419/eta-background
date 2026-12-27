// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentChatInputBar.kt, AgentChatFileAttachments.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { PangShapes as PangComposerShapes } from '../../../core/eta/pangTokens';
import { AgentChatQueueStrip } from './AgentChatQueueStrip';
import { productChatModelId, productChatFixtureBadge } from '../../../platform/ChatProduct';
import { EtaHaptics } from '../../../platform/EtaHaptics';
import { hideKeyboard } from '../../../platform/EtaKeyboard';
import { EtaHaptic } from '../../../core/eta/hapticFeedback';
import { modelCount } from '../../../core/eta/modelPicker';
import { EtaChatDefaults as C, EtaComponentSizes as S, MiuixFontSizes as F, EtaModelPickerDefaults as M } from '../../../core/eta/tokens';
import { AgentModelPickerContent, ModelBrandMark } from './AgentModelPicker';
import { AgentReasoningPicker } from './AgentReasoningPicker';
import { ChatAttachmentStrip } from '../../pang/media/ChatAttachmentStrip';
import { SelectedTextAttachmentButton } from '../../pang/media/SelectedTextAttachmentButton';

@Component
export struct AgentChatInputBar {
  @Prop @Watch('syncInput') state: ShellState = emptyShellState();
  controller: FoundationController | undefined = undefined;
  @State private text: string = '';
  @State private quickVisible: boolean = false;
  @State private modelSheetVisible: boolean = false;
  @State private inputTop: number = S.Dp0;
  private identity: string = '';
  private revision: number = -1;
  private selectionStart:number=-1;
  private selectionEnd:number=-1;
  private holdingMic:boolean=false;
  private sentFromKeyboard: boolean = false;
  aboutToAppear(): void { this.syncInput(); }
  private syncInput(): void {
    if(this.identity!==this.state.chat.id||this.revision!==this.state.chat.inputVersion) {
      this.selectionStart=-1;this.selectionEnd=-1;this.identity=this.state.chat.id;this.revision=this.state.chat.inputVersion;this.text=this.state.chat.input;
    }
    // 回复真的开始了才收键盘；没发出去就留着让人改。
    if(this.sentFromKeyboard&&this.state.chat.active){this.sentFromKeyboard=false;hideKeyboard(this.getUIContext());}
    const open=this.state.sheet==='models'&&!this.state.chat.active;
    this.quickVisible=open&&modelCount(this.state.picker)<=M.ModelPopupLimit;
    this.modelSheetVisible=open&&modelCount(this.state.picker)>M.ModelPopupLimit;
  }
  private dismissPicker(): void { if(this.state.sheet==='models')this.controller?.back(); }
  private canSend(): boolean { return this.text.trim().length>0||!!this.state.chat.attachments?.length; }
  private primaryStop(): boolean { return this.state.chat.active&&!this.canSend(); }
  private send(immediate:boolean=false): void { this.sentFromKeyboard=!this.state.chat.active;this.controller?.draft(this.text);void this.controller?.send(immediate); }
  private quickBaseHeight(): number {
    const lineVp=this.getUIContext().px2vp(this.getUIContext().fp2px(F.Body2));
    return modelCount(this.state.picker)*(lineVp+S.Dp26)+this.state.pickerGroups.length*S.Dp32+S.Dp12;
  }
  @Builder private quickModels() {
    // The popup's own picker holds the actually loaded preset rows. Let that
    // child determine its height instead of clipping it to the model-only estimate.
    Column(){AgentModelPickerContent({state:this.state,controller:this.controller,
      quickBaseVp:this.quickBaseHeight(),quickAvailableVp:this.inputTop-S.Dp24})}.width(M.ModelPopupWidth)
  }
  @Builder private sheetModels() { AgentModelPickerContent({state:this.state,isSheet:true,controller:this.controller}) }
  @Builder private stop() {
    Button({type:ButtonType.Normal}) {
      Stack(){Image($r('app.media.pang_native_stop')).width(C.StopIconSize).height(C.StopIconSize).fillColor($r('app.color.miuix_on_surface'))}
        .width(C.ActionIconSize).height(C.ActionIconSize).borderRadius(C.ActionIconSize).backgroundColor($r('app.color.miuix_surface_container_high'))
    }.width(C.ActionSize).height(C.ActionSize).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
      .accessibilityText($r('app.string.chat_stop')).onClick(()=>this.controller?.stop())
  }
  private recording():boolean {
    return this.state.voice.phase==='opening'||this.state.voice.phase==='listening'||this.state.voice.phase==='recognizing';
  }
  private speechText():ResourceStr {
    const voice=this.state.voice;
    if(voice.hold)return voice.phase==='recognizing'?$r('app.string.speech_hold_recognizing_send'):$r('app.string.voice_release_to_send');
    if(voice.text)return voice.text;
    if(voice.phase==='error')return $r('app.string.voice_no_speech');
    return voice.phase==='listening'?$r('app.string.voice_listening'):$r('app.string.voice_recognizing');
  }
  private canConverse():boolean{
    const settings=this.state.voice.preferences;
    return this.state.voice.ready&&this.state.voice.available&&settings.synthesis&&settings.autoSpeak&&settings.recognition&&settings.continuous&&
      this.state.voice.phase==='idle'&&!this.state.chat.active&&!this.state.chat.messageEdit&&!this.state.chat.queuedMessages.length&&
      !this.text&&!this.state.chat.attachments?.length;
  }
  @Builder private converse(){
    Button({type:ButtonType.Normal}){
      Image($r('app.media.ic_rounded_record_voice_over')).width(C.ActionIconSize).height(C.ActionIconSize)
        .fillColor($r('app.color.miuix_on_surface'))
    }.width(C.ActionSize).height(C.ActionSize).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
      .id('pang-start-voice-chat').accessibilityText($r('app.string.voice38_continuous'))
      .enabled(!this.state.busy).onClick(()=>this.controller?.startVoiceConversation())
  }
  @Builder private microphone(){
    Button({type:ButtonType.Normal}){
      Image($r('app.media.ic_rounded_mic')).width(C.ActionIconSize).height(C.ActionIconSize)
        .fillColor(this.recording()?$r('app.color.miuix_primary'):$r('app.color.miuix_on_surface'))
    }.id('pang-dictate').width(C.ActionSize).height(C.ActionSize).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
      .accessibilityText(this.recording()?$r('app.string.speech_dictation_finish'):$r('app.string.speech_dictation'))
      .onTouch((event:TouchEvent)=>{
        if(!this.holdingMic)return;
        const touch=event.changedTouches[0];
        if(event.type===TouchType.Cancel||(touch&&(touch.x<0||touch.y<0||touch.x>C.ActionSize||touch.y>C.ActionSize))){
          this.holdingMic=false;this.controller?.voice.stop();
        }
      })
      .gesture(GestureGroup(GestureMode.Exclusive,
        LongPressGesture().onAction(()=>{
          if(!this.recording()&&!this.holdingMic){
            this.holdingMic=true;EtaHaptics.perform(EtaHaptic.LongPress);this.controller?.dictate(true,this.selectionStart,this.selectionEnd);
          }
        }).onActionEnd(()=>{if(this.holdingMic)void this.controller?.voice.finish();this.holdingMic=false;})
          .onActionCancel(()=>{if(this.holdingMic)this.controller?.voice.stop();this.holdingMic=false;}),
        TapGesture().onAction(()=>{
          if(this.recording())void this.controller?.voice.finish();
          else this.controller?.dictate(false,this.selectionStart,this.selectionEnd);
        })
      ))
  }
  @Builder private composer() {
    Column() {
      if(this.state.voice.phase==='prompt'){
        Row({space:S.Dp8}){
          Button($r('app.string.voice_tap_to_speak')).layoutWeight(1).id('pang-launch-voice')
            .onClick(()=>{this.controller?.dictate();})
          Button($r('app.string.voice_use_keyboard')).fontSize(F.Body2).onClick(()=>this.controller?.voice.stop())
        }.width('100%').padding(S.Dp8)
      }
      if(this.state.voice.continuous||this.state.voice.phase==='waiting'){
        Row({space:S.Dp8}){
          Image($r('app.media.ic_rounded_record_voice_over')).width(C.ActionIconSize).height(C.ActionIconSize)
            .fillColor($r('app.color.miuix_primary'))
          Text(this.state.voice.continuous?$r('app.string.voice38_continuous'):$r('app.string.speech_auto_speak'))
            .fontSize(F.Body2).fontColor($r('app.color.miuix_primary')).layoutWeight(1)
          if(this.state.voice.phase==='waiting'){
            Button($r('app.string.voice38_interrupt')).id('pang-end-voice-chat').fontSize(F.Body2)
              .onClick(()=>{this.controller?.stop();})
          }
        }.width('100%').padding(S.Dp8)
      }
      if(this.state.voice.phase==='preparing'||this.state.voice.phase==='playing'||this.state.voice.phase==='paused'){
        Row({space:S.Dp8}){
          Text(this.state.voice.phase==='preparing'?$r('app.string.speech_preview_loading'):$r('app.string.read_aloud_notification_title'))
            .fontSize(F.Body2).layoutWeight(1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
          if(this.state.voice.phase!=='preparing'){
            Button(this.state.voice.phase==='playing'?$r('app.string.overlay_pause'):$r('app.string.overlay_resume'))
              .id('pang-pause-speech').fontSize(F.Body2).onClick(()=>this.controller?.voice.togglePlayback())
          }
          Button($r('app.string.speech_read_stop')).id('pang-stop-speech').fontSize(F.Body2).onClick(()=>this.controller?.voice.stop())
        }.padding(S.Dp8).width('100%')
      }
      if(this.recording()||this.state.voice.phase==='error'){
        Row({space:S.Dp8}){
          Text(this.speechText()).id('pang-voice-feedback').layoutWeight(1).fontSize(F.Body2).maxLines(3)
            .fontColor($r('app.color.miuix_on_surface_variant_summary'))
          Button($r('app.string.action_cancel')).fontSize(F.Body2).onClick(()=>this.controller?.voice.stop())
        }.width('100%').padding(S.Dp8)
      }
      if(this.state.chat.attachments?.length){ChatAttachmentStrip({controller:this.controller,refs:this.state.chat.attachments||[],draft:true})}
      TextArea({text:this.text,placeholder:this.state.chat.active?$r('app.string.chat_eta_working'):$r('app.string.chat_input_hint')})
        .id('eta-composer').fontSize(F.Body1).lineHeight(C.InputLineHeight).fontColor($r('app.color.miuix_on_surface'))
        .placeholderColor($r('app.color.miuix_on_surface_variant_summary')).caretColor($r('app.color.miuix_primary'))
        .minLines(1).maxLines(C.InputMaxLines).constraintSize({minHeight:S.Dp40})
        .padding({left:S.Dp8,right:S.Dp8,top:S.Dp6,bottom:S.Dp6}).backgroundColor($r('app.color.eta_transparent'))
        .onTextSelectionChange((start:number,end:number)=>{this.selectionStart=start;this.selectionEnd=end;})
        .onChange((value:string)=>{this.text=value;this.controller?.draft(value);})
      Row() {
        if(this.state.chat.messageEdit) {
          Button({type:ButtonType.Normal}) {
            Image($r('app.media.ic_rounded_close')).width(C.ActionIconSize).height(C.ActionIconSize).fillColor($r('app.color.miuix_on_surface'))
          }.width(C.ActionSize).height(C.ActionSize).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
            .accessibilityText($r('app.string.ui_cancel_edit_c698df')).onClick(()=>this.controller?.cancelMessageEdit())
        }
        else { SelectedTextAttachmentButton({owner:this.state.chat.id,controller:this.controller}) }
        AgentReasoningPicker({state:this.state,controller:this.controller})
        Blank()
        if(this.canConverse()){this.converse()}
        if(this.state.voice.available&&this.state.voice.ready&&this.state.voice.preferences.recognition&&!this.state.chat.messageEdit){this.microphone()}
        Button({type:ButtonType.Normal}) {
          ModelBrandMark({modelId:this.state.picker.selectedModel?.modelId||'',sourceType:this.state.picker.selectedModel?.providerSourceType||'custom'})
        }.width(C.ActionSize).height(C.ActionSize).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
          .enabled(!this.state.chat.active&&!this.state.busy&&modelCount(this.state.picker)>0)
          .id(productChatModelId(this.state)).accessibilityText($r('app.string.model_switch_current',this.state.chat.model)).onClick(()=>this.controller?.chooseModel())
        if(this.state.chat.active&&this.canSend()) { this.stop() }
        Button({type:ButtonType.Normal}) {
          Stack() {
            Image(this.primaryStop()?$r('app.media.pang_native_stop'):$r('app.media.pang_native_arrow_upward'))
              .width(this.primaryStop()?C.StopIconSize:C.SendIconSize).height(this.primaryStop()?C.StopIconSize:C.SendIconSize)
              .fillColor(this.primaryStop()?$r('app.color.miuix_surface'):this.canSend()?$r('app.color.miuix_on_primary'):$r('app.color.miuix_on_surface_variant_actions'))
          }.width(C.ActionIconSize).height(C.ActionIconSize).borderRadius(C.ActionIconSize)
            .backgroundColor(this.primaryStop()?$r('app.color.miuix_on_surface'):this.canSend()?$r('app.color.miuix_primary'):$r('app.color.miuix_surface_container_high'))
        }.width(C.ActionSize).height(C.ActionSize).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
          .enabled(this.primaryStop()||(!this.state.busy&&this.canSend()))
          .id(this.primaryStop()?'eta-stop':(!this.state.busy&&this.canSend()?'eta-send':'eta-send-disabled'))
          .accessibilityText(this.primaryStop()?$r('app.string.chat_stop'):$r('app.string.chat_send'))
          .gesture(GestureGroup(GestureMode.Exclusive,
            LongPressGesture().onAction(()=>{if(this.state.chat.active&&this.canSend()&&!this.state.busy){EtaHaptics.perform(EtaHaptic.LongPress);this.send(true);}}),
            TapGesture().onAction(()=>{if(this.primaryStop())this.controller?.stop();else if(!this.state.busy)this.send();})
          ))
      }.width('100%')
    }.width('100%').padding({left:S.Dp10,right:S.Dp10,top:S.Dp8,bottom:S.Dp8})
      .backgroundColor($r('app.color.pang_surface')).border({width:S.Dp0_5,color:$r('app.color.pang_outline_strong')}).borderRadius(PangComposerShapes.Xl)
      .shadow({radius:S.Dp8,color:$r('app.color.eta_input_shadow')})
      .onAreaChange((_old,area)=>{const top=Number(area.globalPosition.y);if(this.inputTop!==top)this.inputTop=top;})
      .bindPopup(this.quickVisible,{builder:this.quickModels,placement:Placement.TopRight,enableArrow:false,
        popupColor:$r('app.color.miuix_surface'),onStateChange:(event)=>{if(!event.isVisible)this.dismissPicker();}})
      .bindSheet($$this.modelSheetVisible,this.sheetModels,{height:(M.SheetHeightFraction*100)+'%',showClose:false,
        title:{title:$r('app.string.model_picker_title')},backgroundColor:$r('app.color.miuix_surface'),onDisappear:()=>this.dismissPicker()})
  }
  build(){Column(){
    if(this.state.chat.queuedMessages.length){AgentChatQueueStrip({items:this.state.chat.queuedMessages,streaming:this.state.chat.active,
      onSteer:(id:string)=>{void this.controller?.steerQueued(id);},onRecall:(id:string)=>this.controller?.recallQueued(id,this.text),onRemove:(id:string)=>this.controller?.removeQueued(id)}).margin({bottom:S.Dp8})}
    if(this.state.chat.messageEdit){Text(this.state.chat.messageEdit.hasLaterTurns?$r('app.string.chat_edit_replace_later'):$r('app.string.chat_edit_replace_message'))
      .fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).padding({left:S.Dp18,right:S.Dp18,bottom:S.Dp8}).width('100%')}
    if(productChatFixtureBadge(this.state).length>0){Text(productChatFixtureBadge(this.state)).id('eta-fixture-model-badge').fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).padding({bottom:S.Dp4})}
    this.composer()
  }.width('100%')}
}
