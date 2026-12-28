// Local read-only subset of Android ChatImageViewer (single image, Fit and close).
// Host mounts only after an explicit current local selection; no picker or source lookup here.
import { image } from '@kit.ImageKit';
import { SelectedPngBytes,SelectedPngSession } from '../../../core/pang/media/selectedPngPreview';
import { SelectedPngDecoder } from '../../../platform/pang/media/SelectedPngDecoder';
import { EtaComponentSizes as S,MiuixFontSizes as F } from '../../../core/eta/tokens';
@Component
export struct SelectedPngViewer {
  // 图片字节不能放 @Prop：真机上深拷贝会把 Uint8Array 拷坏，图片就打不开。换图只看编号。
  selected:SelectedPngBytes|null=null;
  @Prop @Watch('selectionChanged') selectedId:string='';
  onClose:()=>void=()=>{};
  @State private pixel:image.PixelMap|undefined=undefined;
  @State private failed:boolean=false;
  private generation:number=0;
  private session:SelectedPngSession<image.PixelMap>=new SelectedPngSession<image.PixelMap>(new SelectedPngDecoder());
  aboutToAppear():void{void this.openSelected();}
  aboutToDisappear():void{this.invalidate();}
  // A different selection closes the old view. It cannot implicitly decode a new selection.
  private selectionChanged():void{this.invalidate();this.onClose();}
  private invalidate():void{this.generation++;this.pixel=undefined;void this.session.clear();}
  private async openSelected():Promise<void>{
    const input=this.selected,own=++this.generation;this.failed=false;
    if(!input){this.failed=true;return;}
    const result=await this.session.open(input);if(own!==this.generation)return;
    if(result)this.pixel=result;else this.failed=true;
  }
  private close():void{this.invalidate();this.onClose();}
  build(){Stack({alignContent:Alignment.Center}){
    if(this.pixel){Image(this.pixel).width('100%').height('100%').objectFit(ImageFit.Contain).accessibilityText($r('app.string.chat_image_attachment')).id('pang-selected-png-pixels')}
    else if(this.failed){Text($r('app.string.imagegen_store_error_read_image_failed')).fontSize(F.Body1).fontColor(Color.White).textAlign(TextAlign.Center).padding(S.Dp16)}
    else{LoadingProgress().width(S.Dp24).height(S.Dp24).color(Color.White)}
    Column(){Row(){
      Button({type:ButtonType.Normal}){Image($r('app.media.ic_rounded_close')).width(S.Dp24).height(S.Dp24).fillColor(Color.White)}.width(S.Dp48).height(S.Dp48).padding(S.Dp0)
        .backgroundColor(Color.Black).id('pang-selected-png-close').accessibilityText($r('app.string.action_close')).onClick(()=>this.close())
    }.width('100%');Blank()}.width('100%').height('100%').padding(S.Dp8).hitTestBehavior(HitTestMode.Transparent)
  }.width('100%').height('100%').backgroundColor(Color.Black).id('pang-selected-png-viewer')}
}
