// Ported page entry from app/src/main/kotlin/io/github/mangi/eta/ui/screens/backup/DataBackupScreen.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { BackupIssue, BackupPlan, discardBackupPreview, prepareAndroidBackup, SkipKind } from '../../../core/pang/data/androidBackup';
import { BODY_FAILURE, OVERRIDE_FAILURE } from '../../../core/pang/data/androidModelFields';
import { accessibility } from '@kit.AccessibilityKit';
import { LengthMetrics } from '@kit.ArkUI';
import { backupNoticeDuration } from '../../../core/pang/data/backupNotice';
import { backupFailure } from '../../../core/pang/data/backupFailure';
import { isEncryptedBackup } from '../../../core/pang/data/backupEncryption';
import { BackupInventory } from '../../../core/import/backupInventory';
import { EtaComponentSizes as D } from '../../../core/eta/tokens';
import { homeSpacing, homeTextLength, scaledTextLength } from '../../../core/pang/shell/homeType50';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { PangSpacing as S, PangShapes as R } from '../../../core/eta/pangTokens';
import { MiuixDialogActions } from '../../eta/components/EtaDialogs';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaArrowPreference, EtaPreferenceRow } from '../../eta/components/EtaPreferenceRow';
import { EtaPreferenceGroup, EtaPreferenceDivider, EtaPreferenceGroupTitle } from '../../eta/components/EtaPreferenceStyle';
import { PangBackupInventoryScreen } from '../../harmony/PangBackupInventoryScreen';
import { ExternalChatPreviewSheet } from './ExternalChatPreviewSheet';
import { LocalConversationImportScreen } from '../../eta/pages/import/LocalConversationImportScreen';

interface IssueGroup { kind:SkipKind; rows:string; }
type DataBackupSection='home'|'inventory'|'import'|'plain'|'protect'|'unlock'|'confirm';
@Component
export struct DataBackupScreen {
  @Provide('etaSummaryTitleLine200') private summaryTitleLine:number=38;
  @Provide('pangSettingsRows49') private useSettingsRows:boolean=true;
  @State private viewportWidth:number=0;
  @Prop state:ShellState=emptyShellState();
  @Prop pickerEnabled:boolean=false;
  controller:FoundationController|undefined=undefined;
  @State private section:DataBackupSection='home';
  @State private password:string='';
  @State private repeat:string='';
  @State private working:boolean=false;
  @State private externalActive:boolean=false;
  @State private viewport:number=0;
  @State private known:number=0;
  @State private restoreGuide:boolean=false;
  @State private preview:BackupInventory|null=null;
  @State private skipped:BackupIssue[]=[];
  @State @Watch('noticeChanged') private notice:ResourceStr='';
  private noticeTimer:number=-1;
  private noticeVisible:boolean=false;
  private bytes:Uint8Array|null=null;
  private plan:BackupPlan|null=null;
  private epoch:number=0;
  private childCanLeave:(()=>boolean)|null=null;
  private mounted:boolean=false;
  private noticeChanged():void{
    if(this.notice==='')this.known=0;
    this.scheduleNotice();
  }
  private scheduleNotice():void{
    clearTimeout(this.noticeTimer);
    if(this.noticeVisible&&this.mounted&&this.notice!==''&&this.section==='home'){
      const duration=backupNoticeDuration(this.typeScale(),()=>accessibility.isScreenReaderOpenSync());
      this.noticeTimer=setTimeout(()=>{
        if(this.mounted&&this.noticeVisible&&this.section==='home')this.notice='';
      },duration);
    }
  }
  private active():boolean {
    const stack=this.controller?.navigation.linePages.snapshot();
    if(!this.mounted||!stack||stack.length===0)return false;
    return stack[stack.length-1].name==='DataBackup';
  }
  aboutToAppear():void{
    this.mounted=true;
    this.controller?.navigation.linePages.onBack(()=>this.consumeChildBack());
  }
  aboutToDisappear():void{
    if(this.active())this.controller?.navigation.linePages.onBack(null);
    clearTimeout(this.noticeTimer);
    this.mounted=false;this.noticeVisible=false;this.reset();this.childCanLeave=null;this.section='home';
  }
  private consumeChildBack():boolean{
    if(this.working||this.externalActive)return true;
    if(!this.active()||this.section==='home')return false;
    if(this.childCanLeave&&!this.childCanLeave())return true;
    this.reset();this.childCanLeave=null;this.section='home';return true;
  }
  private back():void{
    if(!this.consumeChildBack())this.controller?.back();
  }
  private canOpen(section:DataBackupSection):boolean{
    return this.state.ready&&!this.state.busy&&!this.working&&!this.externalActive&&this.section==='home'&&
      (section!=='import'||!!this.controller?.ports.chats.selectedId);
  }
  private open(section:DataBackupSection):void{
    if(!this.active())return;
    if(!this.canOpen(section)){
      this.notice=$r('app.string.data_backup_failed');return;
    }
    this.notice='';this.skipped=[];this.section=section;
  }
  private attachImportBack(check:()=>boolean):()=>void{
    if(!this.active()||this.section!=='import')return ()=>{};
    this.childCanLeave=check;
    return ()=>{if(this.childCanLeave===check)this.childCanLeave=null;};
  }
  private reset():void{
    const epoch=++this.epoch,plan=this.plan;
    this.bytes?.fill(0);this.bytes=null;this.preview=null;
    this.plan=null;this.skipped=[];this.password='';this.repeat='';this.notice='';
    if(plan)void discardBackupPreview(plan).catch(()=>{
      if(this.epoch===epoch&&this.active()&&this.section==='home'){
        this.notice=$r('app.string.pang_backup_cancel_cleanup_failed');
      }
    });
  }
  private failure(error:Error):Resource{
    if(error?.message===BODY_FAILURE)return $r('app.string.pang_backup_body_invalid');
    if(error?.message===OVERRIDE_FAILURE)return $r('app.string.pang_backup_model_incompatible');
    switch(backupFailure(error)){
      case 'space':return $r('app.string.pang_backup_no_space');
      case 'version':return $r('app.string.pang_backup_new_version');
      case 'format':return $r('app.string.pang_backup_bad_file');
      case 'changed':return $r('app.string.pang_backup_changed');
      case 'size':return $r('app.string.pang_backup_oversize');
      case 'read':return $r('app.string.data_backup_file_open_failed');
      case 'write':return $r('app.string.pang_backup_write_failed');
      case 'image':return $r('app.string.pang_backup_image_failed');
      case 'collision':return $r('app.string.pang_backup_attachment_exists');
      case 'verify':return $r('app.string.pang_backup_verify_failed');
      case 'cleanup':return $r('app.string.pang_backup_cleanup_failed');
      case 'active':return $r('app.string.ui_misc_backup_stop_active_runs');
      case 'runtime':return $r('app.string.ui_misc_backup_runtime_unavailable');
      case 'persistence':return $r('app.string.ui_misc_backup_wait_persistence');
      case 'busy':return $r('app.string.pang_backup_busy');
      case 'unlock':return $r('app.string.backup_encryption_unreadable');
      case 'crypto':return $r('app.string.pang_backup_crypto_unavailable');
      default:return $r('app.string.data_backup_failed');
    }
  }
  private async inspect(select:boolean):Promise<void>{
    const controller=this.controller,port=controller?.ports.backup;
    if(!controller||!port||!this.active()||this.working)return;
    const epoch=++this.epoch;
    this.restoreGuide=false;
    this.working=true;this.notice='';this.skipped=[];
    try{
      const bytes=select?await port.choose():this.bytes;
      if(!bytes||epoch!==this.epoch||!this.active())return;
      if(select&&isEncryptedBackup(bytes)){
        if(bytes[8]!==1){this.notice=$r('app.string.backup_encryption_version');return;}
        this.bytes=bytes;this.section='unlock';return;
      }
      let plan:BackupPlan;
      if(port.preview)plan=await port.preview(bytes,this.password,()=>controller.ports.uuid());
      else if(port.open)plan=prepareAndroidBackup(await port.open(bytes,this.password),()=>controller.ports.uuid());
      else throw Error('BACKUP_UNAVAILABLE');
      bytes.fill(0);this.bytes=null;
      if(epoch!==this.epoch||!this.active()){
        await discardBackupPreview(plan);return;
      }
      this.password='';
      this.plan=plan;this.skipped=plan.skipped||[];this.preview=plan.inventory;this.section='confirm';
    }catch(error){
      if(epoch===this.epoch){
        this.password='';
        if(!this.bytes)this.section='home';
        this.notice=this.failure(error as Error);
      }
    }finally{if(epoch===this.epoch)this.working=false;}
  }
  private async commit():Promise<void>{
    const controller=this.controller,port=controller?.ports.backup;
    if(!controller||!port||!this.active()||this.working)return;
    const epoch=++this.epoch;
    let message:ResourceStr='';
    let report:BackupIssue[]=[];
    this.working=true;
    try{
      if(this.section==='confirm'&&this.plan){
        const plan=this.plan,counts=plan.inventory.counts,imported=plan.chats.conversations.length;
        this.plan=null;
        try{await controller.applyAndroidBackup(plan);}
        finally{plan.secrets.clear();await plan.files?.discard();}
        if(this.active()&&this.epoch===epoch)this.restoreGuide=true;
        report=plan.skipped||[];
        message=$r('app.string.data_backup_imported',imported,counts.providers||0);
      }else if(this.section==='plain'||this.section==='protect'){
        if(this.section==='protect'&&(!this.password||this.password!==this.repeat))return;
        const pending=controller.ports.chats.prepareSnapshot();
        if(pending)await pending;
        const chats=controller.ports.chats.snapshot(),profiles=controller.ports.profiles.document;
        if(await port.save(chats,profiles,this.password,controller.ports.subagents?.snapshot()))message=$r('app.string.data_backup_exported',chats.conversations.length,profiles.profiles.length);
      }
    }catch(error){message=this.failure(error as Error);}
    finally{
      if(this.epoch===epoch){this.reset();this.working=false;this.section='home';this.notice=message;this.skipped=report;}
    }
  }
  private groups():IssueGroup[]{
    const grouped=new Map<SkipKind,number[]>();
    for(const issue of this.skipped){
      const rows=grouped.get(issue.kind)||[];
      rows.push(issue.index);grouped.set(issue.kind,rows);
    }
    const result:IssueGroup[]=[];
    grouped.forEach((indices:number[],key:SkipKind)=>{
      result.push({kind:key,rows:indices.join(', ')});
    });
    return result;
  }
  private issueLabel(kind:SkipKind):Resource{
    switch(kind){
      case 'provider':return $r('app.string.pang_skip_provider');
      case 'model':return $r('app.string.pang_skip_model');
      case 'project':return $r('app.string.pang_skip_project');
      case 'conversation':return $r('app.string.pang_skip_conversation');
      case 'message':return $r('app.string.pang_skip_message');
      case 'attachment':return $r('app.string.pang_skip_attachment');
      case 'avatar':return $r('app.string.pang_skip_avatar');
      case 'checkpoint':return $r('app.string.pang_skip_checkpoint');
      case 'role':return $r('app.string.pang_skip_role');
      case 'persona':return $r('app.string.pang_skip_persona');
      case 'memory':return $r('app.string.pang_skip_memory');
      case 'settings':return $r('app.string.pang_skip_settings');
      case 'selection':return $r('app.string.pang_skip_selection');
      case 'revision':return $r('app.string.pang_skip_revision');
      default:return $r('app.string.pang_skip_settings');
    }
  }
  @Builder private report(){
    if(this.skipped.length>0){
      Text($r('app.string.pang_skipped_items')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary'))
      ForEach(this.groups(),(item:IssueGroup)=>{
        Row({space:S.Md}){
          Text(this.issueLabel(item.kind)).fontSize(T.Footnote).fontColor($r('app.color.pang_text_primary'))
          Text(item.rows).layoutWeight(1).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
        }.width('100%')
      },(item:IssueGroup)=>item.kind)
    }
  }
  @Builder private counts(){
    if(this.preview!==null){
      Row(){Text($r('app.string.pang_backup_inventory_conversations'));Blank();Text(String(this.preview.counts.conversations||0))}.width('100%')
      Row(){Text($r('app.string.pang_backup_inventory_messages'));Blank();Text(String(this.preview.counts.records||0))}.width('100%')
      Row(){Text($r('app.string.pang_backup_inventory_projects'));Blank();Text(String(this.preview.counts.projects||0))}.width('100%')
      Row(){Text($r('app.string.pang_backup_inventory_providers'));Blank();Text(String(this.preview.counts.providers||0))}.width('100%')
      Row(){Text($r('app.string.pang_backup_inventory_models'));Blank();Text(String(this.preview.counts.models||0))}.width('100%')
      Row(){Text($r('app.string.pang_skip_checkpoint'));Blank();Text(String(this.preview.counts.checkpoints||0))}.width('100%')
      Row(){Text($r('app.string.pang_backup_inventory_characters'));Blank();Text(String(this.preview.counts.characters||0))}.width('100%')
    }
  }
  private passwordVisible():boolean{
    return !this.working&&(this.section==='protect'||this.section==='unlock');
  }
  private canSubmitPassword():boolean{
    const port=this.controller?.ports.backup;
    return this.passwordVisible()&&!!port&&this.password.length>0&&
      (this.section==='unlock'||(port.protectedExport!==false&&this.password===this.repeat));
  }
  private submitPassword():void{
    if(!this.canSubmitPassword())return;
    if(this.section==='unlock')void this.inspect(false);
    else void this.commit();
  }
  private typeScale():number{
    const ui=this.getUIContext(),scale=ui.px2vp(ui.fp2px(16))/16;
    return Number.isFinite(scale)&&scale>0?scale:1;
  }
  private scaledText(size:number):string{
    return homeTextLength(size,size,this.typeScale());
  }
  private fieldHeight():number{
    // The one-line EtaTextField is 57dp normally and 75dp at 200%.
    return S.Jumbo+D.Dp1+D.Dp18*Math.max(0,this.typeScale()-1);
  }
  // At 200% Text and the native password editor use opposite baseline
  // adjustments. Keep the measured 57/75dp fields and their hit regions fixed.
  private labelShift():number{
    return D.Dp2*homeSpacing(this.typeScale());
  }
  private fieldPadding():Padding{
    const shift=this.labelShift();
    return {left:S.Lg,right:S.Lg,top:S.Md+shift,bottom:S.Md-shift};
  }
  private feedbackHeight():number{
    const ui=this.getUIContext();
    return Math.max(S.Xxl,ui.px2vp(ui.fp2px(T.Caption)));
  }
  @Builder private passwordHeading(){
    Row({space:S.Sm}){
      Button({type:ButtonType.Normal}){
        Text($r('app.string.action_cancel')).fontSize(this.scaledText(T.Body)).lineHeight(T.HeadlineLineHeight+'fp').fontColor($r('app.color.pang_text_primary'))
      }.id('pang-backup-cancel').backgroundColor(Color.Transparent).borderRadius(R.Sm)
        .padding({left:S.Sm,right:S.Sm,top:D.Dp10,bottom:D.Dp10})
        .constraintSize({minHeight:D.Dp44,minWidth:D.Dp44,maxWidth:'28%'})
        .accessibilityText($r('app.string.action_cancel')).onClick(()=>this.back())
      Text(this.section==='protect'?$r('app.string.backup_encrypted_export'):$r('app.string.data_backup_import_confirm_title'))
        .fontSize(this.scaledText(T.Headline)).lineHeight(T.HeadlineLineHeight+'fp').fontWeight(FontWeight.Medium).fontColor($r('app.color.pang_text_primary'))
        .layoutWeight(1).textAlign(TextAlign.Center)
      // EtaSheetTextAction uses the tertiary ink once. A native disabled
      // Button dims that ink a second time, even with a transparent fill.
      Stack(){
        Text(this.section==='protect'?$r('app.string.action_export'):$r('app.string.action_import'))
          .fontSize(this.scaledText(T.Body)).lineHeight(T.HeadlineLineHeight+'fp').fontWeight(FontWeight.Medium)
          .fontColor(!this.canSubmitPassword()?$r('app.color.pang_text_tertiary'):this.section==='protect'?
            $r('app.color.pang_text_primary'):$r('app.color.pang_danger'))
      }.id('pang-backup-accept').backgroundColor(Color.Transparent).borderRadius(R.Sm)
        .accessibilityGroup(true).accessibilityRole(AccessibilityRoleType.BUTTON)
        .focusable(this.canSubmitPassword()).enabled(this.canSubmitPassword())
        .padding({left:S.Sm,right:S.Sm,top:D.Dp10,bottom:D.Dp10})
        .constraintSize({minHeight:D.Dp44,minWidth:D.Dp44,maxWidth:'28%'})
        .accessibilityText(this.section==='protect'?$r('app.string.action_export'):$r('app.string.action_import'))
        .onClick(()=>this.submitPassword())
    }.width('100%').constraintSize({minHeight:D.Dp44}).offset({y:-this.labelShift()})
  }
  @Builder private passwordBody(){
    Column({space:S.Sm}){
      Text(this.section==='protect'?$r('app.string.backup_password_keep'):$r('app.string.data_backup_import_confirm_summary'))
        .fontSize(this.scaledText(T.Subhead)).fontColor($r('app.color.pang_text_secondary')).textAlign(TextAlign.Center)
        .lineHeight(scaledTextLength(T.CalloutLineHeight,T.CalloutLineHeight,this.typeScale(),36))
      TextInput({text:this.password,placeholder:$r('app.string.backup_password')}).type(InputType.Password).showPasswordIcon(false).enableAutoFill(false)
        .id('pang-backup-password').accessibilityText($r('app.string.backup_password')).onChange((value:string)=>{this.password=value;})
        .fontSize(this.scaledText(T.Body)).placeholderFont({size:this.scaledText(T.Body)})
        .placeholderColor($r('app.color.pang_text_tertiary')).padding(this.fieldPadding())
        .backgroundColor($r('app.color.pang_control_fill')).borderRadius(R.Md).constraintSize({minHeight:this.fieldHeight()})
      if(this.section==='protect'){
        Column(){
          TextInput({text:this.repeat,placeholder:$r('app.string.backup_password_repeat')}).type(InputType.Password).showPasswordIcon(false).enableAutoFill(false)
            .id('pang-backup-repeat').accessibilityText($r('app.string.backup_password_repeat')).onChange((value:string)=>{this.repeat=value;})
            .fontSize(this.scaledText(T.Body)).placeholderFont({size:this.scaledText(T.Body)})
            .placeholderColor($r('app.color.pang_text_tertiary')).padding(this.fieldPadding())
            .backgroundColor($r('app.color.pang_control_fill')).borderRadius(R.Md).constraintSize({minHeight:this.fieldHeight()})
          // Keep both input baselines fixed when the second password changes.
          Text(this.repeat.length>0&&this.repeat!==this.password?$r('app.string.backup_password_mismatch'):' ')
            .width('100%').fontSize(T.Caption).lineHeight(this.feedbackHeight()+'vp').textAlign(TextAlign.Center)
            .fontColor($r('app.color.miuix_error')).accessibilityLevel(this.repeat.length>0&&this.repeat!==this.password?'auto':'no')
        }.width('100%')
      }
      if(this.notice!==''){Text(this.notice).fontSize(T.Subhead).fontColor($r('app.color.miuix_error'))}
    }.id('pang-backup-password-body').width('100%').padding({top:D.Dp18,bottom:this.section==='protect'?0:S.Xxl})
  }

  // EtaSheet.kt uses a 600dp outer width, 8dp outside and 16dp inside.
  // Keep the system sheet for keyboard avoidance and the actual swipe-to-dismiss gesture.
  @Builder private passwordSheet(){
    Column(){
      Column(){
        Stack(){
          Row().width(S.Huge).height(S.Xs).borderRadius(S.Xxs).backgroundColor($r('app.color.pang_outline_strong'))
        }.width('100%').height(S.Xxl).accessibilityLevel('no')
        this.passwordHeading()
        this.passwordBody()
      }.width('100%').padding({left:S.Lg,right:S.Lg})
        .backgroundColor($r('app.color.pang_surface_raised')).borderRadius(R.Xl).clip(true)
    }.width('100%').padding({bottom:S.Sm})
  }
  @Builder private transfer(){
    Text(this.section==='plain'?$r('app.string.data_backup_export'):$r('app.string.data_backup_import_confirm_title'))
      .fontSize(T.Title3).fontColor($r('app.color.pang_text_primary'))
    if(this.section==='confirm'){
      this.counts()
      if(this.plan?.subagents){
        Text($r('app.string.pang_restore_children')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
      }
      Text($r('app.string.pang_restore_scope')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary'))
      Text($r('app.string.data_backup_import_confirm_summary')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
    }else if(this.section==='plain'){
      Text($r('app.string.data_backup_warning_summary')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
      Text($r('app.string.pang_export_scope')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary'))
    }
    MiuixDialogActions({
      confirmId:'pang-backup-accept',cancelId:'pang-backup-cancel',
      confirmText:this.section==='plain'?$r('app.string.action_export'):$r('app.string.action_import'),
      confirmEnabled:!!this.controller?.ports.backup&&(this.section==='confirm'||this.section==='plain'),
      destructive:this.section==='confirm',onCancel:()=>this.back(),onConfirm:()=>{void this.commit();}
    })
  }
  @Builder private warning(){
    Column({space:S.Xs}){
      Text($r('app.string.data_backup_warning_title')).fontSize(this.scaledText(T.RowTitle)).lineHeight(T.RowTitleLineHeight+'fp')
        .fontColor($r('app.color.pang_text_primary')).width('100%')
      Text($r('app.string.data_backup_warning_summary')).fontSize(this.scaledText(T.Footnote)).lineHeight(T.FootnoteLineHeight+'fp')
        .fontColor($r('app.color.pang_text_secondary')).width('100%')
    }.width('100%').padding({left:S.Lg,right:S.Lg,top:S.Md,bottom:S.Md}).accessibilityGroup(true)
  }
  @Builder private icon(resource:Resource){
    Image(resource).width(S.Xxl).height(S.Xxl).fillColor($r('app.color.pang_text_primary')).accessibilityLevel('no')
  }
  // ArkUI requires custom component construction inside a compiled @Builder,
  // as in ModelPresetsScreen and PangSettingsHome; ordinary nested callbacks
  // otherwise execute struct classes as functions in the preview/runtime.
  @Builder private rows(){
    Column({space:D.Dp1}){
      EtaArrowPreference({controlId:'pang-backup-protect',title:$r('app.string.backup_encrypted_export'),
        hasLeading:true,startAction:()=>{this.icon($r('app.media.pang_symbol_lock'));},
        summary:$r('app.string.backup_encrypted_export_summary'),isEnabled:this.canOpen('protect'),onAction:()=>this.open('protect')})
      EtaPreferenceDivider()
      EtaArrowPreference({controlId:'pang-backup-plain',title:$r('app.string.data_backup_export'),
        hasLeading:true,startAction:()=>{this.icon($r('app.media.pang_symbol_download'));},
        summary:$r('app.string.data_backup_export_summary'),isEnabled:this.canOpen('plain'),onAction:()=>this.open('plain')})
      EtaPreferenceDivider()
      EtaArrowPreference({controlId:'pang-backup-open',title:$r('app.string.data_backup_import'),
        hasLeading:true,startAction:()=>{this.icon($r('app.media.pang_symbol_description'));},
        summary:$r('app.string.data_backup_import_summary'),isEnabled:this.canOpen('home')&&!!this.controller?.ports.backup,onAction:()=>{void this.inspect(true);}})
      EtaPreferenceDivider()
      ExternalChatPreviewSheet({controller:this.controller,available:this.canOpen('home'),viewport:this.viewport,
        onActive:(active:boolean)=>{this.externalActive=active;this.known=0;this.notice='';},
        onReceipt:(imported:number,known:number)=>{
          this.known=known;this.notice=$r('app.plural.external_chat_import_done',imported,imported);
        }})
      EtaPreferenceDivider()
      EtaArrowPreference({controlId:'pang-data-backup-inventory',title:$r('app.string.pang_backup_inventory_title'),
        hasLeading:true,startAction:()=>{this.icon($r('app.media.ic_rounded_manage_search'));},
        summary:$r('app.string.pang_inventory_row_summary'),isEnabled:this.canOpen('inventory'),onAction:()=>this.open('inventory')})
      EtaPreferenceDivider()
      EtaArrowPreference({controlId:'pang-data-backup-import',title:$r('app.string.pang_import_title'),
        hasLeading:true,startAction:()=>{this.icon($r('app.media.pang_symbol_chat'));},
        summary:$r('app.string.pang_import_row_summary'),isEnabled:this.canOpen('import'),onAction:()=>this.open('import')})
    }.width('100%')
  }
  // EtaToast.kt uses an elevated capsule on top of the existing page. Keep
  // the action rows mounted during I/O and let canOpen disable each one.
  @Builder private result(){
    if(this.working||(this.notice!==''&&!this.passwordVisible())){
      Column(){
        Stack({alignContent:Alignment.Start}){
          if(this.working){
            LoadingProgress().width(D.Dp16).height(D.Dp16).color($r('app.color.pang_accent')).accessibilityLevel('no')
          }else{
            Image($r('app.media.pang_paw')).width(D.Dp16).height(D.Dp16).objectFit(ImageFit.Contain).accessibilityLevel('no')
          }
          Text(){
            Span(this.working?$r('app.string.data_backup_working'):this.notice)
            if(!this.working&&this.known>0){Span($r('app.string.external_chat_import_known',this.known))}
          }.fontSize(T.Subhead)
            .fontColor($r('app.color.pang_text_primary')).padding({left:D.Dp26})
        }.id('pang-backup-result').constraintSize({minHeight:D.Dp44,maxWidth:'100%'})
          .onVisibleAreaChange([0.9],(visible:boolean)=>{
            this.noticeVisible=visible;
            this.scheduleNotice();
          })
          .padding({left:D.Dp14,right:D.Dp16,top:D.Dp10,bottom:D.Dp10}).borderRadius(R.Xl)
          .backgroundColor($r('app.color.pang_surface_raised')).shadow({radius:S.Sm,color:$r('app.color.eta_input_shadow')})
      }.width('100%').constraintSize({maxWidth:S.ConversationMaxWidth}).padding({left:S.Lg,right:S.Lg,top:S.Sm})
        .hitTestBehavior(HitTestMode.None)
        .transition(TransitionEffect.asymmetric(
          TransitionEffect.opacity(0).combine(TransitionEffect.translate({y:'-100%'})).animation({duration:300,curve:Curve.FastOutSlowIn}),
          TransitionEffect.opacity(0).combine(TransitionEffect.translate({y:'-100%'})).animation({duration:200,curve:Curve.FastOutSlowIn})))
    }
  }
  @Builder private guide(){
    EtaPreferenceRow({controlId:'backup-review-heading',title:$r('app.string.backup_restore_complete'),
      summary:$r('app.string.pang49_backup_restore_device_summary')})
    EtaPreferenceDivider({hasLeading:false})
    EtaArrowPreference({controlId:'backup-review-device',title:$r('app.string.backup_review_device'),
      onAction:()=>{this.controller?.openLinePage('Permissions');}})
    EtaPreferenceDivider({hasLeading:false})
    EtaPreferenceRow({controlId:'backup-review-done',title:$r('app.string.action_done'),
      onAction:()=>{this.restoreGuide=false;}})
  }
  @Builder private content(){
    Column(){
      if(this.working||this.section==='home'||this.passwordVisible()){
        if(this.restoreGuide&&this.section==='home'&&!this.working){
          EtaPreferenceGroup({content:()=>{this.guide();}})
        }
        EtaPreferenceGroup({content:()=>{this.warning();}}).margin({bottom:D.Dp1-S.Sm})
        EtaPreferenceGroupTitle({title:$r('app.string.data_backup_actions')})
        EtaPreferenceGroup({content:()=>{this.rows();}})
        Column({space:S.Sm}){
          Text($r('app.string.pang_export_scope')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
          Text($r('app.string.pang_transfer_limits')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).width('100%')
        }.width('100%').padding({left:S.Xxxl,right:S.Xxxl})
      }else{
        Column({space:S.Md}){this.transfer()}.width('100%').padding(S.Lg)
      }
      if(!this.working){this.report()}
    }.width('100%').padding({top:D.Dp10,bottom:S.Lg})
  }
  build(){
    if(this.section==='inventory'){
      PangBackupInventoryScreen({pickerEnabled:this.pickerEnabled&&this.state.ready,onBack:()=>this.back()})
    }else if(this.section==='import'){
      LocalConversationImportScreen({state:this.state,controller:this.controller,onBack:()=>this.back(),
        attachCanLeave:(check:()=>boolean)=>this.attachImportBack(check)})
    }else{
      MiuixScaffoldPage({title:$r('app.string.data_backup_title'),alignContentTop:true,headlineAfterTitle:true,blurEnabled:this.state.appearance.blurEnabled,
        progressiveBlur:this.state.appearance.topBarBlurStyle==='progressive',content:()=>{this.content();},
        overlayContent:()=>{this.result();},onBack:()=>this.back()})
        .onAreaChange((_before,area)=>{
          const w=Number(area.width),h=Number(area.height);
          if(w>S.Lg&&Number.isFinite(w)&&w!==this.viewportWidth)this.viewportWidth=w;
          if(h>0&&Number.isFinite(h)&&h!==this.viewport)this.viewport=h;
        })
        .bindSheet(this.passwordVisible(),this.passwordSheet,{
          // The transparent native host also clips the top corners. Match
          // EtaSheet's 28dp surface radius instead of the larger system default.
          height:SheetSize.FIT_CONTENT,showClose:false,dragBar:false,radius:LengthMetrics.vp(R.Xl),
          width:this.viewportWidth?Math.min(S.ExpandedBreakpoint,this.viewportWidth)-S.Lg:undefined,
          backgroundColor:Color.Transparent,keyboardAvoidMode:SheetKeyboardAvoidMode.TRANSLATE_AND_SCROLL,
          onWillDismiss:(action:DismissSheetAction)=>{
            if(!this.working){
              if(this.passwordVisible())this.consumeChildBack();
              action.dismiss();
            }
          }
        })
    }
  }
}
