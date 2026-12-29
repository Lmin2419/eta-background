// Ported from DesktopFileReferenceDialog.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { DesktopClient } from '../../../core/pang/desktop/desktopClient';
import { DeskFileCandidate, fileLabel } from '../../../core/pang/desktop/desktopFileReference';
import { PangSpacing as S,PangTypography as T,PangShapes as R } from '../../../core/eta/pangTokens';

@Component
export struct DesktopFileReferenceDialog {
  client?:DesktopClient;
  @Prop sessionId:string='';
  select:(file:DeskFileCandidate)=>void=()=>{};
  @State private queryText:string='';
  @State private rows:DeskFileCandidate[]=[];
  @State private pending:boolean=true;
  @State private failed:boolean=false;
  private timer:number=-1;
  private attempt:number=0;

  aboutToAppear():void{this.load('');}
  aboutToDisappear():void{this.attempt++;clearTimeout(this.timer);}
  private load(query:string):void{
    this.queryText=query;this.rows=[];this.pending=true;this.failed=false;
    const attempt=++this.attempt;
    clearTimeout(this.timer);
    this.timer=setTimeout(()=>{void this.fetch(query,attempt);},180);
  }
  private async fetch(query:string,attempt:number):Promise<void>{
    const data=await this.client?.completeFiles(this.sessionId,query.trim());
    if(attempt!==this.attempt)return;
    this.pending=false;this.failed=!data;this.rows=data||[];
  }
  @Builder private candidate(file:DeskFileCandidate){
    Row({space:S.Sm}){
      Text(fileLabel(file)).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).layoutWeight(1)
        .padding({top:S.Md,bottom:S.Md}).onClick(()=>{this.select(file);})
      if(file.directory){
        Button($r('app.string.desktop_file_open_folder')).id('desktop-open-folder-'+file.path)
          .fontSize(T.Footnote).fontColor($r('app.color.pang_accent')).backgroundColor(Color.Transparent)
          .constraintSize({minHeight:S.MinTouchTarget}).onClick(()=>this.load(fileLabel(file)))
      }
    }.width('100%').id('desktop-reference-'+file.path).constraintSize({minHeight:S.MinTouchTarget})
  }
  build(){
    Scroll(){
      Column({space:S.Md}){
        TextInput({text:this.queryText,placeholder:$r('app.string.desktop_file_query')}).width('100%')
          .backgroundColor($r('app.color.pang_control_fill')).borderRadius(R.Md).enterKeyType(EnterKeyType.Done)
          .fontColor($r('app.color.pang_text_primary')).constraintSize({minHeight:S.MinTouchTarget})
          .id('desktop-reference-query').onChange((text:string)=>this.load(text))
        if(this.failed){
          Column({space:S.Xs}){
            Text($r('app.string.desktop_file_retry')).fontSize(T.Body).fontColor($r('app.color.pang_accent'))
            Text($r('app.string.desktop_err_request_failed')).fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary'))
          }.width('100%').alignItems(HorizontalAlign.Start).id('desktop-reference-retry')
            .constraintSize({minHeight:S.MinTouchTarget}).onClick(()=>this.load(this.queryText))
        }else if(this.pending||!this.rows.length){
          Text(this.pending?$r('app.string.desktop_file_searching'):$r('app.string.desktop_file_empty'))
            .width('100%').fontSize(T.Body).fontColor($r('app.color.pang_text_secondary')).id('desktop-reference-state')
        }else{
          Scroll(){
            Column(){
              ForEach(this.rows,(file:DeskFileCandidate)=>{this.candidate(file)},(file:DeskFileCandidate)=>fileLabel(file))
            }.width('100%')
          }.width('100%').constraintSize({maxHeight:288})
        }
      }.width('100%').padding(S.Lg)
    }.width('100%')
  }
}
