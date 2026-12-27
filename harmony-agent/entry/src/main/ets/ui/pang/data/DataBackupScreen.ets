// Ported page entry from app/src/main/kotlin/io/github/mangi/eta/ui/screens/backup/DataBackupScreen.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Only currently implemented local actions: read-only backup inventory and explicit text-history import.
// No full backup, encrypted restore, provider credentials, workspace files, or replacement of app state.
import { FoundationController, ShellState, emptyShellState } from '../../../core/foundation/controller';
import { PangSpacing as S } from '../../../core/eta/pangTokens';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaArrowPreference } from '../../eta/components/EtaPreferenceRow';
import { EtaPreferenceGroup, EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { PangBackupInventoryScreen } from '../../harmony/PangBackupInventoryScreen';
import { LocalConversationImportScreen } from '../../eta/pages/import/LocalConversationImportScreen';

type DataBackupSection='home'|'inventory'|'import';
@Component
export struct DataBackupScreen {
  @Prop state:ShellState=emptyShellState();
  @Prop pickerEnabled:boolean=false;
  controller:FoundationController|undefined=undefined;
  @State private section:DataBackupSection='home';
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
    this.mounted=false;this.childCanLeave=null;this.section='home';
  }
  private consumeChildBack():boolean{
    if(!this.active()||this.section==='home')return false;
    if(this.childCanLeave&&!this.childCanLeave())return true;
    this.childCanLeave=null;this.section='home';return true;
  }
  private back():void{
    if(!this.consumeChildBack())this.controller?.back();
  }
  private open(section:DataBackupSection):void{
    if(!this.active()||!this.state.ready||this.state.busy||this.section!=='home')return;
    if(section==='import'&&!this.controller?.ports.chats.selectedId)return;
    this.section=section;
  }
  private attachImportBack(check:()=>boolean):()=>void{
    if(!this.active()||this.section!=='import')return ()=>{};
    this.childCanLeave=check;
    return ()=>{if(this.childCanLeave===check)this.childCanLeave=null;};
  }
  // ArkUI requires custom component construction inside a compiled @Builder,
  // as in ModelPresetsScreen and PangSettingsHome; ordinary nested callbacks
  // otherwise execute struct classes as functions in the preview/runtime.
  @Builder private rows(){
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
      EtaPreferenceGroup({content:()=>{this.rows();}})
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
