// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/mcp/McpServersScreen.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11). Both list and detail use Eta group order and source-generated resources.
import {FoundationController,ShellState,emptyShellState} from '../../../core/foundation/controller';
import {McpServer,McpTool,activeMcpTools} from '../../../core/eta/mcp/mcpTypes';
import {DIRECT_LIMIT} from '../../../core/eta/mcp/mcpChatCatalog';
import {McpModal} from '../../../core/eta/mcp/mcpUiStore';
import {EtaComponentSizes as S,MiuixFontSizes as F,MiuixIconButtonDefaults as I} from '../../../core/eta/tokens';
import {MiuixScaffoldPage} from '../components/MiuixScaffoldPage';
import {EtaPreferenceGroup,EtaPreferenceGroupTitle,EtaPreferenceDivider,EtaPreferenceIcon} from '../components/EtaPreferenceStyle';
import {EtaArrowPreference,EtaPreferenceRow} from '../components/EtaPreferenceRow';
import {EtaSwitchPreference} from '../components/EtaSelectionPreferences';
import {EtaTextButton} from '../components/EtaControls';
import {ListEmptyState} from '../components/EtaSmallComponents';
import {McpFormDialog,mcpNotice} from './McpDialogs';
import { McpServerAddPage } from './McpServerAddPage';
import { homeTextLength } from '../../../core/pang/shell/homeType50';
import { toolGroupLine,toolGroupSize,toolFirstHeadingSpacing,toolHostLine } from '../../../core/pang/tools/toolSettingsType';
import { renderKey } from '../../../core/eta/renderKey';
@Component
export struct McpServersScreen {
  @Provide('pangToolRows') private toolRows:boolean=true;
  @Provide('pangSettingsRows49') private useSettingsStyle:boolean=true;
 @Prop @Watch('sync') state:ShellState=emptyShellState();
 @Prop isDetail:boolean=false;
 controller:FoundationController|undefined=undefined;
 private dialog:CustomDialogController|undefined=undefined;
 private shown:McpModal='';private lastNotice:string='';
 @State private retries:number=0;
 @State private inlineNotice:ResourceStr='';
 @State private hostActive:boolean=false;
 @State private hostReadFailed:boolean=false;
 private stopHost:(()=>void)|undefined;
 aboutToAppear():void{
  const host=this.controller?.ports.localMcp;
  if(host&&!this.isDetail){
    this.hostReadFailed=host.settingsUnavailable;
    this.hostActive=host.active();
    this.stopHost=host.observeActivity(()=>{this.hostActive=host.active();});
  }
  this.sync();
 }
 aboutToDisappear():void{this.stopHost?.();this.stopHost=undefined;this.dialog?.close();this.dialog=undefined;this.shown='';}
 private server():McpServer|undefined{return this.state.mcp.servers.find(s=>s.id===this.state.mcp.selectedId);}
 private sync():void{
  if(!this.isDetail)this.hostActive=this.controller?.ports.localMcp?.active()===true;
  // Navigation keeps the list destination mounted below detail; only the current route presents dialogs/toasts.
  const page=this.state.linePages[this.state.linePages.length-1]?.name;
  if(this.isDetail?this.state.screen!=='mcpDetail'&&page!=='McpServerDetail':this.state.screen!=='mcp'&&page!=='McpServers'){this.dialog?.close();this.dialog=undefined;this.shown='';return;}
  const modal=this.state.mcp.modal;
  if(this.shown!==modal){this.dialog?.close();this.dialog=undefined;this.shown=modal;if(modal&&modal!=='add'){this.dialog=new CustomDialogController({builder:McpFormDialog({owner:this.controller,target:modal}),customStyle:true,closeAnimation:{duration:0},cancel:()=>this.controller?.mcp?.dismiss()});this.dialog.open();}}
  const notice=this.state.mcp.notice;
  if(modal||this.state.mcp.loading||this.state.mcp.working)this.inlineNotice='';
  if(!modal&&notice&&notice!==this.lastNotice){
   this.lastNotice=notice;
   const message=this.state.mcp.authorizedNotice?$r('app.string.mcp_oauth_authorized_toast',this.state.mcp.noticeCount):
     mcpNotice(notice,this.state.mcp.noticeCount);
   try{this.getUIContext().getPromptAction().showToast({message:message});this.inlineNotice='';}
   catch(_){this.inlineNotice=message;}
   this.controller?.mcp?.dismissNotice();
  }else{this.lastNotice=notice;}
 }
 @Builder private icon(resource:Resource){Image(resource).width(S.Dp24).height(S.Dp24).fillColor($r('app.color.miuix_on_surface'))}
 @Builder private actions(){Button({type:ButtonType.Normal}){this.icon(this.isDetail?$r('app.media.ic_rounded_refresh'):$r('app.media.ic_rounded_add'))}
  .width(I.MinWidth).height(I.MinHeight).margin({right:S.Dp8}).padding(S.Dp0).borderRadius(I.CornerRadius).backgroundColor($r('app.color.eta_transparent'))
  .enabled(!this.state.mcp.readFailed&&!this.state.mcp.loading&&!this.state.mcp.working&&(!this.isDetail||!!this.server()))
  .accessibilityText(this.isDetail?$r('app.string.mcp_refresh_tools'):$r('app.string.mcp_add_server'))
  .onClick(()=>{if(this.isDetail)void this.controller?.mcp?.refreshTools();else this.controller?.mcp?.show('add');})}
 private async retryRead():Promise<void>{
  const store=this.controller?.mcp;
  if(!store||this.state.mcp.loading||this.state.mcp.working)return;
  await store.open(this.isDetail?this.state.mcp.selectedId:'');
  this.retries=store.snapshot().readFailed?this.retries+1:0;
 }
 @Builder private retryButton(){
  EtaTextButton({text:$r('app.string.action_retry'),controlId:'mcp-read-retry',
   onAction:()=>{void this.retryRead();}})
 }
 @Builder private readFailure(){
  ListEmptyState({title:$r('app.string.mcp_servers_read_failed'),
   summary:this.retries>0?$r('app.string.tool_settings_retry_failed',this.retries):'',
   hasIcon:true,icon:()=>{this.emptyIcon();},
   hasAction:true,action:()=>{this.retryButton();}})
 }
 @Builder private addButton(){EtaTextButton({text:$r('app.string.mcp_add_server'),onAction:()=>this.controller?.mcp?.show('add')})}
 @Builder private emptyIcon(){EtaPreferenceIcon({icon:$r('app.media.ic_rounded_hub')})}
 @Builder private refreshButton(){
  Button({type:ButtonType.Capsule}){
   Text($r('app.string.mcp_refresh_tools')).fontSize(F.Button).fontColor($r('app.color.miuix_on_secondary_variant'))
  }.id('mcp-refresh-empty').constraintSize({minHeight:S.Dp48}).backgroundColor($r('app.color.miuix_secondary_variant'))
   .padding({left:S.Dp16,right:S.Dp16,top:S.Dp8,bottom:S.Dp8}).enabled(!this.state.mcp.working&&!this.state.mcp.loading)
   .accessibilityText($r('app.string.mcp_refresh_tools')).onClick(()=>{void this.controller?.mcp?.refreshTools();})
 }
 @Builder private refreshIcon(){
  Image($r('app.media.pang_paw')).width(S.Dp48).height(S.Dp48).objectFit(ImageFit.Contain).accessibilityLevel('no')
 }
 private activeCount():number{
   let n=0;
   for(const server of this.state.mcp.servers)n+=activeMcpTools(server).length;
   return n;
 }
 private reauth(id:string):boolean{
   return this.state.mcp.authorization?.some(item=>item.id===id&&item.reauth)===true;
 }
 private textScale():number{
  const ui=this.getUIContext();
  return ui.px2vp(ui.fp2px(16))/16;
 }
 @Builder private hostState(){
      Text(this.hostReadFailed?$r('app.string.mcp_host_read_failed'):this.hostActive?$r('app.string.mcp_host_status_running'):$r('app.string.status_disabled'))
        .width('100%').padding({left:40,top:1}).fontSize(homeTextLength(16,16,this.textScale())).lineHeight(toolHostLine(this.textScale()))
        .id('mcp-host-state').onVisibleAreaChange([0,1],(visible:boolean)=>{if(visible){this.hostActive=this.controller?.ports.localMcp?.active()===true;this.hostReadFailed=this.controller?.ports.localMcp?.settingsUnavailable===true;}}).fontColor(this.hostActive&&!this.hostReadFailed?$r('app.color.pang_success'):$r('app.color.miuix_on_surface_variant_summary'))
    }
 @Builder private host(){
  EtaArrowPreference({controlId:'mcp-local-host',title:$r('app.string.mcp_host_title'),
    summary:$r('app.string.mcp_host_entry_summary'),hasLeading:true,startAction:()=>{this.emptyIcon();},
    hasBottom:true,bottomAction:()=>{this.hostState();},onAction:()=>{this.controller?.openLinePage('McpServerHost');}})
 }
 @Builder private list(){Column(){
  if(this.state.mcp.readFailed){this.readFailure()}
  else if(this.state.mcp.servers.length===0){ListEmptyState({title:$r('app.string.mcp_empty_title'),summary:$r('app.string.mcp_empty_summary'),hasIcon:true,icon:() => { this.emptyIcon(); },hasAction:true,action:() => { this.addButton(); }})}
  else{ForEach(this.state.mcp.servers,(server:McpServer,index:number)=>{if(index>0){EtaPreferenceDivider({hasLeading:false})}EtaArrowPreference({title:server.name,summary:this.reauth(server.id)?$r('app.string.mcp_server_row_summary_reauth'):server.discoveryTruncation?$r('app.string.mcp_server_row_summary_truncated',activeMcpTools(server).length,server.tools.length):$r('app.string.mcp_server_row_summary',activeMcpTools(server).length,server.tools.length),onAction:()=>this.controller?.openMcp(server.id)})},(server:McpServer)=>renderKey(server.id+String(this.reauth(server.id)),server))}
 }.width('100%')}
 // The selected server is replaced after discovery and edits. Reading the
 // observed state inside each builder avoids capturing the previous object
 // in a retained preference slot or clearing the scroll position on refresh.
 private authSummary():Resource{
  const type=this.server()?.authorizationType;
  if(type==='oauth'){
    const authorization=this.state.mcp.authorization?.find(a=>a.id===this.state.mcp.selectedId);
    if(!authorization)return $r('app.string.mcp_oauth_status_unauthorized');
    if(authorization.reauth)return $r('app.string.mcp_oauth_status_reauth');
    return authorization.scope?$r('app.string.mcp_oauth_status_authorized_scope',authorization.scope):$r('app.string.mcp_oauth_status_authorized');
  }
  return type==='bearer'?$r('app.string.mcp_token_configured'):$r('app.string.mcp_no_authentication');
 }
 private selectedTools():McpTool[]{return this.server()?.tools||[];}
 private toolEnabled(name:string):boolean{return this.server()?.enabledToolNames.includes(name)===true;}
 @Builder private serverSettings(){
  Column(){
   EtaSwitchPreference({title:$r('app.string.mcp_enable_server'),summary:this.server()?.url||'',
    checked:this.server()?.enabled===true,isEnabled:!this.state.mcp.working,
    onCheckedChange:(value:boolean)=>{void this.controller?.mcp?.setEnabled(value);}})
   EtaPreferenceDivider({hasLeading:false})
   EtaArrowPreference({title:this.server()?.authorizationType==='oauth'?$r('app.string.mcp_oauth_status_title'):$r('app.string.mcp_update_token'),summary:this.authSummary(),
    isEnabled:!this.state.mcp.working,onAction:()=>{this.controller?.mcp?.show('token');}})
  }
 }
 private toolSummary(tool:McpTool):ResourceStr{return tool.description.trim()?tool.description:tool.readOnlyHint===true?$r('app.string.mcp_read_only_tool'):$r('app.string.mcp_may_modify_data');}
 @Builder private tools(){
  Column(){
   if(this.selectedTools().length===0){
    ListEmptyState({title:$r('app.string.mcp_no_tools'),summary:$r('app.string.mcp_refresh_tools_hint'),
     hasIcon:true,icon:()=>{this.refreshIcon();},hasAction:true,action:()=>{this.refreshButton();}})
   }else{
    ForEach(this.selectedTools(),(tool:McpTool,index:number)=>{
     if(index>0){EtaPreferenceDivider({hasLeading:false})}
     EtaSwitchPreference({title:tool.title.trim()?tool.title:tool.name,summary:this.toolSummary(tool),
      checked:this.toolEnabled(tool.name),isEnabled:!this.state.mcp.working,
      onCheckedChange:(value:boolean)=>{void this.controller?.mcp?.setTool(tool.name,value);}})
    },(tool:McpTool,index:number)=>renderKey(String(index)+':'+tool.name,tool))
   }
  }
 }
 @Builder private deleteTitle(){Column(){Text($r('app.string.mcp_delete_server')).fontSize(F.Body1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_error'));Text($r('app.string.mcp_delete_server_summary')).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface_variant_summary'))}.alignItems(HorizontalAlign.Start).width('100%')}
 @Builder private deleteRow(){EtaPreferenceRow({hasCustomTitle:true,titleAction:() => { this.deleteTitle(); },isEnabled:!this.state.mcp.working,onAction:()=>this.controller?.mcp?.show('delete')})}
 private limitNotice():Resource{
  if(this.server()?.discoveryTruncation==='CURSOR_LOOP')return $r('app.string.mcp_tools_truncated_cursor_loop');
  if(this.server()?.discoveryTruncation==='PAGE_LIMIT')return $r('app.string.mcp_tools_truncated_page_limit');
  if(this.server()?.discoveryTruncation==='SIZE_LIMIT')return $r('app.string.mcp_tools_truncated_size_limit');
  return $r('app.string.mcp_tools_truncated_tool_limit');
 }
 @Builder private detail(){Column(){
  EtaPreferenceGroupTitle({title:$r('app.string.mcp_server_settings')});EtaPreferenceGroup({content:()=>{this.serverSettings();}})
  if(this.server()?.discoveryTruncation){
    EtaPreferenceGroupTitle({title:$r('app.string.mcp_tools_truncated_title',this.selectedTools().length)})
    Text(this.limitNotice()).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
      .width('100%').padding(S.Dp16).id('mcp-catalog-limit')
  }
  EtaPreferenceGroupTitle({title:$r('app.string.mcp_tools_count',this.selectedTools().length)});EtaPreferenceGroup({content:()=>{this.tools();}})
  EtaPreferenceGroup({content:() => { this.deleteRow(); }}).margin({top:S.Dp8})
 }.width('100%')}
 @Builder private body(){Column(){
  if(this.inlineNotice!==''){
   Text(this.inlineNotice).id('mcp-inline-notice').width('100%').fontSize(F.Body2)
    .fontColor($r('app.color.miuix_on_surface')).padding(S.Dp12)
  }
  if(this.state.mcp.loading){LoadingProgress().width(S.Dp24).height(S.Dp24).color($r('app.color.miuix_primary'))}
  else if(this.isDetail){if(this.state.mcp.readFailed){this.readFailure()}else if(this.server()){this.detail()}else{ListEmptyState({title:$r('app.string.mcp_server_missing')})}}
  else{
   if(this.controller?.ports.localMcp){
    Text($r('app.string.mcp_group_local_service')).width('100%').fontSize(toolGroupSize(this.textScale())).lineHeight(toolGroupLine(this.textScale()))
     .fontColor($r('app.color.miuix_on_surface_variant_summary'))
     .padding({left:S.Dp32,right:S.Dp32,top:toolFirstHeadingSpacing(this.textScale(),true).top,
          bottom:toolFirstHeadingSpacing(this.textScale(),true).bottom})
    EtaPreferenceGroup({content:()=>{this.host();}})
   }
   Text(this.state.mcp.servers.length?$r('app.string.mcp_configured_servers',this.state.mcp.servers.length):$r('app.string.mcp_group_external_servers'))
     .width('100%').fontSize(toolGroupSize(this.textScale())).lineHeight(toolGroupLine(this.textScale())).fontColor($r('app.color.miuix_on_surface_variant_summary'))
     .padding({left:S.Dp32,right:S.Dp32,top:S.Dp6,bottom:S.Dp6})
   EtaPreferenceGroup({content:() => { this.list(); }})
   if(this.activeCount()>DIRECT_LIMIT){
    Text($r('app.string.mcp_catalog_mode_hint',this.activeCount(),DIRECT_LIMIT)).fontSize(F.Footnote1)
     .fontColor($r('app.color.miuix_on_surface_variant_summary')).padding(S.Dp16).id('mcp-catalog-mode').width('100%')
   }
  }
 }.width('100%')}
 build(){
  if(!this.isDetail&&this.state.mcp.modal==='add'){
   McpServerAddPage({view:this.state.mcp,owner:this.controller})
  }else{
   MiuixScaffoldPage({chevronBack:true,settingsInsets:true,capLargeHeading:true,title:this.isDetail?(this.server()?.name||$r('app.string.route_mcp_server_detail')):$r('app.string.mcp_external_tools_title'),blurEnabled:this.state.appearance.blurEnabled,progressiveBlur:this.state.appearance.topBarBlurStyle==='progressive',actions:() => { this.actions(); },content:() => { this.body(); },onBack:()=>this.controller?.back()})
  }
 }
}
