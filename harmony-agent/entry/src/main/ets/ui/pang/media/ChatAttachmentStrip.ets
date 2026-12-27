// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentChatInputBar.kt,
// AgentChatFileAttachments.kt and agent/document/DocumentPreview.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { FoundationController } from '../../../core/foundation/controller';
import { attachmentLabel, isChatImage } from '../../../core/pang/media/attachmentKeys';
import { AttachmentPage } from '../../../core/pang/media/chatAttachments';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';

@Component
export struct ChatAttachmentStrip {
  controller:FoundationController|undefined=undefined;
  @Prop @Watch('refsChanged') refs:string[]=[];
  @Prop draft:boolean=false;
  @State private visibleSheet:boolean=false;
  @State private selected:string='';
  @State private loading:boolean=false;
  @State private failed:boolean=false;
  @State private page:AttachmentPage={text:''};
  @State private offsets:number[]=[];
  private generation:number=0;
  aboutToDisappear():void{this.close();}
  private refsChanged():void{if(this.selected&&!this.refs.includes(this.selected))this.close();}
  private close():void{this.generation++;this.visibleSheet=false;this.selected='';this.page={text:''};this.offsets=[];}
  private async readPage(key:string,offsets:number[]):Promise<void>{
    const generation=++this.generation;
    this.selected=key;this.visibleSheet=true;this.loading=true;this.failed=false;
    try{
      const page=await this.controller?.previewAttachment(key,offsets[offsets.length-1]);
      if(generation===this.generation&&page){this.page=page;this.offsets=offsets;}
    }catch(_){if(generation===this.generation)this.failed=true;}
    finally{if(generation===this.generation)this.loading=false;}
  }
  @Builder private preview(){
    Column({space:S.Dp12}){
      Row(){
        Button($r('app.string.action_close')).id('pang-attachment-close').onClick(()=>this.close())
        Text(attachmentLabel(this.selected)).fontSize(F.Body1).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).layoutWeight(1).padding(S.Dp8).fontColor($r('app.color.miuix_on_surface'))
      }.width('100%')
      if(this.loading){LoadingProgress().width(S.Dp48).height(S.Dp48)}
      else if(this.failed){Text($r('app.string.doc_unavailable')).fontColor($r('app.color.miuix_error'))}
      else if(this.page.image){
        Image(this.page.image).width('100%').layoutWeight(1).objectFit(ImageFit.Contain).accessibilityText(attachmentLabel(this.selected))
      }else if(this.page.opaque){
        Text($r('app.string.doc_attached')).fontColor($r('app.color.miuix_on_surface'))
        Text(String(this.page.bytes||0)+' B').fontSize(F.Footnote1).fontColor($r('app.color.miuix_on_surface_variant_summary'))
      }else{
        Scroll(){Text(this.page.text).id('pang-attachment-page').width('100%').fontSize(F.Body1).fontColor($r('app.color.miuix_on_surface')).copyOption(CopyOptions.LocalDevice)}.layoutWeight(1)
        Row({space:S.Dp12}){
          Button($r('app.string.doc_previous')).enabled(this.offsets.length>1).onClick(()=>{void this.readPage(this.selected,this.offsets.slice(0,-1));})
          Button($r('app.string.doc_next')).enabled(this.page.next!==undefined).onClick(()=>{if(this.page.next!==undefined)void this.readPage(this.selected,this.offsets.concat(this.page.next));})
        }
      }
    }.width('100%').height('100%').padding(S.Dp16)
  }
  build(){
    Scroll(){
      Row({space:S.Dp8}){
        ForEach(this.refs,(key:string)=>{
          Stack({alignContent:Alignment.TopEnd}){
            if(isChatImage(key)){
              Image(this.controller?.attachmentThumbnail(key)||'').width(S.Dp64).height(S.Dp64).borderRadius(S.Dp12).objectFit(ImageFit.Cover)
                .accessibilityText(attachmentLabel(key)).onClick(()=>{void this.readPage(key,[0]);})
            }else{
              Row({space:S.Dp6}){
                Image($r('app.media.pang_symbol_description')).width(S.Dp24).height(S.Dp24).fillColor($r('app.color.miuix_primary'))
                Text(attachmentLabel(key)).fontSize(F.Body2).maxLines(2).textOverflow({overflow:TextOverflow.Ellipsis}).constraintSize({maxWidth:S.Dp120}).fontColor($r('app.color.miuix_on_surface'))
              }.padding({left:S.Dp12,right:this.draft?S.Dp24:S.Dp12}).height(S.Dp64).borderRadius(S.Dp12).backgroundColor($r('app.color.miuix_surface_container_high')).onClick(()=>{void this.readPage(key,[0]);})
            }
            if(this.draft){
              Button({type:ButtonType.Circle}){
                Image($r('app.media.pang_symbol_close')).width(S.Dp14).height(S.Dp14).fillColor($r('app.color.miuix_on_surface'))
              }.width(S.Dp24).height(S.Dp24).padding(S.Dp0).backgroundColor($r('app.color.miuix_surface')).accessibilityText($r('app.string.action_remove')).onClick(()=>{void this.controller?.removeAttachment(key);})
            }
          }
        },(key:string)=>key)
      }.padding(S.Dp6)
    }.scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Off).width('100%').align(this.draft?Alignment.Start:Alignment.End)
    .bindSheet($$this.visibleSheet,this.preview,{height:'90%',showClose:false,backgroundColor:$r('app.color.miuix_surface'),onDisappear:()=>this.close()})
  }
}
