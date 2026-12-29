// Ported from ui/components/FileActivityCard.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaMarkdownDefaults as M } from '../../../core/eta/tokens';
import { FileActivityRow,WorkspaceActivity,copyFileActivity,fileRows,showFullFileActivity } from '../../../core/pang/chat/fileActivity';
import { copyEtaText } from '../../../platform/EtaTextActions';

class FileLines implements IDataSource {
  private rows:FileActivityRow[]=[];
  private listeners:DataChangeListener[]=[];
  replace(next:FileActivityRow[]):void{
    this.rows=next;
    this.listeners.forEach((listener:DataChangeListener)=>listener.onDataReloaded());
  }
  totalCount():number{return this.rows.length;}
  getData(index:number):FileActivityRow{return this.rows[index];}
  registerDataChangeListener(listener:DataChangeListener):void{this.listeners.push(listener);}
  unregisterDataChangeListener(listener:DataChangeListener):void{this.listeners=this.listeners.filter((item:DataChangeListener)=>item!==listener);}
}

@Component
export struct FileActivityCardActions {
  @Prop @Watch('refresh') entry:WorkspaceActivity;
  @State private wrapping:boolean=false;
  @State private details:boolean=false;
  @State private copied:boolean=false;
  @State private full:boolean=false;
  @State private ready:boolean=false;
  private data:FileLines=new FileLines();
  private timer:number=-1;
  private version:number=0;
  aboutToAppear():void{this.refresh();}
  aboutToDisappear():void{this.version++;clearTimeout(this.timer);this.details=false;}
  private refresh():void{
    this.version++;this.copied=false;clearTimeout(this.timer);
    this.wrapping=this.entry.kind==='grep';
    const rows=fileRows(this.entry);
    this.full=showFullFileActivity(this.entry,rows);this.ready=!!copyFileActivity(this.entry).trim();
    this.data.replace(rows);
  }
  private openText():Resource{
    switch(this.entry.kind){
      case 'edit':return $r('app.string.file_activity_open_full_diff');
      case 'grep':return $r('app.string.file_activity_open_all_matches');
      case 'glob':
      case 'list':return $r('app.string.file_activity_open_all_items');
      default:return $r('app.string.file_activity_open_full_content');
    }
  }
  private copy():void{
    if(!this.ready)return;
    const token=this.version;
    void copyEtaText(copyFileActivity(this.entry)).then(()=>{
      if(this.version!==token)return;
      this.copied=true;clearTimeout(this.timer);
      this.timer=setTimeout(()=>{this.copied=false;},M.CopyResetMs);
    }).catch(()=>{
      if(this.version===token)this.getUIContext().getPromptAction().showToast({message:$r('app.string.pang_trial_copy_failed')});
    });
  }
  @Builder private copyButton(inSheet:boolean){
    Button(this.copied?$r('app.string.copy_copied'):$r('app.string.file_activity_copy_content'))
      .fontSize(T.Footnote).fontColor($r('app.color.pang_accent')).backgroundColor(Color.Transparent)
      .constraintSize({minHeight:44}).enabled(this.ready).id(inSheet?'file-full-copy':'file-inline-copy')
      .onClick(()=>this.copy())
  }
  @Builder private meta(label:Resource,value:ResourceStr){
    Row({space:12}){
      Text(label).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
      Text(value).fontSize(T.Footnote).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
        .wordBreak(WordBreak.BREAK_ALL).copyOption(CopyOptions.LocalDevice)
    }.width('100%').padding({top:3,bottom:3})
  }
  @Builder private metadata(){
    Column(){
      if(this.entry.path){this.meta($r('app.string.file_activity_meta_path'),this.entry.path)}
      this.meta($r('app.string.file_activity_meta_kind'),this.entry.entries?$r('app.string.trace_file_kind_dir'):$r('app.string.file_activity_kind_file'))
      if(this.entry.bytes!==undefined){this.meta($r('app.string.file_activity_meta_size'),String(this.entry.bytes)+' B')}
      this.meta($r('app.string.file_activity_meta_env'),$r('app.string.capability_workspace'))
    }.width('100%').padding({top:4,bottom:8})
  }
  @Builder private fileLine(row:FileActivityRow){
    Text(row.mark+row.text).fontFamily('monospace').fontSize(T.Subhead)
      .fontColor(row.mark==='+'?$r('app.color.eta_status_success'):row.mark==='-'?$r('app.color.eta_status_error'):$r('app.color.pang_text_primary'))
      .copyOption(CopyOptions.LocalDevice).wordBreak(WordBreak.BREAK_ALL)
  }
  @Builder private body(){
    Column(){
      Flex({wrap:FlexWrap.Wrap,alignItems:ItemAlign.Center}){
        Button(this.wrapping?$r('app.string.file_activity_wrap_on'):$r('app.string.file_activity_wrap_off'))
          .constraintSize({minHeight:44}).fontSize(T.Footnote)
          .fontColor(this.wrapping?$r('app.color.pang_on_accent_soft'):$r('app.color.pang_text_secondary'))
          .backgroundColor(this.wrapping?$r('app.color.pang_accent_soft'):$r('app.color.pang_surface_sunken')).id('file-wrap').onClick(()=>{this.wrapping=!this.wrapping;})
        this.copyButton(true)
        Button($r('app.string.action_close')).fontSize(T.Footnote).constraintSize({minHeight:44}).id('file-full-close')
          .fontColor($r('app.color.pang_text_primary')).backgroundColor(Color.Transparent).onClick(()=>{this.details=false;})
      }.width('100%')
      List(){
        ListItem(){this.metadata()}
        if(this.entry.truncated){
          ListItem(){Text($r('app.string.file_activity_truncated_notice')).fontSize(T.Footnote)
            .fontColor($r('app.color.pang_text_secondary')).padding({top:6,bottom:6})}
        }
        LazyForEach(this.data,(row:FileActivityRow)=>{
          ListItem(){
            Row({space:8}){
              if(row.no){
                Text(row.no).fontSize(T.Caption).fontFamily('monospace').fontColor($r('app.color.pang_text_tertiary'))
                  .constraintSize({minWidth:30}).textAlign(TextAlign.End)
              }
              if(this.wrapping){Column(){this.fileLine(row)}.alignItems(HorizontalAlign.Start).layoutWeight(1)}
              else{Scroll(){this.fileLine(row)}.scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Off).layoutWeight(1).align(Alignment.Start)}
            }.width('100%').alignItems(VerticalAlign.Top).constraintSize({minHeight:24})
          }
        },(_row:FileActivityRow,index:number)=>String(index))
      }.width('100%').layoutWeight(1).id('file-full-rows')
    }.width('100%').height('100%').padding({left:16,right:16,bottom:16}).id('file-full')
  }
  build(){
    Column(){
      if(this.entry.kind==='stat'){this.metadata()}
      Flex({wrap:FlexWrap.Wrap,alignItems:ItemAlign.Center}){
        if(this.entry.truncated){Text($r('app.string.trace_res_truncated')).fontSize(T.Caption).fontColor($r('app.color.pang_text_secondary'))}
        if(this.ready){this.copyButton(false)}
        if(this.full){
          Button(this.openText()).id('file-open-full').constraintSize({minHeight:44}).fontSize(T.Footnote)
            .fontColor($r('app.color.pang_accent')).backgroundColor(Color.Transparent).onClick(()=>{this.details=true;})
        }
      }.width('100%')
    }.width('100%').bindSheet($$this.details,this.body,{height:SheetSize.LARGE,
      showClose:false,detents:[SheetSize.MEDIUM,SheetSize.LARGE],title:{title:this.openText()},onDisappear:()=>{this.details=false;}})
  }
}
