// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentChatInputBar.kt, AgentChatFileAttachments.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PhoneBar } from '../../pang/phone/PhoneBar';
import { homeTextLength,homeSpacing } from '../../../core/pang/shell/homeType50';
import { realtime } from '../../../core/speech/realtimeAsr';
import { chatInputLines49 } from '../../../core/pang/shell/compactWindow49';
import { conversationLength, conversationSize } from '../../pang/chat/ConversationSize';
import { KeyCode } from '@kit.InputKit';
import { ChatCommand,chatCommandCatalog,commandDraft,commandQuery,matchingCommands } from '../../../core/pang/chat/chatCommand';
import { FrameCallback } from '@kit.ArkUI';
import { ChatReferencePanel,referenceType53 } from '../../pang/chat/ChatReferencePanel';
import { ReferenceIndex,ReferenceItem } from '../../../core/pang/chat/referenceCatalog53';
import { ReferenceEdit,ReferenceHit,ReferenceKind,ReferencePart,ReferenceToken,decodeReferences,editReferences,
  encodeReferences,insertReference,referenceCaret,referenceKind,referenceParts,referenceTrigger,withinReferenceLimit }
  from '../../../core/pang/chat/referenceTokens53';
import { ChatCommandPanel } from '../../pang/chat/ChatCommandPanel';
import { settingText } from '../../pang/shell/SettingText';
import { canDictate } from '../../../core/speech/voiceSession';
import { isInHoldCancelZone, speechHoldThresholdMs } from '../../../core/speech/speechHold';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { PangShapes as PangComposerShapes, PangTypography } from '../../../core/eta/pangTokens';
import { AgentChatQueueStrip } from './AgentChatQueueStrip';
import { productChatModelId, productChatFixtureBadge } from '../../../platform/ChatProduct';
import { EtaHaptics } from '../../../platform/EtaHaptics';
import { hideKeyboard } from '../../../platform/EtaKeyboard';
import { EtaHaptic } from '../../../core/eta/hapticFeedback';
import { homeModelThinking, shortHomePrompt } from '../../../core/pang/shell/homeComposer';
import { attachmentExt } from '../../../core/pang/media/attachmentKeys';
import { AgentModelOptionUi,modelCount } from '../../../core/eta/modelPicker';
import { EtaChatDefaults as C, EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { AgentModelPicker } from '../../pang/model/AgentModelPicker';
import { ModelBrandMark } from './ModelBrandMark';
import { ChatAttachmentStrip } from '../../pang/media/ChatAttachmentStrip';
import { SelectedTextAttachmentButton } from '../../pang/media/SelectedTextAttachmentButton';

class ReferenceCaretFrame extends FrameCallback {
  private position:()=>void;
  constructor(position:()=>void){super();this.position=position;}
  onFrame(_nano:number):void{this.position();}
}
@Component
export struct AgentChatInputBar {
  @StorageProp('pangWindowHeight49') private windowHeight:number=0;
  @Prop keyboardVisible:boolean=false;
  @Prop homeFontScale:number=1;
  @Prop @Watch('syncInput') state: ShellState = emptyShellState();
  controller: FoundationController | undefined = undefined;
  @State private text: string = '';
  private identity: string = '';
  private revision: number = -1;
  private field:TextAreaController=new TextAreaController();
  private commandGeneration:number=0;
  private commandFocused:boolean=false;
  private commandComposing:boolean=false;
  private commandDismissed:string|null=null;
  private commandFilter:string|null=null;
  private commandEntries:ChatCommand[]=[];
  private commandBlur:number=-1;
  private commandKeyDown:boolean=false;
  private commandModified:boolean=false;
  @State private commandLoadFailed:boolean=false;
  @State private commandLoading:boolean=false;
  @State private commands:ChatCommand[]=[];
  @State private currentCommand:number=0;
  @State private showingCommands:boolean=false;
  @State private referenceTokens:ReferenceToken[]=[];
  @State private referenceRows:ReferenceItem[]=[];
  @State private referenceActive:number=0;
  @State private referenceBlocked:boolean=false;
  @State private referenceOffset:number=0;
  private referenceHit:ReferenceHit|null=null;
  private referenceDismissed:string='';
  private referenceCatalog?:ReferenceIndex;
  private referenceGeneration:number=0;
  private referenceQuery:number=0;
  private referenceExpanded:ReferenceKind[]=[];
  private clearReferences():void{
    this.referenceGeneration++;this.referenceQuery++;this.referenceHit=null;
    this.referenceCatalog=undefined;this.referenceExpanded=[];
    this.referenceActive=0;this.referenceBlocked=false;
    if(this.referenceRows.length)this.referenceRows=[];
  }
  private closeReferences():void{
    this.referenceDismissed=JSON.stringify(this.referenceHit);
    this.clearReferences();
  }
  private searchReferences():void{
    const index=this.referenceCatalog,hit=this.referenceHit;
    if(!index||!hit)return;
    const request=++this.referenceQuery;
    if(index.immediate(hit.query,this.referenceExpanded)){
      this.referenceRows=index.preview(hit.query);
      return;
    }
    const active=():boolean=>request===this.referenceQuery&&this.referenceCatalog===index;
    void index.search(hit.query,this.referenceExpanded,active).then((rows:ReferenceItem[])=>{
      if(!active())return;
      this.referenceRows=rows;
      this.referenceActive=Math.min(this.referenceActive,Math.max(0,rows.length-1));
    });
  }
  private changeReferences():boolean{
    const owner=this.controller;
    const hit=this.commandFocused&&!this.commandComposing&&owner&&/[@＠]/.test(this.text)?
      referenceTrigger(this.text,this.selectionStart,this.selectionEnd,this.referenceTokens):null;
    if(JSON.stringify(hit)!==this.referenceDismissed)this.referenceDismissed='';
    if(!hit||!owner||this.referenceDismissed){
      if(this.referenceHit)this.clearReferences();
      return false;
    }
    if(JSON.stringify(hit)===JSON.stringify(this.referenceHit))return true;
    const first=!this.referenceHit;
    this.referenceHit=hit;this.referenceActive=0;this.referenceExpanded=[];this.referenceBlocked=false;
    this.referenceRows=[];
    if(first){
      const generation=++this.referenceGeneration,id=this.identity;
      const active=():boolean=>owner===this.controller&&generation===this.referenceGeneration&&this.identity===id;
      void owner.referenceCatalog(id,active).then((index:ReferenceIndex)=>{
        if(active()){this.referenceCatalog=index;this.searchReferences();}
      }).catch(()=>{if(active())this.clearReferences();});
    }else this.searchReferences();
    return true;
  }
  private placeReferenceCaret(value:string,at:number,end:number=at):void{
    const id=this.identity;
    this.selectionStart=at;this.selectionEnd=end;
    this.getUIContext().getFocusController().requestFocus('eta-composer');
    this.getUIContext().postFrameCallback(new ReferenceCaretFrame(()=>{
      if(this.identity!==id||this.text!==value)return;
      if(at===end)this.field.caretPosition(at);
      else this.field.setTextSelection(at,end);
    }));
  }
  private applyReferenceEdit(edit:ReferenceEdit):void{
    this.text=edit.text;this.referenceTokens=edit.tokens;
    this.controller?.draft(edit.text,encodeReferences(edit.tokens)||'');
    if(edit.cursor!==undefined)this.placeReferenceCaret(edit.text,edit.cursor);
    this.changeCommands();
  }
  private chooseReference(item:ReferenceItem):void{
    const hit=this.referenceHit;
    if(!hit||this.commandComposing||this.controller?.ports.chats.selectedId!==this.identity||
       !this.referenceRows.some((row:ReferenceItem)=>row.key===item.key)||
       JSON.stringify(hit)!==JSON.stringify(referenceTrigger(this.text,this.selectionStart,this.selectionEnd,this.referenceTokens)))return;
    if(item.more){
      if(!this.referenceExpanded.includes(item.kind)){
        this.referenceExpanded.push(item.kind);
        this.searchReferences();
      }
      return;
    }
    if(!item.choice)return;
    const edit=insertReference(this.text,hit,this.referenceTokens,item.choice.payload,item.choice.label);
    if(!withinReferenceLimit(edit.tokens)){this.referenceBlocked=true;return;}
    this.applyReferenceEdit(edit);
  }
  private referenceSelection(start:number,end:number):void{
    this.selectionStart=start;this.selectionEnd=end;
    if(!this.commandComposing&&start===end){
      const caret=referenceCaret(this.referenceTokens,start);
      if(caret!==start){this.placeReferenceCaret(this.text,caret);return;}
    }
    this.changeCommands();
  }
  private updateText(value:string,preview?:PreviewText):void{
    this.commandComposing=!!preview?.value;
    if(this.referenceTokens.length){
      this.applyReferenceEdit(editReferences(this.text,value,this.referenceTokens,this.commandComposing,this.selectionStart));
    }else{
      this.text=value;this.controller?.draft(value,'');this.changeCommands();
    }
  }
  private referenceAnnouncement():string{
    const ui=this.getUIContext();
    return this.referenceTokens.map((token:ReferenceToken)=>settingText(ui,'composer_reference_announce')
      .replace('%1$s',settingText(ui,referenceType53(referenceKind(token)))).replace('%2$s',token.text)).join(' ');
  }
  private editReferencesMenu:EditMenuOptions={
    onCreateMenu:(items:TextMenuItem[]):TextMenuItem[]=>{
      for(const token of this.referenceTokens){
        items.push({content:$r('app.string.composer_reference_remove',token.text),
          id:TextMenuItemId.of('remove-reference-'+token.start)});
      }
      return items;
    },
    onMenuItemClick:(item:TextMenuItem,_range:TextRange):boolean=>{
      const token=this.referenceTokens.find((t:ReferenceToken)=>item.id.equals(TextMenuItemId.of('remove-reference-'+t.start)));
      if(!token)return false;
      const next=this.text.slice(0,token.start)+this.text.slice(token.start+token.text.length);
      this.applyReferenceEdit(editReferences(this.text,next,this.referenceTokens,false,token.start+token.text.length));
      return true;
    }
  };
  private resetCommands():void{
    this.clearReferences();this.referenceDismissed='';this.referenceTokens=[];this.referenceOffset=0;
    this.commandGeneration++;clearTimeout(this.commandBlur);
    this.showingCommands=false;this.commandEntries=[];this.commands=[];
    this.commandModified=false;this.commandLoadFailed=false;this.commandLoading=false;
    this.currentCommand=0;this.commandDismissed=null;this.commandFilter=null;this.commandKeyDown=false;
  }
  private commandCursorAtEnd():boolean{
    return this.selectionStart===this.selectionEnd&&this.selectionEnd===this.text.length;
  }
  private changeCommands():void{
    const owner=this.controller;
    const query=this.changeReferences()?null:commandQuery(this.text);
    if(query!==this.commandDismissed)this.commandDismissed=null;
    if(!owner||!this.commandFocused||this.commandComposing||this.state.chat.messageEdit||query===null||query===this.commandDismissed){
      if(this.commandFilter!==null){this.commandGeneration++;this.commandFilter=null;this.showingCommands=false;}
      return;
    }
    // TextArea reports text and selection separately, in either order. A
    // transient mismatch must not reread storage or silently retry an error.
    if(!this.commandCursorAtEnd()){this.showingCommands=false;return;}
    if(this.commandFilter!==null&&!this.commandLoading)this.showingCommands=true;
    if(query===this.commandFilter)return;
    const start=this.commandFilter===null;
    this.commandFilter=query;this.currentCommand=0;
    if(!start){this.commands=matchingCommands(this.commandEntries,query);return;}
    this.commandLoadFailed=false;
    this.loadCommands(owner);
  }
  private loadCommands(owner:FoundationController):void{
    const generation=++this.commandGeneration;
    this.commandLoading=true;
    void chatCommandCatalog(owner).then(result=>{
      if(generation!==this.commandGeneration||this.commandFilter===null||owner!==this.controller)return;
      const active=this.showingCommands?this.commands[this.currentCommand]?.key:undefined;
      this.commandEntries=result.entries;
      this.commands=matchingCommands(result.entries,this.commandFilter);
      this.currentCommand=Math.max(0,this.commands.findIndex(row=>row.key===active));
      this.commandLoadFailed=result.failed;
      this.commandLoading=false;
      this.showingCommands=this.commandCursorAtEnd();
    });
  }
  private retryCommands():void{
    const owner=this.controller;
    if(!owner||this.commandLoading||!this.showingCommands||!this.commandLoadFailed||this.commandFilter===null||
      this.identity!==owner.snapshot().chat.id)return;
    this.loadCommands(owner);
  }
  private dismissCommands():void{
    this.commandDismissed=commandQuery(this.text);
    this.commandGeneration++;this.commandFilter=null;this.showingCommands=false;
  }
  private chooseCommand(item:ChatCommand):void{
    if(!this.showingCommands||this.state.chat.messageEdit||this.identity!==this.controller?.snapshot().chat.id||
      !this.commands.some(row=>row.key===item.key&&row.name===item.name&&row.draft===item.draft))return;
    const draft=commandDraft(item,settingText(this.getUIContext(),'command_skill_draft'));
    if(draft===null){
      this.dismissCommands();
      this.controller?.openLinePage('CharacterDetail',item.id);
      return;
    }
    this.text=draft;this.controller?.draft(draft);this.dismissCommands();
    this.putCursorAtEnd(draft);
  }
  private putCursorAtEnd(value:string):void{
    const target=this.identity;
    this.selectionStart=value.length;this.selectionEnd=value.length;
    this.getUIContext().getFocusController().requestFocus('eta-composer');
    setTimeout(()=>{if(this.identity===target&&this.text===value)this.field.caretPosition(value.length);},16);
  }
  private commandKey(event:KeyEvent):boolean{
    if(event.type===KeyType.Up){this.commandKeyDown=false;this.commandModified=false;return false;}
    if(this.commandKeyDown&&(event.keyCode===KeyCode.KEYCODE_ENTER||event.keyCode===KeyCode.KEYCODE_NUMPAD_ENTER||event.keyCode===KeyCode.KEYCODE_DPAD_CENTER))return true;
    if(event.type!==KeyType.Down||(!this.showingCommands&&!this.referenceRows.length)||this.commandComposing)return false;
    try{
      this.commandModified=!!event.metaKey||!!event.getModifierKeyState?.(['Ctrl'])||
        !!event.getModifierKeyState?.(['Alt'])||!!event.getModifierKeyState?.(['Shift']);
    }catch(_){this.commandModified=true;}
    if(this.commandModified)return false;
    if(this.referenceRows.length){
      if(event.keyCode===KeyCode.KEYCODE_ESCAPE){this.closeReferences();return true;}
      if(event.keyCode===KeyCode.KEYCODE_DPAD_DOWN||event.keyCode===KeyCode.KEYCODE_DPAD_UP){
        const delta=event.keyCode===KeyCode.KEYCODE_DPAD_DOWN?1:-1;
        this.referenceActive=Math.max(0,Math.min(this.referenceRows.length-1,this.referenceActive+delta));
        return true;
      }
      if(event.keyCode!==KeyCode.KEYCODE_ENTER&&event.keyCode!==KeyCode.KEYCODE_NUMPAD_ENTER&&event.keyCode!==KeyCode.KEYCODE_DPAD_CENTER)return false;
      if(!this.commandKeyDown){this.commandKeyDown=true;this.chooseReference(this.referenceRows[this.referenceActive]);}
      return true;
    }
    if(event.keyCode===KeyCode.KEYCODE_ESCAPE){this.dismissCommands();return true;}
    if(!this.commands.length)return false;
    if(event.keyCode===KeyCode.KEYCODE_DPAD_DOWN||event.keyCode===KeyCode.KEYCODE_DPAD_UP){
      this.currentCommand=Math.min(this.commands.length-1,Math.max(0,this.currentCommand+(event.keyCode===KeyCode.KEYCODE_DPAD_DOWN?1:-1)));
      return true;
    }
    if(event.keyCode!==KeyCode.KEYCODE_ENTER&&event.keyCode!==KeyCode.KEYCODE_NUMPAD_ENTER&&event.keyCode!==KeyCode.KEYCODE_DPAD_CENTER)return false;
    if(!this.commandKeyDown){this.commandKeyDown=true;this.chooseCommand(this.commands[this.currentCommand]);}
    return true;
  }
  private selectionStart:number=-1;
  private selectionEnd:number=-1;
  @State private holdingMic:boolean=false;
  @State private holdCancelling:boolean=false;
  @State private interruptArmed:boolean=false;
  @State private needsVision:boolean=false;
  private documentKey:string='';
  private scanGeneration:number=0;
  private interruptChat:string='';
  private interruptTurn:string='';
  private interruptText:string='';
  private interruptAttachments:string='';
  @Builder private referenceHighlights(){
    // A non-interactive overlay preserves the native text field, keyboard, selection and history.
    Text(){
      ForEach(referenceParts(this.text,this.referenceTokens),(part:ReferencePart)=>{
        if(part.token){
          Span(part.text).fontColor($r('app.color.pang_on_accent_soft'))
            .textBackgroundStyle({color:$r('app.color.pang_accent_soft')})
        }else{Span(part.text).fontColor(Color.Transparent)}
      },(part:ReferencePart)=>JSON.stringify([part.start,part.text,!!part.token]))
    }.fontSize(this.home()?this.homeType(F.Body1,F.Body1):conversationSize(this.getUIContext(),PangTypography.Body))
      .lineHeight(this.home()?this.homeType(C.InputLineHeight,F.Body1):conversationSize(this.getUIContext(),PangTypography.BodyLineHeight))
      .width('100%').position({x:0,y:this.referenceOffset})
      .padding({left:this.home()?S.Dp14:S.Dp48+S.Dp4,right:this.home()?S.Dp14:S.Dp4,
        top:this.home()?S.Dp12-3*this.largeSpacing():this.textInset()})
      .hitTestBehavior(HitTestMode.None).accessibilityLevel('no')
  }
  private clearHold():void{this.holdingMic=false;this.holdCancelling=false;}
  private armInterrupt():void{
    const chat=this.state.chat;
    if(!chat.active||!this.canSend()||this.state.busy)return;
    this.interruptArmed=true;
    this.interruptChat=chat.id;
    this.interruptTurn=this.controller?.runtime.activity(chat.id)?.id||'';
    this.interruptText=this.text;
    this.interruptAttachments=(chat.attachments||[]).join('|');
    EtaHaptics.perform(EtaHaptic.LongPress);
  }
  private releaseInterrupt():void{
    if(!this.interruptArmed)return;
    this.interruptArmed=false;
    const chat=this.state.chat;
    if(chat.id===this.interruptChat&&this.interruptTurn&&this.controller?.runtime.activity(chat.id)?.id===this.interruptTurn&&
      chat.active&&!this.state.busy&&this.text===this.interruptText&&(chat.attachments||[]).join('|')===this.interruptAttachments){
      this.send(true);
    }
  }
  private scanDocuments():void{
    const chat=this.state.chat;
    const files=(chat.attachments||[]).filter((key:string)=>attachmentExt(key)==='pdf');
    const key=chat.id+'|'+files.join('|');
    if(this.documentKey===key)return;
    this.documentKey=key;this.needsVision=false;
    void this.checkVision(files,++this.scanGeneration);
  }
  private async checkVision(files:string[],generation:number):Promise<void>{
    for(const key of files){
      if(generation!==this.scanGeneration)return;
      try{
        const result=await this.controller?.previewAttachment(key,0,{page:1});
        if(generation!==this.scanGeneration)return;
        if(result?.scanned){this.needsVision=true;return;}
      }catch(_){
        // A locked or removed attachment is reported by the document preview.
      }
    }
  }
  private visionChoice():AgentModelOptionUi|null{
    if(this.state.chat.active||this.state.busy||this.state.picker.isChanging)return null;
    for(const group of this.state.picker.providerGroups){
      const model=group.models.find((m:AgentModelOptionUi)=>m.vision===true);
      if(model)return model;
    }
    return null;
  }
  @Builder private documentHint(){
    Text(this.visionChoice()?$r('app.string.doc_switch_vision',this.visionChoice()!.displayName):$r('app.string.doc_vision'))
      .id('composer-needs-vision').fontSize(F.Footnote1).fontColor($r('app.color.pang_text_secondary'))
      .width('100%').constraintSize({minHeight:S.Dp44}).padding({left:S.Dp12,right:S.Dp12,top:S.Dp8,bottom:S.Dp8})
      .enabled(this.visionChoice()!==null).onClick(()=>{
        const m=this.visionChoice();
        if(m&&this.needsVision)void this.controller?.useModel({key:m.id,profileId:m.providerId,provider:m.providerName,model:m.modelId});
      })
  }
  private sentFromKeyboard: boolean = false;
  aboutToAppear(): void { this.syncInput(); }
  aboutToDisappear():void{
    this.resetCommands();
    this.scanGeneration++;
    this.documentKey='';
    if(this.holdingMic)this.controller?.voice.stop();
    this.clearHold();this.interruptArmed=false;
  }
  private syncInput(): void {
    this.scanDocuments();
    if(!this.state.chat.active||this.state.chat.id!==this.interruptChat)this.interruptArmed=false;
    if(this.identity!==this.state.chat.id||this.revision!==this.state.chat.inputVersion) {
      this.resetCommands();
      this.selectionStart=-1;this.selectionEnd=-1;this.identity=this.state.chat.id;this.revision=this.state.chat.inputVersion;this.text=this.state.chat.input;
      this.referenceTokens=decodeReferences(this.state.chat.inputReferences,this.text);
      const missing=this.controller?.takeReferenceSelection(this.identity,this.text);
      if(missing)this.placeReferenceCaret(this.text,missing.start,missing.end);
    }
    // 回复真的开始了才收键盘；没发出去就留着让人改。
    if(this.sentFromKeyboard&&this.state.chat.active){this.sentFromKeyboard=false;hideKeyboard(this.getUIContext());}
  }
  // The controller owns visibility. An old onDisappear callback at the end
  // of an animation could otherwise pop a newly opened picker.
  private dismissPicker(action?:DismissSheetAction): void {
    const owner=this.controller;
    const current=owner?.snapshot()||this.state;
    if(current.sheet==='models'&&current.busy)return;
    action?.dismiss();
    if(current.sheet==='models')owner?.back();
  }
  private canSend(): boolean { return this.text.trim().length>0||!!this.state.chat.attachments?.length; }
  private primaryStop(): boolean { return this.state.chat.active&&!this.canSend(); }
  private send(immediate:boolean=false): void { this.sentFromKeyboard=!this.state.chat.active;this.controller?.draft(this.text);void this.controller?.send(immediate); }
  @Builder private pickerHeading(){
    Row(){
      Blank().width(S.Dp48)
      Text($r('app.string.model_picker_title')).fontSize(conversationSize(this.getUIContext(),F.Headline1)).fontWeight(FontWeight.Medium)
        .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center).layoutWeight(1)
      Button({type:ButtonType.Normal}){
        Stack(){
          Image($r('app.media.ic_rounded_close')).width(S.Dp18).height(S.Dp18).fillColor($r('app.color.pang_text_primary'))
        }.width(S.Dp15*2).height(S.Dp15*2).borderRadius(S.Dp16).backgroundColor($r('app.color.pang_control_fill'))
      }.width(S.Dp48).height(S.Dp48).padding(0).backgroundColor($r('app.color.eta_transparent'))
        .accessibilityText($r('app.string.action_close')).id('model-picker-close').onClick(()=>this.dismissPicker())
    }.width('100%').constraintSize({minHeight:S.Dp48}).padding({left:S.Dp7,right:S.Dp7,bottom:S.Dp6})
  }
  @Builder private sheetModels(){AgentModelPicker({state:this.state,controller:this.controller,fitSheet:true})}
  @Builder private stop() {
    Button({type:ButtonType.Normal}) {
      Stack(){Image($r('app.media.pang_native_stop')).width(C.StopIconSize).height(C.StopIconSize).fillColor($r('app.color.miuix_on_surface'))}
        .width(C.ActionIconSize).height(C.ActionIconSize).borderRadius(C.ActionIconSize).backgroundColor($r('app.color.miuix_surface_container_high'))
    }.width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
      .accessibilityText($r('app.string.chat_stop')).onClick(()=>this.controller?.stop())
  }
  private recording():boolean {
    return this.state.voice.phase==='opening'||this.state.voice.phase==='listening'||this.state.voice.phase==='recognizing';
  }
  private speechText():ResourceStr {
    const voice=this.state.voice;
    if(this.holdingMic&&this.holdCancelling)return $r('app.string.speech_hold_release_to_cancel');
    if(voice.hold)return voice.phase==='recognizing'?$r('app.string.speech_hold_recognizing_send'):$r('app.string.voice_release_to_send');
    if(voice.text)return voice.text;
    if(voice.phase==='error')return $r('app.string.voice_no_speech');
    return voice.phase==='listening'?$r('app.string.voice_listening'):$r('app.string.voice_recognizing');
  }
  private canConverse():boolean{
    const settings=this.state.voice.preferences;
    return this.state.voice.ready&&(settings.engine==='system'?this.state.voice.available:realtime(settings.engine)&&this.state.voice.cloudAvailable)&&
      settings.synthesis&&settings.autoSpeak&&settings.recognition&&settings.continuous&&
      this.state.voice.phase==='idle'&&!this.state.chat.active&&!this.state.chat.messageEdit&&!this.state.chat.queuedMessages.length&&
      !this.text&&!this.state.chat.attachments?.length;
  }
  @Builder private converse(){
    Button({type:ButtonType.Normal}){
      Image($r('app.media.ic_rounded_record_voice_over')).width(C.ActionIconSize).height(C.ActionIconSize)
        .fillColor($r('app.color.miuix_on_surface'))
    }.width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
      .id('pang-start-voice-chat').accessibilityText($r('app.string.voice_interruption_continuous'))
      .enabled(!this.state.busy).onClick(()=>this.controller?.startVoiceConversation())
  }
  @Builder private microphone(){
    Button({type:ButtonType.Normal}){
      Image(this.holdCancelling?$r('app.media.ic_rounded_close'):$r('app.media.ic_rounded_mic')).width(C.ActionIconSize).height(C.ActionIconSize)
        .fillColor(this.recording()?$r('app.color.miuix_primary'):$r('app.color.miuix_on_surface'))
    }.id('pang-dictate').width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
      .accessibilityDescription($r('app.string.hub_compose_voice'))
      .accessibilityText(this.recording()?$r('app.string.speech_dictation_finish'):$r('app.string.speech_dictation'))
      .accessibilityDescription($r('app.string.eta_hold_to_talk'))
      .onTouch((event:TouchEvent)=>{
        if(!this.holdingMic)return;
        const touch=event.changedTouches[0];
        if(event.type===TouchType.Cancel){this.clearHold();this.controller?.voice.stop();return;}
        if(touch&&event.type===TouchType.Move){
          const outside=isInHoldCancelZone(touch.x,touch.y,S.Dp48,S.Dp48);
          if(this.holdCancelling!==outside)EtaHaptics.perform(EtaHaptic.LongPress);
          this.holdCancelling=outside;
        }
      })
      .gesture(GestureGroup(GestureMode.Exclusive,
        LongPressGesture({duration:speechHoldThresholdMs}).onAction(()=>{
          if(!this.recording()&&!this.holdingMic){
            this.holdingMic=true;this.holdCancelling=false;EtaHaptics.perform(EtaHaptic.LongPress);this.controller?.dictate(true,this.selectionStart,this.selectionEnd);
          }
        }).onActionEnd(()=>{
          if(this.holdingMic){
            if(this.holdCancelling)this.controller?.voice.stop();
            else void this.controller?.voice.finish();
          }
          this.clearHold();
        }).onActionCancel(()=>{if(this.holdingMic)this.controller?.voice.stop();this.clearHold();}),
        TapGesture().onAction(()=>{
          if(this.recording())void this.controller?.voice.finish();
          else this.controller?.dictate(false,this.selectionStart,this.selectionEnd);
        })
      ))
  }
  @State private compactPrompt:boolean=true;
  private largeSpacing():number{
    return homeSpacing(this.homeFontScale);
  }
  private homeType(base:number,style:number):string{
    return homeTextLength(base,style,this.homeFontScale);
  }
  private home():boolean{
    return this.state.chat.rows.length===0&&!this.state.chat.active&&!this.state.chat.messageEdit;
  }
  private homeThinking():boolean{
    const selected=this.state.picker.selectedModel;
    if(!selected)return false;
    const profile=this.controller?.ports.profiles.document.profiles.find(item=>item.id===selected.providerId);
    const override=this.controller?.reasoningChoices(this.state.chat.id).override??null;
    return homeModelThinking(selected,profile,this.state.runtimePreferences,override);
  }
  @Builder private modelButton(label:boolean){
    Button({type:ButtonType.Normal}) {
      if(label){
        Text(){
          Span(this.state.picker.selectedModel?.displayName.trim()||this.state.chat.model)
          if(this.homeThinking()){Span(' · ');Span($r('app.string.hub_effort_on'))}
        }.fontSize(this.homeType(F.Footnote1,F.Footnote1)).letterSpacing((-0.6*this.largeSpacing())+'vp').fontColor($r('app.color.pang_text_secondary'))
          .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).id('pang-home-model-label')
      }else{
        ModelBrandMark({modelId:this.state.picker.selectedModel?.modelId||'',sourceType:this.state.picker.selectedModel?.providerSourceType||'custom'})
      }
    }.constraintSize({minWidth:S.Dp48,maxWidth:'100%',minHeight:S.Dp48})
      .padding({left:label?S.Dp10:S.Dp0,right:label?S.Dp10:S.Dp0}).backgroundColor($r('app.color.eta_transparent'))
      .enabled((!this.state.chat.active||!!this.state.chat.nextTurnPreset)&&!this.state.busy&&modelCount(this.state.picker)>0)
      .id(productChatModelId(this.state)).accessibilityText($r('app.string.model_switch_current',this.state.chat.model))
      .onClick(()=>{hideKeyboard(this.getUIContext());this.controller?.chooseModel();})
  }
  private composerAction():Resource{
    if(this.state.chat.active&&this.canSend())return $r('app.string.eta_queue_message');
    if(this.state.chat.messageEdit)return this.state.chat.messageEdit.preserveFollowingMessages?
      $r('app.string.chat_save_message'):$r('app.string.eta_edit_resend');
    return this.primaryStop()?$r('app.string.chat_stop'):$r('app.string.chat_send');
  }
  private prompt():Resource{
    if(this.holdingMic)return this.holdCancelling?$r('app.string.speech_hold_release_to_cancel'):$r('app.string.voice_release_to_send');
    const character=this.state.chat.characterName;
    if(character)return this.state.chat.active?$r('app.string.chat_character_typing',character):$r('app.string.chat_character_input_hint',character);
    if(this.state.chat.active)return $r('app.string.chat_eta_working');
    if(this.state.chat.projectName)return $r('app.string.project_hub_input_placeholder',this.state.chat.projectName);
    if(this.home())return this.compactPrompt?$r('app.string.layout_home_short_prompt'):$r('app.string.pang_chat_home_prompt');
    return $r('app.string.eta_input_placeholder');
  }
  private textInset():number {
    const ui=this.getUIContext();
    return Math.max(0,(S.Dp48-conversationLength(ui,PangTypography.BodyLineHeight))/2);
  }
  @Builder private attachmentAction(){
    if(this.state.chat.messageEdit) {
      Button({type:ButtonType.Normal}) {
        Image($r('app.media.ic_rounded_close')).width(C.ActionIconSize).height(C.ActionIconSize).fillColor($r('app.color.miuix_on_surface'))
      }.width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
        .accessibilityText($r('app.string.ui_cancel_edit_c698df')).onClick(()=>this.controller?.cancelMessageEdit())
    }
    else { SelectedTextAttachmentButton({owner:this.state.chat.id,controller:this.controller,canAsk:!!this.text.trim(),onAsk:()=>{this.controller?.askDraft(this.state.chat.id,this.selectionStart,this.selectionEnd);},onCommand:()=>{
      if(this.state.chat.messageEdit||this.state.busy)return;
      this.resetCommands();this.text='/';this.controller?.draft('/');this.putCursorAtEnd('/');this.changeCommands();
    }}) }
  }
  @Builder private actionGlyph(){
    Stack() {
      Image(this.primaryStop()?$r('app.media.pang_native_stop'):$r('app.media.pang_native_arrow_upward'))
        .width(this.primaryStop()?C.StopIconSize:C.SendIconSize).height(this.primaryStop()?C.StopIconSize:C.SendIconSize)
        .fillColor(this.primaryStop()?$r('app.color.miuix_surface'):this.canSend()?$r('app.color.miuix_on_primary'):$r('app.color.miuix_on_surface_variant_actions'))
    }.width(C.ActionIconSize).height(C.ActionIconSize).borderRadius(C.ActionIconSize)
      .backgroundColor(this.primaryStop()?$r('app.color.miuix_on_surface'):this.canSend()?$r('app.color.miuix_primary'):$r('app.color.miuix_surface_container_high'))
  }
  @Builder private trailingActions(){
    if(this.canConverse()){this.converse()}
    if(this.home()&&!this.state.picker.selectedModel){this.modelButton(false)}
    if(canDictate(this.state.voice)&&!this.state.chat.messageEdit&&!this.state.chat.active&&(!this.canSend()||this.recording())){
      this.microphone()
    }else{
      // ChatComposerAction.kt only arms a hold for the queue and microphone.
      // Splitting the buttons also drops an unfinished gesture if the action changes.
      if(this.state.chat.active&&this.canSend()) {
        this.stop()
        Button({type:ButtonType.Normal}) { this.actionGlyph() }
          .width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
          .enabled(!this.state.busy).id(this.state.busy?'eta-send-disabled':'eta-send')
          .accessibilityText($r('app.string.chat_send')).accessibilityDescription(this.composerAction())
          .gesture(GestureGroup(GestureMode.Exclusive,
            LongPressGesture().onAction(()=>this.armInterrupt()).onActionEnd(()=>this.releaseInterrupt())
              .onActionCancel(()=>{this.interruptArmed=false;}),
            TapGesture().onAction(()=>{if(this.state.chat.active&&!this.state.busy&&this.canSend())this.send();})
          ))
      }else if(this.primaryStop()){
        Button({type:ButtonType.Normal}) { this.actionGlyph() }
          .width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
          .id('eta-stop').accessibilityText($r('app.string.chat_stop')).accessibilityDescription(this.composerAction())
          .onClick(()=>{if(this.primaryStop())this.controller?.stop();})
      }else{
        Button({type:ButtonType.Normal}) { this.actionGlyph() }
          .width(S.Dp48).height(S.Dp48).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
          .enabled(!this.state.busy&&this.canSend()).id(!this.state.busy&&this.canSend()?'eta-send':'eta-send-disabled')
          .accessibilityText($r('app.string.chat_send')).accessibilityDescription(this.composerAction())
          .onClick(()=>{if(!this.state.chat.active&&!this.state.busy&&this.canSend())this.send();})
      }
    }
  }
  @Builder private composer() {
    Column() {
      if(this.state.voice.phase==='prompt'){
        Row({space:S.Dp8}){
          Button($r('app.string.voice_tap_to_speak')).fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button')).constraintSize({minHeight:48,minWidth:48}).layoutWeight(1).id('pang-launch-voice')
            .onClick(()=>{this.controller?.dictate();})
          Button($r('app.string.voice_use_keyboard')).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken')).constraintSize({minHeight:48,minWidth:48}).fontSize(F.Body2).onClick(()=>this.controller?.voice.stop())
        }.width('100%').padding(S.Dp8)
      }
      if(this.state.voice.continuous||this.state.voice.phase==='waiting'){
        Row({space:S.Dp8}){
          Image($r('app.media.ic_rounded_record_voice_over')).width(C.ActionIconSize).height(C.ActionIconSize)
            .fillColor($r('app.color.miuix_primary'))
          Text(this.state.voice.continuous?$r('app.string.voice_interruption_continuous'):$r('app.string.speech_auto_speak'))
            .fontSize(F.Body2).fontColor($r('app.color.miuix_primary')).layoutWeight(1)
          if(this.state.voice.phase==='waiting'){
            Button($r('app.string.voice_interruption_interrupt')).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken')).constraintSize({minHeight:48,minWidth:48}).id('pang-end-voice-chat').fontSize(F.Body2)
              .accessibilityDescription($r('app.string.voice_interruption_interrupt_info'))
              .onClick(()=>{this.controller?.stop();})
          }
        }.width('100%').padding(S.Dp8)
      }
      if(this.state.voice.phase==='preparing'||this.state.voice.phase==='playing'||this.state.voice.phase==='paused'){
        Row({space:S.Dp8}){
          Text(this.state.voice.phase==='preparing'?$r('app.string.speech_preview_loading'):$r('app.string.read_aloud_notification_title'))
            .fontSize(F.Body2).layoutWeight(1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
          if(this.state.voice.phase!=='preparing'){
            Button(this.state.voice.phase==='playing'?$r('app.string.overlay_pause'):$r('app.string.overlay_resume')).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken')).constraintSize({minHeight:48,minWidth:48})
              .id('pang-pause-speech').fontSize(F.Body2).onClick(()=>this.controller?.voice.togglePlayback())
          }
          Button($r('app.string.speech_read_stop')).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken')).constraintSize({minHeight:48,minWidth:48}).id('pang-stop-speech').fontSize(F.Body2).onClick(()=>this.controller?.voice.stop())
        }.padding(S.Dp8).width('100%')
      }
      if(this.recording()||this.state.voice.phase==='error'){
        Row({space:S.Dp8}){
          Text(this.speechText()).id('pang-voice-feedback').layoutWeight(1).fontSize(F.Body2).maxLines(3)
            .fontColor($r('app.color.miuix_on_surface_variant_summary'))
          Button($r('app.string.action_cancel')).fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken')).constraintSize({minHeight:48,minWidth:48}).fontSize(F.Body2).onClick(()=>this.controller?.voice.stop())
        }.width('100%').padding(S.Dp8)
      }
      if(this.state.chat.attachments?.length){ChatAttachmentStrip({controller:this.controller,refs:this.state.chat.attachments||[],draft:true})}
      if(this.needsVision&&!this.state.picker.selectedModel?.vision){this.documentHint()}
      // Keep the same TextArea mounted across the first send and model changes.
      Row(){
        // The field spans the whole editable surface, including its leading icon inset.
        // In a narrow split pane its leading edge stays visible while the drawer slides.
        Stack({alignContent:Alignment.BottomStart}){
          TextArea({text:this.text,placeholder:this.prompt(),controller:this.field})
            .enterKeyType(this.home()?EnterKeyType.Send:EnterKeyType.NEW_LINE)
            .onKeyPreIme((event:KeyEvent)=>this.commandKey(event))
            .onFocus(()=>{clearTimeout(this.commandBlur);this.commandFocused=true;this.changeCommands();})
            .onBlur(()=>{
              clearTimeout(this.commandBlur);
              this.commandBlur=setTimeout(()=>{this.commandFocused=false;this.commandKeyDown=false;this.commandModified=false;this.changeCommands();},160);
            })
            .onSubmit((key:EnterKeyType)=>{
              if((this.showingCommands||this.referenceRows.length)&&this.commandModified)return;
              if(this.referenceRows.length&&!this.commandComposing){this.chooseReference(this.referenceRows[this.referenceActive]);return;}
              if(this.showingCommands&&this.commands.length&&!this.commandComposing){this.chooseCommand(this.commands[this.currentCommand]);return;}
              if(key===EnterKeyType.Send&&this.home()&&!this.state.busy&&this.canSend())this.send();
            })
            .id('eta-composer').width('100%').fontSize(this.home()?this.homeType(F.Body1,F.Body1):conversationSize(this.getUIContext(),PangTypography.Body))
            .lineHeight(this.home()?this.homeType(C.InputLineHeight,F.Body1):conversationSize(this.getUIContext(),PangTypography.BodyLineHeight)).fontColor($r('app.color.miuix_on_surface'))
            // Match Android's 126.5dp hint width without changing typed text or caret metrics.
            .placeholderFont({size:this.home()?this.homeType(F.Body1,F.Body1):conversationSize(this.getUIContext(),PangTypography.Body*0.962)})
            .placeholderColor($r('app.color.miuix_on_surface_variant_summary')).caretColor($r('app.color.miuix_primary'))
            .minLines(1).maxLines(chatInputLines49(this.windowHeight,this.keyboardVisible)).constraintSize({minHeight:S.Dp48})
            .padding({left:this.home()?S.Dp14:S.Dp48+S.Dp4,right:this.home()?S.Dp14:S.Dp4,top:this.home()?S.Dp12-3*this.largeSpacing():this.textInset(),bottom:this.home()?S.Dp12+3*this.largeSpacing():this.textInset()}).backgroundColor($r('app.color.eta_transparent'))
            .accessibilityDescription(this.referenceAnnouncement())
            .editMenuOptions(this.editReferencesMenu)
            .onTextSelectionChange((start:number,end:number)=>this.referenceSelection(start,end))
            .onContentScroll((_x:number,y:number)=>{if(this.referenceTokens.length)this.referenceOffset=Math.min(0,y);})
            .onChange((value:string,preview?:PreviewText)=>this.updateText(value,preview))
          if(this.referenceTokens.length&&!this.commandComposing){this.referenceHighlights()}
          if(!this.home()){this.attachmentAction()}
        }.layoutWeight(1).clip(this.referenceTokens.length>0)
        if(!this.home()){this.trailingActions()}
      }.width('100%').alignItems(VerticalAlign.Bottom)
      if(this.home()){
        Row() {
          this.attachmentAction()
          if(this.state.picker.selectedModel){
            Row(){this.modelButton(true)}.layoutWeight(1)
          }else{Blank()}
          this.trailingActions()
        }.width('100%')
      }
    }.width('100%').padding({left:S.Dp4,right:S.Dp4,top:this.home()?S.Dp6:S.Dp4,bottom:this.home()?S.Dp2:S.Dp4})
      .backgroundColor($r('app.color.pang_surface')).border({width:S.Dp0_5,color:$r('app.color.pang_outline_strong')}).borderRadius(PangComposerShapes.Xl)
      .shadow({radius:S.Dp8,color:$r('app.color.eta_input_shadow')})
      .bindSheet(this.state.sheet==='models'&&(!this.state.chat.active||!!this.state.chat.nextTurnModel),this.sheetModels,{height:SheetSize.FIT_CONTENT,detents:[SheetSize.FIT_CONTENT,SheetSize.LARGE],showClose:false,
        title:()=>this.pickerHeading(),backgroundColor:$r('app.color.pang_surface_raised'),
        onWillDismiss:(action:DismissSheetAction)=>this.dismissPicker(action)})
  }
  build(){Column(){
    if(this.state.chat.queuedMessages.length){AgentChatQueueStrip({items:this.state.chat.queuedMessages,streaming:this.state.chat.active,
      onSteer:(id:string)=>{void this.controller?.steerQueued(id);},onRecall:(id:string)=>this.controller?.recallQueued(id,this.text),onRemove:(id:string)=>this.controller?.removeQueued(id)}).margin({bottom:S.Dp8})}
    if(this.interruptArmed){
      Text($r('app.string.eta_interrupt_release')).id('composer-armed').fontSize(F.Footnote1)
        .fontColor($r('app.color.pang_danger')).accessibilityDescription($r('app.string.eta_interrupt_send'))
    }
    if(this.state.chat.messageEdit){Text(this.state.chat.messageEdit.preserveFollowingMessages?$r('app.string.chat_edit_preserve_following'):this.state.chat.messageEdit.hasLaterTurns?$r('app.string.chat_edit_replace_later'):$r('app.string.chat_edit_replace_message'))
      .fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).padding({left:S.Dp18,right:S.Dp18,bottom:S.Dp8}).width('100%')}
    if(productChatFixtureBadge(this.state).length>0){Text(productChatFixtureBadge(this.state)).id('eta-fixture-model-badge').fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).padding({bottom:S.Dp4})}
    if(this.referenceRows.length){
      ChatReferencePanel({rows:this.referenceRows,active:this.referenceActive,blocked:this.referenceBlocked,
        heightVp:this.windowHeight,choose:(item:ReferenceItem)=>this.chooseReference(item),
        dismiss:()=>this.closeReferences()}).margin({bottom:6})
    }else if(this.showingCommands&&!this.state.chat.messageEdit){
      ChatCommandPanel({items:this.commands,active:this.currentCommand,failed:this.commandLoadFailed,loading:this.commandLoading,
        retry:()=>this.retryCommands(),onChoose:(item:ChatCommand)=>this.chooseCommand(item),
        dismiss:()=>this.dismissCommands()}).margin({bottom:6})
    }
    if(this.controller?.ports.phone){PhoneBar({conversation:this.state.chat.id,controller:this.controller})}
    this.composer()
  }.width('100%').onAreaChange((_old,area)=>{
    const ui=this.getUIContext();
    const compact=shortHomePrompt(Number(area.width)+2*S.Dp16,ui.px2vp(ui.fp2px(1)));
    if(this.compactPrompt!==compact)this.compactPrompt=compact;
  })}
}
