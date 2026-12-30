// DesktopSessionsScreen.kt (DesktopSessionMenu and DesktopRenameSheet) @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { DesktopClient, DeskState, emptyDesk } from '../../../core/pang/desktop/desktopClient';
import { DesktopReferenceRow } from '../../../core/pang/desktop/desktopReference';
import { SessionChange } from '../../../core/pang/desktop/desktopSessionChange';
import { PangSpacing as S, PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaPreferenceDivider, EtaPreferenceGroup, EtaPreferenceIcon } from '../../eta/components/EtaPreferenceStyle';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { hideKeyboard } from '../../../platform/EtaKeyboard';

@Component
export struct DesktopSessionMenu {
  @Prop desk:DeskState=emptyDesk();
  @Prop sessionId:string='';
  client:DesktopClient|undefined=undefined;
  close:()=>void=()=>{};
  rename:()=>void=()=>{};
  @State private editing:boolean=false;
  @State private draft:string='';
  @State private failed:boolean=false;
  private active:boolean=true;
  aboutToDisappear():void{this.active=false;}
  private row():DesktopReferenceRow|undefined{
    return this.desk.rows.find((item:DesktopReferenceRow)=>item.id===this.sessionId);
  }
  private ready():boolean{
    return this.desk.online&&!this.desk.pending&&!!this.row();
  }
  private canRetry():boolean{
    return !this.desk.loading&&!this.desk.connecting&&!this.desk.refreshing&&!this.desk.pending;
  }
  private retry():void{
    if(!this.client||!this.canRetry())return;
    this.failed=false;
    // A previous action may already have reached the desktop. Reload its
    // authoritative state and let the user decide whether to submit again.
    if(this.desk.online)void this.client.refreshList();
    else this.client.reconnect();
  }
  private async change(action:SessionChange):Promise<void>{
    const id=this.sessionId;
    if(!this.client||!this.ready())return;
    hideKeyboard(this.getUIContext());
    this.failed=false;
    const ok=await this.client.changeSession(id,action,this.draft);
    if(!this.active||this.sessionId!==id)return;
    if(ok)this.close();
    else this.failed=true;
  }
  private async toggleReading():Promise<void>{
    const row=this.row();
    if(!this.client||!this.ready()||!row)return;
    const next=!row.unread;
    await this.client.mark(row.id,next);
    if(!this.active||this.sessionId!==row.id)return;
    if(this.client.snapshot().rows.some((current:DesktopReferenceRow)=>current.id===row.id&&current.unread===next))this.close();
    else this.failed=true;
  }
  // EtaPreferenceColors in EtaPreferenceStyle.kt uses the fixed tile values
  // in ui/theme/EtaColors.kt for both palettes.
  @Builder private pinIcon(){
    EtaPreferenceIcon({icon:$r('app.media.pang_symbol_push_pin'),color:$r('app.color.pang_desktop_tile_blue')})
  }
  @Builder private readIcon(){
    EtaPreferenceIcon({icon:this.row()?.unread?$r('app.media.pang_symbol_mark_chat_read'):$r('app.media.pang_symbol_mark_chat_unread'),
      color:$r('app.color.pang_desktop_tile_violet')})
  }
  @Builder private editIcon(){
    EtaPreferenceIcon({icon:$r('app.media.pang_symbol_edit'),color:$r('app.color.pang_desktop_tile_green')})
  }
  @Builder private archiveIcon(){
    EtaPreferenceIcon({icon:$r('app.media.pang_symbol_inventory2'),color:$r('app.color.pang_desktop_tile_orange')})
  }
  @Builder private choices(){
    EtaPreferenceGroup(){
      if(this.desk.features.includes('pin')&&!this.row()?.archived){
        EtaArrowPreference({title:this.row()?.pinned?$r('app.string.desktop_unpin'):$r('app.string.desktop_pin'),
          controlId:'desktop-session-pin',hasLeading:true,startAction:()=>{this.pinIcon();},isEnabled:this.ready(),
          onAction:()=>{void this.change(this.row()?.pinned?'unpin':'pin');}})
      }
      if(this.desk.features.includes('reading')){
        if(this.desk.features.includes('pin')&&!this.row()?.archived){EtaPreferenceDivider({hasLeading:false})}
        EtaArrowPreference({title:this.row()?.unread?$r('app.string.desktop_mark_read'):$r('app.string.desktop_mark_unread'),
          controlId:'desktop-session-reading',hasLeading:true,startAction:()=>{this.readIcon();},isEnabled:this.ready(),onAction:()=>{void this.toggleReading();}})
      }
      if(this.desk.features.includes('titles')){
        if(this.desk.features.includes('reading')||this.desk.features.includes('pin')&&!this.row()?.archived){
          EtaPreferenceDivider({hasLeading:false})
        }
        EtaArrowPreference({title:$r('app.string.desktop_rename'),controlId:'desktop-session-rename',hasLeading:true,startAction:()=>{this.editIcon();},
          isEnabled:this.ready(),onAction:()=>{this.draft=this.row()?.title||'';this.failed=false;this.editing=true;this.rename();}})
      }
      if(this.desk.features.includes('archive')){
        if(this.desk.features.includes('titles')||this.desk.features.includes('reading')||this.desk.features.includes('pin')&&!this.row()?.archived){
          EtaPreferenceDivider({hasLeading:false})
        }
        EtaArrowPreference({title:this.row()?.archived?$r('app.string.desktop_unarchive'):$r('app.string.desktop_archive'),
          controlId:'desktop-session-archive',hasLeading:true,startAction:()=>{this.archiveIcon();},isEnabled:this.ready(),
          onAction:()=>{void this.change(this.row()?.archived?'unarchive':'archive');}})
      }
    }
  }
  build(){
    Scroll(){
      Column({space:S.Md}){
        if(!this.desk.online||!this.row()){
          Text(this.desk.online?$r('app.string.desktop_err_request_failed'):$r('app.string.desktop_err_disconnected'))
            .fontSize(T.Body).fontColor($r('app.color.miuix_error'))
          Button($r('app.string.desktop_retry')).id('desktop-session-retry').width('100%')
            .constraintSize({minHeight:S.MinTouchTarget}).fontColor($r('app.color.pang_on_accent'))
            .backgroundColor($r('app.color.pang_accent')).enabled(this.canRetry()).onClick(()=>{this.retry();})
          Button($r('app.string.action_cancel')).id('desktop-session-dismiss').width('100%')
            .constraintSize({minHeight:S.MinTouchTarget}).fontColor($r('app.color.pang_text_primary'))
            .backgroundColor($r('app.color.miuix_secondary')).onClick(()=>{hideKeyboard(this.getUIContext());this.close();})
        }else if(this.editing){
          TextInput({text:this.draft,placeholder:$r('app.string.desktop_rename')}).id('desktop-session-title')
            .accessibilityText($r('app.string.desktop_rename')).constraintSize({minHeight:S.MinTouchTarget})
            .onChange((value:string)=>{this.draft=value;this.failed=false;})
          Button($r('app.string.desktop_rename_save')).id('desktop-session-save').width('100%')
            .constraintSize({minHeight:S.MinTouchTarget}).fontColor($r('app.color.pang_on_accent'))
            .backgroundColor($r('app.color.pang_accent'))
            .enabled(this.ready()&&!!this.draft.trim()&&this.draft.trim()!==this.row()?.title)
            .onClick(()=>{void this.change('rename');})
          Button($r('app.string.action_cancel')).id('desktop-session-cancel').width('100%')
            .constraintSize({minHeight:S.MinTouchTarget}).fontColor($r('app.color.pang_text_primary'))
            .backgroundColor($r('app.color.miuix_secondary')).enabled(!this.desk.pending)
            .onClick(()=>{hideKeyboard(this.getUIContext());this.close();})
        }else{
          this.choices()
        }
        if(this.failed&&this.desk.online&&this.row()){
          Text($r('app.string.desktop_err_request_failed')).fontSize(T.Footnote).fontColor($r('app.color.miuix_error'))
        }
      }.width('100%').padding(S.Lg)
    }.width('100%').align(Alignment.Top).backgroundColor($r('app.color.pang_canvas'))
  }
}
