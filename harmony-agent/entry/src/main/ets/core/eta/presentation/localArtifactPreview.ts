import { LocalChart, LocalPreview } from './localArtifactCatalog';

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
