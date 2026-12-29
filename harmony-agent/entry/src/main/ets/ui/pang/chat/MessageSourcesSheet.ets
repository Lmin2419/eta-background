// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/MessageSourcesSheet.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { CitationSource,sourceDisplayHost } from '../../../core/pang/chat/messageSources';
import { PangShapes as R,PangTypography as T } from '../../../core/eta/pangTokens';
import { EtaSheetFrame } from '../../eta/components/EtaSheet';

export async function openSourceUrl(context:common.UIAbilityContext,url:string):Promise<void>{
  if(!sourceDisplayHost(url)||url.length>2048)throw Error('Invalid source');
  await context.startAbility({action:'ohos.want.action.viewData',uri:url});
}
@Component
export struct MessageSourcesPill {
  @Prop sources:CitationSource[]=[];
  @Consume('pangSheetViewport') private sheetViewport:number=0;
  @State private showing:boolean=false;
  @State private expanded:boolean=false;
  private async visit(url:string):Promise<void>{
    const ui=this.getUIContext();
    try{await openSourceUrl(ui.getHostContext() as common.UIAbilityContext,url);}
    catch(_){ui.getPromptAction().showToast({message:$r('app.string.chat_sources_open_failed')});}
  }
  @Builder private source(item:CitationSource,index:number){
    Row({space:12}){
      Text(String(index+1)).fontSize(T.Micro).lineHeight(T.MicroLineHeight).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface_variant_summary'))
        .width(24).height(24).margin({top:1}).textAlign(TextAlign.Center).backgroundColor($r('app.color.miuix_surface_container_high')).borderRadius(12)
      Column(){
        Text(item.title||sourceDisplayHost(item.url)).fontSize(T.Subhead).lineHeight(T.SubheadLineHeight).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface'))
          .width('100%').maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
        if(item.title&&item.title.toLowerCase()!==sourceDisplayHost(item.url).toLowerCase()){
          Text(sourceDisplayHost(item.url)).fontSize(T.Caption).lineHeight(T.CaptionLineHeight).fontColor($r('app.color.miuix_on_surface_variant_summary'))
            .margin({top:2}).width('100%').maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        }
      }.layoutWeight(1)
      Image($r('app.media.ic_rounded_open_in_new')).width(15).height(15).margin({top:3})
        .fillColor($r('app.color.miuix_on_surface_variant_summary')).opacity(0.45).accessibilityText($r('app.string.chat_sources_open_desc'))
    }.width('100%').alignItems(VerticalAlign.Top).padding({left:16,right:16,top:14,bottom:14})
      .id('message-source-'+String(index+1)).onClick(()=>{void this.visit(item.url);})
  }
  @Builder private sheet(){
    EtaSheetFrame({title:$r('app.string.chat_sources_sheet_title',this.sources.length),closeId:'message-sources-close',
      viewport:this.sheetViewport,expanded:this.expanded,onExpanded:(value:boolean)=>{this.expanded=value;},onDismiss:()=>{this.showing=false;}}){
        Column(){
          ForEach(this.sources,(item:CitationSource,index:number)=>{
            if(index>0){
              Divider().strokeWidth(0.5).color($r('app.color.pang_outline')).opacity(0.55).margin({left:52,right:16})
            }
            this.source(item,index)
          },(item:CitationSource)=>item.url)
        }.borderRadius(R.Md).width('100%').backgroundColor($r('app.color.miuix_surface_container'))
          .margin({top:4,bottom:8})
    }
  }
  build(){
    Text(this.sources.length===1?$r('app.string.answer_source_count_one',1):$r('app.string.answer_source_count_other',this.sources.length))
      .fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).padding({top:12,bottom:12})
      .borderRadius(R.Sm).id('message-sources').onClick(()=>{this.expanded=false;this.showing=true;})
      .bindSheet($$this.showing,this.sheet,{height:this.expanded?SheetSize.LARGE:SheetSize.FIT_CONTENT,dragBar:false,preferType:SheetType.BOTTOM,
        showClose:false,backgroundColor:$r('app.color.eta_transparent')})
  }
}
