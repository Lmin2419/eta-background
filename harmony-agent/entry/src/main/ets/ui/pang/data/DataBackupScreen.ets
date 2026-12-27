// Ported page entry from app/src/main/kotlin/io/github/mangi/eta/ui/screens/backup/DataBackupScreen.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { BackupPlan, prepareAndroidBackup } from '../../../core/pang/data/androidBackup';
import { BODY_FAILURE, OVERRIDE_FAILURE } from '../../../core/pang/data/androidModelFields';
import { isEncryptedBackup } from '../../../core/pang/data/backupEncryption';
import { BackupInventory } from '../../../core/import/backupInventory';
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { PangSpacing as S } from '../../../core/eta/pangTokens';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaArrowPreference, EtaPreference } from '../../eta/components/EtaPreferenceRow';
import { EtaPreferenceGroup, EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { PangBackupInventoryScreen } from '../../harmony/PangBackupInventoryScreen';
import { LocalConversationImportScreen } from '../../eta/pages/import/LocalConversationImportScreen';

type DataBackupSection='home'|'inventory'|'import'|'plain'|'protect'|'unlock'|'confirm';
@Component
export struct DataBackupScreen {
  @Prop state:ShellState=emptyShellState();
  @Prop pickerEnabled:boolean=false;
  controller:FoundationController|undefined=undefined;
  @State private section:DataBackupSection='home';
  @State private password:string='';
  @State private repeat:string='';
  @State private working:boolean=false;
  @State private preview:BackupInventory|null=null;
  @State private notice:ResourceStr='';
  private bytes:Uint8Array|null=null;
  private plan:BackupPlan|null=null;
  private epoch:number=0;
  private childCanLeave:(()=>boolean)|null=null;
  private mounted:boolean=false;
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
    this.mounted=false;this.reset();this.childCanLeave=null;this.section='home';
  }
  private consumeChildBack():boolean{
    if(this.working)return true;
    if(!this.active()||this.section==='home')return false;
    if(this.childCanLeave&&!this.childCanLeave())return true;
    this.reset();this.childCanLeave=null;this.section='home';return true;
  }
  private back():void{
    if(!this.consumeChildBack())this.controller?.back();
  }
  private open(section:DataBackupSection):void{
    if(!this.active()||!this.state.ready||this.state.busy||this.section!=='home')return;
    if(section==='import'&&!this.controller?.ports.chats.selectedId)return;
    this.notice='';this.section=section;
  }
  private attachImportBack(check:()=>boolean):()=>void{
    if(!this.active()||this.section!=='import')return ()=>{};
    this.childCanLeave=check;
    return ()=>{if(this.childCanLeave===check)this.childCanLeave=null;};
  }
  private reset():void{
    this.epoch++;this.bytes?.fill(0);this.bytes=null;this.preview=null;
    this.plan?.secrets.clear();this.plan=null;this.password='';this.repeat='';this.notice='';
  }
  private failure(error:Error):Resource{
    if(error?.message===BODY_FAILURE)return $r('app.string.pang_backup_body_invalid');
    if(error?.message===OVERRIDE_FAILURE)return $r('app.string.pang_backup_model_incompatible');
    return $r('app.string.data_backup_failed');
  }
  private async inspect(select:boolean):Promise<void>{
    const controller=this.controller,port=controller?.ports.backup;
    if(!controller||!port||!this.active()||this.working)return;
    const epoch=++this.epoch;
    this.working=true;this.notice='';
    try{
      const bytes=select?await port.choose():this.bytes;
      if(!bytes||epoch!==this.epoch||!this.active())return;
      if(select&&isEncryptedBackup(bytes)){
        if(bytes[8]!==1){this.notice=$r('app.string.backup_encryption_version');return;}
        this.bytes=bytes;this.section='unlock';return;
      }
      const raw=await port.open(bytes,this.password);
      bytes.fill(0);this.bytes=null;
      if(epoch!==this.epoch||!this.active())return;
      this.password='';
      const plan=prepareAndroidBackup(raw,()=>controller.ports.uuid());
      this.plan=plan;this.preview=plan.inventory;this.section='confirm';
    }catch(error){
      if(epoch===this.epoch){
        this.password='';
        if(this.bytes)this.notice=$r('app.string.backup_encryption_unreadable');
        else{this.section='home';this.notice=this.failure(error as Error);}
      }
    }finally{if(epoch===this.epoch)this.working=false;}
  }
  private async commit():Promise<void>{
    const controller=this.controller,port=controller?.ports.backup;
    if(!controller||!port||!this.active()||this.working)return;
    const epoch=++this.epoch;
    let message:ResourceStr='';
    this.working=true;
    try{
      if(this.section==='confirm'&&this.plan){
        const counts=this.plan.inventory.counts,imported=this.plan.chats.conversations.length;
        await controller.applyAndroidBackup(this.plan);
        message=$r('app.string.data_backup_imported',imported,counts.providers||0);
      }else if(this.section==='plain'||this.section==='protect'){
        if(this.section==='protect'&&(!this.password||this.password!==this.repeat))return;
        const chats=controller.ports.chats.snapshot(),profiles=controller.ports.profiles.document;
        if(await port.save(chats,profiles,this.password))message=$r('app.string.data_backup_exported',chats.conversations.length,profiles.profiles.length);
      }
    }catch(error){message=this.failure(error as Error);}
    finally{
      if(this.epoch===epoch){this.reset();this.working=false;this.section='home';this.notice=message;}
    }
  }
  @Builder private counts(){
    if(this.preview!==null){
      Row(){Text($r('app.string.pang_backup_inventory_conversations'));Blank();Text(String(this.preview.counts.conversations||0))}.width('100%')
      Row(){Text($r('app.string.pang_backup_inventory_messages'));Blank();Text(String(this.preview.counts.records||0))}.width('100%')
      Row(){Text($r('app.string.pang_backup_inventory_projects'));Blank();Text(String(this.preview.counts.projects||0))}.width('100%')
      Row(){Text($r('app.string.pang_backup_inventory_providers'));Blank();Text(String(this.preview.counts.providers||0))}.width('100%')
      Row(){Text($r('app.string.pang_backup_inventory_models'));Blank();Text(String(this.preview.counts.models||0))}.width('100%')
      Row(){Text($r('app.string.pang_backup_inventory_characters'));Blank();Text(String(this.preview.counts.characters||0))}.width('100%')
    }
  }
  @Builder private transfer(){
    Text(this.section==='protect'?$r('app.string.backup_encrypted_export'):this.section==='plain'?$r('app.string.data_backup_export'):$r('app.string.data_backup_import_confirm_title'))
      .fontSize(T.Title3).fontColor($r('app.color.pang_text_primary'))
    if(this.section==='confirm'){
      this.counts()
      Text($r('app.string.pang_restore_scope')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary'))
      Text($r('app.string.data_backup_import_confirm_summary')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
    }else if(this.section==='plain'){
      Text($r('app.string.data_backup_warning_summary')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
    }else{
      if(this.section==='protect'){Text($r('app.string.backup_password_keep')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))}
      TextInput({text:this.password,placeholder:$r('app.string.backup_password')}).type(InputType.Password)
        .id('pang-backup-password').onChange((value:string)=>{this.password=value;})
      if(this.section==='protect'){
        TextInput({text:this.repeat,placeholder:$r('app.string.backup_password_repeat')}).type(InputType.Password)
          .id('pang-backup-repeat').onChange((value:string)=>{this.repeat=value;})
        if(this.repeat&&this.repeat!==this.password){Text($r('app.string.backup_password_mismatch')).fontSize(T.Footnote)}
      }
    }
    if(this.section==='protect'||this.section==='plain'){
      Text($r('app.string.pang_export_scope')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_primary'))
    }
    Row({space:S.Md}){
      Button($r('app.string.action_cancel')).layoutWeight(1).onClick(()=>this.back())
      Button(this.section==='plain'||this.section==='protect'?$r('app.string.action_export'):this.section==='unlock'?$r('app.string.action_confirm'):$r('app.string.action_import'))
        .layoutWeight(1).id('pang-backup-accept').enabled(!!this.controller?.ports.backup&&
          (this.section==='confirm'||this.section==='plain'||(this.password.length>0&&(this.section==='unlock'||this.password===this.repeat))))
        .onClick(()=>{if(this.section==='unlock')void this.inspect(false);else void this.commit();})
    }
  }
  // ArkUI requires custom component construction inside a compiled @Builder,
  // as in ModelPresetsScreen and PangSettingsHome; ordinary nested callbacks
  // otherwise execute struct classes as functions in the preview/runtime.
  @Builder private rows(){
    EtaArrowPreference({controlId:'pang-backup-protect',title:$r('app.string.backup_encrypted_export'),
      summary:$r('app.string.backup_encrypted_export_summary'),onAction:()=>this.open('protect')})
    EtaPreferenceDivider()
    EtaArrowPreference({controlId:'pang-backup-plain',title:$r('app.string.data_backup_export'),
      summary:$r('app.string.data_backup_export_summary'),onAction:()=>this.open('plain')})
    EtaPreferenceDivider()
    EtaArrowPreference({controlId:'pang-backup-open',title:$r('app.string.data_backup_import'),
      summary:$r('app.string.data_backup_import_summary'),isEnabled:!!this.controller?.ports.backup,onAction:()=>{void this.inspect(true);}})
    EtaPreferenceDivider()
    EtaArrowPreference({controlId:'pang-data-backup-inventory',title:$r('app.string.pang_backup_inventory_title'),
      summary:$r('app.string.pang_backup_inventory_scope'),onAction:()=>this.open('inventory')})
    if(this.controller?.ports.chats.selectedId){
      EtaPreferenceDivider()
      EtaArrowPreference({controlId:'pang-data-backup-import',title:$r('app.string.pang_import_title'),
        summary:$r('app.string.pang_import_intro'),onAction:()=>this.open('import')})
    }
  }
  @Builder private content(){
    Column({space:S.Md}){
      if(this.notice!==''){Text(this.notice).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))}
      if(this.working){Text($r('app.string.data_backup_working')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))}
      else if(this.section==='home'){
        EtaPreference({title:$r('app.string.data_backup_warning_title'),summary:$r('app.string.data_backup_warning_summary'),isEnabled:false})
        EtaPreferenceGroup({content:()=>{this.rows();}})
        Text($r('app.string.pang_transfer_limits')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
      }else{this.transfer()}
    }.width('100%').padding(S.Lg)
  }
  build(){
    if(this.section==='inventory'){
      PangBackupInventoryScreen({pickerEnabled:this.pickerEnabled&&this.state.ready,onBack:()=>this.back()})
    }else if(this.section==='import'){
      LocalConversationImportScreen({state:this.state,controller:this.controller,onBack:()=>this.back(),
        attachCanLeave:(check:()=>boolean)=>this.attachImportBack(check)})
    }else{
      MiuixScaffoldPage({title:$r('app.string.data_backup_title'),alignContentTop:true,blurEnabled:this.state.appearance.blurEnabled,
        progressiveBlur:this.state.appearance.topBarBlurStyle==='progressive',content:()=>{this.content();},onBack:()=>this.back()})
    }
  }
}
