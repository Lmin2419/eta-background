// Native, inert text and geometry from a validated local snapshot. No WebView,
// links, input interpretation, file access or requests.
import { PreviewChartView, PreviewChartMark, previewChartMarkKey, previewTableRowKey, previewTableCellKey } from '../../core/eta/presentation/localArtifactPreview';
import { PangSpacing as S, PangShapes as R, PangTypography as T } from '../../core/eta/pangTokens';

interface PreviewMarkRow { mark: PreviewChartMark; bar: boolean; numberKind: boolean; }

@Component
export struct PangLocalArtifactPreview {
  @Prop chart: PreviewChartView = {kind:'',marks:[],omitted:0,bar:false};
  @Prop table: string[][] = [];
  @Prop kind: string = '';

  @Builder private mark(row: PreviewMarkRow) {
    Column({space:S.Xs}) {
      // Android ChartPreview.kt @ bc970716: NUMBER shows its full scrollable
      // display value first, then the smaller secondary caption. Keep the
      // unformatted exact local value; no newly enabled chart type or action.
      if (row.numberKind) {
        Scroll() {
          Text(row.mark.value).id('pang-artifact-number-value').fontSize(T.Display).maxLines(1).fontWeight(FontWeight.Medium)
            .fontColor($r('app.color.pang_text_primary'))
        }.id('pang-artifact-number-scroll').width('100%').align(Alignment.TopStart).scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Auto)
        Text(row.mark.label).id('pang-artifact-number-label').fontSize(T.Subhead).fontColor($r('app.color.pang_text_secondary')).width('100%')
      } else {
        Text(row.mark.label).fontSize(T.Body).fontColor($r('app.color.pang_text_primary')).width('100%')
        Text(row.mark.value).fontSize(T.Headline).fontWeight(FontWeight.Medium)
          .fontColor($r('app.color.pang_text_primary')).width('100%')
      }
      if (row.bar) {
        Row() {
          Row() {
            if (row.mark.negative) {
              Row().height(12).width(String(row.mark.magnitudePercent)+'%').backgroundColor($r('app.color.pang_text_primary')).borderRadius(R.Xs)
            }
          }.layoutWeight(1).height(16).justifyContent(FlexAlign.End)
          Row().width(1).height(16).backgroundColor($r('app.color.pang_text_secondary'))
          Row() {
            if (!row.mark.negative && row.mark.magnitudePercent>0) {
              Row().height(12).width(String(row.mark.magnitudePercent)+'%').backgroundColor($r('app.color.pang_text_primary')).borderRadius(R.Xs)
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
        ForEach(this.chart.marks,(mark:PreviewChartMark)=>{
          this.mark({mark:mark,bar:this.chart.bar,numberKind:this.chart.kind==='number'})
        },(mark:PreviewChartMark,index:number)=>previewChartMarkKey(this.chart,mark,index))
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
                },(cell:string,column:number)=>previewTableCellKey(cell,column))
              }.alignItems(VerticalAlign.Top)
            },(row:string[],index:number)=>previewTableRowKey(row,index))
          }
        }.width('100%').align(Alignment.TopStart).scrollable(ScrollDirection.Horizontal).scrollBar(BarState.Auto)
      }
    }.width('100%').alignItems(HorizontalAlign.Start).padding(S.Md)
      .backgroundColor($r('app.color.pang_surface_raised')).borderRadius(R.Md)
  }
}
