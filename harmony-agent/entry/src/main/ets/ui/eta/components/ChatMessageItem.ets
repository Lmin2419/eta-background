// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/ChatMessageItem.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ChatTurn } from '../../../core/conversations';
import { maskReferenceText,overlapsMaskedText } from '../../../core/pang/chat/queuePreview';
import { ReferenceToken,ReferencePart,decodeReferences,referenceParts } from '../../../core/pang/chat/referenceTokens53';
import { validateReferences,referenceDirectory } from '../../../core/pang/chat/referenceCatalog53';
import { validAttachment } from '../../../core/pang/media/attachmentKeys';
import { Revisions } from '../../../core/pang/data/artifactHistory49';
import { MessageSourcesPill } from '../../pang/chat/MessageSourcesSheet';
import { conversationLength, conversationSize } from '../../pang/chat/ConversationSize';
import { AgentModelOptionUi,AgentModelPickerUiState,AgentModelProviderGroupUi,filterModelGroups,modelCount } from '../../../core/eta/modelPicker';
import { EtaSearchField } from './EtaSearchField';
import { EtaSheetFrame } from './EtaSheet';
import { regenerateGroupKey } from '../../../core/pang/chat/regenerationChoices';
import { settingText } from '../../pang/shell/SettingText';
import { GeneratedStrip } from '../../pang/media/GeneratedStrip';
import { capsuleAction,localTasksFor,performCapsuleAction } from '../../../core/tasks/localTaskView';
import { TaskCompletionCard } from '../../pang/tasks/TaskCompletionCard';
import { RevealLatch } from '../../../core/eta/markdown/revealLatch';
import { FoundationController } from '../../../core/foundation/controller';
import { CitationSource } from '../../../core/pang/chat/messageSources';
import { CitationHost,CitationPreview,resolveDocumentCitation } from '../../../core/pang/media/documentCitation';
import { ChatAttachmentStrip } from '../../pang/media/ChatAttachmentStrip';
import { AgentChatMessageUi, UserMessageUi, AgentMessageUi, ThinkingMessageUi, SystemNoticeMessageUi, userMessage } from '../../../core/eta/model/conversation';
import { MarkdownRenderStore } from '../../../core/eta/markdown/markdownRendering';
import { EtaComponentSizes as S, MiuixFontSizes as F, EtaMarkdownDefaults as M, EtaMessageDefaults as C } from '../../../core/eta/tokens';
import { EtaHaptic } from '../../../core/eta/hapticFeedback';
import { EtaHaptics } from '../../../platform/EtaHaptics';
import { copyEtaText } from '../../../platform/EtaTextActions';
import { ReplyPage } from '../../../core/eta/markdown/replyPages';
import { MarkdownBlocks } from '../markdown/MarkdownContent';
import { StreamingMarkdown } from '../markdown/StreamingMarkdown';
import { PangTypography, PangMotion } from '../../../core/eta/pangTokens';
import { TurnStatsLine } from '../../pang/chat/ChatStatsPopover';
import { displayedMessageUsageCounts,replyTiming } from '../../../core/eta/presentation/messageUsageLine';
import { ModelIssue,issueCard,useUnknownIssueTitle } from '../../../core/pang/chat/modelIssue';
import { CompletionReviewMarker } from '../../pang/chat/CompletionReviewMarker';
import { WaitingForNetwork } from '../../pang/chat/WaitingForNetwork';
import { ModelIssueDetails } from '../../pang/chat/ModelIssueCard';
import { failureNoticeParts } from '../../../core/pang/chat/terminalModelFailureNotice';
import { TurnSegment, TurnTextSource } from '../../../core/pang/chat/turnTextSelection';
import { AnswerExportDialog } from './AnswerExportDialog';
import { TurnSelectionContent } from './TurnSelectionContent';
import { ChatSelectionRow } from '../../../core/pang/data/presentedChatSelection';
@Component
export struct ThinkingRow {
  @Prop message:ThinkingMessageUi={kind:'thinking',id:'',content:'',isStreaming:false,elapsedSeconds:null,collapsed:false};
  store:MarkdownRenderStore|undefined=undefined;
  @State private expandedRevision:number=0;
  private scroller:Scroller=new Scroller();
  private expanded():boolean {return this.expandedRevision>=0&&(this.store?.get(this.message.id).thinkingExpanded(this.message.isStreaming)??this.message.isStreaming);}
  private automatic():boolean {return this.store?.get(this.message.id).thinkingAutomatic()??true;}
  private toggle():void {this.store?.get(this.message.id).toggleThinking(this.message.isStreaming);this.expandedRevision++;}
  private completedLabel():ResourceStr{const seconds=this.message.elapsedSeconds;return seconds&&seconds>0?this.getUIContext().getHostContext()!.resourceManager.getIntPluralStringValueSync($r('app.plural.reasoning_completed_seconds').id,seconds,seconds):$r('app.string.reasoning_completed');}
  private cap():number {return this.getUIContext().px2vp(this.getUIContext().fp2px(M.THINKING_LINE_HEIGHT_SP*C.ThinkingTailLines));}
  build(){Column(){
    Row(){Text(this.message.isStreaming?$r('app.string.reasoning_in_progress'):this.completedLabel()).fontSize(F.Body2).fontColor(this.message.isStreaming?$r('app.color.miuix_on_surface'):$r('app.color.miuix_on_surface_variant_summary')).layoutWeight(1)
      Image($r('app.media.ic_rounded_chevron_right')).width(S.Dp14).height(S.Dp14).rotate({angle:this.expanded()?C.ChevronExpandedDegrees:S.Dp0}).fillColor($r('app.color.miuix_on_surface_variant_summary'))
    }.width('100%').constraintSize({minHeight:S.Dp48}).padding({right:S.Dp8}).id('pang-recorded-thinking-header').onClick(()=>this.toggle()).accessibilityText(this.expanded()?$r('app.string.reasoning_collapse'):$r('app.string.reasoning_expand'))
    if(this.expanded()&&this.message.content){
      Scroll(this.scroller){StreamingMarkdown({content:this.message.content,streaming:this.message.isStreaming,tone:'Thinking',session:this.store?.get(this.message.id)}).onAreaChange(()=>{if(this.automatic())this.scroller.scrollEdge(Edge.Bottom);})}
        .width('100%').constraintSize({maxHeight:this.automatic()?this.cap():undefined}).scrollBar(BarState.Off).enableScrollInteraction(!this.automatic()).padding({right:S.Dp8,bottom:S.Dp8})
    }
  }.width('100%').alignItems(HorizontalAlign.Start)}
}
@Component
export struct ChatMessageItem {
  @Prop revisions:Revisions|undefined=undefined;
  controller:FoundationController|undefined=undefined;
  @Prop replyPage:ReplyPage|undefined=undefined;
  @Prop @Watch('synchronizeSources') message:AgentChatMessageUi=userMessage('','');
  @Prop @Watch('synchronizeSources') selection:ChatSelectionRow={active:false,selectable:false,selected:false,pageToken:0,session:0,conversationId:''};
  @Prop actionsEnabled:boolean=true;
  @Prop latestAnswer:boolean=true;
  @Prop startsTurn:boolean=false;
  @State private historyActions:boolean=false;
  @Prop showTurnStats:boolean=true;
  @Prop retryConversationId:string='';
  store:MarkdownRenderStore|undefined=undefined;
  @State private citation:CitationPreview|undefined=undefined;
  @Provide('pangAnswerSources') private answerSources:CitationSource[]=[];
  private synchronizeSources():void {
    const sources=this.message.kind==='assistant'&&!this.message.isStreaming&&!this.selection.active?this.message.sources:undefined;
    if(!this.answerSources.length&&!sources?.length)return;
    if(sources&&this.answerSources.length===sources.length&&sources.every((source:CitationSource,index:number)=>
      this.answerSources[index].url===source.url&&this.answerSources[index].title===source.title))return;
    this.answerSources=sources||[];
  }
  @Provide('pangCitationHost') private citations:CitationHost={open:(link:string):void=>this.openCitation(link)};
  private openCitation(link:string):void{
    if(this.selection.active||this.message.kind!=='assistant'||this.message.isStreaming||this.citation)return;
    const chats=this.controller?.ports.chats;
    if(!chats)return;
    const preview=resolveDocumentCitation(chats.get(chats.selectedId),this.message.id,this.message.content,link);
    if(preview)this.citation=preview;
    else this.getUIContext().getPromptAction().showToast({message:$r('app.string.doc_invalid')});
  }
  @State private copied:boolean=false;
  @State private revealed:boolean=false;
  private latch:RevealLatch=new RevealLatch();
  private timer:number=-1;
  private copyRequest:number=0;
  @Provide('pangReplyMenu') private replyMenu:boolean=true;
  @Consume('pangTurnTextSource') private turnTextSource:TurnTextSource={read:(_id:string,_content:string):TurnSegment[]=>[]};
  @State private replySegments:TurnSegment[]=[];
  @State private selectingText:boolean=false;
  private issueDialog:CustomDialogController|undefined=undefined;
  private exportDialog:CustomDialogController|undefined=undefined;
  @State private answerMenu:boolean=false;
  @State private modelMenu:boolean=false;
  @Consume('pangSheetViewport') private sheetViewport:number=0;
  @State private modelExpanded:boolean=false;
  @State private modelSheet:boolean=false;
  @State private regenBodyHeight:number=0;
  @State private modelQuery:string='';
  @State private regenGroups:AgentModelProviderGroupUi[]=[];
  @State private regenModels:AgentModelPickerUiState={providerGroups:[],selectedModel:null,isChanging:false};
  private menuChoice:'branch'|'models'|'select'|'edit'|'delete'|'fragment'|'export'|'regenerate'|'read'|''='';
  private pendingReplyModel:string='';
  private pendingReplySheet:boolean=false;
  private menuSelectionToken:number=0;
  private menuSelectionConversation:string='';
  private menuSelectionMessage:string='';
  private menuText:string='';
  private tappedSelection:ChatSelectionRow|null=null;
  aboutToAppear():void {
    this.synchronizeSources();
    this.copied=false;
    if(this.replyPage&&!this.replyPage.prefix&&this.message.kind==='assistant'&&!this.message.isStreaming){
      const state=this.store?.get(this.message.id).state;
      this.revealed=this.latch.next(!!state?.snapshot?.completedDocumentFor(this.message.content)&&state.revealCoordinator.drained,false,this.message.content);
    }
  }
  aboutToDisappear():void {this.referenceVisit++;this.issueDialog?.close();this.issueDialog=undefined;this.exportDialog?.close();this.exportDialog=undefined;this.menuChoice='';this.pendingReplyModel='';this.selectingText=false;this.copyRequest++;clearTimeout(this.timer);}
  private content():string {if(this.message.kind==='user'||this.message.kind==='assistant'||this.message.kind==='thinking')return this.message.content;return this.message.kind==='notice'?this.message.detail||'':'';}
  private copy():void {
    if(this.selection.active)return;
    const token=++this.copyRequest,owner=this.ownerId(),message=this.message.id,text=this.content();
    const current=():boolean=>token===this.copyRequest&&owner===this.ownerId()&&message===this.message.id&&text===this.content();
    void copyEtaText(text).then(()=>{
      if(!current())return;
      clearTimeout(this.timer);
      this.copied=true;
      EtaHaptics.perform(EtaHaptic.Confirm);
      this.timer=setTimeout(()=>{if(token===this.copyRequest)this.copied=false;},M.CopyResetMs);
    }).catch(()=>{
      if(!current())return;
      this.copied=false;
      this.getUIContext().getPromptAction().showToast({message:$r('app.string.pang_trial_copy_failed')});
    });
  }
  private reviewPrompt(key:string):string {
    const prompt=settingText(this.getUIContext(),key);
    // ResourceManager can be unavailable while the ability is being restored.
    // Do not synthesize a replacement request or send the user's unsaved draft.
    if(!prompt.trim())this.getUIContext().getPromptAction().showToast({message:$r('app.string.pang_completion_failed')});
    return prompt;
  }
  private failureReason(key:string):Resource|undefined {
    switch(key){
      case 'limit':return $r('app.string.pang_failure_limit');
      case 'network':return $r('app.string.pang_failure_network');
      case 'timeout':return $r('app.string.pang_failure_timeout');
      case 'outage':return $r('app.string.pang_failure_outage');
      case 'frame':return $r('app.string.pang_failure_frame');
      case 'bad_request':return $r('app.string.pang_failure_bad_request');
      case 'unauthorized':return $r('app.string.pang_failure_unauthorized');
      case 'billing':return $r('app.string.pang_failure_billing');
      case 'forbidden':return $r('app.string.pang_failure_forbidden');
      case 'not_found':return $r('app.string.pang_failure_not_found');
      case 'too_large':return $r('app.string.pang_failure_too_large');
      case 'auth':return $r('app.string.pang_failure_auth');
      case 'context':return $r('app.string.pang_failure_context');
      default:return undefined;
    }
  }
  private noticeParts():ResourceStr[] {
    const text=this.content();
    if(this.message.kind!=='notice'||this.message.code!=='RuntimeFailed')return [text];
    const parts=failureNoticeParts(text);
    if(!parts)return [this.issue()?.details||text];
    const reason=this.failureReason(parts.reason);
    if(parts.reason&&!reason)return [text];
    const segments:ResourceStr[]=[$r('app.string.pang_failure_intro')];
    if(reason)segments.push(' ',reason);
    if(parts.partial)segments.push(' ',$r('app.string.pang_failure_partial'));
    return segments;
  }
  private issue():ModelIssue|undefined{
    if(this.message.kind!=='notice'||this.message.code!=='RuntimeFailed')return undefined;
    const ui=this.getUIContext();
    return issueCard(this.content(),(key:string)=>settingText(ui,key));
  }
  private showIssue():void{
    const issue=this.issue(),chat=this.ownerId(),message=this.message.id,owner=this.controller;
    if(!owner||!issue||!chat||this.selection.active)return;
    const review=owner.canReviewInterrupted(chat,message);
    const action=():void=>{
      if(owner!==this.controller||owner.ports.chats.selectedId!==chat||this.message.id!==message||this.selection.active)return;
      if(issue.configure)owner.navigate('providers');
      else if(review)void owner.reviewInterrupted(chat,message,this.reviewPrompt('refine37_resume_prompt'));
      else this.retryFailedNotice();
    };
    this.issueDialog=new CustomDialogController({customStyle:true,builder:ModelIssueDetails({
      heading:settingText(this.getUIContext(),issue.titleKey),details:issue.details,configure:issue.configure,
      review,perform:issue.configure||(review||!!this.retryConversationId)&&this.actionsEnabled?action:undefined
    })});
    this.issueDialog.open();
  }
  private noticeLabel():Resource {const code=(this.message as SystemNoticeMessageUi).code;return code==='Stopped'?$r('app.string.system_notice_stopped'):code==='Interrupted'?$r('app.string.system_notice_interrupted'):code==='EmptyResult'?$r('app.string.system_notice_empty_result'):code==='ContextCompaction'?$r('app.string.context_compaction'):code==='ModelRetry'?$r('app.string.system_notice_model_retry'):$r('app.string.system_notice_runtime_failed');}
  private timing():string{
    const message=this.message;
    if(message.kind!=='assistant'||message.isStreaming)return '';
    return replyTiming(message.elapsedMs,message.decodeMs,message.decodeTokens,this.showTurnStats);
  }
  private usageLine():ResourceStr {
    if(this.message.kind!=='assistant'||this.message.isStreaming||!this.message.usage)return '';
    const counts=displayedMessageUsageCounts(this.message.usage,this.showTurnStats);
    // Direct resource rendering retains actual labels in Previewer and native UI.
    // String arguments preserve the validated integer exactly, including zero.
    if(counts.input!==null&&counts.output!==null)
      return $r('app.string.pang_message_usage_both',String(counts.input),String(counts.output));
    if(counts.input!==null)return $r('app.string.pang_message_usage_input_only',String(counts.input));
    if(counts.output!==null)return $r('app.string.pang_message_usage_output_only',String(counts.output));
    return '';
  }
  private retryFailedNotice():void {
    const c=this.controller,noticeId=this.message.id,expectedId=this.retryConversationId;
    if(!c||!this.actionsEnabled||!expectedId||this.message.kind!=='notice'||this.message.code!=='RuntimeFailed')return;
    // The latest partial reply already has a dedicated retry action. Preserve
    // its live turn/queue checks when moving it from the overlay into the row.
    const shell=c.snapshot(),action=capsuleAction(shell,localTasksFor(c,shell));
    if(action.inlineFailure&&action.kind==='retry'&&action.conversationId===expectedId&&noticeId===action.id+'-notice'){
      void performCapsuleAction(c,action);
    }else if(c.canRetryFailedNotice(expectedId,noticeId)){
      void c.requestMessageMutation(noticeId,'regenerate');
    }
  }
  private exportAnswerConversation():void{
    const owner=this.controller,id=this.menuSelectionConversation;
    if(!id||!owner||owner.ports.chats.selectedId!==id)return;
    const chat=owner.ports.chats.get(id);
    if(!chat)return;
    const prompt=this.getUIContext().getPromptAction();
    this.exportDialog=new CustomDialogController({customStyle:true,builder:AnswerExportDialog({
      conversationTitle:chat.title,available:owner.canExportConversation(),choose:()=>{
        if(this.controller!==owner||id!==owner.ports.chats.selectedId||this.selection.active){
          prompt.showToast({message:$r('app.string.pang_markdown_export_unavailable')});
          return;
        }
        void owner.exportConversation(id).then(status=>{
          const message=status==='saved'?$r('app.string.pang_markdown_export_saved'):
            status==='cancelled'?$r('app.string.pang_markdown_export_cancelled'):
            status==='unavailable'?$r('app.string.pang_markdown_export_unavailable'):$r('app.string.pang_markdown_export_failed');
          prompt.showToast({message});
        });
      }
    })});
    this.exportDialog.open();
  }
  private captureSelectionMenu():void{
    // onAppear can be skipped when the user acts before the menu finishes
    // animating. Record the original conversation before the first frame.
    this.pendingReplyModel='';
    this.menuSelectionToken=this.selection.pageToken;
    this.menuSelectionConversation=this.controller?.ports.chats.selectedId||'';
    this.menuSelectionMessage=this.message.id;
    this.menuText=this.content();
  }
  // The native popup intercepts taps until its closing animation finishes.
  // Never expose the new editor/selection controls under that invisible mask.
  private finishMenu():void {
    const choice=this.menuChoice;
    this.menuChoice='';
    if(!choice||this.selection.active||!this.menuSelectionConversation||
      this.menuSelectionConversation!==this.controller?.ports.chats.selectedId||this.menuSelectionMessage!==this.message.id)return;
    // A streamed answer finishing can refresh selection eligibility without
    // changing the user question. Only selection depends on its page token.
    if(choice==='select'){
      if(this.selection.pageToken===this.menuSelectionToken&&this.selection.conversationId===this.menuSelectionConversation)
        this.startSelection();
    }else if(choice==='fragment'&&this.message.kind==='assistant'&&this.message.content===this.menuText){
      const segments=this.turnTextSource.read(this.message.id,this.message.content);
      this.replySegments=segments.length?segments:[{text:this.message.content,thinking:false}];
      this.selectingText=true;
    }else if(choice==='fragment'&&this.message.kind==='user'&&this.message.content===this.menuText){
      this.selectingText=true;
    }else if(this.message.kind==='assistant'&&!this.message.isStreaming&&this.message.content===this.menuText){
      if(choice==='edit')this.controller?.editMessage(this.message.id);
      else if(choice==='export')this.exportAnswerConversation();
      else if(choice==='branch'&&this.actionsEnabled)this.branchAnswer();
      else if(choice==='models'&&this.actionsEnabled&&!this.message.unpaired)this.showRegenModels();
      else if(choice==='read'&&this.controller?.canReadReply()&&this.selection.conversationId===this.menuSelectionConversation){
        this.controller.readReply(this.menuSelectionConversation,this.menuSelectionMessage,this.menuText);
      }
      else if(this.actionsEnabled&&!this.message.unpaired&&(choice==='regenerate'||choice==='delete')){
        void this.controller?.requestMessageMutation(this.message.id,choice);
      }
    }else if(this.actionsEnabled&&this.message.kind==='user'&&this.message.content===this.menuText){
      if(choice==='edit')this.controller?.editMessage(this.message.id);
      else if(choice==='delete')void this.controller?.requestMessageMutation(this.message.id,'delete');
    }
  }
  private startSelection():void {
    if(!this.selection.active&&this.selection.selectable&&this.menuSelectionMessage===this.message.id)
      this.controller?.startMessageSelection(this.menuSelectionToken,this.menuSelectionConversation,this.menuSelectionMessage);
  }
  private toggleSelection():void{
    const receipt=this.tappedSelection??this.selection;this.tappedSelection=null;
    if(this.selection.active&&receipt.active&&receipt.selectable)this.controller?.toggleMessageSelection(receipt.pageToken,receipt.conversationId,receipt.session,this.message.id);
  }
  @Builder private replySelection(){TurnSelectionContent({segments:this.replySegments})}
  private branchAnswer():void{
    const id=this.menuSelectionConversation,controller=this.controller;
    const title=controller?.ports.chats.get(id)?.title;
    if(!controller||!title)return;
    const ui=this.getUIContext();
    const base=settingText(ui,'conversation_branch_title').split('%1$s').join(title);
    void controller.branchAnswer(id,this.menuSelectionMessage,base).then(status=>{
      if(status!=='saved')ui.getPromptAction().showToast({message:status==='unavailable'?
        $r('app.string.conversation_branch_unavailable'):$r('app.string.conversation_branch_failed')});
    });
  }
  private showRegenModels():void{
    const models=this.controller?.regenerationPicker();
    if(!models||models.isChanging||!modelCount(models))return;
    this.regenModels=models;this.searchReplyModels('');
    if(modelCount(models)<=8)this.modelMenu=true;
    else{
      this.regenBodyHeight=0;
      this.modelExpanded=false;
      this.modelSheet=true;
    }
  }
  private pickReplyModel(key:string):void{
    if(this.pendingReplyModel||(!this.modelSheet&&!this.modelMenu))return;
    this.pendingReplyModel=key;
    this.pendingReplySheet=this.modelSheet;
    this.modelSheet=false;this.modelMenu=false;
  }
  // Replaying an earlier answer opens a confirmation. Wait until the
  // chooser has actually released its input mask, then recheck the target.
  private finishReplyModel(sheet:boolean):void{
    if(!this.pendingReplyModel||this.pendingReplySheet!==sheet)return;
    const key=this.pendingReplyModel;
    this.pendingReplyModel='';
    if(!this.controller||this.menuSelectionConversation!==this.controller.ports.chats.selectedId||
      this.menuSelectionMessage!==this.message.id||this.menuText!==this.content()||
      this.selection.active||!this.actionsEnabled||this.message.kind!=='assistant'||this.message.isStreaming)return;
    void this.controller.requestMessageMutation(this.message.id,'regenerate',key);
  }
  private searchReplyModels(value:string):void{
    this.modelQuery=value;
    this.regenGroups=filterModelGroups(this.regenModels,value);
  }
  @Builder private largeModelList(){
    EtaSheetFrame({title:$r('app.string.regenerate_with_model'),closeId:'chat-regenerate-close',scrollInsideBody:true,
      viewport:this.sheetViewport,expanded:this.modelExpanded,onExpanded:(value:boolean)=>{this.modelExpanded=value;},
      onDismiss:()=>{this.modelSheet=false;}}){
      Column({space:S.Dp8}){
        EtaSearchField({value:this.modelQuery,label:$r('app.string.ui_search_model_df5586'),
          controlId:'chat-regenerate-search',onValueChange:(value:string)=>this.searchReplyModels(value)})
        // Only the results scroll. Replacing an empty list must not translate
        // the focused input across the hit targets beneath it.
        Scroll(){this.regenerationList(false)}.width('100%').align(Alignment.Top).flexShrink(1).id('eta-sheet-body')
      }.width('100%')
        // Keep the search field still when a result set shrinks. Never add
        // scrollable whitespace for rows beyond the original visible area.
        // EtaSheetFrame reserves 10+8+16+24+16+44vp before the compact body.
        .constraintSize({minHeight:this.modelQuery?Math.min(this.regenBodyHeight,Math.max(0,this.sheetViewport-118)):undefined})
        .onAreaChange((_before:Area,area:Area)=>{
          if(!this.modelQuery)this.regenBodyHeight=Number(area.height);
        })
    }
  }
  @Builder private smallModelList(){
    Column({space:S.Dp8}){
      Text($r('app.string.regenerate_with_model')).fontSize(18).fontWeight(FontWeight.Medium)
      Scroll(){this.regenerationList(true)}.width('100%').flexShrink(1)
    }.width(232).padding(S.Dp8)
  }
  @Builder private regenerationList(compact:boolean){
    Column(){
      if(!compact&&!this.regenGroups.length){
        Text($r('app.string.page_no_matching_model_found_ae7e96')).id('chat-regenerate-empty')
          .fontSize(PangTypography.Subhead).fontColor($r('app.color.pang_text_tertiary')).width('100%')
          .textAlign(TextAlign.Center).padding(S.Dp16)
      }
      ForEach(this.regenGroups,(group:AgentModelProviderGroupUi,index:number)=>{
        if(compact&&index>0){Divider()}
        if(!compact&&this.regenGroups.length>1){
          Text(group.providerName).fontSize(12).fontColor($r('app.color.miuix_on_surface_variant_summary'))
            .padding({left:12,top:8,bottom:2}).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        }
        ForEach(group.models,(model:AgentModelOptionUi)=>{
          Button({type:ButtonType.Normal}){
            Row({space:8}){
              Text(compact&&this.regenModels.providerGroups.length>1?group.providerName+' · '+model.displayName:model.displayName).layoutWeight(1).fontSize(16).fontColor($r('app.color.miuix_on_surface'))
              if(this.regenModels.selectedModel?.id===model.id){
                Image($r('app.media.ic_rounded_check')).width(20).height(20).fillColor($r('app.color.miuix_primary'))
              }
            }.width('100%').padding({left:12,right:12,top:8,bottom:8})
          }.width('100%').constraintSize({minHeight:48}).padding(0).backgroundColor(Color.Transparent)
            .id('chat-regenerate-option-'+model.displayName).onClick(()=>this.pickReplyModel(model.id))
            .accessibilitySelected(this.regenModels.selectedModel?.id===model.id).accessibilityText(model.displayName)
        },(model:AgentModelOptionUi)=>model.id)
      },(group:AgentModelProviderGroupUi,index:number)=>
        regenerateGroupKey(group,index,this.regenGroups.length>1,this.regenModels.selectedModel?.id||''))
    }.width('100%').alignItems(HorizontalAlign.Start)
  }
  @Builder private selectionMenu(){Menu(){
    if(!this.selection.active){
      MenuItem({content:$r('app.string.eta_select_text'),startIcon:$r('app.media.ic_outlined_short_text')})
        .id('pang-answer-select-text').enabled(this.content().length>0).onClick(()=>{this.menuChoice='fragment';})
      if((this.message as AgentMessageUi).characterEditable){
        MenuItem({content:$r('app.string.chat_edit_character_reply'),startIcon:$r('app.media.ic_rounded_edit')})
          .id('pang-story-edit-reply').enabled(this.actionsEnabled&&!(this.message as AgentMessageUi).isStreaming)
          .onClick(()=>{this.menuChoice='edit';})
      }
      MenuItem({content:$r('app.string.copy_answer'),startIcon:$r('app.media.pang_native_reply_content_copy')})
        .id('pang-answer-copy').onClick(()=>this.copy())
      if(this.controller?.canReadReply()&&this.selection.conversationId){
        MenuItem({content:$r('app.string.speech_read_aloud'),startIcon:$r('app.media.ic_rounded_volume_up')})
          .id('pang-answer-read').enabled(this.actionsEnabled&&!(this.message as AgentMessageUi).isStreaming)
          .onClick(()=>{this.menuChoice='read';})
      }
      if(!(this.message as AgentMessageUi).unpaired){
        MenuItem({content:$r('app.string.ui_regenerate_reply_84a7d9'),startIcon:$r('app.media.pang_native_reply_refresh')})
          .id('pang-answer-regenerate').enabled(this.actionsEnabled&&!(this.message as AgentMessageUi).isStreaming)
          .onClick(()=>{this.menuChoice='regenerate';})
        if(this.controller?.regenerationPicker().providerGroups.length){
          MenuItem({content:$r('app.string.regenerate_with_model_ellipsis'),startIcon:$r('app.media.ic_rounded_swap_vert')})
            .id('pang-answer-models').enabled(this.actionsEnabled&&!(this.message as AgentMessageUi).isStreaming&&
              !this.controller?.regenerationPicker().isChanging).onClick(()=>{this.menuChoice='models';})
        }
      }
    }
    if(this.selection.selectable&&!this.selection.active){MenuItem({content:$r('app.string.message_selection_menu'),startIcon:$r('app.media.ic_rounded_checklist')})
      .id('pang-message-select-menu').onClick(()=>{this.menuChoice='select';})}
    if(!this.selection.active){
      MenuItem({content:$r('app.string.conversation_branch'),startIcon:$r('app.media.ic_rounded_swap_vert')})
        .id('pang-answer-branch').enabled(this.actionsEnabled&&!(this.message as AgentMessageUi).isStreaming)
        .onClick(()=>{this.menuChoice='branch';})
      MenuItem({content:$r('app.string.action_export'),startIcon:$r('app.media.ic_rounded_download')})
        .id('pang-answer-export').enabled(!(this.message as AgentMessageUi).isStreaming)
        .onClick(()=>{this.menuChoice='export';})
      if(!(this.message as AgentMessageUi).unpaired){
        MenuItem({content:$r('app.string.action_delete'),startIcon:$r('app.media.ic_rounded_delete')})
          .id('pang-answer-delete').contentFontColor($r('app.color.pang_danger'))
          .enabled(this.actionsEnabled&&!(this.message as AgentMessageUi).isStreaming).onClick(()=>{this.menuChoice='delete';})
      }
    }
  }}
  // Native selection and bindContextMenu both use LongPress. Keep the
  // bubble's entire surface for the menu, and selection handles in a sheet.
  @Builder private selectionHeading(){
    Row(){
      Blank().width(S.Dp48)
      Text($r('app.string.eta_select_text')).fontSize(F.Headline1).fontWeight(FontWeight.Medium)
        .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center).layoutWeight(1)
      Button({type:ButtonType.Normal}){
        Image($r('app.media.ic_rounded_close')).width(S.Dp18).height(S.Dp18).fillColor($r('app.color.pang_text_primary'))
      }.width(S.Dp48).height(S.Dp48).padding(0).backgroundColor($r('app.color.eta_transparent'))
        .accessibilityText($r('app.string.action_close')).id(this.message.kind==='assistant'?'pang-answer-select-close':'pang-user-select-close').onClick(()=>{this.selectingText=false;})
    }.width('100%').constraintSize({minHeight:S.Dp48}).padding({left:S.Dp12,right:S.Dp12})
  }
  @Builder private selectableText(){
    Scroll(){
      Text(this.content()).fontSize(F.Body1).fontColor($r('app.color.pang_text_primary'))
        .copyOption(CopyOptions.LocalDevice).id('pang-user-select-content')
        .padding({left:S.Dp20,right:S.Dp20,top:S.Dp12,bottom:S.Dp24}).width('100%')
    }.scrollBar(BarState.Auto).width('100%').constraintSize({maxWidth:600})
  }
  @Builder private userMenu(){Menu(){if(this.selection.selectable&&!this.selection.active){MenuItem({content:$r('app.string.message_selection_menu'),startIcon:$r('app.media.ic_rounded_checklist')}).id('pang-message-select-menu').onClick(()=>{this.menuChoice='select';})}
    MenuItem({content:$r('app.string.ui_copy_4edd1d'),startIcon:$r('app.media.pang_native_reply_content_copy')}).onClick(()=>this.copy())
    MenuItem({content:$r('app.string.eta_select_text'),startIcon:$r('app.media.ic_outlined_short_text')})
      .id('pang-user-select-text').enabled(this.content().length>0).onClick(()=>{this.menuChoice='fragment';})
    MenuItem({content:$r('app.string.ui_edit_a7f814'),startIcon:$r('app.media.ic_rounded_edit')}).enabled(this.actionsEnabled).onClick(()=>{this.menuChoice='edit';})
    MenuItem({content:$r('app.string.ui_delete_3755f5'),startIcon:$r('app.media.ic_rounded_delete')}).contentFontColor($r('app.color.pang_danger')).enabled(this.actionsEnabled).onClick(()=>{this.menuChoice='delete';})
  }}
  private ownerId():string{return this.selection.conversationId||this.controller?.ports.chats.selectedId||'';}
  @Builder private candidateButton(message:AgentMessageUi,previous:boolean){
    Button({type:ButtonType.Normal}){
      Image(previous?$r('app.media.ic_rounded_chevron_left'):$r('app.media.ic_rounded_chevron_right'))
        .width(16).height(16).fillColor($r('app.color.miuix_on_surface_variant_summary'))
    }.width(48).height(48).padding(0).backgroundColor(Color.Transparent)
      .enabled(this.actionsEnabled&&(previous?message.selectedCandidate>0:message.selectedCandidate<message.candidateCount-1))
      .accessibilityText(previous?$r('app.string.chat_previous_candidate'):$r('app.string.chat_next_candidate'))
      .onClick(()=>{void this.controller?.chooseCandidate(this.ownerId(),message.id,message.content,message.selectedCandidate+(previous?-1:1));})
  }
  @Builder private candidates(message:AgentMessageUi){
    Row(){
      this.candidateButton(message,true)
      Text(String(message.selectedCandidate+1)+'/'+String(message.candidateCount)).fontSize(12).textAlign(TextAlign.Center)
        .fontColor($r('app.color.miuix_on_surface_variant_summary')).constraintSize({minWidth:28})
      this.candidateButton(message,false)
    }.padding({left:2,right:2}).backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(48).id('chat-reply-candidates')
  }
  private savedModel(key:string):boolean{
    return !!this.controller?.regenerationPicker().providerGroups.some(group=>group.models.some(m=>m.id===key));
  }
  @Builder private replyNotes(message:AgentMessageUi){
    if(message.rewriteInterrupted){
      Text($r('app.string.ui_misc_rewrite_interrupted')).fontSize(13).fontColor($r('app.color.pang_text_secondary'))
    }
    if(message.savingsModelName){
      Text($r('app.string.savings_answer_model',message.savingsModelName)).fontSize(13).fontColor($r('app.color.pang_text_secondary'))
      if(message.savingsDefaultModelId&&this.savedModel(message.savingsDefaultModelId)){
        Button($r('app.string.savings_retry_default')).padding({top:8,bottom:8}).fontSize(13).fontWeight(FontWeight.Medium)
          .fontColor($r('app.color.pang_text_primary')).backgroundColor(Color.Transparent).enabled(this.actionsEnabled)
          .onClick(()=>{void this.controller?.requestMessageMutation(message.id,'regenerate',message.savingsDefaultModelId);})
      }
    }
  }
  @Builder private actions(){Flex({wrap:FlexWrap.Wrap,alignItems:ItemAlign.Center}){
    if(this.message.kind==='assistant'&&this.message.characterEditable&&this.message.candidateCount>1){
      this.candidates(this.message as AgentMessageUi)
    }
    Button({type:ButtonType.Normal}){Image(this.copied?$r('app.media.pang_native_reply_check'):$r('app.media.pang_native_reply_content_copy')).width(S.Dp18).height(S.Dp18).fillColor(this.copied?$r('app.color.miuix_primary'):$r('app.color.eta_message_action'))}.width(S.Dp40).height(S.Dp40).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent')).onClick(()=>this.copy()).accessibilityText(this.copied?$r('app.string.copy_copied'):$r('app.string.ui_copy_4edd1d'))
    if(!(this.message as AgentMessageUi).unpaired){
      Button({type:ButtonType.Normal}){Image($r('app.media.pang_native_reply_refresh')).width(S.Dp18).height(S.Dp18).fillColor(this.actionsEnabled?$r('app.color.eta_message_action'):$r('app.color.miuix_disabled_on_surface'))}.width(S.Dp40).height(S.Dp40).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent')).enabled(this.actionsEnabled).accessibilityText($r('app.string.action_regenerate')).onClick(()=>{void this.controller?.requestMessageMutation(this.message.id,'regenerate');})
    }
    if(this.controller?.canReadReply()&&this.selection.conversationId){
      Button({type:ButtonType.Normal}){
        Image($r('app.media.ic_rounded_volume_up')).width(S.Dp18).height(S.Dp18).fillColor($r('app.color.eta_message_action'))
      }.width(S.Dp40).height(S.Dp40).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent'))
        .id('pang-read-reply').accessibilityText($r('app.string.speech_read_aloud'))
        .onClick(()=>{if(this.revealed)this.controller?.readReply(this.selection.conversationId,this.message.id,this.content());})
    }
    Button({type:ButtonType.Normal}){
      Image($r('app.media.ic_rounded_more_horiz')).width(18).height(18).fillColor($r('app.color.eta_message_action'))
    }.width(40).height(40).padding(0).backgroundColor(Color.Transparent).enabled(this.actionsEnabled)
      .id('pang-answer-actions').accessibilityText($r('app.string.eta_message_actions'))
      .onClick(()=>{this.captureSelectionMenu();this.answerMenu=true;})
      .bindMenu(this.answerMenu,this.selectionMenu,{backgroundColor:$r('app.color.pang_surface_raised'),backgroundBlurStyle:BlurStyle.NONE,
        onDisappear:()=>{this.answerMenu=false;this.finishMenu();}})
    // Keep the existing, accessible delete shortcut after the Android actions.
    if(!(this.message as AgentMessageUi).unpaired){
      Button({type:ButtonType.Normal}){Image($r('app.media.pang_native_reply_delete')).width(S.Dp18).height(S.Dp18).fillColor(this.actionsEnabled?$r('app.color.eta_message_action'):$r('app.color.miuix_disabled_on_surface'))}.width(S.Dp40).height(S.Dp40).padding(S.Dp0).backgroundColor($r('app.color.eta_transparent')).enabled(this.actionsEnabled).accessibilityText($r('app.string.action_delete')).onClick(()=>{void this.controller?.requestMessageMutation(this.message.id,'delete');})
    }
    if(this.message.kind==='assistant'&&this.message.recheck){
      Button({type:ButtonType.Capsule}){
        Row({space:S.Dp6}){
          Image($r('app.media.ic_rounded_bug_report')).width(S.Dp16).height(S.Dp16)
            .fillColor(this.actionsEnabled?$r('app.color.pang_text_secondary'):$r('app.color.pang_text_quiet')).accessibilityLevel('no')
          Text($r('app.string.eta_recheck_retry')).fontSize(S.Dp13).maxLines(1)
            .fontColor(this.actionsEnabled?$r('app.color.pang_text_secondary'):$r('app.color.pang_text_quiet'))
        }.constraintSize({minHeight:S.Dp32}).padding({left:S.Dp12,right:S.Dp12})
          .borderRadius(S.Dp28).backgroundColor($r('app.color.pang_surface_sunken'))
      }.id('chat-recheck-answer').accessibilityText($r('app.string.eta_recheck_retry'))
        .constraintSize({minHeight:S.Dp40}).padding(0).backgroundColor(Color.Transparent)
        .enabled(this.actionsEnabled).margin({left:S.Dp6}).onClick(()=>{
          void this.controller?.recheckAnswer(this.ownerId(),this.message.id,this.reviewPrompt('eta_recheck_prompt'));
        })
    }
  }.id(this.latestAnswer?'chat-latest-actions':'chat-history-actions').width('100%').margin({top:S.Dp4}).offset({x:-11}).visibility(this.selection.active?Visibility.Hidden:Visibility.Visible)}
  private topGap():number {
    if(!this.replyPage?.start)return this.startsTurn?15:this.message.kind==='user'?S.Dp4:3;
    const context=this.getUIContext();
    return conversationLength(context,this.replyPage.gap);
  }
  private referenceVisit:number=0;
  private referenceMissing():void{
    this.getUIContext().getPromptAction().showToast({message:$r('app.string.composer_reference_deleted')});
  }
  private linkedParts():ReferencePart[]{
    if(this.message.kind!=='user')return [];
    const text=this.message.content;
    return referenceParts(maskReferenceText(text),decodeReferences(this.message.references,text)
      .filter((t:ReferenceToken)=>!overlapsMaskedText(text,t.start,t.start+t.text.length)));
  }
  private async openReference(token:ReferenceToken):Promise<void>{
    const owner=this.controller,chat=this.ownerId(),message=this.message;
    if(!owner||!chat||message.kind!=='user'||this.selection.active||this.citation||!this.actionsEnabled)return;
    const request=++this.referenceVisit,chats=owner.ports.chats;
    const active=():boolean=>this.referenceVisit===request&&this.message.id===message.id&&
      this.ownerId()===chat&&chats.selectedId===chat&&!this.selection.active&&this.actionsEnabled;
    if(!active())return;
    try{
      const origin=chats.get(chat)?.turns.find((row:ChatTurn)=>row.id+'-user'===message.id);
      if(!origin||origin.deletedUser||origin.request!==message.content||origin.references!==message.references)return;
      const resolved=await validateReferences(owner.ports,chat,[],[token]);
      if(!active())return;
      if(resolved.missing){this.referenceMissing();return;}
      if(token.chat){await owner.selectConversation(token.chat);return;}
      if(token.mcp){owner.openMcp();return;}
      if(token.file&&validAttachment(token.file)){
        this.citation={key:token.file,query:{page:1}};return;
      }
      const body=token.memory?resolved.memory.get(token.memory):
        token.file?await owner.ports.projectDirectory?.preview?.(referenceDirectory(owner.ports,chat),token.file):null;
      if(!active())return;
      if(!body){this.referenceMissing();return;}
      this.getUIContext().showAlertDialog({
        title:token.memory?$r('app.string.composer_reference_memory'):maskReferenceText(token.name),
        message:maskReferenceText(body),autoCancel:true,
        confirm:{value:$r('app.string.action_close'),fontColor:$r('app.color.pang_text_primary'),action:()=>{}}
      });
    }catch(_){if(active())this.referenceMissing();}
  }
  @Builder private userText(){
    if((this.message as UserMessageUi).references){
      Text(){
        ForEach(this.linkedParts(),(part:ReferencePart)=>{
          if(part.token){
            Span(part.text).fontColor($r('app.color.pang_on_accent_soft'))
              .textBackgroundStyle({color:$r('app.color.pang_accent_soft')})
              .onClick(()=>{if(part.token)void this.openReference(part.token);})
          }else{Span(part.text)}
        },(part:ReferencePart)=>JSON.stringify([part.start,part.text,part.token]))
      }.fontSize(conversationSize(this.getUIContext(),PangTypography.Body))
        .lineHeight(conversationSize(this.getUIContext(),PangTypography.BodyLineHeight))
        .fontColor($r('app.color.miuix_on_surface')).id('chat-reference-message')
    }else{
      Text(this.content()).fontSize(conversationSize(this.getUIContext(),PangTypography.Body)).lineHeight(conversationSize(this.getUIContext(),PangTypography.BodyLineHeight)).fontColor($r('app.color.miuix_on_surface'))
    }
  }
  private userTextWidth():number{
    // ArkUI otherwise shrinks the background to the widest wrapped line.
    // Match Compose's widthIn by capping the unwrapped width at 80% in layout.
    const ui=this.getUIContext();
    const size=ui.getMeasureUtils().measureTextSize({textContent:this.content(),fontSize:conversationSize(ui,PangTypography.Body)});
    return Math.ceil(ui.px2vp(Number(size.width)))+S.Dp16*2;
  }
  @Builder private messageBody(){Column(){
    if(this.message.kind==='user'){
      if((this.message as UserMessageUi).attachments?.length){
        ChatAttachmentStrip({controller:this.controller,refs:(this.message as UserMessageUi).attachments||[]})
      }
      if(this.citation){
        ChatAttachmentStrip({controller:this.controller,refs:[this.citation.key],citation:this.citation,
          onDismiss:()=>{this.citation=undefined;}})
      }
      Row(){Column(){this.userText()
        if((this.message as UserMessageUi).isEdited){Text($r('app.string.ui_edited_c36776')).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary')).margin({top:S.Dp4})}
      }.width(this.userTextWidth()).constraintSize({maxWidth:'80%'}).padding({left:S.Dp16,right:S.Dp16,top:S.Dp12,bottom:S.Dp12}).alignItems(HorizontalAlign.Start).backgroundColor($r('app.color.pang_user_bubble')).borderRadius(S.Dp20)
        .bindSheet(this.selectingText,this.selectableText,{height:SheetSize.FIT_CONTENT,detents:[SheetSize.FIT_CONTENT,SheetSize.LARGE],
          showClose:false,title:()=>this.selectionHeading(),backgroundColor:$r('app.color.miuix_surface'),
          onWillDismiss:(action:DismissSheetAction)=>{this.selectingText=false;action.dismiss();}})
        .bindContextMenu(this.userMenu,ResponseType.LongPress,{backgroundColor:$r('app.color.pang_surface_raised'),backgroundBlurStyle:BlurStyle.NONE,
          outlineColor:$r('app.color.pang_outline'),outlineWidth:S.Dp1,
          transition:TransitionEffect.opacity(0).animation({duration:PangMotion.Micro,curve:Curve.EaseOut}),
          onDisappear:()=>this.finishMenu(),onWillAppear:()=>{this.captureSelectionMenu();EtaHaptics.perform(EtaHaptic.LongPress);}})
      }.width('100%').justifyContent(FlexAlign.End)
      if(this.controller?.ports.images){GeneratedStrip({controller:this.controller,messageId:this.message.id,statuses:(this.message as UserMessageUi).generated||[]})}
    }else if(this.message.kind==='assistant'){
      Column(){
        if(this.replyPage?.prefix){
          MarkdownBlocks({blocks:this.replyPage.prefix,revisions:this.revisions,mathLayoutReady:!(this.message as AgentMessageUi).isStreaming})
        }else{
          StreamingMarkdown({content:this.content(),replyTail:true,revisions:this.revisions,streaming:(this.message as AgentMessageUi).isStreaming,session:this.store?.get(this.message.id),onRevealComplete:(complete:boolean)=>{this.revealed=this.latch.next(complete,this.message.kind==='assistant'&&this.message.isStreaming,this.content());}})
        }
      }.width('100%')
        .onClick(this.actionsEnabled&&!this.latestAnswer&&this.revealed?()=>{this.historyActions=!this.historyActions;}:undefined)
        .bindSheet(this.selectingText,this.replySelection,{height:SheetSize.LARGE,showClose:false,
          title:()=>this.selectionHeading(),backgroundColor:$r('app.color.miuix_surface'),
          onWillDismiss:(action:DismissSheetAction)=>{this.selectingText=false;action.dismiss();}})
        .bindContextMenu(this.selectionMenu,ResponseType.LongPress,{backgroundColor:$r('app.color.pang_surface_raised'),backgroundBlurStyle:BlurStyle.NONE,
          outlineColor:$r('app.color.pang_outline'),outlineWidth:S.Dp1,
          transition:TransitionEffect.opacity(0).animation({duration:PangMotion.Micro,curve:Curve.EaseOut}),
          onDisappear:()=>this.finishMenu(),onWillAppear:()=>{this.captureSelectionMenu();if(this.selection.selectable)EtaHaptics.perform(EtaHaptic.LongPress);}})
      if(this.citation){
        ChatAttachmentStrip({controller:this.controller,refs:[this.citation.key],citation:this.citation,
          onDismiss:()=>{this.citation=undefined;}})
      }
      if(!this.replyPage?.prefix&&this.revealed&&!(this.message as AgentMessageUi).isStreaming){
        if((this.message as AgentMessageUi).sources?.length){
          MessageSourcesPill({sources:(this.message as AgentMessageUi).sources||[]})
        }
        this.replyNotes(this.message as AgentMessageUi)
        if(this.showTurnStats&&this.message.kind==='assistant'&&!this.message.isStreaming&&this.message.performance){
          TurnStatsLine({stats:this.message.performance,interactive:!this.selection.active&&this.actionsEnabled})
            .accessibilityDescription($r('app.string.system_notice_run_performance'))
        }else if(this.timing()){
          Text(this.timing()).id('pang-message-timing').fontSize(PangTypography.Micro).fontColor($r('app.color.pang_text_tertiary')).width('100%').margin({top:S.Dp8})
        }
        if(this.usageLine()){
          Text(this.usageLine()).id('pang-message-usage').fontSize(PangTypography.Micro).fontColor($r('app.color.pang_text_tertiary')).width('100%').margin({top:S.Dp8})
        }
        if(this.latestAnswer||this.historyActions){this.actions()}
      }else if(!this.replyPage?.prefix&&this.latestAnswer){
        Row().width('100%').height(44).hitTestBehavior(HitTestMode.None)
      }
    }else if(this.message.kind==='notice'&&this.message.code==='ModelRetry'){
      if(this.message.retrySeconds){
        Row(){
          Text(){
            Span($r('app.string.refine37_countdown',this.message.retrySeconds))
            if(this.message.retryProgress){Span(' · '+this.message.retryProgress)}
          }.fontSize(13).fontFeature('tnum')
            .fontColor($r('app.color.pang_text_secondary')).layoutWeight(1).id('chat-retry-seconds')
          Button($r('app.string.refine37_now')).constraintSize({minHeight:44}).fontSize(15)
            .padding({left:16,right:16,top:10,bottom:10}).id('chat-retry-now')
            .onClick(()=>{this.controller?.runtime.retryNow(this.ownerId(),(this.message as SystemNoticeMessageUi).retryWindowId||this.message.id);})
        }.width('100%')
      }else{
        Text(){
          Span($r('app.string.system_notice_model_retry'))
          if(this.message.retryProgress){Span(' · '+this.message.retryProgress)}
        }.fontSize(13).fontColor($r('app.color.pang_text_secondary'))
      }
    }else if(this.message.kind==='notice'&&this.message.code==='Marker'&&this.message.reviewFailures){
      CompletionReviewMarker({failures:this.message.reviewFailures})
    }else if(this.message.kind==='notice'&&this.message.code==='Marker'&&this.message.id.startsWith('offline37-')){
      WaitingForNetwork({controller:this.controller,owner:this.ownerId(),marker:this.message.id,enabledAction:this.actionsEnabled})
    }else if(this.message.kind==='notice'){
      if(this.message.code==='Stopped'){
        if(this.message.completion?.outcome!=='stopped'){
          Text(this.noticeLabel()).id('chat-stopped-status').fontSize(F.Body1)
            .fontColor($r('app.color.miuix_on_surface')).copyOption(CopyOptions.LocalDevice)
        }
      }else if(this.message.code==='RuntimeFailed'&&useUnknownIssueTitle(this.content(),this.issue())){
        Text($r('app.string.failure_previous_unsure')).id('chat-issue-unknown').fontSize(F.Body1)
          .fontColor($r('app.color.pang_text_primary')).margin({top:S.Dp8})
      }else if(this.message.code!=='RuntimeFailed'||!this.content()){
        Text(this.noticeLabel()).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).copyOption(CopyOptions.LocalDevice)
      }
      if(this.content()&&!useUnknownIssueTitle(this.content(),this.issue())){
        // A failed reply remains readable while the user scrolls. The 48vp
        // jump button sits 16vp from the right edge, with an 8vp gap.
        Text(){
          ForEach(this.noticeParts(),(part:ResourceStr)=>{Span(part)})
        }.fontSize(this.message.code==='RuntimeFailed'?F.Body2:F.Body1).fontColor($r('app.color.miuix_on_surface')).copyOption(CopyOptions.LocalDevice)
          .margin({top:this.message.code==='RuntimeFailed'?S.Dp0:S.Dp12,
            right:this.message.code==='RuntimeFailed'?S.Dp52:S.Dp0})
      }
      if(this.message.code==='Interrupted'&&this.actionsEnabled&&this.controller?.canReviewInterrupted(this.ownerId(),this.message.id)){
        Button($r('app.string.refine37_continue')).id('chat-review-interrupted').constraintSize({minHeight:48})
          .fontColor($r('app.color.miuix_primary')).backgroundColor(Color.Transparent).onClick(()=>{
            void this.controller?.reviewInterrupted(this.ownerId(),this.message.id,this.reviewPrompt('refine37_resume_prompt'));
          })
      }
      if(this.issue()){
        Button($r('app.string.refine37_details')).id('chat-issue-details').margin({top:8}).constraintSize({minHeight:48})
          .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface_sunken'))
          .onClick(()=>this.showIssue())
      }
      if(this.message.code==='RuntimeFailed'&&this.retryConversationId&&this.actionsEnabled){
        Button($r('app.string.action_retry')).constraintSize({minWidth:S.Dp48,minHeight:S.Dp48}).fontSize(F.Body2)
          .fontColor($r('app.color.miuix_primary')).backgroundColor($r('app.color.eta_transparent'))
          .id('pang-inline-retry-'+this.message.id).accessibilityText($r('app.string.action_retry')).onClick(()=>this.retryFailedNotice())
      }
    }
    if(this.message.completion&&!this.replyPage?.prefix&&(this.message.kind==='notice'||this.revealed)){
      TaskCompletionCard({summary:this.message.completion,controller:this.controller,actionsEnabled:this.actionsEnabled})
    }
  }.width('100%').alignItems(HorizontalAlign.Start).padding({left:S.Dp20,right:S.Dp20,top:this.topGap(),bottom:this.replyPage?.prefix?S.Dp0:S.Dp8})
    .enabled(!this.selection.active).hitTestBehavior(this.selection.active?HitTestMode.None:HitTestMode.Default)}
  // Keep the Markdown session, attachments and row measurements mounted.
  // In selection mode the non-interactive body delegates taps to this row.
  build(){
    Stack({alignContent:Alignment.TopEnd}){
      this.messageBody()
      if(this.selection.selected&&!this.replyPage?.prefix){Image($r('app.media.pang_symbol_check_circle_filled')).width(S.Dp18).height(S.Dp18).fillColor($r('app.color.pang_text_primary')).margin({top:S.Dp6,right:S.Dp6}).hitTestBehavior(HitTestMode.None)}
    }.width('100%').borderRadius({topLeft:this.replyPage?.start?S.Dp0:S.Dp14,topRight:this.replyPage?.start?S.Dp0:S.Dp14,
      bottomLeft:this.replyPage?.prefix?S.Dp0:S.Dp14,bottomRight:this.replyPage?.prefix?S.Dp0:S.Dp14}).backgroundColor(this.selection.selected?$r('app.color.pang_surface_sunken'):$r('app.color.eta_transparent'))
      .id(this.selection.active?'pang-message-selection-row-'+this.message.id+(this.replyPage?.prefix?'-page-'+this.replyPage.start:''):'')
      .accessibilityGroup(this.selection.active).accessibilitySelected(this.selection.selected)
      .bindMenu(this.modelMenu,this.smallModelList,{onDisappear:()=>{this.modelMenu=false;this.finishReplyModel(false);}})
      .bindSheet(this.modelSheet,this.largeModelList,{height:this.modelExpanded?SheetSize.LARGE:SheetSize.FIT_CONTENT,
        // The window already resizes for the keyboard. RESIZE_ONLY feeds
        // the reduced body back into FIT_CONTENT until the sheet collapses.
        keyboardAvoidMode:SheetKeyboardAvoidMode.TRANSLATE_AND_SCROLL,
        showClose:false,dragBar:false,preferType:SheetType.BOTTOM,backgroundColor:$r('app.color.eta_transparent'),
        onDisappear:()=>{this.modelSheet=false;this.finishReplyModel(true);},
        onWillDismiss:(dismiss:DismissSheetAction)=>{this.modelSheet=false;dismiss.dismiss();}})
      .onTouch(this.selection.active?(event:TouchEvent)=>{if(event.type===TouchType.Down)this.tappedSelection={active:this.selection.active,selectable:this.selection.selectable,selected:this.selection.selected,pageToken:this.selection.pageToken,session:this.selection.session,conversationId:this.selection.conversationId};else if(event.type===TouchType.Cancel)this.tappedSelection=null;}:undefined)
      .onClick(this.selection.active&&this.selection.selectable?()=>this.toggleSelection():undefined)
  }
}
