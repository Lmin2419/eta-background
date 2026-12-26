// Local PANG backup inventory: metadata only, explicitly no restoration.
import { common } from '@kit.AbilityKit';
import { BackupInventory, BackupInventoryResult, BackupFailure } from '../../core/import/backupInventory';
import { chooseLocalBackupInventory } from '../../platform/LocalBackupInventoryPicker';
import { PangSpacing as S, PangShapes as R, PangTypography as T } from '../../core/eta/pangTokens';
import { MiuixScaffoldPage } from '../eta/components/MiuixScaffoldPage';

@Component
export struct PangBackupInventoryScreen {
  // Native root enables only on the real app route; Preview remains unavailable.
  @Prop pickerEnabled:boolean=false;
  onBack:()=>void=()=>{};
  @State private result:BackupInventoryResult|null=null;
  @State private reading:boolean=false;
  @State private cancelled:boolean=false;
  private generation:number=0;
  private disposed:boolean=false;
  aboutToAppear():void{this.disposed=false;}
  aboutToDisappear():void{this.disposed=true;this.generation++;this.result=null;}
  private current(token:number):boolean{return !this.disposed&&this.generation===token;}
  private async choose():Promise<void>{
    if(!this.pickerEnabled||this.reading||this.disposed)return;
    this.result=null;this.cancelled=false;this.reading=true;const token=++this.generation;
    try{
      const result=await chooseLocalBackupInventory(this.getUIContext().getHostContext() as common.UIAbilityContext,()=>this.current(token));
      if(this.current(token)){this.result=result;this.cancelled=result===null;}
    }catch(_){if(this.current(token))this.result={status:'invalid'};}
    finally{if(this.current(token))this.reading=false;}
  }
  private failure(status:BackupFailure):Resource{
    switch(status){
      case 'encrypted':return $r('app.string.pang_backup_inventory_encrypted');
      case 'archive':return $r('app.string.pang_backup_inventory_archive');
      case 'too-large':return $r('app.string.pang_backup_inventory_too_large');
      case 'unsupported':return $r('app.string.pang_backup_inventory_unsupported');
      default:return $r('app.string.pang_backup_inventory_invalid');
    }
  }
  @Builder private count(label:Resource,value:number|null){
    Column({space:S.Xs}){
      Text(label).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
      if(value===null){Text($r('app.string.pang_backup_inventory_unknown')).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))}
      else{Text(String(value)).fontSize(T.Headline).fontColor($r('app.color.pang_text_primary'))}
    }.width('100%').alignItems(HorizontalAlign.Start)
  }
  @Builder private metadata(data:BackupInventory){
    Column({space:S.Md}){
      Text(data.source==='pang'?$r('app.string.pang_backup_inventory_android'):$r('app.string.pang_backup_inventory_harmony'))
        .fontSize(T.Title2).fontColor($r('app.color.pang_text_primary'))
      Text($r('app.string.pang_backup_inventory_schema',data.schema)).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary'))
      this.count($r('app.string.pang_backup_inventory_conversations'),data.counts.conversations)
      this.count(data.source==='pang'?$r('app.string.pang_backup_inventory_messages'):$r('app.string.pang_backup_inventory_turns'),data.counts.records)
      this.count($r('app.string.pang_backup_inventory_projects'),data.counts.projects)
      this.count($r('app.string.pang_backup_inventory_providers'),data.counts.providers)
      this.count($r('app.string.pang_backup_inventory_models'),data.counts.models)
      this.count($r('app.string.pang_backup_inventory_checkpoints'),data.counts.checkpoints)
      this.count($r('app.string.pang_backup_inventory_characters'),data.counts.characters)
      this.count($r('app.string.pang_backup_inventory_assets'),data.counts.assets)
      this.count($r('app.string.pang_backup_inventory_workspace'),data.counts.workspaceFiles)
      this.count($r('app.string.pang_backup_inventory_crc_bytes'),data.counts.verifiedWorkspaceBytes)
    }.padding(S.Lg).width('100%').alignItems(HorizontalAlign.Start).borderRadius(R.Lg).backgroundColor($r('app.color.pang_surface'))
  }
  @Builder private content(){
    Column({space:S.Md}){
      Text($r('app.string.pang_backup_inventory_scope')).fontSize(T.Body).fontColor($r('app.color.pang_text_primary'))
      Text($r('app.string.pang_backup_inventory_limit')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
      Button($r('app.string.pang_backup_inventory_choose')).fontSize(T.Body).constraintSize({minHeight:S.MinTouchTarget})
        .fontColor($r('app.color.pang_on_primary_button')).backgroundColor($r('app.color.pang_primary_button'))
        .enabled(this.pickerEnabled&&!this.reading).onClick(()=>{void this.choose();})
      if(!this.pickerEnabled){Text($r('app.string.pang_backup_inventory_unavailable')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))}
      if(this.reading){Text($r('app.string.pang_backup_inventory_reading')).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary'))}
      if(this.cancelled){Text($r('app.string.pang_backup_inventory_cancelled')).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary'))}
      if(this.result!==null){
        if(this.result.status==='metadata'){this.metadata(this.result)}
        else{Text(this.failure(this.result.status)).fontSize(T.Body).fontColor($r('app.color.pang_text_secondary'))}
      }
    }.width('100%').alignItems(HorizontalAlign.Start).padding(S.Lg)
  }
  build(){MiuixScaffoldPage({title:$r('app.string.pang_backup_inventory_title'),alignContentTop:true,onBack:this.onBack,content:()=>{this.content();}})}
}
