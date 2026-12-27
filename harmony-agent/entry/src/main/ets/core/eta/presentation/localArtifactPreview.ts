import { LocalChart, LocalPreview } from './localArtifactCatalog';
import { renderKey } from '../renderKey';

export const PREVIEW_MARK_LIMIT = 16;
export interface PreviewChartMark { label: string; value: string; negative: boolean; magnitudePercent: number }
export interface PreviewChartView { kind: string; marks: PreviewChartMark[]; omitted: number; bar: boolean }
export function localChartView(chart: LocalChart): PreviewChartView {
  // Use the entire validated domain even when displaying a sample. A negative
  // bar extends left of zero, a positive one right; zero has no fake extent.
  const magnitude = chart.points.reduce((max, point) => Math.max(max, Math.abs(point.value)), 0);
  const marks = chart.points.slice(0, PREVIEW_MARK_LIMIT).map(point => ({
    label: point.label, value: String(point.value), negative: point.value < 0,
    magnitudePercent: magnitude === 0 ? 0 : 100 * (Math.abs(point.value) / magnitude)
  }));
  return {kind:chart.kind, marks, omitted:chart.points.length-marks.length, bar:chart.kind==='bar'};
}

export function canPreviewLocalArtifact(preview: LocalPreview): boolean {
  return preview.kind === 'chart' || preview.kind === 'table';
}

// Stateless mark and table projections must rebuild on value changes, even when
// their position is unchanged. Include every dynamic value used by the ArkUI row.
export function previewChartMarkKey(view:PreviewChartView,mark:PreviewChartMark,index:number):string {
  return renderKey(index,{kind:view.kind,bar:view.bar,mark});
}
export function previewTableRowKey(row:string[],index:number):string { return renderKey(index,row); }
export function previewTableCellKey(cell:string,index:number):string { return renderKey(index,cell); }
