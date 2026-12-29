// Ported from ui/TaskEvidenceStorageScreen.kt, DataHeadline.kt, MiuixDialogActions.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { CleanupKind,CleanupSnapshot,StorageRow,UsageBreakdown,emptyCleanup,canClear,breakdown,cleanupSize } from '../../../core/pang/tasks/taskStorage';
import { PangSpacing as S,PangTypography as T,PangShapes as R } from '../../../core/eta/pangTokens';
import { MiuixScaffoldPage } from '../../eta/components/MiuixScaffoldPage';
import { EtaPreferenceDivider } from '../../eta/components/EtaPreferenceStyle';
import { settingText } from '../shell/SettingText';

@CustomDialog
struct StorageConfirmation {
  controller?:CustomDialogController;
  title:ResourceStr='';
  summary:ResourceStr='';
  confirm:()=>void=()=>{};
  @Builder private action(destructive:boolean){
    Button({type:ButtonType.Normal}){
      Text(destructive?$r('app.string.storage_apply'):$r('app.string.action_cancel'))
        .fontSize(T.Body).fontColor(destructive?$r('app.color.pang_danger'):$r('app.color.pang_text_primary'))
        .textAlign(TextAlign.Center).width('100%')
    }.constraintSize({minHeight:50}).layoutWeight(1).backgroundColor($r('app.color.pang_surface_sunken'))
      .padding({top:S.Sm,bottom:S.Sm,left:S.Xs,right:S.Xs}).borderRadius(S.Lg)
      .id(destructive?'cleanup-confirm':'cleanup-cancel')
      .onClick(()=>{this.controller?.close();if(destructive)this.confirm();})
  }
  build(){
    Column(){
    Column({space:S.Xxl}){
      Scroll(){
        Column({space:16}){
          Text(this.title).fontWeight(FontWeight.Bold).fontSize(T.Headline).lineHeight(T.HeadlineLineHeight+'fp')
            .fontColor($r('app.color.pang_text_primary')).textAlign(TextAlign.Center).width('100%')
          Text(this.summary).fontSize(T.Body).lineHeight('25fp').fontColor($r('app.color.pang_text_secondary'))
            .textAlign(TextAlign.Center).width('100%').padding({left:S.Sm,right:S.Sm})
        }.width('100%')
      }.constraintSize({maxHeight:'60%'}).width('100%').scrollBar(BarState.Auto)
      Row({space:S.Md}){this.action(false);this.action(true)}.width('100%')
    }.width('100%').constraintSize({maxWidth:480}).padding({left:S.Xxl,right:S.Xxl,top:S.Xxl,bottom:22})
      .backgroundColor($r('app.color.miuix_surface_container')).borderRadius(R.Xl)
    }.width('100%').padding({left:S.Md,right:S.Md})
  }
}
@Component
export struct StoragePage {
  controller?:FoundationController;
  @State private state:CleanupSnapshot=emptyCleanup();
  @State private chart:UsageBreakdown=breakdown(emptyCleanup().rows);
  private unsubscribe?:()=>void;
  private dialog?:CustomDialogController;
  aboutToAppear():void{
    const store=this.controller?.ports.storageCleanup;
    if(!store)return;
    this.unsubscribe=store.observe(()=>{
      this.state=store.snapshot();
      this.chart=breakdown(this.state.rows);
    });
    void store.refresh();
  }
  aboutToDisappear():void{this.dialog?.close();this.unsubscribe?.();this.unsubscribe=undefined;}
  private titleKey(kind:CleanupKind):string{
    switch(kind){
      case 'evidence':return 'task_evidence_files';
      case 'temporary':return 'storage_image_cache';
      case 'generated':return 'storage_generated';
      case 'logs':return 'storage_logs';
      default:return 'storage_crashes';
    }
  }
  private nameOf(kind:CleanupKind):string{return settingText(this.getUIContext(),this.titleKey(kind));}
  private title(kind:CleanupKind):Resource{
    switch(kind){
      case 'evidence':return $r('app.string.task_evidence_files');
      case 'temporary':return $r('app.string.storage_image_cache');
      case 'generated':return $r('app.string.storage_generated');
      case 'logs':return $r('app.string.storage_logs');
      default:return $r('app.string.storage_crashes');
    }
  }
  private confirmation(kind:CleanupKind):Resource{
    switch(kind){
      case 'evidence':return $r('app.string.task_evidence_clear_confirm');
      case 'temporary':return $r('app.string.storage_cache_confirm');
      case 'generated':return $r('app.string.storage_generated_confirm');
      case 'logs':return $r('app.string.storage_logs_confirm');
      default:return $r('app.string.storage_crashes_confirm');
    }
  }
  private act(row:StorageRow):void{
    const store=this.controller?.ports.storageCleanup;
    if(!store||this.state.clearing)return;
    if(row.readFailed){void store.refresh();return;}
    if(!canClear(row))return;
    const kind=row.kind;
    this.dialog=new CustomDialogController({
      builder:StorageConfirmation({title:$r('app.string.storage_clear_category',this.nameOf(kind)),summary:this.confirmation(kind),
        confirm:()=>{if(this.unsubscribe)void store.clear(kind);}}),
      customStyle:true,autoCancel:true,alignment:DialogAlignment.Center
    });
    this.dialog.open();
  }
  private status(row:StorageRow):Resource{
    if(this.state.clearing===row.kind)return $r('app.string.storage_clearing');
    if(row.readFailed)return $r('app.string.storage_read_failed');
    if(!row.usage)return $r('app.string.storage_calculating');
    return $r('app.string.task_evidence_usage',row.usage.items,cleanupSize(row.usage.bytes));
  }
  @Builder private headline(){
    Column({space:S.Sm}){
      Text(this.chart.partial?$r('app.string.layout_incomplete'):this.chart.loading?$r('app.string.storage_calculating'):cleanupSize(this.chart.total))
        .fontColor($r('app.color.pang_text_primary')).fontWeight(FontWeight.Bold).fontSize(T.Title2)
        .lineHeight(T.Title2LineHeight+'fp').width('100%').id('cleanup-total')
      if(this.chart.largest&&this.chart.total>0){
        Row({space:S.Xxs}){
          Row().height(S.Sm).layoutWeight(this.chart.leading/this.chart.total).borderRadius(S.Xs)
            .backgroundColor($r('app.color.pang_text_primary'))
          if(this.chart.leading<this.chart.total){
            Row().height(S.Sm).layoutWeight(1-this.chart.leading/this.chart.total).borderRadius(S.Xs)
              .backgroundColor($r('app.color.pang_outline'))
          }
        }.width('100%').accessibilityLevel('no')
        Text($r('app.string.layout_largest',this.nameOf(this.chart.largest))).fontSize(T.Subhead)
          .lineHeight(T.SubheadLineHeight+'fp').width('100%').fontColor($r('app.color.pang_text_secondary')).id('cleanup-largest')
      }
    }.width('100%').padding({bottom:18}).margin({top:-6})
  }
  @Builder private category(row:StorageRow){
    Row({space:S.Lg}){
      Column({space:S.Xxs}){
        Text(this.title(row.kind)).fontSize(T.RowTitle).lineHeight(T.RowTitleLineHeight+'fp')
          .fontColor($r('app.color.pang_text_primary')).width('100%')
        Column(){
          Text(this.status(row)).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
            .fontColor($r('app.color.pang_text_secondary')).width('100%').id('cleanup-status-'+row.kind)
          if(this.state.failed===row.kind){
            Text($r('app.string.storage_clear_failed')).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
              .fontColor($r('app.color.pang_danger')).width('100%')
          }else if(row.kind==='temporary'){
            Text($r('app.string.storage_cache_detail')).fontSize(T.Footnote).lineHeight(T.FootnoteLineHeight+'fp')
              .fontColor($r('app.color.pang_text_secondary')).width('100%')
          }
        }.width('100%')
      }.layoutWeight(1)
      if(canClear(row)&&!this.state.clearing){
        Text($r('app.string.imagegen_action_clear')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary'))
          .constraintSize({maxWidth:'32%'})
      }
    }.width('100%').padding({top:S.Md,bottom:S.Md,left:S.Lg,right:S.Lg}).id('cleanup-'+row.kind)
      .accessibilityGroup(true).accessibilityRole(AccessibilityRoleType.BUTTON)
      .accessibilityDescription(row.readFailed?settingText(this.getUIContext(),'action_retry'):canClear(row)?settingText(this.getUIContext(),'imagegen_action_clear'):'')
      .enabled(!this.state.clearing&&(row.readFailed||canClear(row))).onClick(()=>this.act(row))
  }
  @Builder private content(){
    Column(){
      this.headline()
      Column(){
        ForEach(this.state.rows,(row:StorageRow,i:number)=>{
          if(i>0){EtaPreferenceDivider()}
          this.category(row)
        },(row:StorageRow)=>row.kind+'-'+row.usage?.items+'-'+row.usage?.bytes+'-'+row.readFailed+'-'+this.state.clearing+'-'+this.state.failed)
      }.width('100%').backgroundColor($r('app.color.miuix_surface_container')).borderRadius(R.Lg).clip(true)
        .shadow({radius:S.Xs,offsetY:1,color:$r('app.color.pang_outline')})
    }.width('100%').padding({left:S.Lg,right:S.Lg})
  }
  build(){
    MiuixScaffoldPage({title:$r('app.string.task_evidence_storage'),tightTitle:true,pageColor:$r('app.color.pang_grouped_canvas'),
      onBack:()=>this.controller?.back(),content:()=>{this.content()}})
  }
}
