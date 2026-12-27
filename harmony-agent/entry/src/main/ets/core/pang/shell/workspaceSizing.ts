// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/layout/AdaptiveWorkspace.kt
// @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).

export class WorkspaceMetrics {
  static readonly ListBreakpoint:number=600;
  static readonly RailBreakpoint:number=840;
  static readonly ListMinWidth:number=280;
  static readonly ListMaxWidth:number=360;
  static readonly DefaultListWidth:number=312;
  static readonly RailWidth:number=80;
  static readonly DetailMinWidth:number=320;
}
export interface WorkspacePaneSizes {
  listVp:number;
  railVp:number;
  detailVp:number;
  reservedVp:number;
}
export function workspacePaneSizes(widthVp:number,preferredVp:number,showList:boolean=true):WorkspacePaneSizes {
  const width=Number.isFinite(widthVp)?Math.max(0,Math.trunc(widthVp)):0;
  if(!showList||width<WorkspaceMetrics.ListBreakpoint)return {listVp:0,railVp:0,detailVp:width,reservedVp:0};
  const railVp=width>=WorkspaceMetrics.RailBreakpoint?WorkspaceMetrics.RailWidth:0;
  const preferred=Number.isFinite(preferredVp)?Math.trunc(preferredVp):WorkspaceMetrics.DefaultListWidth;
  const maximum=Math.min(WorkspaceMetrics.ListMaxWidth,width-railVp-WorkspaceMetrics.DetailMinWidth);
  const listVp=Math.min(maximum,Math.max(WorkspaceMetrics.ListMinWidth,preferred));
  const reservedVp=listVp+railVp;
  return {listVp,railVp,detailVp:width-reservedVp,reservedVp};
}
