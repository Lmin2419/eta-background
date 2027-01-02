// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/desktop/{DesktopSessionsScreen,DesktopBridgeSettingsScreen,DesktopChatScreen}.kt @ bc97071
import { ChatImageViewer } from '../media/ChatImageViewer';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { DesktopReferenceGroup, DesktopReferenceRow, DesktopReferenceWorkspace, DesktopReferenceProjection, referenceRowStatus, referenceRowShowsUnread,
  referenceGroupStatus,recentDesktopWorkspace,desktopTouchSize,projectDesktopReference } from '../../../core/pang/desktop/desktopReference';
import { DesktopChange, DesktopChanges, DesktopDiff, DesktopResult, DesktopClient, DeskState, DeskMessage, DeskApproval, emptyDesk } from '../../../core/pang/desktop/desktopClient';
import { modelCaption, DeskModelState } from '../../../core/pang/desktop/desktopModels';
import { DesktopSessionSearch, DesktopSearchState, mergeSessionHits } from '../../../core/pang/desktop/desktopSessionSearch';
import { DeskQueued } from '../../../core/pang/desktop/desktopQueue';
import { scheduleEntry } from '../../../core/pang/desktop/desktopSchedules';
import { scheduleDateText } from './DesktopScheduleText';
import { DesktopNotificationPreferences, DesktopDiagnostics } from './DesktopLinkSettings';
import { DesktopSchedules } from './DesktopSchedules';
import { DesktopTurn, desktopToolLabel, desktopTrigger } from './DesktopMarkers';
import { DesktopFileReferenceDialog } from './DesktopFileReferenceDialog';
import { appendMention,DeskFileCandidate } from '../../../core/pang/desktop/desktopFileReference';
import { common } from '@kit.AbilityKit';
import { uploadIssue } from '../../../core/pang/desktop/desktopUpload';
import { chooseDesktopUploads } from '../../../platform/DesktopUploadPicker';
import { DesktopUpload,desktopFileCount,rewindPoint } from '../../../core/pang/desktop/desktopBranches';
import { DesktopActionCard,DesktopDiffLines,DesktopToolDetail } from './DesktopToolDetail';
import { DeskCard,ToolDetail } from '../../../core/pang/desktop/desktopToolDetail';
import { DesktopWorkflowCard } from './DesktopWorkflowCard';
import { DesktopChildren } from './DesktopChildren';
import { ChildSession, DisplayTool, sessionMarkdown } from '../../../core/pang/desktop/desktopSession';
import { reminds } from '../../../core/pang/desktop/desktopReminders';
import { ConversationMarkdownExporter } from '../../../core/eta/conversationMarkdownExporter';
import { DesktopModeStrip } from './DesktopModeStrip';
import { DesktopControls } from './DesktopControls';
import { DesktopEmptyState,DesktopRegistryLoading } from './DesktopEmptyState';
import { DesktopSessionMenu } from './DesktopSessionMenu';
import { conversationTimeLabel } from '../../../core/eta/conversationDrawer';
import { EtaHaptics } from '../../../platform/EtaHaptics';
import { EtaHaptic } from '../../../core/eta/hapticFeedback';
import { AgentPreset,presetAction } from '../../../core/pang/desktop/desktopFailure';
import { DesktopPresetDialog } from './DesktopPresetDialog';
import { commandSuggestions, failedPrompt, runningSince } from '../../../core/pang/desktop/desktopInline';
import { DesktopApprovalCard, DesktopCommandSuggestions, DesktopRunStrip } from './DesktopInlineCards';
import { localTasksFor } from '../../../core/tasks/localTaskView';
import { DesktopBackgroundTasks } from './DesktopBackgroundTasks';
import { DesktopFailureDetails, desktopErrorLabel } from './DesktopFailureDetails';
import { DesktopAskCard } from './DesktopQuestionSheet';
import { DesktopQuestion,questionKey } from '../../../core/pang/desktop/desktopQuestions';
import { DesktopPairingCard } from './DesktopPairingCard';
import { PangShapes as R,PangSpacing as S,PangTypography as T } from '../../../core/eta/pangTokens';
import { renderKey } from '../../../core/eta/renderKey';
import { DesktopConfirmDialog } from './DesktopConfirmDialog';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { needsPermissionConfirmation, desktopOverview } from '../../../core/pang/desktop/desktopControls';

interface DetailText {value:ResourceStr}

@Component
export struct DesktopPages {
  @Prop state:ShellState=emptyShellState();
  @StorageProp('pangWindowUnitRatio51') private unitRatio:number=1;
  private groupTouch():number{return desktopTouchSize(this.unitRatio);}
  controller:FoundationController|undefined=undefined;
  name:string='';
  argument:string='';
  @State private desk:DeskState=emptyDesk();
  @State private tip:boolean=false;
  @State private query:string='';
  @State private searchFocused:boolean=false;
  @State private showAttachments:boolean=false;
  @State private uploads:DesktopUpload[]=[];
  @State private showRewind:boolean=false;
  @State private editSeq:number=-1;
  @State private editText:string='';
  @State private isEdit:boolean=false;
  @State private workflowChanges:string[]=[];
  @State private showReferences:boolean=false;
  @State @Watch('updateDraft') private draft:string='';
  private updateDraft():void{if(this.name==='DesktopChat')this.client()?.setDraft(this.argument,this.draft);}
  @State private unavailable:boolean=false;
  @State private projected:DesktopReferenceProjection=projectDesktopReference([],[],'',[]);
  @State @Watch('enterSettings') private showControls:boolean=false;
  private enterSettings():void{
    if(this.showControls&&this.desk.online&&this.modelSession())void this.client()?.refreshCatalog();
  }
  @State private modeOpen:boolean=false;
  @State private modePanel:string='';
  @State private openingChildren:boolean=false;
  @State private busySession:boolean=false;
  @State private presetList:AgentPreset[]=[];
  @State private showPresets:boolean=false;
  @State private preparingSession:boolean=false;
  private targetWorkspace:string='';
  @State private viewport:number=0;
  @State private pageWidth:number=0;
  @State private controlsHeight:number=0;
  @State private modeHeight:number=0;
  @State private childrenHeight:number=0;
  // A full sheet reports the system's actual height, including its short-side
  // cap on tablets. A fitted sheet must never constrain itself by its own
  // changing content height (opening a permission list would shrink it).
  private measuredSheet():boolean{return this.pageWidth>=S.ExpandedBreakpoint;}
  private sessionSheetSize():SheetSize{return this.measuredSheet()?SheetSize.LARGE:SheetSize.FIT_CONTENT;}
  // The connected host is a compact heading on phone. The cover screen
  // and the unconfigured title use the regular title to banner spacing.
  private connectedHeading():boolean{
    return this.name==='DesktopSessions'&&this.desk.online&&!!this.desk.address.trim()&&this.unitRatio<=1&&this.pageWidth<S.ExpandedBreakpoint;
  }
  @State private menuSession:string='';
  @State private showSessionMenu:boolean=false;
  @State private renaming:boolean=false;
  @State private detail:number=-1;
  @State private changes:DesktopChanges|null=null;
  @State private diff:DesktopDiff|null=null;
  @State private output:DesktopResult|null=null;
  @State private waitDetail:boolean=false;
  @State private failedDetail:boolean=false;
  @State private diagnostics:boolean=false;
  @State private attaching:boolean=false;
  @State private photos:string[]=[];
  @State private fileUnavailable:boolean=false;
  private attachmentGeneration:number=0;
  private forgetDialog:CustomDialogController|undefined;
  private request:number=0;
  private archivedExpanded:boolean=false;
  @State private searchState:DesktopSearchState={pending:false,failed:false,hits:[]};
  private sessionSearch:DesktopSessionSearch=new DesktopSessionSearch();
  private scroller:Scroller=new Scroller();
  private unsubscribe:(()=>void)|undefined;
  private client():DesktopClient|undefined{return this.controller?.ports.desktop;}
  aboutToAppear():void{
    if(this.name==='DesktopSessions')this.tip=this.controller?.firstDesktopVisit()??false;
    if(this.name==='DesktopChat'){
      this.client()?.select(this.argument);
      this.draft=this.client()?.draft(this.argument)||'';
    }
    this.unsubscribe=this.client()?.observe(()=>{
      const next=this.client()?.snapshot();
      if(!next)return;
      // A NavDestination underneath a child stays mounted. Keep its view
      // anchored to its own conversation while the child is active.
      if(this.name==='DesktopChat'&&next.sessionId!==this.argument){this.attachmentGeneration++;return;}
      const scroll=this.name==='DesktopChat'&&(!this.desk.loaded||this.desk.live!==next.live||
        this.desk.items[this.desk.items.length-1]?.seq!==next.items[next.items.length-1]?.seq);
      const changedConnection=this.desk.online!==next.online||this.desk.address!==next.address;
      if(this.desk.address!==next.address){this.showSessionMenu=false;this.diagnostics=false;}
      if(changedConnection){this.showPresets=false;this.attachmentGeneration++;}
      if(!next.online||!next.features.includes('file-references'))this.showReferences=false;
      if(!next.online){this.showAttachments=false;this.showRewind=false;}
      if(this.desk.address&&this.desk.address!==next.address){this.uploads=[];this.photos=[];}
      const loadJobs=this.name==='DesktopChat'&&next.online&&next.loaded&&!next.child&&next.features.includes('jobs')&&
        (changedConnection||!this.desk.loaded||!this.desk.features.includes('jobs'));
      this.desk=next;
      if(loadJobs)void this.client()?.jobs();
      if(this.name==='DesktopSessions'){
        if(changedConnection&&this.query.trim())this.search(this.query);
        else this.refresh();
      }
      if(scroll)setTimeout(()=>{if(this.unsubscribe)this.scroller.scrollEdge(Edge.Bottom);},30);
    });
  }
  aboutToDisappear():void{
    this.forgetDialog?.close();this.forgetDialog=undefined;
    this.unsubscribe?.();this.unsubscribe=undefined;this.sessionSearch.clear();this.photos=[];this.uploads=[];this.request++;this.attachmentGeneration++;
    if(this.name==='DesktopChat'&&this.client()?.snapshot().sessionId===this.argument){
      const pages=this.controller?.navigation.linePages.snapshot()||[];
      const next=pages[pages.length-1];
      this.client()?.select(next?.name==='DesktopChat'&&next.argument!==this.argument?next.argument:'');
    }
  }
  private refresh():void{
    const toggled=this.desk.prefs.toggledGroups;
    const projected=projectDesktopReference(this.desk.rows,this.desk.workspaces,this.query,
      this.archivedExpanded?toggled.concat(['archived']):toggled);
    if(projected.searching)projected.results=mergeSessionHits(this.desk.rows,projected.results,this.searchState.hits);
    this.projected=projected;
  }
  private search(text:string):void{
    this.query=text;
    const client=this.client();
    this.sessionSearch.run(text,this.desk.online,async(query:string)=>client?await client.searchSessions(query):null,
      (state:DesktopSearchState)=>{this.searchState=state;this.refresh();});
  }
  private async toggle(key:string):Promise<void>{
    if(key==='archived'){this.archivedExpanded=!this.archivedExpanded;this.refresh();return;}
    if(!await this.client()?.toggleSessionGroup(key))this.notifyUser($r('app.string.pang_desktop_link_failure'));
  }
  private configure():void{this.controller?.openLinePage('DesktopBridgeSettings');}
  private async pair(code:string):Promise<boolean>{
    const client=this.client();
    this.unavailable=!client;
    return client?await client.pair(code):false;
  }
  private forget():void{
    const address=this.desk.address;
    if(!address||this.desk.loading)return;
    this.forgetDialog=new CustomDialogController({
      builder:DesktopConfirmDialog({prefix:'desktop-forget',title:$r('app.string.desktop_forget'),summary:address,
        action:$r('app.string.action_delete'),confirm:():void=>{
        const client=this.client();
        if(client&&client.snapshot().address===address)void client.pair('');
      }}),
      customStyle:true,closeAnimation:{duration:0}
    });
    this.forgetDialog.open();
  }
  private open(id:string):void{if(id)this.controller?.openLinePage('DesktopChat',id);}
  private isVisible():boolean{return this.unsubscribe!==undefined;}
  private async createConversation(workspaceId:string=''):Promise<void>{
    if(!this.unsubscribe||this.preparingSession||this.desk.pending||this.showPresets)return;
    this.preparingSession=true;
    const presets=await this.client()?.agentPresets();
    this.preparingSession=false;
    if(!presets||!this.unsubscribe||!this.desk.online)return;
    this.targetWorkspace=workspaceId;
    const action=presetAction(presets);
    if(action==='repair'){this.notifyUser($r('app.string.desktop_failure_preset'));return;}
    if(action==='ask'){
      this.presetList=presets.filter(p=>p.broken===null).sort((a,b)=>Number(b.isDefault)-Number(a.isDefault));
      this.showPresets=true;return;
    }
    await this.createWith('');
  }
  private async createWith(preset:string):Promise<void>{
    if(this.preparingSession||!this.desk.online||!this.unsubscribe)return;
    this.preparingSession=true;
    const id=await this.client()?.create(this.targetWorkspace,preset);
    this.preparingSession=false;
    this.showPresets=false;
    if(id&&this.isVisible()&&this.controller?.snapshot().linePages.slice(-1)[0]?.name==='DesktopSessions'){
      if(this.client()?.workspaceMoved(id))this.notifyUser($r('app.string.desktop_connection_workspace_moved'));
      this.open(id);
    }
    else if(!id&&this.isVisible()&&!this.desk.error)this.notifyUser($r('app.string.desktop_failure_preset'));
  }
  @Builder private referencePanel(){
    DesktopFileReferenceDialog({client:this.client(),sessionId:this.argument,select:(file:DeskFileCandidate)=>{
      if(this.client()?.snapshot().sessionId!==this.argument)return;
      this.draft=appendMention(this.draft,file);
      this.showReferences=false;
    }})
  }
  @Builder private presetsPanel(){
    DesktopPresetDialog({options:this.presetList,pending:this.preparingSession,close:()=>{this.showPresets=false;},
      choose:(id:string)=>{void this.createWith(id);}})
  }
  private pickingForCurrentChat(generation:number):boolean{
    return generation===this.attachmentGeneration&&this.isVisible()&&this.client()?.snapshot().sessionId===this.argument;
  }
  private uploadFailed(error:Error):void{
    switch(uploadIssue(error)){
      case 'large':this.notifyUser($r('app.string.desktop_files_too_large'));break;
      case 'denied':this.notifyUser($r('app.string.pang_desktop_upload_denied'));break;
      case 'empty':this.notifyUser($r('app.string.pang_desktop_upload_empty'));break;
      case 'changed':this.notifyUser($r('app.string.pang_desktop_upload_changed'));break;
      default:this.notifyUser($r('app.string.pang_desktop_upload_failed'));
    }
  }
  private async attachFiles():Promise<void>{
    if(this.attaching)return;
    if(!this.desk.features.includes('files')){this.fileUnavailable=true;return;}
    this.showAttachments=false;
    const context=this.getUIContext().getHostContext() as common.UIAbilityContext;
    if(!context){this.notifyUser($r('app.string.desktop_action_unsupported'));return;}
    this.attaching=true;
    const generation=this.attachmentGeneration;
    try{
      const chosen=await chooseDesktopUploads(context,this.uploads);
      if(!this.pickingForCurrentChat(generation)||!chosen.length)return;
      this.uploads=this.uploads.concat(chosen);
    }catch(error){
      if(this.pickingForCurrentChat(generation))this.uploadFailed(error as Error);
    }finally{this.attaching=false;}
  }
  @Builder private attachmentOptions(){
    Column({space:S.Sm}){
      Button($r('app.string.desktop_image')).id('desktop-pick-images')
        .width('100%').constraintSize({minHeight:S.MinTouchTarget}).backgroundColor($r('app.color.pang_control_fill'))
        .fontColor($r('app.color.pang_text_primary')).onClick(()=>{this.showAttachments=false;void this.attach();})
      Button($r('app.string.attachment_file')).id('desktop-pick-files')
        .width('100%').constraintSize({minHeight:S.MinTouchTarget}).backgroundColor($r('app.color.pang_control_fill'))
        .fontColor($r('app.color.pang_text_primary')).enabled(this.uploads.length<desktopFileCount)
        .onClick(()=>{void this.attachFiles();})
      if(this.fileUnavailable){
        Text($r('app.string.desktop_attachments_unsupported')).id('desktop-file-unavailable')
          .fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
      }
    }.width('100%').padding(S.Lg)
  }
  private async send():Promise<void>{
    const text=this.draft;
    if(this.uploads.length&&!this.desk.features.includes('files')){
      this.notifyUser($r('app.string.desktop_attachments_unsupported'));return;
    }
    if(await this.client()?.send(text,this.photos,this.uploads)){
      if(this.draft===text)this.draft='';
      this.photos=[];this.uploads=[];
    }
  }
  private async attach():Promise<void>{
    const shelf=this.controller?.ports.attachments;
    if(this.attaching)return;
    if(!shelf){this.notifyUser($r('app.string.desktop_action_unsupported'));return;}
    const generation=this.attachmentGeneration;
    this.attaching=true;
    const owner='desktop-selection';
    let keys:string[]=[];
    try{
      keys=await shelf.select(owner,'image');
      const selected:string[]=[];
      for(const key of keys){
        if(!this.pickingForCurrentChat(generation))return;
        const image=(await shelf.read(owner,key,0,0,16*1024*1024)).image;
        if(!image)throw Error('image');
        selected.push(image);
      }
      if(this.pickingForCurrentChat(generation)&&selected.length)this.photos=this.photos.concat(selected);
    }catch(error){if(this.pickingForCurrentChat(generation))this.uploadFailed(error as Error);}
    finally{
      let cleanupFailed=false;
      for(const key of keys)await shelf.remove(owner,key).catch(()=>{cleanupFailed=true;});
      if(cleanupFailed&&this.pickingForCurrentChat(generation))this.notifyUser($r('app.string.pang_desktop_upload_cleanup'));
      this.attaching=false;
    }
  }
  private async expand(item:DeskMessage):Promise<void>{
    const id=++this.request;
    this.detail=this.detail===item.seq?-1:item.seq;
    this.output=null;this.diff=null;this.changes=null;this.waitDetail=false;this.failedDetail=false;
    const client=this.client();
    if(this.detail<0||item.kind!=='changes'||!client)return;
    this.waitDetail=true;
    const summary=await client.changes(item.seq);
    if(id!==this.request)return;
    this.changes=summary;this.waitDetail=false;
  }
  private async fetchDetail(at:number,index:number):Promise<void>{
    const client=this.client();
    if(!client)return;
    const id=++this.request;
    this.waitDetail=true;this.failedDetail=false;this.diff=null;
    if(index<0){
      const result=await client.fullResult(at);
      if(id!==this.request)return;
      this.output=result;this.failedDetail=!result;
    }else{
      const diff=await client.diff(at,index);
      if(id!==this.request)return;
      this.diff=diff;this.failedDetail=!diff;
    }
    this.waitDetail=false;
  }
  private statusLabel():ResourceStr{
    if(this.desk.settingsReadFailures)return $r('app.string.pang_desktop_read_failed',this.desk.settingsReadFailures);
    if(this.desk.error==='pair')return $r('app.string.desktop_pairing_invalid');
    if(this.desk.error==='certificate')return $r('app.string.desktop_err_cert_mismatch_short');
    if(this.desk.error==='auth')return $r('app.string.failure_computer_refused');
    if(this.desk.error==='storage')return $r('app.string.failure_computer_save');
    if(this.desk.reconnectReason)return $r('app.string.failure_computer_lost');
    if(this.desk.error==='timeout')return $r('app.string.desktop_err_timeout');
    if(this.desk.error==='protocol')return $r('app.string.desktop_error_old_plugin');
    if(this.desk.error==='large')return $r('app.string.desktop_files_too_large');
    if(this.unavailable||this.desk.error==='network')return $r('app.string.desktop_err_disconnected');
    if(this.desk.error==='request')return desktopErrorLabel(this.desk.requestError);
    if(this.desk.error)return $r('app.string.desktop_err_request_failed');
    if(this.desk.online)return $r('app.string.desktop_state_connected',this.desk.address,this.desk.latency);
    if(this.desk.connecting||this.desk.loading)return $r('app.string.desktop_state_connecting');
    return this.desk.address?$r('app.string.desktop_state_idle'):$r('app.string.desktop_not_configured');
  }
  @Builder private actions(){
    Row(){
      if(this.desk.address&&this.desk.prefs.enabled){
        Button({type:ButtonType.Circle}){
          Image($r('app.media.pang_symbol_add')).width(24).height(24).fillColor($r('app.color.pang_text_secondary'))
        }.width(this.groupTouch()).height(this.groupTouch()).padding(0).backgroundColor(Color.Transparent)
          .enabled(this.desk.online&&!this.desk.pending&&!this.preparingSession).id('desktop-create')
          .accessibilityText($r('app.string.desktop_new_session'))
          .onClick(()=>{void this.createConversation(recentDesktopWorkspace(this.desk.rows,this.desk.workspaces));})
      }
      Button(){Image($r('app.media.pang_symbol_settings')).width(24).height(24).fillColor($r('app.color.pang_text_secondary'))}
        .width(this.groupTouch()).height(this.groupTouch()).padding(0).borderRadius(this.groupTouch()/2).backgroundColor(Color.Transparent)
        .accessibilityText($r('app.string.desktop_settings_title')).id('desktop-settings')
        .enabled(!this.desk.settingsReadFailures&&!this.desk.loading).onClick(()=>this.configure())
    }.backgroundColor($r('app.color.pang_surface')).borderRadius(this.groupTouch()/2).margin({right:4})
      .translate({y:this.connectedHeading()?-2:0})
  }
  private rejectedModel():boolean{
    return this.name==='DesktopChat'&&!!this.modelSession()&&this.desk.error==='request'&&
      !!this.desk.failure?.chooseModel&&!this.desk.running;
  }
  @Builder private status(){
    if(this.desk.error==='request'&&this.desk.failure&&(this.desk.failure.hint||this.desk.failure.detail)){
      DesktopFailureDetails({failure:this.desk.failure,code:this.desk.requestError,
        canChoose:this.name==='DesktopChat'&&!!this.modelSession(),choose:()=>{this.showControls=true;},
        dismiss:()=>{this.client()?.dismissRejectedModel(this.modelSession());}})
    }else{
      Row({space:S.Sm}){
        if(this.desk.refreshing){
          LoadingProgress().width(8).height(8).color($r('app.color.pang_accent'))
        }else{
          Row().width(8).height(8).borderRadius(4).backgroundColor(this.desk.online?$r('app.color.pang_success'):
            this.desk.connecting?$r('app.color.pang_attention'):this.desk.error?$r('app.color.pang_danger'):$r('app.color.pang_text_tertiary'))
        }
        Text(){
          Span(this.statusLabel())
          if(this.desk.online&&this.desk.server?.version&&!this.desk.error){
            Span($r('app.string.desktop_connection_version_line','',this.desk.server.version))
          }
        }.layoutWeight(1).fontSize(T.Caption).lineHeight(T.CaptionLineHeight+'fp').fontColor($r('app.color.pang_text_secondary')).id('desktop-status')
          .maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
        if(this.desk.settingsReadFailures){
          Button($r('app.string.action_retry')).id('desktop-settings-retry').backgroundColor(Color.Transparent)
            .fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
            .enabled(!this.desk.loading).onClick(()=>this.client()?.restoreSavedLink())
        }else if(!this.desk.online&&this.desk.address&&this.desk.prefs.enabled){
          Button($r('app.string.desktop_retry')).id('desktop-retry').backgroundColor(Color.Transparent)
            .fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
            .enabled(!this.desk.loading).onClick(()=>{this.client()?.reconnect();})
        }
      }.width('100%').padding({left:12,right:12,top:this.connectedHeading()?10:8,bottom:this.connectedHeading()?10:8}).borderRadius(R.Md)
        .onClick(()=>{if(this.desk.online&&this.name==='DesktopSessions')void this.client()?.refreshList();})
    }
  }
  @Builder private settingsBody(){
    if(this.desk.settingsReadFailures){this.status()}
    else{this.settings()}
  }
  @Builder private pairing(){
    DesktopPairingCard({loading:this.desk.loading,authority:this.desk.address,
      loadFingerprint:async(authority:string):Promise<string>=>await this.client()?.pairingPin(authority)||'',
      useSaved:async(authority:string,pin:string):Promise<boolean>=>await this.client()?.reconnectSaved(authority,pin)||false,
      submit:(code:string)=>this.pair(code)})
  }
  @Builder private settings(){
    Column({space:S.Sm}){
      if(!this.desk.address){this.pairing()}
      if(this.desk.address||this.desk.loading||this.desk.error||this.unavailable){this.status()}
      if(this.desk.address){
        DesktopNotificationPreferences({client:this.client(),
          openIndicators:this.controller?.ports.appearance?():void=>{this.controller?.openAppearance();}:undefined})
        // A saved computer can be offline, with no server details yet.
        // Its manual setup and removal must remain accessible in that state.
        Button({type:ButtonType.Normal}){
          Row({space:S.Md}){
            Column({space:S.Xxs}){
              Text($r('app.string.desktop_advanced')).fontSize(T.RowTitle).width('100%').fontColor($r('app.color.pang_text_primary'))
              Text($r('app.string.desktop_advanced_summary')).fontSize(T.Footnote).width('100%').fontColor($r('app.color.pang_text_secondary'))
            }.layoutWeight(1)
            Image($r('app.media.ic_rounded_chevron_right')).width(20).height(20)
              .fillColor($r('app.color.pang_text_tertiary')).rotate({angle:this.diagnostics?-90:90}).accessibilityLevel('no')
          }.width('100%')
        }.id('desktop-link-advanced').width('100%').padding(S.Lg).constraintSize({minHeight:S.MinTouchTarget})
          .backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).accessibilitySelected(this.diagnostics)
          .onClick(()=>{this.diagnostics=!this.diagnostics;})
        if(this.diagnostics){
          if(this.desk.server){DesktopDiagnostics({desk:this.desk})}
          this.pairing()
          Text(this.desk.address).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
          Button($r('app.string.desktop_forget')).id('desktop-forget').width('100%').constraintSize({minHeight:S.MinTouchTarget}).enabled(!this.desk.loading).backgroundColor($r('app.color.pang_surface'))
            .fontColor($r('app.color.miuix_error')).onClick(()=>this.forget())
        }
      }
    }.width('100%').alignItems(HorizontalAlign.Start).padding({left:S.Lg,right:S.Lg,bottom:S.Lg})
  }
  @Builder private tipCard(){
    if(this.tip){Row(){Text($r('app.string.hig_desktop_tip')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).layoutWeight(1).padding({top:S.Md,bottom:S.Md})
      Button(){Image($r('app.media.pang_symbol_close')).width(20).height(20).fillColor($r('app.color.pang_text_secondary'))}.width(48).height(48).backgroundColor(Color.Transparent).accessibilityText($r('app.string.action_close')).id('desktop-tip-close').onClick(()=>{this.tip=false;})
    }.width('100%').padding({left:14,right:4}).backgroundColor($r('app.color.pang_surface_sunken')).borderRadius(R.Md).margin({top:6,bottom:6})}
  }
  private emptySessions():boolean{
    // Archived sessions are an independent section. They do not hide the
    // Android empty-list action. Empty workspaces have their own add button.
    return !!this.desk.rowsLoaded&&!this.desk.listFailed&&!this.projected.searching&&
      !this.projected.groups.some((group:DesktopReferenceGroup)=>group.kind!=='archived');
  }
  private sessionActions(row:DesktopReferenceRow):void{
    if(!this.desk.online||!this.desk.features.some((f:string)=>f==='reading'||f==='archive'||f==='titles'||f==='pin'&&!row.archived))return;
    EtaHaptics.perform(EtaHaptic.LongPress);
    this.renaming=false;
    this.menuSession=row.id;
    this.showSessionMenu=true;
  }
  private sessionTitle():ResourceStr{
    if(this.renaming)return $r('app.string.desktop_rename');
    return this.desk.rows.find((row:DesktopReferenceRow)=>row.id===this.menuSession)?.title||$r('app.string.desktop_untitled');
  }
  @Builder private sessionSheet(){
    DesktopSessionMenu({client:this.client(),desk:this.desk,sessionId:this.menuSession,
      rename:()=>{this.renaming=true;},close:()=>{this.showSessionMenu=false;if(this.query.trim())this.search(this.query);}})
  }
  private sessionTime(timestamp:number):string{
    if(timestamp<=0)return '';
    try{
      const context=this.controller?.ports.paneDate?.();
      return context?conversationTimeLabel(timestamp,context):'';
    }catch(_){return '';}
  }
  private workspaceTitle(row:DesktopReferenceRow):string{
    return this.desk.workspaces.find((item:DesktopReferenceWorkspace)=>item.id===row.workspaceId)?.title||'';
  }
  @Builder private attentionDot(){
    Stack(){
      Circle().width(12).height(12).fill($r('app.color.pang_attention'))
      Text('!').fontSize('10vp').fontWeight(FontWeight.Bold).fontColor($r('app.color.pang_on_accent'))
    }.width(12).height(12).accessibilityLevel('no')
  }
  @Builder private resultRow(row:DesktopReferenceRow,scope:string){
    Column({space:2}){
      Row({space:8}){
        if(referenceRowStatus(row)==='attention'){this.attentionDot()}
        else if(referenceRowStatus(row)==='running'){
          Row().width(12).height(12).borderRadius(6).border({width:2,color:$r('app.color.pang_text_secondary')})
        }
        Text(row.title.length?row.title:$r('app.string.desktop_untitled')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).layoutWeight(1).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        if(row.pinned){
          Text($r('app.string.desktop_pinned')).fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary')).maxLines(1)
        }
        if((scope==='recent'||scope==='search')&&this.workspaceTitle(row)){
          Text(this.workspaceTitle(row)).fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary')).maxLines(1)
            .constraintSize({maxWidth:96}).textOverflow({overflow:TextOverflow.Ellipsis})
        }
        if(referenceRowShowsUnread(row)){Row().width(7).height(7).borderRadius(3.5).backgroundColor($r('app.color.pang_accent'))}
        if(row.updatedAt>0){
          Text(this.sessionTime(row.updatedAt)).fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary')).maxLines(1)
        }
      }.width('100%')
      if(row.snippet){
        Text(row.snippet).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).maxLines(1)
          .textOverflow({overflow:TextOverflow.Ellipsis}).padding({left:referenceRowStatus(row)==='none'?0:20})
      }
    }.width('100%').constraintSize({minHeight:48}).alignItems(HorizontalAlign.Start)
      .padding({left:12,right:12,top:8,bottom:8}).id('desktop-row-'+scope+'-'+row.id).onClick(()=>this.open(row.id))
      .accessibilityDescription($r('app.string.desktop_session_actions'))
      .gesture(LongPressGesture().onAction(()=>this.sessionActions(row)))
  }
  @Builder private groupTitle(group:DesktopReferenceGroup){
    Row(){
      Row({space:8}){
        Text(){
          if(group.kind==='recent'){Span($r('app.string.desktop_recent'))}
          else if(group.kind==='other'){Span($r('app.string.desktop_other_sessions'))}
          else if(group.kind==='archived'){Span($r('app.string.desktop_archived_title'))}
          else{Span(group.title)}
          if(group.kind!=='recent'){Span(' · '+group.rows.length.toString())}
        }.layoutWeight(1).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
          .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        Stack(){
          if(referenceGroupStatus(group)==='attention'){this.attentionDot()}
          else if(referenceGroupStatus(group)==='running'){
            Row().width(12).height(12).borderRadius(6).border({width:2,color:$r('app.color.pang_text_secondary')})
          }
        }.width(16).height(16)
        Image($r('app.media.ic_rounded_chevron_right')).width(20).height(20)
          .fillColor($r('app.color.pang_text_secondary')).rotate({angle:group.expanded?90:0})
      }.layoutWeight(1).constraintSize({minHeight:this.groupTouch()}).padding({left:8,right:8,top:8,bottom:8})
        .accessibilityText(group.expanded?$r('app.string.desktop_group_expanded'):$r('app.string.desktop_group_collapsed'))
        .id('desktop-group-'+group.key).onClick(()=>{void this.toggle(group.key);})
      if(group.kind==='workspace'&&this.desk.online){
        Button({type:ButtonType.Circle}){
          Image($r('app.media.pang_symbol_add')).width(20).height(20).fillColor($r('app.color.pang_text_secondary'))
        }.width(this.groupTouch()).height(this.groupTouch()).padding(0).backgroundColor(Color.Transparent)
          .id('desktop-create-'+group.key).accessibilityText($r('app.string.desktop_new_session_in',group.title))
          .enabled(!this.desk.pending&&!this.preparingSession)
          .onClick(()=>{void this.createConversation(group.key.slice(10));})
      }else{Blank().width(this.groupTouch())}
    // Group rows are inset by 12vp. The surrounding search panel uses 16vp.
    }.width('calc(100% + 8vp)').margin({left:-4,right:-4}).constraintSize({minHeight:this.groupTouch()})
  }
  @Builder private grouped(){
    if(this.projected.searching){
      if(this.searchState.failed){
        if(this.desk.searchFailure){DesktopFailureDetails({failure:this.desk.searchFailure})}
        Row({space:S.Sm}){
          Text($r('app.string.desktop_err_request_failed')).fontSize(T.Footnote).fontColor($r('app.color.miuix_error')).layoutWeight(1)
          Button($r('app.string.action_retry')).id('desktop-search-retry').constraintSize({minHeight:S.MinTouchTarget})
            .backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).onClick(()=>this.search(this.query))
        }.width('100%').padding(S.Md)
      }
      if(!this.projected.results.length&&this.searchState.pending){
        Text($r('app.string.desktop_loading')).id('desktop-search-pending').fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).padding(S.Md)
      }else if(this.projected.results.length===0&&!this.searchState.failed){
        DesktopEmptyState({search:true,title:$r('app.string.desktop_search_empty'),label:$r('app.string.eta_clear_search'),
          controlId:'desktop-empty-clear',onAction:()=>{this.search('');}})
      }
      else{ForEach(this.projected.results,(row:DesktopReferenceRow)=>{this.resultRow(row,'search')},(row:DesktopReferenceRow)=>renderKey(row.id,row))}
    }else{
      ForEach(this.projected.groups,(group:DesktopReferenceGroup)=>{
        if(this.projected.showRecent&&group.kind==='workspace'&&group.key===this.projected.groups[1].key){Text($r('app.string.desktop_workspaces')).width('100%').fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary')).padding({top:16,left:12,bottom:4})}
        this.groupTitle(group)
        if(group.expanded&&group.rows.length===0){
          Text($r('app.string.desktop_group_empty')).fontSize(T.Caption).lineHeight(T.CaptionLineHeight+'fp')
            .padding({left:44-S.Lg,top:4,bottom:8}).fontColor($r('app.color.pang_text_tertiary'))
        }
        if(group.expanded){ForEach(group.rows,(row:DesktopReferenceRow)=>{this.resultRow(row,group.key)},(row:DesktopReferenceRow)=>renderKey(group.key+'/'+row.id,row))}
      },(group:DesktopReferenceGroup)=>renderKey(group.key,group))
    }
  }
  private scheduleSummary():ResourceStr{
    if(!this.desk.scheduleReady)return $r('app.string.desktop_schedule_entry_summary');
    if(!this.desk.schedules.length)return $r('app.string.desktop_schedule_entry_empty');
    const entry=scheduleEntry(this.desk.schedules);
    const next=scheduleDateText(this.getUIContext(),entry.next);
    if(next)return $r('app.string.desktop_schedule_entry_next',entry.active,next);
    return $r('app.string.desktop_schedule_entry_count',entry.active);
  }
  @Builder private sessions(){
    Column(){
      this.tipCard()
      if(!this.desk.address||this.desk.prefs.enabled||this.desk.loading||this.desk.settingsReadFailures){this.status()}
      if(this.desk.online&&this.desk.listFailed){
        Button($r('app.string.desktop_refresh')).id('desktop-list-retry').constraintSize({minHeight:S.MinTouchTarget})
          .width('100%').fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_surface'))
          .enabled(!this.desk.refreshing).onClick(()=>{void this.client()?.refreshList();})
      }
      if(this.desk.settingsReadFailures||this.desk.loading){
        if(this.desk.loading){LoadingProgress().width(S.Xxl).height(S.Xxl).alignSelf(ItemAlign.Center)}
      }else if(!this.desk.address){
        DesktopEmptyState({title:$r('app.string.desktop_not_configured'),summary:$r('app.string.desktop_settings_entry_summary'),
          label:$r('app.string.desktop_configure'),controlId:'desktop-setup',onAction:()=>{this.configure();}})
      }else if(!this.desk.prefs.enabled){
        DesktopEmptyState({title:$r('app.string.desktop_link_disabled'),summary:$r('app.string.desktop_link_disabled_summary'),
          label:$r('app.string.desktop_link_enable'),controlId:'desktop-link-enable',onAction:()=>{void this.enableSync();}})
      }else{
        if(!this.desk.online&&this.desk.rows.length){Text($r('app.string.desktop_offline_hint')).fontSize(T.Footnote).padding(S.Md)}
        Row({space:8}){
          Row({space:8}){
            Image($r('app.media.pang_symbol_search')).width(20).height(20).fillColor($r('app.color.pang_text_tertiary'))
              .accessibilityLevel('no')
            TextInput({text:this.query,placeholder:$r('app.string.desktop_search_hint')}).fontSize(T.Subhead)
              .layoutWeight(1).constraintSize({minHeight:44}).padding({left:0,right:4})
              .fontColor($r('app.color.pang_text_primary')).placeholderColor($r('app.color.pang_text_tertiary'))
              .backgroundColor(Color.Transparent).id('desktop-search').accessibilityText($r('app.string.desktop_search_hint'))
              .onFocus(()=>{this.searchFocused=true;}).onBlur(()=>{this.searchFocused=false;})
              .onChange((text:string)=>{this.search(text);})
            if(this.query){
              Button({type:ButtonType.Circle}){
                Image($r('app.media.pang_symbol_close')).width(20).height(20).fillColor($r('app.color.pang_text_tertiary'))
              }.width(44).height(44).padding(0).backgroundColor(Color.Transparent).focusOnTouch(false)
                .accessibilityText($r('app.string.eta_clear_search')).id('desktop-query-clear').onClick(()=>this.search(''))
            }
          }.layoutWeight(1).padding({left:14,right:4}).borderRadius(22).backgroundColor($r('app.color.pang_control_fill'))
          if(this.searchFocused){
            Button($r('app.string.action_cancel')).id('desktop-query-cancel').type(ButtonType.Normal)
              .height(44).padding({left:8,right:8}).backgroundColor(Color.Transparent).focusOnTouch(false)
              .fontColor($r('app.color.pang_text_primary')).onClick(()=>{
                this.search('');this.getUIContext().getFocusController().clearFocus();
              })
          }
        }.width('100%').margin({bottom:8})
        if(this.desk.online&&this.desk.features.includes('schedule')&&!this.projected.searching){
          Row({space:12}){
            Image($r('app.media.pang_symbol_schedule')).width(22).height(22).fillColor($r('app.color.pang_text_secondary'))
              .accessibilityLevel('no')
            Column({space:2}){
              Text($r('app.string.desktop_schedule_title')).fontSize(T.RowTitle).fontColor($r('app.color.pang_text_primary'))
              Text(this.scheduleSummary()).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
            }.alignItems(HorizontalAlign.Start).layoutWeight(1)
            Image($r('app.media.ic_rounded_chevron_right')).width(16).height(16).fillColor($r('app.color.pang_text_secondary'))
              .accessibilityLevel('no')
          }.width('100%').padding({left:16,right:16,top:12,bottom:12}).constraintSize({minHeight:66})
            .backgroundColor($r('app.color.pang_surface')).borderRadius(R.Lg).margin({bottom:16})
            .id('desktop-schedules').onClick(()=>this.controller?.openLinePage('DesktopSchedules'))
        }
        if(!this.projected.searching&&this.desk.refreshing&&!this.desk.rowsLoaded){
          DesktopRegistryLoading()
        }else if(this.emptySessions()){
          DesktopEmptyState({title:$r('app.string.desktop_no_sessions'),label:$r('app.string.desktop_new_session'),
            controlId:'desktop-empty-create',available:this.desk.online&&!this.desk.pending&&!this.preparingSession,
            onAction:()=>{void this.createConversation(this.desk.workspaces[0]?.id||'');}})
        }
        this.grouped()
      }
    }.width('100%').padding({left:S.Lg,right:S.Lg}).alignItems(HorizontalAlign.Start)
      .bindSheet($$this.showSessionMenu,this.sessionSheet,{height:SheetSize.FIT_CONTENT,title:{title:this.sessionTitle()}})
  }
  @Builder private detailText(model:DetailText){
    Text(model.value).width('100%').fontSize(T.Mono).copyOption(CopyOptions.InApp).fontColor($r('app.color.pang_text_secondary'))
  }
  @Builder private toolDetails(item:DeskMessage){
    Button(item.tools?.length===1?desktopToolLabel(item.tools[0]):item.tool||(item.kind==='changes'?$r('app.string.desktop_files_title'):$r('app.string.desktop_full_result_title')))
      .fontSize(T.Footnote).constraintSize({minHeight:48}).backgroundColor($r('app.color.pang_surface_sunken'))
      .fontColor(item.failed?$r('app.color.miuix_error'):$r('app.color.pang_text_secondary'))
      .id('desktop-detail-'+item.seq).onClick(()=>{void this.expand(item);})
    if(this.detail===item.seq){
      if(item.exit!==undefined){this.detailText({value:$r('app.string.desktop_exit_code',item.exit)})}
      if(item.signal){this.detailText({value:$r('app.string.desktop_exit_signal',item.signal)})}
      if(this.output){this.detailText({value:this.output.text})}
      else if(item.detail){this.detailText({value:item.detail})}
      if(item.descriptions?.length){
        ForEach(item.descriptions,(detail:ToolDetail)=>{DesktopToolDetail({detail})},(detail:ToolDetail)=>JSON.stringify(detail))
      }else if(item.metadata){this.detailText({value:item.metadata})}
      if(item.omitted>0&&!this.output){this.detailText({value:$r('app.string.desktop_omitted',item.omitted)})}
      if(this.output?.truncated){this.detailText({value:'…'})}
      if(item.truncated&&!this.output&&item.kind==='tool_result'&&this.desk.features.includes('tool-result')){
        Button($r('app.string.desktop_full_result')).backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:48}).enabled(!this.waitDetail&&this.desk.online)
          .onClick(()=>{void this.fetchDetail(item.seq,-1);})
      }
      if(this.waitDetail){this.detailText({value:item.kind==='changes'?$r('app.string.desktop_changes_loading'):$r('app.string.desktop_loading')})}
      if(this.failedDetail){
        this.detailText({value:item.kind==='changes'?$r('app.string.desktop_changes_failed'):$r('app.string.desktop_full_result_failed')})
      }
      if(item.kind==='changes'){
        if(this.changes){
          ForEach(this.changes.files,(file:DesktopChange)=>{
            Text(file.name+'   +'+file.added+'  −'+file.deleted).width('100%').fontSize(T.Footnote)
              .fontColor($r('app.color.pang_accent')).padding(S.Md).enabled(this.desk.online)
              .onClick(()=>{void this.fetchDetail(item.seq,file.index);})
          },(file:DesktopChange)=>renderKey(file.index,file))
          if(this.changes.total>this.changes.files.length){
            this.detailText({value:$r('app.string.desktop_changes_more',this.changes.total-this.changes.files.length)})
          }
        }else if(!this.waitDetail){this.detailText({value:$r('app.string.desktop_changes_fallback')})}
        if(this.diff){
          if(this.diff.kind==='binary'){this.detailText({value:$r('app.string.desktop_changes_binary')})}
          else if(this.diff.kind==='oversized'){this.detailText({value:$r('app.string.desktop_changes_oversized')})}
          else{
            if(this.diff.coarse){this.detailText({value:$r('app.string.desktop_changes_coarse')})}
            if(this.diff.lines?.length){DesktopDiffLines({lines:this.diff.lines})}
            else{this.detailText({value:this.diff.content})}
            if(this.diff.truncated){this.detailText({value:$r('app.string.desktop_diff_truncated')})}
          }
        }
      }
    }
  }
  private inspectRewind(item:DeskMessage):void{
    if(item.kind!=='user'&&item.kind!=='assistant')return;
    if(this.desk.child){this.notifyUser($r('app.string.desktop_action_unsupported'));return;}
    if(!this.desk.features.includes('fork')){this.notifyUser($r('app.string.desktop_plugin_update_needed'));return;}
    const point=rewindPoint(this.desk.items,item.seq);
    if(!point){this.notifyUser($r('app.string.desktop_reask_unavailable'));return;}
    this.editSeq=item.seq;this.editText=point.text;this.isEdit=item.kind==='user';this.showRewind=true;
  }
  private async submitRewind():Promise<void>{
    if(this.busySession||!this.showRewind)return;
    this.busySession=true;
    try{
      const result=await this.client()?.branchPrompt(this.editSeq,this.isEdit?this.editText:undefined);
      if(!this.isVisible())return;
      if(!result){this.notifyUser(desktopErrorLabel(this.desk.requestError));return;}
      this.showRewind=false;
      if(result.moved)this.notifyUser($r('app.string.desktop_connection_workspace_moved_unsent'));
      else if(result.hadFiles)this.notifyUser($r('app.string.desktop_branch_files_not_resent'));
      else if(!result.sent)this.notifyUser($r('app.string.desktop_err_request_failed'));
      this.open(result.id);
    }finally{this.busySession=false;}
  }
  @Builder private rewindPanel(){
    Scroll(){
      Column({space:S.Md}){
        if(this.isEdit){
          TextArea({text:this.editText}).width('100%').fontSize(T.Body).maxLines(8)
            .fontColor($r('app.color.pang_text_primary')).backgroundColor($r('app.color.pang_control_fill'))
            .constraintSize({minHeight:96}).id('desktop-edit-text').onChange((v:string)=>{this.editText=v;})
        }else{
          Text(this.editText).width('100%').fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
            .copyOption(CopyOptions.InApp).id('desktop-reask-source')
        }
        Row({space:S.Sm}){
          Button($r('app.string.action_cancel')).id('desktop-rewind-cancel').layoutWeight(1)
            .backgroundColor($r('app.color.pang_control_fill')).fontColor($r('app.color.pang_text_primary'))
            .constraintSize({minHeight:S.MinTouchTarget}).onClick(()=>{this.showRewind=false;})
          Button(this.isEdit?$r('app.string.chat_send'):$r('app.string.action_regenerate')).id('desktop-rewind-send')
            .layoutWeight(1).constraintSize({minHeight:S.MinTouchTarget})
            .backgroundColor($r('app.color.pang_primary_button')).fontColor($r('app.color.pang_on_primary_button'))
            .enabled(this.desk.online&&!this.desk.pending&&(!this.isEdit||!!this.editText.trim()))
            .onClick(()=>{void this.submitRewind();})
        }.width('100%').enabled(!this.busySession)
      }.width('100%').padding(S.Lg)
    }.width('100%')
  }
  private async openMember(id:string):Promise<void>{
    if(!this.desk.online||!this.desk.workflowLinks.includes(id))return;
    const children=await this.client()?.childrenOfSession();
    if(!this.isVisible()||this.client()?.snapshot().sessionId!==this.argument)return;
    if(children?.some(c=>c.id===id&&c.mode!=='external'))this.open(id);
    else this.notifyUser($r('app.string.desktop_error_not_found'));
  }
  private suggestion(card:DeskCard):DeskCard{return this.desk.cards.find(c=>c.id===card.id)||card;}
  private itemKey(item:DeskMessage):string{
    const base=renderKey(item.seq,item);
    if(!item.card)return base;
    return base+renderKey(this.canAct(item.card)?1:0,this.suggestion(item.card));
  }
  private canAct(card:DeskCard):boolean{
    return this.desk.online&&this.desk.loaded&&!this.desk.child&&this.desk.features.includes('action-cards')&&
      this.desk.cards.some(c=>c.id===card.id);
  }
  @Builder private message(item:DeskMessage){
    Column({space:S.Sm}){
      if(item.workflow){
        DesktopWorkflowCard({run:item.workflow,links:this.desk.online?this.desk.workflowLinks:[],changes:this.workflowChanges,
          onFold:(changes:string[])=>{this.workflowChanges=changes;},
          openMember:(id:string)=>{void this.openMember(id);}})
      }
      if(item.trigger){
        Text(){
          Span(desktopTrigger(item.trigger))
          if(item.heading){Span(' · '+item.heading)}
        }.width('100%').fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary')).id('desktop-trigger-'+item.seq)
      }
      if(item.command){
        Text(item.command==='command'?$r('app.string.desktop_command_running',item.text):
          item.status==='error'?$r('app.string.desktop_command_error',item.heading||'/'):$r('app.string.desktop_command_done',item.heading||'/'))
          .fontSize(T.Footnote).fontColor(item.status==='error'?$r('app.color.miuix_error'):$r('app.color.pang_text_secondary'))
          .width('100%').id('desktop-command-'+item.seq)
      }
      if(item.turn){
        DesktopTurn({turn:item.turn,sequence:item.seq,canFork:!this.desk.child&&this.desk.features.includes('fork')&&this.desk.online&&!this.busySession,
          fork:(at:number)=>{void this.fork(at);}})
      }
      if(item.failure){
        DesktopFailureDetails({failure:item.failure,turn:true,canChoose:!!this.modelSession(),
          retryable:!this.rejectedModel()&&!this.desk.running&&!this.desk.child&&!this.desk.queue.length&&!!failedPrompt(this.desk.items,item.seq),
          busy:!this.desk.online||!this.desk.loaded||this.desk.pending,retry:()=>{void this.retryTurn(item.seq);},
          choose:()=>{this.showControls=true;}})
      }else if(item.text&&item.command!=='command'&&item.text!==item.heading){
        Text(item.text).fontSize(T.Body).lineHeight(T.BodyLineHeight).fontColor($r('app.color.pang_text_primary'))
          .copyOption(CopyOptions.InApp).padding(S.Md).borderRadius(R.Md)
          .id('desktop-message-'+item.seq).priorityGesture(LongPressGesture().onAction(()=>this.inspectRewind(item)))
          .backgroundColor(item.kind==='user'?$r('app.color.pang_surface_sunken'):$r('app.color.pang_canvas'))
      }
      if(item.card){
        DesktopActionCard({card:this.suggestion(item.card),client:this.client(),enabledCard:this.canAct(item.card)})
      }
      if(item.tools&&item.tools.length>1){
        ForEach(item.tools,(tool:DisplayTool)=>{
          Text(desktopToolLabel(tool)).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
            .constraintSize({minHeight:S.MinTouchTarget}).onClick(()=>{void this.expand(item);})
        },(tool:DisplayTool,index:number)=>renderKey(index,tool))
      }
      if(item.detail||item.kind==='changes'||item.kind==='tool_result'){this.toolDetails(item)}
      if(item.images.length>0){
        Text($r('app.string.desktop_attachment')).fontSize(T.Caption).fontColor($r('app.color.pang_text_tertiary'))
      }
      ForEach(item.images,(ref:string)=>{
        Button($r('app.string.desktop_image')).backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:48}).enabled(this.desk.online).onClick(()=>{void this.client()?.image(ref);})
      },(ref:string)=>renderKey(item.seq,ref))
    }.width('100%').alignItems(item.kind==='user'?HorizontalAlign.End:HorizontalAlign.Start)
  }
  private async retryTurn(at:number):Promise<void>{
    const id=this.desk.sessionId;
    if(await this.client()?.retryTurn(at)==='resent'&&id===this.desk.sessionId){
      this.notifyUser($r('app.string.desktop_retry_resent'));
    }
  }
  @Builder private approval(card:DeskApproval){
    DesktopApprovalCard({card,blocked:!this.desk.online||this.desk.pending,answer:(allow:boolean)=>{
      void this.client()?.answer(card.id,allow);
    }})
  }
  private notifyUser(message:Resource):void{
    if(!this.unsubscribe)return;
    try{this.getUIContext().getPromptAction().showToast({message});}
    catch(_){this.controller?.log('ui','desktop.session.toast');}
  }
  private async enableSync():Promise<void>{
    if(await this.client()?.linkOption('enabled',true)!=='saved')this.notifyUser($r('app.string.pang_desktop_link_failure'));
  }
  private async reminder(on:boolean):Promise<void>{
    if(this.busySession)return;
    this.busySession=true;
    try{
      const result=await this.client()?.sessionReminder(this.argument,on);
      if(result==='permission')this.notifyUser($r('app.string.pang_desktop_allow_notifications'));
      else if(result==='service')this.notifyUser($r('app.string.pang_desktop_notification_failure'));
      else if(result==='storage')this.notifyUser($r('app.string.pang_desktop_link_failure'));
      else if(result!=='saved')this.notifyUser($r('app.string.desktop_err_request_failed'));
    }finally{this.busySession=false;}
  }
  private async fork(at?:number):Promise<void>{
    if(this.busySession)return;
    this.showControls=false;this.busySession=true;
    try{
      const id=await this.client()?.fork(at);
      if(!this.unsubscribe)return;
      if(!id){this.controller?.log('ui','desktop.fork');this.notifyUser($r('app.string.desktop_err_request_failed'));return;}
      this.notifyUser(this.client()?.workspaceMoved(id)?$r('app.string.desktop_connection_workspace_moved'):$r('app.string.desktop_branched'));this.open(id);
    }finally{this.busySession=false;}
  }
  private async compact():Promise<void>{
    if(this.busySession)return;
    this.showControls=false;this.busySession=true;
    try{
      if(!await this.client()?.compactSession()){
        this.controller?.log('ui','desktop.compact');this.notifyUser($r('app.string.desktop_command_failed','/compact'));
      }
    }finally{this.busySession=false;}
  }
  private async exportSession():Promise<void>{
    const ports=this.controller?.ports;
    if(this.busySession||!ports?.exportMarkdown||!ports.exportLabels)return;
    this.showControls=false;this.busySession=true;
    let stage='desktop.export.history';
    try{
      const title=this.desk.title||this.getUIContext().getHostContext()?.resourceManager.getStringSync($r('app.string.desktop_untitled').id)||'PANG';
      const rows=await this.client()?.transcript();
      if(!this.unsubscribe||this.desk.sessionId!==this.argument)return;
      if(!rows)throw Error('history');
      stage='desktop.export.format';
      const text=sessionMarkdown(title,rows,ports.exportLabels());
      const file=ports.exportName?.(title)||ConversationMarkdownExporter.defaultFileName(title,'PANG');
      stage='desktop.export.document';
      if(await ports.exportMarkdown(file,text))this.notifyUser($r('app.string.pang_markdown_export_saved'));
    }catch(_){
      this.controller?.log('ui',stage);
      this.notifyUser(stage==='desktop.export.history'?$r('app.string.desktop_err_request_failed'):$r('app.string.pang_markdown_export_failed'));
    }finally{this.busySession=false;}
  }
  @Builder private childrenPanel(){
    DesktopChildren({client:this.client(),dismiss:()=>{this.openingChildren=false;},viewport:this.viewport,sheetHeight:this.measuredSheet()?this.childrenHeight:0,onOpen:(child:ChildSession)=>{
      this.openingChildren=false;this.open(child.id);
    }})
  }
  private modelSession():string{
    return this.desk.child||this.desk.rows.some((row:DesktopReferenceRow)=>row.id===this.desk.sessionId&&row.subagent)?'':this.desk.sessionId;
  }
  private modelState():DeskModelState{return {catalog:this.desk.catalog,model:this.desk.model};}
  private hasControls():boolean{
    if(this.desk.child)return false;
    return !!this.modelSession()||this.desk.features.some((feature:string)=>['permissions','plan','goal','jobs','team','browse','ledger','context-breakdown'].includes(feature));
  }
  @Builder private modeSheet(){
    DesktopControls({panel:this.modePanel,close:()=>{this.modeOpen=false;},online:this.desk.online,viewport:this.viewport,
      sheetHeight:this.measuredSheet()?this.modeHeight:0,
      client:this.client(),sessionId:this.argument,controls:this.desk.controls,features:this.desk.features,
      ready:this.desk.loaded&&this.desk.online&&!this.desk.pending&&!this.busySession,error:!!this.desk.error})
  }
  private overview():boolean{return !!this.modelSession()&&desktopOverview(this.desk.catalog.groups.length,this.desk.features);}
  @Builder private controlsPanel(){
    DesktopControls({close:()=>{this.showControls=false;},online:this.desk.online,viewport:this.viewport,
      sheetHeight:this.measuredSheet()?this.controlsHeight:0,client:this.client(),sessionId:this.modelSession(),modelState:this.modelState(),controls:this.desk.controls,usage:this.desk.usage,features:this.desk.features,
      ready:this.desk.loaded&&this.desk.online&&!this.desk.pending&&!this.busySession,error:!!this.desk.error,
      canRemind:!!this.client()?.supportsNotices,reminder:reminds(this.desk.prefs,this.argument),
      canExport:!!this.controller?.canExportConversation(),canCompact:this.desk.compact,running:this.desk.running,
      chooseReminder:(on:boolean)=>{void this.reminder(on);},onExport:()=>{void this.exportSession();},
      onFork:()=>{void this.fork();},onCompact:()=>{void this.compact();}})
  }
  private queued():DeskQueued[]{return this.desk.queue.filter((row:DeskQueued)=>!row.steering);}
  private steering():DeskQueued[]{return this.desk.queue.filter((row:DeskQueued)=>row.steering);}
  private async recall(item:DeskQueued):Promise<void>{
    if(await this.client()?.queueAction(item.id,false)&&this.unsubscribe){
      this.draft=this.draft.trim()?item.text+'\n'+this.draft:item.text;
    }
  }
  @Builder private queueRow(item:DeskQueued){
    Column({space:S.Sm}){
      Row({space:S.Sm}){
        Text($r('app.string.chat_queue_status')).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
        Text(item.text||$r('app.string.desktop_image')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary'))
          .layoutWeight(1).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
      }.width('100%')
      Flex({wrap:FlexWrap.Wrap,justifyContent:FlexAlign.End}){
        if(item.text){
          Button($r('app.string.action_edit')).constraintSize({minHeight:S.MinTouchTarget}).backgroundColor(Color.Transparent)
            .fontColor($r('app.color.pang_text_primary')).onClick(()=>{void this.recall(item);})
        }
        Button($r('app.string.action_remove')).constraintSize({minHeight:S.MinTouchTarget}).backgroundColor(Color.Transparent)
          .fontColor($r('app.color.miuix_error')).accessibilityText($r('app.string.chat_queue_remove'))
          .onClick(()=>{void this.client()?.queueAction(item.id,false);})
        Button($r('app.string.chat_queue_steer_now')).constraintSize({minHeight:S.MinTouchTarget})
          .backgroundColor($r('app.color.pang_surface')).fontColor($r('app.color.pang_accent'))
          .onClick(()=>{void this.client()?.queueAction(item.id,true);})
      }.width('100%').enabled(this.desk.online&&this.desk.loaded&&!this.desk.queuePending)
    }.width('100%').padding(S.Md).borderRadius(R.Md).backgroundColor($r('app.color.pang_surface_sunken'))
  }
  private workspace():string{
    const id=this.desk.rows.find((row:DesktopReferenceRow)=>row.id===this.desk.sessionId)?.workspaceId;
    return this.desk.workspaces.find((workspace:DesktopReferenceWorkspace)=>workspace.id===id)?.title||'';
  }
  private highAccess():boolean{return needsPermissionConfirmation(this.desk.controls.permission);}
  @Builder private conversationTitle(){
    Column(){
      Text(this.desk.title||$r('app.string.desktop_untitled')).width('100%').fontSize(T.Headline).fontWeight(FontWeight.Medium)
        .textAlign(TextAlign.Center).fontColor($r('app.color.pang_text_primary')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
      Text(){
        Span(modelCaption(this.desk)||this.workspace()||$r('app.string.desktop_title'))
        if(this.desk.controls.plan){Span(' · ');Span($r('app.string.desktop_plan_mode'))}
        if(this.highAccess()){
          Span(' · ')
          Span($r('app.string.desktop_permission_full')).fontColor($r('app.color.miuix_error'))
        }
      }.width('100%').fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
        .textAlign(TextAlign.Center).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).id('desktop-chat-subtitle')
    }.layoutWeight(1).constraintSize({minHeight:S.MinTouchTarget}).justifyContent(FlexAlign.Center)
      .accessibilityGroup(true).id('desktop-chat-title').onClick(()=>{if(this.hasControls())this.showControls=true;})
  }
  @Builder private chat(){
    Column(){
      Row({space:S.Sm}){
        Button({type:ButtonType.Circle}){
          Image($r('app.media.ic_rounded_arrow_back')).width(22).height(22)
            .fillColor($r('app.color.pang_text_primary')).matchTextDirection(true)
        }.width(S.MinTouchTarget).height(S.MinTouchTarget).padding(0).backgroundColor($r('app.color.pang_surface_sunken'))
          .accessibilityText($r('app.string.action_back')).accessibilityRole(AccessibilityRoleType.BACK_BUTTON)
          .onClick(()=>this.controller?.back())
        this.conversationTitle()
        if(this.desk.hasChildren&&!this.desk.child){
          Button($r('app.string.desktop_subagents')).constraintSize({minHeight:S.MinTouchTarget})
            .fontSize(T.Footnote).fontColor($r('app.color.pang_text_primary')).backgroundColor(Color.Transparent)
            .enabled(this.desk.online&&this.desk.loaded).id('desktop-children').onClick(()=>{this.openingChildren=true;})
            .bindSheet($$this.openingChildren,this.childrenPanel,{height:this.sessionSheetSize(),
              onHeightDidChange:(h:number)=>{this.childrenHeight=h;},title:{title:$r('app.string.desktop_subagents')}})
        }
        if(this.hasControls()){
          Button({type:ButtonType.Circle}){Image($r('app.media.pang_symbol_settings')).width(22).height(22).fillColor($r('app.color.pang_text_secondary'))}
            .width(S.MinTouchTarget).height(S.MinTouchTarget).padding(0).backgroundColor($r('app.color.pang_surface_sunken'))
            .accessibilityText($r('app.string.desktop_session_settings')).id('desktop-controls')
            .onClick(()=>{this.showControls=true;})
            .bindSheet($$this.showControls,this.controlsPanel,{height:this.sessionSheetSize(),
              onHeightDidChange:(h:number)=>{this.controlsHeight=h;},
              title:this.overview()?undefined:{title:$r('app.string.desktop_session_settings')},showClose:!this.overview(),
              backgroundColor:this.overview()?Color.Transparent:$r('app.color.pang_canvas')})
        }else{Blank().width(S.MinTouchTarget)}
      }.width('100%').padding(S.Sm)
        .bindSheet($$this.modeOpen,this.modeSheet,{height:this.sessionSheetSize(),
              onHeightDidChange:(h:number)=>{this.modeHeight=h;},showClose:false,
          backgroundColor:Color.Transparent})
      DesktopBackgroundTasks({controller:this.controller,session:this.argument,busy:this.state.busy,
        items:this.client()?.backgroundTasks(this.desk.sessionId,localTasksFor(this.controller,this.state).rows)||[]})
      if(!this.desk.prefs.enabled&&this.desk.address){
        Column({space:S.Xs}){
          Text($r('app.string.desktop_link_disabled')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
          Text($r('app.string.desktop_link_disabled_summary')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
        }.width('100%').padding(S.Md).onClick(()=>this.configure())
      }else if(!this.rejectedModel()&&(this.desk.error||!this.desk.online)){this.status()}
      Scroll(this.scroller){
        Column({space:S.Md}){
          if(this.desk.online&&!this.desk.loaded&&!this.desk.error){Text($r('app.string.desktop_loading')).fontSize(T.Footnote)}
          if(this.desk.more){Button($r('app.string.desktop_load_older')).backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:48}).enabled(this.desk.online).onClick(()=>{void this.client()?.older();})}
          ForEach(this.desk.items.filter((item:DeskMessage)=>!item.hidden),(item:DeskMessage)=>{this.message(item)},(item:DeskMessage)=>this.itemKey(item))
          if(this.desk.thinking){Text(this.desk.thinking).width('100%').fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))}
          if(this.desk.live){Text(this.desk.live).width('100%').fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))}
          ForEach(this.steering(),(item:DeskQueued)=>{
            Column({space:S.Sm}){
              Text(item.text||$r('app.string.desktop_image')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
                .padding(S.Md).borderRadius(R.Md).backgroundColor($r('app.color.pang_surface_sunken'))
              Text($r('app.string.chat_queue_interrupting')).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))
            }.width('100%').alignItems(HorizontalAlign.End)
          },(item:DeskQueued)=>renderKey(item.rpcId||item.id,item.text))
          ForEach(this.desk.questions,(q:DesktopQuestion)=>{
            DesktopAskCard({client:this.client(),target:q,blocked:this.desk.pending||!this.desk.online||!this.desk.loaded})
          },(q:DesktopQuestion)=>renderKey(questionKey(q),q))
          ForEach(this.desk.approvals,(card:DeskApproval)=>{this.approval(card)},(card:DeskApproval)=>renderKey(card.id,card))
        }.width('100%').padding(S.Lg)
      }.width('100%').layoutWeight(1).align(Alignment.Top)
        .bindSheet($$this.showRewind,this.rewindPanel,{height:SheetSize.FIT_CONTENT,
          title:{title:this.isEdit?$r('app.string.action_edit'):$r('app.string.action_regenerate')}})
      if(this.rejectedModel()){this.status()}
      if(this.queued().length){
        Scroll(){
          Column({space:S.Sm}){
            ForEach(this.queued(),(item:DeskQueued)=>{this.queueRow(item)},(item:DeskQueued)=>renderKey(item.id,item))
          }.width('100%').padding(S.Sm)
        }.width('100%').constraintSize({maxHeight:'32%'}).id('desktop-queue')
      }
      if(this.uploads.length){
        Scroll(){
          Row({space:S.Sm}){
            ForEach(this.uploads,(file:DesktopUpload,index:number)=>{
              Row({space:S.Sm}){
                Text(file.name).fontSize(T.Footnote).fontColor($r('app.color.pang_text_primary'))
                Button('×').accessibilityText($r('app.string.action_delete')).width(S.MinTouchTarget).height(S.MinTouchTarget)
                  .backgroundColor(Color.Transparent).fontColor($r('app.color.pang_text_secondary'))
                  .enabled(!this.attaching&&!this.desk.pending).onClick(()=>{this.uploads=this.uploads.filter((v:DesktopUpload,i:number)=>i!==index);})
              }.padding({left:S.Md}).backgroundColor($r('app.color.pang_control_fill')).borderRadius(R.Md)
            },(file:DesktopUpload,index:number)=>renderKey(index,file.name))
          }
        }.scrollable(ScrollDirection.Horizontal).width('100%').height(S.MinTouchTarget)
      }
      if(this.photos.length){
        Scroll(){
          Row({space:S.Sm}){
            ForEach(this.photos,(photo:string,index:number)=>{
              Stack({alignContent:Alignment.TopEnd}){
                Image(photo).width(74).height(74).objectFit(ImageFit.Cover).borderRadius(R.Md)
                Button('×').width(48).height(48).backgroundColor($r('app.color.miuix_secondary')).fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:48}).enabled(!this.desk.pending).accessibilityText($r('app.string.action_delete'))
                  .onClick(()=>{this.photos=this.photos.filter((_:string,i:number)=>i!==index);})
              }
            },(photo:string,index:number)=>renderKey(index,photo))
          }
        }.scrollable(ScrollDirection.Horizontal).width('100%').height(80)
      }
      if(this.desk.child&&this.desk.child.mode!=='continuable'){
        Text($r('app.string.desktop_subagent_readonly')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
          .width('100%').padding(S.Lg).textAlign(TextAlign.Center).id('desktop-child-readonly')
      }else{
      if(!this.photos.length&&!this.uploads.length&&commandSuggestions(this.desk.commands,this.draft).length){
        DesktopCommandSuggestions({commands:commandSuggestions(this.desk.commands,this.draft),pick:(name:string)=>{
          this.draft='/'+name+' ';
        }})
      }
      if(this.desk.running||this.desk.subagentsRunning>0){
        Column(){
          DesktopRunStrip({clock:this.controller?.taskClock,since:runningSince(this.desk.items),waiting:this.desk.running?0:this.desk.subagentsRunning,
            blocked:!this.desk.online||this.desk.pending,stop:()=>{void this.client()?.cancel();},details:()=>{
              if(!this.desk.running&&this.desk.subagentsRunning)this.openingChildren=true;
              else this.showControls=true;
            }})
        }.width('100%').padding({left:16,right:16,bottom:6})
      }
      if(!this.desk.child){
        DesktopModeStrip({controls:this.desk.controls,supportsJobs:this.desk.features.includes('jobs'),open:(panel:string)=>{
          if(panel==='plan'){this.showControls=true;}
          else{this.modePanel=panel;this.modeOpen=true;}
        }})
      }
      Column(){
        Row({space:S.Sm}){
          if(!this.desk.child){
          Button({type:ButtonType.Circle}){
            Image($r('app.media.pang_symbol_add')).width(22).height(22).fillColor($r('app.color.pang_text_primary'))
          }.width(S.MinTouchTarget).height(S.MinTouchTarget).padding(0).backgroundColor(Color.Transparent)
            .enabled(!this.attaching&&!this.desk.pending).id('desktop-attach').accessibilityText($r('app.string.desktop_attachment'))
            .onClick(()=>{this.fileUnavailable=false;this.showAttachments=true;})
            .bindSheet($$this.showAttachments,this.attachmentOptions,{height:SheetSize.FIT_CONTENT,
              title:{title:$r('app.string.desktop_attachment')}})
          if(this.desk.online&&this.desk.features.includes('file-references')){
            Button({type:ButtonType.Circle}){
              Image($r('app.media.pang_native_folder')).width(22).height(22).fillColor($r('app.color.pang_text_primary'))
            }.width(S.MinTouchTarget).height(S.MinTouchTarget).padding(0).backgroundColor(Color.Transparent)
              .id('desktop-reference').accessibilityText($r('app.string.desktop_file_browse'))
              .enabled(this.desk.loaded&&!this.desk.pending).onClick(()=>{this.showReferences=true;})
              .bindSheet($$this.showReferences,this.referencePanel,{height:SheetSize.FIT_CONTENT,
                title:{title:$r('app.string.desktop_file_browse')}})
          }
          }
          TextArea({text:this.draft,placeholder:this.desk.running?$r('app.string.desktop_working_hint'):$r('app.string.desktop_idle_hint')})
            .layoutWeight(1).fontSize(T.Body).maxLines(5).backgroundColor(Color.Transparent)
            .constraintSize({minHeight:S.MinTouchTarget}).fontColor($r('app.color.pang_text_primary'))
            .placeholderColor($r('app.color.pang_text_secondary')).padding({left:0,right:0,top:S.Md,bottom:S.Md})
            .onChange((text:string)=>{this.draft=text;}).id('desktop-composer')
            Button($r('app.string.chat_send')).id('desktop-send').backgroundColor($r('app.color.pang_accent')).fontColor($r('app.color.pang_on_accent')).constraintSize({minHeight:S.MinTouchTarget,minWidth:64}).enabled(this.desk.loaded&&this.desk.online&&!this.desk.pending&&!this.attaching&&(!!this.draft.trim()||this.photos.length>0||this.uploads.length>0))
              .onClick(()=>{void this.send();})
        }.width('100%').padding(S.Xs).borderRadius(R.Xl).backgroundColor($r('app.color.pang_surface'))
          .border({width:1,color:$r('app.color.pang_outline')})
      }.width('100%').constraintSize({maxWidth:S.ConversationMaxWidth}).padding(S.Md)
      }
    }.width('100%').height('100%').backgroundColor($r('app.color.pang_canvas'))
  }
  // An inline component in a scaffold slot is emitted as a direct class
  // call by the SDK. A named builder keeps it in the ArkUI component tree.
  @Builder private scheduleActions(){
    if(this.desk.online&&this.desk.features.includes('schedule')){
      Button({type:ButtonType.Circle}){
        Image($r('app.media.ic_rounded_refresh')).width(22).height(22).fillColor($r('app.color.pang_text_primary'))
      }.width(S.MinTouchTarget).height(S.MinTouchTarget).padding(0).backgroundColor(Color.Transparent)
        .id('desktop-schedule-refresh').accessibilityText($r('app.string.desktop_refresh')).enabled(!this.desk.pending)
        .onClick(()=>{void this.client()?.schedules();})
    }
  }
  private photoGroup():string[]{
    const ref=this.desk.imageRef||'';
    return this.desk.items.find(item=>item.images.includes(ref))?.images||[];
  }
  @Builder private schedulesPage(){
    DesktopSchedules({client:this.client(),desk:this.desk,log:(stage:string)=>{this.controller?.log('ui',stage);},open:(id:string)=>this.open(id),configure:()=>{this.configure();}})
  }
  build(){
    Stack(){
      if(this.name==='DesktopSessions'){
        MiuixScaffoldPage({tightTitle:true,tightTitleBottom:8,headlineAfterTitle:this.connectedHeading(),
          title:this.desk.online&&this.desk.address.trim()?this.desk.address:$r('app.string.desktop_title'),pageColor:$r('app.color.pang_grouped_canvas'),onBack:()=>this.controller?.back(),
          refreshEnabled:this.desk.online&&!this.desk.refreshing&&!this.desk.pending,
          onRefresh:async():Promise<void>=>{await this.client()?.refreshList();},
          actions:()=>{this.actions()},content:()=>{this.sessions()}})
          .bindSheet($$this.showPresets,this.presetsPanel,{height:SheetSize.FIT_CONTENT,showClose:false})
      }else if(this.name==='DesktopSchedules'){
        MiuixScaffoldPage({title:$r('app.string.desktop_schedule_title'),pageColor:$r('app.color.pang_grouped_canvas'),onBack:()=>this.controller?.back(),
          refreshEnabled:this.desk.online&&this.desk.features.includes('schedule')&&!this.desk.pending,
          onRefresh:async():Promise<void>=>{await this.client()?.schedules();},
          actions:()=>{this.scheduleActions()},content:()=>{this.schedulesPage()}})
      }else if(this.name==='DesktopBridgeSettings'){
        MiuixScaffoldPage({tightTitle:true,tightTitleTop:2,tightTitleBottom:0,title:$r('app.string.desktop_settings_title'),pageColor:$r('app.color.pang_grouped_canvas'),onBack:()=>this.controller?.back(),
          content:()=>{this.settingsBody()}})
      }else if(this.name==='DesktopChat'){
        this.chat()
        if(this.desk.image||this.desk.imagePending||this.desk.imageRef){
          ChatImageViewer({onSaveFailed:()=>this.controller?.log('storage','image.gallery.save'),
            source:this.desk.image,label:this.desk.title||'',pending:this.desk.imagePending,remote:true,
            closeId:'desktop-image-close',onDismiss:()=>{void this.client()?.image('');},
            onRetry:()=>{void this.client()?.image(this.desk.imageRef||'');},
            index:this.photoGroup().indexOf(this.desk.imageRef||''),count:this.photoGroup().length,
            onPage:(index:number)=>{const ref=this.photoGroup()[index];if(ref)void this.client()?.image(ref);}})
        }
      }
    }.width('100%').height('100%').onAreaChange((_old,area)=>{
      const width=Number(area.width);
      if(width>0&&width!==this.pageWidth)this.pageWidth=width;
      const height=Number(area.height);
      if(height>0&&height!==this.viewport)this.viewport=height;
    })
  }
}
