// Native, inert text and geometry from a validated local snapshot. No WebView,
// links, input interpretation, file access or requests.
import { PreviewChartView, PreviewChartMark } from '../../core/eta/presentation/localArtifactPreview';
import { PangSpacing as S, PangShapes as R, PangTypography as T } from '../../core/eta/pangTokens';

@Component
export struct PangLocalArtifactPreview {
  @Prop chart: PreviewChartView = {kind:'',marks:[],omitted:0,bar:false};
  @Prop table: string[][] = [];
  @Prop kind: string = '';

  @Builder private mark(mark: PreviewChartMark) {
    Column({space:S.Xs}) {
      Text(mark.label).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).width('100%')
      Text(mark.value).fontSize(this.chart.kind==='number'?T.Title1:T.Headline).fontWeight(FontWeight.Medium)
        .fontColor($r('app.color.pang_text_primary')).width('100%')
      if (this.chart.bar) {
        Row() {
          Row() {
            if (mark.negative) {
              Row().height(12).width(String(mark.magnitudePercent)+'%').backgroundColor($r('app.color.pang_text_primary')).borderRadius(R.Xs)
            }
          }.layoutWeight(1).height(16).justifyContent(FlexAlign.End)
          Row().width(1).height(16).backgroundColor($r('app.color.pang_text_secondary'))
          Row() {
            if (!mark.negative && mark.magnitudePercent>0) {
              Row().height(12).width(String(mark.magnitudePercent)+'%').backgroundColor($r('app.color.pang_text_primary')).borderRadius(R.Xs)
            }
          }.layoutWeight(1).height(16).justifyContent(FlexAlign.Start)
        }.width('100%').backgroundColor($r('app.color.pang_surface_raised')).borderRadius(R.Sm)
      }
    }.width('100%').alignItems(HorizontalAlign.Start).padding({top:S.Sm,bottom:S.Sm})
  }

  build() {
    Column({space:S.Md}) {
      if (this.kind === 'chart') {
        if (this.chart.kind !== 'bar' && this.chart.kind !== 'number') {
          Text($r('app.string.pang_artifact_values_only')).fontSize(T.Subhead)
            .fontColor($r('app.color.pang_text_secondary')).width('100%')
        }
        if (this.chart.bar) {
          Text($r('app.string.pang_artifact_zero_axis')).fontSize(T.Subhead)
            .fontColor($r('app.color.pang_text_secondary')).width('100%')
        }
        ForEach(this.chart.marks,(mark:PreviewChartMark)=>{this.mark(mark)},(_mark:PreviewChartMark,index:number)=>String(index))
        if (this.chart.omitted>0) {
          Text($r('app.string.pang_artifact_chart_sample')).fontSize(T.Subhead)
            .fontColor($r('app.color.pang_text_secondary')).width('100%')
        }
      } else if (this.kind === 'table') {
        Text($r('app.string.pang_artifact_table_sample')).fontSize(T.Subhead)
          .fontColor($r('app.color.pang_text_secondary')).width('100%')
        Scroll() {
          Column() {
            ForEach(this.table,(row:string[])=>{
              Row() {
                ForEach(row,(cell:string)=>{
                  Text(cell).fontSize(T.Callout).fontColor($r('app.color.pang_text_primary'))
                    .width(144).padding(S.Sm).alignSelf(ItemAlign.Stretch)
                    .border({width:0.5,color:$r('app.color.eta_markdown_divider')})
                },(_cell:string,column:number)=>String(column))
              }.alignItems(VerticalAlign.Top)
            },(_row:string[],index:number)=>String(index))
          }
        }.width('100%').align(Alignment.TopStart).scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Auto)
      }
    }.width('100%').alignItems(HorizontalAlign.Start).padding(S.Md)
      .backgroundColor($r('app.color.pang_surface_raised')).borderRadius(R.Md)
  }
}
