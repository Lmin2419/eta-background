// Native, inert raw-text subset of Android ArtifactViewer at bc970716.
// The caller supplies a freshly resolved explicit local table selection only.
import { SelectedCsvArtifact } from '../../../core/pang/data/selectedCsvArtifact';
import { EtaComponentSizes as S, MiuixFontSizes as F } from '../../../core/eta/tokens';
import { EtaTextButton } from '../../eta/components/EtaControls';
@Component
export struct SelectedCsvArtifactViewer {
  @Prop artifact:SelectedCsvArtifact|null=null;
  onClose:()=>void=()=>{};
  build(){
    if(this.artifact){
      Column({space:S.Dp16}){
        Row({space:S.Dp12}){
          Column({space:S.Dp4}){
            Text(this.artifact.title||$r('app.string.artifact_csv')).fontSize(F.Headline1).fontWeight(FontWeight.Medium).fontColor($r('app.color.miuix_on_surface')).maxLines(1).textOverflow({overflow:TextOverflow.Ellipsis}).width('100%')
          }.layoutWeight(1).alignItems(HorizontalAlign.Start)
          EtaTextButton({controlId:'pang-local-artifact-full-close',text:$r('app.string.artifact_close'),onAction:this.onClose}).constraintSize({minWidth:S.Dp48,minHeight:S.Dp44})
        }.width('100%').alignItems(VerticalAlign.Center)
        Scroll(){
          Scroll(){
            Text(this.artifact.body).fontFamily('monospace').fontSize(F.Body2).fontColor($r('app.color.miuix_on_surface')).id('pang-local-artifact-full-body')
          }.width('100%').align(Alignment.TopStart).scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Auto).id('pang-local-artifact-full-horizontal')
        }.width('100%').layoutWeight(1).align(Alignment.TopStart).scrollBar(BarState.Auto).id('pang-local-artifact-full-vertical')
      }.width('100%').height('100%').padding(S.Dp16).backgroundColor($r('app.color.pang_grouped_canvas')).id('pang-local-artifact-full')
    }
  }
}
