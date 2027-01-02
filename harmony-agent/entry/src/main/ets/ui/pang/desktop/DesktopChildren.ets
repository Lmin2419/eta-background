import { DesktopRead } from '../../../core/pang/desktop/desktopRead';
import { DesktopWait } from './DesktopWait';
import { desktopBodyLimit } from '../../../core/pang/desktop/desktopSheet';
// Ported from DesktopSessionSheets.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { DesktopClient } from '../../../core/pang/desktop/desktopClient';
import { ChildSession } from '../../../core/pang/desktop/desktopSession';
import { compactDesktopCount } from '../../../core/pang/desktop/desktopInspect';
import { PangSpacing as S, PangTypography as T } from '../../../core/eta/pangTokens';
import { renderKey } from '../../../core/eta/renderKey';
import { sessionElapsed } from './DesktopUsageDetails';

@Component
export struct DesktopChildren {
  client:DesktopClient|undefined=undefined;
  @Prop viewport:number=0;
  @Prop sheetHeight:number=0;
  onOpen:(child:ChildSession)=>void=()=>{};
  @State private childrenRows:ChildSession[]=[];
  @State private loading:boolean=true;
  @State private failure:boolean=false;
  private version:number=0;
  private read?:DesktopRead;
  dismiss:()=>void=()=>{};
  aboutToAppear():void{void this.load();}
  aboutToDisappear():void{this.version++;this.read?.cancel();}
  private async load():Promise<void>{
    const version=++this.version;
    this.loading=true;this.failure=false;
    this.read?.cancel();this.read=new DesktopRead();
    const rows=await this.client?.childrenOfSession(this.read);
    if(version!==this.version)return;
    this.loading=false;this.failure=!rows;this.childrenRows=rows||[];
  }
  private status(row:ChildSession):Resource{
    if(row.mode==='external')return $r('app.string.desktop_subagent_external');
    if(row.running)return $r('app.string.desktop_subagent_running');
    return row.completed?$r('app.string.desktop_subagent_done'):$r('app.string.desktop_subagent_idle');
  }
  @Builder private row(child:ChildSession){
    Row({space:10}){
      Circle().width(8).height(8).accessibilityLevel('no')
        .fill(child.running?$r('app.color.pang_accent'):child.completed?$r('app.color.eta_status_success'):$r('app.color.pang_text_tertiary'))
      Column({space:S.Xxs}){
        Text(child.title).fontSize(T.RowTitle).lineHeight(T.RowTitleLineHeight).maxLines(2)
          .textOverflow({overflow:TextOverflow.Ellipsis}).width('100%').fontColor($r('app.color.pang_text_primary'))
        Text(){
          Span(this.status(child))
          if(child.name&&child.name!==child.title){Span(' · '+child.name)}
          if(child.tokens>0){Span(' · '+compactDesktopCount(child.tokens)+' tok')}
          if(child.duration>0){
            Span(' · ')
            Span(sessionElapsed(child.duration))
          }
        }.fontSize(T.Caption).lineHeight(T.CaptionLineHeight).fontColor($r('app.color.pang_text_tertiary'))
          .maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).width('100%')
      }.layoutWeight(1)
      if(child.mode!=='external'){
        Image($r('app.media.ic_miuix_basic_arrow_right')).width(S.Sm).height(S.Md)
          .fillColor($r('app.color.eta_preference_arrow')).accessibilityLevel('no')
      }
    }.width('100%').padding({left:S.Lg,right:S.Lg,top:10,bottom:10}).constraintSize({minHeight:S.MinTouchTarget})
      .id('desktop-child-'+child.id).accessibilityGroup(true).enabled(child.mode!=='external')
      .onClick(()=>{if(child.mode!=='external')this.onOpen(child);})
  }
  build(){
    Scroll(){
      Column(){
        if(this.loading){DesktopWait({request:this.version,onCancel:()=>{
          this.version++;this.read?.cancel();this.dismiss();
        }})}
        else if(this.failure){
          Text($r('app.string.desktop_err_request_failed')).fontSize(T.Subhead).fontColor($r('app.color.miuix_error')).padding(S.Lg)
          Button($r('app.string.action_retry')).constraintSize({minHeight:S.MinTouchTarget}).onClick(()=>{void this.load();})
        }else if(!this.childrenRows.length){
          Text($r('app.string.desktop_subagents_empty')).fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).padding(S.Lg)
        }else{
          ForEach(this.childrenRows,(child:ChildSession)=>{this.row(child)},(child:ChildSession)=>renderKey(child.id,child))
        }
      }.width('100%').padding({bottom:S.Lg})
    }.width('100%').constraintSize({maxHeight:desktopBodyLimit(this.viewport,this.sheetHeight,true)}).align(Alignment.Top)
  }
}
