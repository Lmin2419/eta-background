// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/MessageSourcesSheet.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { common } from '@kit.AbilityKit';
import { CitationSource,sourceDisplayHost } from '../../../core/pang/chat/messageSources';
import { PangShapes as R,PangTypography as T } from '../../../core/eta/pangTokens';
import { MiuixFontSizes as F } from '../../../core/eta/tokens';

export async function openSourceUrl(context:common.UIAbilityContext,url:string):Promise<void>{
  if(!sourceDisplayHost(url)||url.length>2048)throw Error('Invalid source');
  await context.startAbility({action:'ohos.want.action.viewData',uri:url});
}
@Component
export struct MessageSourcesPill {
  @Prop sources:CitationSource[]=[];
  @State private showing:boolean=false;
  private async visit(url:string):Promise<void>{
    const ui=this.getUIContext();
    try{await openSourceUrl(ui.getHostContext() as common.UIAbilityContext,url);}
    catch(_){ui.getPromptAction().showToast({message:$r('app.string.chat_sources_open_failed')});}
  }
  @Builder private source(item:CitationSource,index:number){
    Row({space:12}){
      Text(String(index+1)).fontSize(F.Footnote2).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface_variant_summary'))
        .width(24).height(24).margin({top:1}).textAlign(TextAlign.Center).backgroundColor($r('app.color.miuix_surface_container_high')).borderRadius(12)
      Column(){
        Text(item.title||sourceDisplayHost(item.url)).fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface'))
          .width('100%').maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis})
        if(item.title&&item.title.toLowerCase()!==sourceDisplayHost(item.url).toLowerCase()){
          Text(sourceDisplayHost(item.url)).fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
            .margin({top:2}).width('100%').maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis})
        }
      }.layoutWeight(1)
      Image($r('app.media.ic_rounded_open_in_new')).width(15).height(15).margin({top:3})
        .fillColor($r('app.color.miuix_on_surface_variant_summary')).opacity(0.45).accessibilityText($r('app.string.chat_sources_open_desc'))
    }.width('100%').alignItems(VerticalAlign.Top).padding({left:16,right:16,top:14,bottom:14})
      .id('message-source-'+String(index+1)).onClick(()=>{void this.visit(item.url);})
  }
  @Builder private sheet(){
    Column(){
      Row({space:8}){
        Text($r('app.string.chat_sources_sheet_title',this.sources.length)).fontColor($r('app.color.pang_text_primary'))
          .fontSize(T.Headline).fontWeight(FontWeight.Medium).layoutWeight(1)
        Button({type:ButtonType.Circle}){
          Image($r('app.media.ic_rounded_close')).width(16).height(16).fillColor($r('app.color.pang_text_secondary'))
        }.width(44).height(44).backgroundColor($r('app.color.pang_surface_sunken')).padding(0)
          .accessibilityText($r('app.string.action_close')).id('message-sources-close').onClick(()=>{this.showing=false;})
      }.width('100%').constraintSize({minHeight:44})
      Scroll(){
        Column(){
          ForEach(this.sources,(item:CitationSource,index:number)=>{
            if(index>0){
              Divider().strokeWidth(0.5).color($r('app.color.pang_outline')).opacity(0.55).margin({left:52,right:16})
            }
            this.source(item,index)
          },(item:CitationSource)=>item.url)
        }.borderRadius(R.Md).width('100%').backgroundColor($r('app.color.miuix_surface_container'))
      }.width('100%').align(Alignment.Top).layoutWeight(1).padding({top:4,bottom:8})
    }.width('100%').height('100%').padding({left:16,right:16,bottom:16})
  }
  build(){
    Text(this.sources.length===1?$r('app.string.answer_source_count_one',1):$r('app.string.answer_source_count_other',this.sources.length))
      .fontSize(T.Footnote).fontColor($r('app.color.pang_text_secondary')).padding({top:12,bottom:12})
      .borderRadius(R.Sm).id('message-sources').onClick(()=>{this.showing=true;})
      .bindSheet($$this.showing,this.sheet,{height:SheetSize.MEDIUM,detents:[SheetSize.MEDIUM,SheetSize.LARGE],
        showClose:false,backgroundColor:$r('app.color.miuix_surface')})
  }
}
