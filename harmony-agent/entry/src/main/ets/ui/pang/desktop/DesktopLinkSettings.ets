// Ported from DesktopLinkSettingsSections.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { DesktopClient,DeskState,emptyDesk } from '../../../core/pang/desktop/desktopClient';
import { DesktopServer,LinkOption,sessionTotals } from '../../../core/pang/desktop/desktopLink';
import { DesktopLinkPrefs,linkPrefs } from '../../../core/pang/desktop/desktopReminders';
import { PangShapes as R,PangSpacing as S,PangTypography as T } from '../../../core/eta/pangTokens';

@Component
export struct DesktopNotificationPreferences {
  client?:DesktopClient;
  openIndicators?:()=>void;
  passive:boolean=false;
  @State private configured:boolean=false;
  @State private prefs:DesktopLinkPrefs=linkPrefs();
  @State private saving:boolean=false;
  @State private issue:ResourceStr='';
  @State private statusIssue:boolean=false;
  private unsubscribe?:()=>void;
  aboutToAppear():void{
    const update=():void=>{
      const state=this.client?.snapshot();
      if(!state)return;
      this.configured=!!state.address;
      if(this.prefs!==state.prefs)this.prefs=state.prefs;
    };
    this.unsubscribe=this.passive?this.client?.observePassive(update):this.client?.observe(update);
  }
  aboutToDisappear():void{this.unsubscribe?.();this.unsubscribe=undefined;}
  private async change(option:LinkOption,on:boolean):Promise<void>{
    if(this.saving||!this.client)return;
    this.saving=true;this.issue='';this.statusIssue=option==='showStatus';
    try{
      const result=await this.client.linkOption(option,on);
      if(!this.unsubscribe)return;
      if(result==='permission')this.issue=$r('app.string.pang_desktop_allow_notifications');
      else if(result==='service')this.issue=$r('app.string.pang_desktop_notification_failure');
      else if(result==='storage')this.issue=$r('app.string.pang_desktop_link_failure');
      this.prefs=this.client.snapshot().prefs;
    }finally{this.saving=false;}
  }
  private checked(option:LinkOption):boolean{
    switch(option){
      case 'enabled':return this.prefs.enabled;
      case 'quiet':return this.prefs.quiet;
      case 'showStatus':return this.prefs.showStatus;
      case 'sound':return this.prefs.sound;
      case 'all':return this.prefs.all;
      case 'error':return this.prefs.error;
      case 'question':return this.prefs.question;
      case 'completed':return this.prefs.completed;
      default:return this.prefs.approval;
    }
  }
  private available(option:LinkOption):boolean{return !this.saving&&(this.prefs.enabled||option==='enabled');}
  @Builder private toggle(option:LinkOption,title:ResourceStr,summary:ResourceStr=''){
    Row({space:S.Lg}){
      Column(){
        Text(title).fontSize(T.RowTitle).lineHeight(T.RowTitleLineHeight+'fp')
          .fontColor($r('app.color.pang_text_primary')).width('100%')
        if(summary){
          Stack({alignContent:Alignment.TopStart}){
            Text(summary).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
              .fontColor($r('app.color.pang_text_secondary')).width('100%')
              .visibility(option==='showStatus'&&this.statusIssue&&this.issue?Visibility.Hidden:Visibility.Visible)
            if(option==='showStatus'&&this.statusIssue&&this.issue){
              Text(this.issue).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
                .fontColor($r('app.color.pang_danger')).width('100%').id('desktop-link-problem')
            }
          }.width('100%')
        }
      }.layoutWeight(1)
      Toggle({type:ToggleType.Switch,isOn:this.checked(option)}).width(49).height(28).margin(0)
        .selectedColor($r('app.color.pang_success')).switchPointColor(Color.White).borderRadius(14)
        .backgroundColor($r('app.color.miuix_secondary_variant')).hitTestBehavior(HitTestMode.None).accessibilityLevel('no')
    }.width('100%').padding({left:S.Lg,right:S.Lg,top:8,bottom:9}).constraintSize({minHeight:S.MinTouchTarget})
      .enabled(this.available(option)).opacity(option==='enabled'||this.prefs.enabled?1:0.48)
      .id('desktop-link-'+option).accessibilityRole(AccessibilityRoleType.SWITCH).accessibilityChecked(this.checked(option))
      .accessibilityGroup(true).onClick(()=>{void this.change(option,!this.checked(option));})
  }
  // The Run Indicators row shares the title and summary typography of the
  // adjacent switches. Let the summary wrap, including at larger font sizes.
  @Builder private indicators(){
    Row({space:S.Md}){
      Column(){
        Text($r('app.string.run_indicators_title')).fontSize(T.RowTitle).lineHeight(T.RowTitleLineHeight+'fp')
          .fontColor($r('app.color.pang_text_primary')).width('100%')
        Text($r('app.string.run_indicators_desktop_entry_summary')).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
          .fontColor($r('app.color.pang_text_secondary')).width('100%')
      }.layoutWeight(1)
      Image($r('app.media.ic_rounded_chevron_right')).width(20).height(20).margin({left:S.Sm}).offset({x:7})
        .fillColor($r('app.color.pang_text_tertiary')).matchTextDirection(true).accessibilityLevel('no')
    }.width('100%').padding({left:S.Lg,right:S.Lg,top:7,bottom:8}).constraintSize({minHeight:S.MinTouchTarget})
      .id('desktop-link-indicators').accessibilityRole(AccessibilityRoleType.BUTTON)
      .accessibilityGroup(true).onClick(()=>this.openIndicators?.())
  }
  @Builder private segment(option:LinkOption,title:ResourceStr,value:boolean){
    Button({type:ButtonType.Normal}){
      Text(title).fontSize(T.Subhead).fontWeight(FontWeight.Medium).textAlign(TextAlign.Center)
        .fontColor(this.checked(option)===value?$r('app.color.pang_text_primary'):$r('app.color.pang_text_secondary')).width('100%')
    }.layoutWeight(1).constraintSize({minHeight:38}).borderRadius(24).padding({top:S.Sm,bottom:S.Sm,left:S.Sm,right:S.Sm})
      .backgroundColor(this.checked(option)===value?$r('app.color.miuix_surface_container'):Color.Transparent)
      .id('desktop-link-'+option+'-'+(value?'on':'off')).accessibilitySelected(this.checked(option)===value)
      .enabled(this.available(option)).onClick(()=>{if(this.checked(option)!==value)void this.change(option,value);})
  }
  @Builder private selector(option:LinkOption,first:ResourceStr,second:ResourceStr,initial:boolean){
    Row(){
      this.segment(option,first,initial)
      this.segment(option,second,!initial)
    }.width('100%').padding(3).borderRadius(30).backgroundColor($r('app.color.pang_surface_sunken'))
      .opacity(this.prefs.enabled?1:0.48)
  }
  @Builder private section(title:ResourceStr){
    Text(title).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp').fontColor($r('app.color.pang_text_secondary'))
      .width('100%').padding({left:S.Lg,right:S.Lg,bottom:S.Xs,top:S.Xl-1})
  }
  @Builder private note(text:ResourceStr){
    Text(text).fontSize(T.Caption).lineHeight(T.CaptionLineHeight+'fp').fontColor($r('app.color.pang_text_tertiary')).width('100%')
  }
  build(){
    Column(){
      if(this.configured&&this.client?.supportsNotices){
        Column(){
          this.toggle('enabled',$r('app.string.desktop_link_switch'),$r('app.string.pang_desktop_sync_help'))
          if(this.issue&&!this.statusIssue){
            Text(this.issue).width('100%').fontSize(T.Footnote).fontColor($r('app.color.pang_danger'))
              .padding({left:S.Lg,right:S.Lg,bottom:S.Md}).id('desktop-link-problem')
          }
        }.width('100%').borderRadius(R.Lg).backgroundColor($r('app.color.miuix_surface_container'))
          .margin({top:S.Sm-2})
        this.section($r('app.string.pang_desktop_link_style'))
        Column(){
          Column({space:10}){
            this.selector('quiet',$r('app.string.desktop_notice_quiet'),$r('app.string.desktop_notice_standard'),true)
            Text(this.prefs.quiet?$r('app.string.pang_desktop_link_quiet'):$r('app.string.pang_desktop_link_normal'))
              .fontSize(T.Caption).lineHeight(T.CaptionLineHeight+'fp').fontColor($r('app.color.pang_text_tertiary')).width('100%')
          }.width('100%').padding(S.Lg)
          if(this.openIndicators){
            this.indicators()
          }
          this.toggle('sound',$r('app.string.desktop_link_sound'),$r('app.string.pang_desktop_link_alert'))
        }.width('100%').borderRadius(R.Lg).backgroundColor($r('app.color.miuix_surface_container'))
        this.section($r('app.string.desktop_link_reminders_title'))
        Column({space:S.Md}){
          Text($r('app.string.desktop_remind_what')).fontSize(T.Subhead).lineHeight('18fp')
            .fontColor($r('app.color.pang_text_secondary')).width('100%')
          this.toggle('completed',$r('app.string.desktop_link_remind_completed'))
          this.toggle('approval',$r('app.string.desktop_link_remind_approval'))
          this.toggle('question',$r('app.string.desktop_link_remind_question'))
          this.toggle('error',$r('app.string.desktop_link_remind_error'))
          Text($r('app.string.desktop_remind_which')).fontSize(T.Subhead).lineHeight('18fp')
            .fontColor($r('app.color.pang_text_secondary')).width('100%')
          this.selector('all',$r('app.string.desktop_remind_scope_watched'),$r('app.string.desktop_remind_scope_all'),false)
          this.note($r('app.string.desktop_remind_scope_summary'))
        }.width('100%').padding(S.Lg).borderRadius(R.Lg).backgroundColor($r('app.color.miuix_surface_container'))
        // Harmony also controls the status notification. Keep this separate
        // so its errors cannot move the sync, sound or reminder settings.
        Column(){
          this.toggle('showStatus',$r('app.string.desktop_link_notification_title'),$r('app.string.pang_desktop_link_status'))
        }.width('100%').margin({top:S.Lg}).borderRadius(R.Lg).backgroundColor($r('app.color.miuix_surface_container'))
      }
    }.width('100%')
  }
}
@Component
export struct DesktopDiagnostics {
  @Prop desk:DeskState=emptyDesk();
  private runtime(server:DesktopServer):Resource{
    return server.runtime==='desktop'?$r('app.string.desktop_runtime_desktop'):
      server.runtime==='node'?$r('app.string.desktop_runtime_node'):$r('app.string.desktop_runtime_unknown');
  }
  private tunnel(server:DesktopServer):Resource{
    switch(server.tunnel?.state){
      case 'connected':return $r('app.string.desktop_tunnel_connected');
      case 'starting':return $r('app.string.desktop_tunnel_starting');
      case 'absent':return $r('app.string.desktop_tunnel_absent');
      default:return $r('app.string.desktop_tunnel_error',server.tunnel?.message||'');
    }
  }
  @Builder private labelled(prefix:Resource,label:Resource){
    Text(){
      Span(prefix)
      Span(label)
    }.fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
      .fontColor($r('app.color.pang_text_secondary')).width('100%')
  }
  private count():Resource{
    const totals=sessionTotals(this.desk.rows);
    return $r('app.string.desktop_diag_sessions',totals.visible,totals.archived,totals.blank);
  }
  @Builder private line(text:ResourceStr){
    Text(text).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
      .fontColor($r('app.color.pang_text_secondary')).width('100%')
  }
  @Builder private status(server:DesktopServer){
    this.labelled($r('app.string.desktop_diag_plugin',server.version||'?',''),this.runtime(server))
    if(!server.api){this.line($r('app.string.desktop_diag_plugin_outdated'))}
    else if(server.dshVersion||server.api.includes('events')){
      this.line($r('app.string.desktop_diag_dsh',server.dshVersion||'0.2.2+'))
    }else{this.line($r('app.string.desktop_diag_dsh_legacy'))}
    if(server.tunnel){this.labelled($r('app.string.desktop_diag_tunnel',''),this.tunnel(server))}
    if(this.desk.rowsLoaded){this.line(this.count())}
    if(server.runtime==='node'){this.line($r('app.string.desktop_diag_node_warning'))}
  }
  build(){
    Column({space:S.Xs}){
      if(this.desk.server){this.status(this.desk.server)}
    }.width('100%').padding(S.Lg).id('desktop-link-diagnostics')
  }
}
