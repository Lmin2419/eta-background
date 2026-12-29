// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/mcp/McpServersScreen.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11). Native dialog lifecycle; state is a projection of McpUiStore, never a second draft.
import {FoundationController} from '../../../core/foundation/controller';
import {McpUiState,McpModal,McpNotice,emptyMcpState} from '../../../core/eta/mcp/mcpUiStore';
import {EtaComponentSizes as S,MiuixFontSizes as F,EtaControlDefaults as C} from '../../../core/eta/tokens';
import {EtaDialogContent,MiuixDialogActions} from '../components/EtaDialogs';
export function mcpNotice(notice:McpNotice,count:number):Resource{
 switch(notice){
  case 'oauth_detected':return $r('app.string.mcp_oauth_detected_hint');
  case 'oauth_cleared':return $r('app.string.mcp_oauth_cleared_toast');
  case 'added':return $r('app.string.mcp_server_added',count);
  case 'refreshed':return $r('app.string.mcp_refreshed',count);
  case 'refresh_failed':return $r('app.string.mcp_refresh_failed');
  case 'connection_failed':return $r('app.string.mcp_connection_failed');
  case 'name_required':return $r('app.string.mcp_name_required');
  case 'invalid_url':return $r('app.string.eta_mcp_invalid_url');
  case 'token_invalid':return $r('app.string.eta_mcp_token_invalid');
  default:return $r('app.string.eta_mcp_save_failed');
 }
}
@CustomDialog
export struct McpFormDialog {
 controller?:CustomDialogController;
 owner:FoundationController|undefined=undefined;
 target:McpModal='';
 @State private view:McpUiState=emptyMcpState();
 @State private browser:boolean=false;
 @State private clientId:string='';
 @State private scope:string='';
 private unsubscribe:(()=>void)|undefined=undefined;
 aboutToAppear():void{this.unsubscribe=this.owner?.subscribe(()=>this.sync());this.sync();}
 aboutToDisappear():void{this.unsubscribe?.();this.unsubscribe=undefined;}
 private sync():void{this.view=this.owner?.mcp?.snapshot()||emptyMcpState();if(this.view.modal!==this.target)this.controller?.close();}
 private title():Resource{switch(this.target){case 'token':return $r('app.string.mcp_update_token');case 'risk':return $r('app.string.mcp_enable_risky_tool');default:return $r('app.string.mcp_delete_server');}}
 private summary():ResourceStr{const server=this.view.servers.find(s=>s.id===this.view.selectedId);switch(this.target){case 'token':return $r('app.string.mcp_update_token_summary');case 'risk':return $r('app.string.mcp_enable_risky_tool_summary',this.view.riskyToolName,server?.name||'');case 'delete':return $r('app.string.mcp_delete_confirm',server?.name||'');default:return '';}}
 private confirmText():Resource{
   if(this.browser)return this.view.servers.find(s=>s.id===this.view.selectedId)?.authorizationType==='oauth'?
     $r('app.string.mcp_oauth_action_reauthorize'):$r('app.string.mcp_oauth_action_authorize');
   if(this.target==='token'&&!this.view.draft.token&&this.view.servers.find(s=>s.id===this.view.selectedId)?.authorizationType==='oauth')
     return $r('app.string.mcp_oauth_action_clear');
   switch(this.target){case 'token':return $r('app.string.action_save');case 'risk':return $r('app.string.mcp_enable_tool');default:return $r('app.string.ui_delete_3755f5');}}
 private confirm():void{
   if(this.browser){void this.owner?.mcp?.login(this.clientId,this.scope);return;}
   switch(this.target){case 'token':void this.owner?.mcp?.saveToken();break;case 'risk':void this.owner?.mcp?.confirmRisk();break;case 'delete':void this.owner?.deleteMcp();break;}}
 @Builder private fields(){Column({space:S.Dp12}){
  if(this.target==='token'){
   if(this.owner?.mcp?.supportsOAuth){
    Row(){
     Text($r('app.string.mcp_auth_mode_oauth')).fontSize(F.Body1).layoutWeight(1)
     Toggle({type:ToggleType.Switch,isOn:this.browser}).enabled(!this.view.working)
       .id('mcp-oauth').onChange((value:boolean)=>{this.browser=value;})
    }.width('100%')
   }
   if(this.browser){
    Text(this.view.working?(this.view.waitingBrowser?$r('app.string.mcp_oauth_waiting_browser'):$r('app.string.mcp_oauth_discovering')):$r('app.string.mcp_oauth_add_hint'))
      .fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
    TextInput({placeholder:$r('app.string.mcp_oauth_client_id_optional'),text:this.clientId})
      .enabled(!this.view.working).onChange((value:string)=>{this.clientId=value;})
    TextInput({placeholder:$r('app.string.mcp_oauth_scope_optional'),text:this.scope})
      .id('mcp-change-scope').enabled(!this.view.working).enableAutoFill(false).onChange((value:string)=>{this.scope=value;})
   }else{
    Column({space:S.Dp4}){
     Text($r('app.string.mcp_bearer_token')).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary')).width('100%')
     TextInput({text:this.view.draft.token}).fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).backgroundColor($r('app.color.miuix_surface_container_high'))
      .type(InputType.Password).enabled(!this.view.working).showPasswordIcon(false).enableAutoFill(false)
      .onChange((text:string)=>{this.owner?.mcp?.draft('token',text);})
    }.width('100%')
   }
  }
  if(this.view.notice){Text(mcpNotice(this.view.notice,this.view.noticeCount)).fontSize(F.Body2).fontColor($r('app.color.miuix_error')).width('100%')}
 }.width('100%')}
 @Builder private body(){Column(){
  Scroll(){this.fields()}.constraintSize({maxHeight:S.Dp520-C.ButtonMinHeight-S.Dp16}).scrollBar(BarState.Auto).width('100%')
  MiuixDialogActions({confirmText:this.confirmText(),confirmEnabled:!this.view.working,destructive:this.target==='risk'||this.target==='delete',onCancel:()=>{this.owner?.mcp?.dismiss();this.controller?.close();},onConfirm:()=>this.confirm()}).margin({top:this.target==='token'?S.Dp12:S.Dp0})
 }.width('100%').constraintSize({maxHeight:S.Dp520})}
 build(){EtaDialogContent({title:this.title(),summary:this.summary(),content:() => { this.body(); }}).margin({left:C.DialogOutsideMargin.width,right:C.DialogOutsideMargin.width,bottom:C.DialogOutsideMargin.height})}
}
