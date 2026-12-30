// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/layout/AdaptivePageLayout.kt
// @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).

// The fixed Android short-window rule uses the current window height in dp;
// ArkUI supplies the actual page viewport height in vp.
const ShortWindowMaxHeight = 600;

export function isShortPageWindow(heightVp: number): boolean {
  return Number.isFinite(heightVp) && heightVp > 0 && heightVp < ShortWindowMaxHeight;
}

// Android AdaptiveTopAppBar.kt. Follow the actual scroll position rather than
// starting an independent animation when a threshold is crossed.
export function titleCollapse(offset: number, expansion: number, pinned: boolean): number {
  if (pinned) return 1;
  if (!Number.isFinite(offset) || !Number.isFinite(expansion) || expansion <= 0) return 0;
  return Math.min(1, Math.max(0, offset / expansion));
}

export function smallTitleOpacity(fraction: number): number {
  return Math.min(1, Math.max(0, (fraction - 0.3) / 0.4));
}

export function largeTitleOpacity(fraction: number): number {
  return 1 - Math.min(1, Math.max(0, fraction * 1.8));
}

export class PangTopBarDefaults {
  static readonly TitlePadding: number = 16;
  static readonly NavigationIconPadding: number = 8;
  static readonly ActionIconPadding: number = 8;
  static readonly CollapsedHeight: number = 56;
  static readonly LargeTitleTopPadding: number = 8;
  static readonly LargeTitleBottomPadding: number = 16;
  static readonly SmallTitleTranslation: number = 10;
  static readonly LineDuration: number = 180;
}

// One instance per scaffold. The header and its gap are measured in that order in
// a single layout pass, before onAreaChange can deliver its first notification.
// Do not publish reactive state from a measure callback.
export class ExpandedHeaderInset {
  private expanded:number=0;
  measure(height:number,scrollOffset:number):void{
    if(scrollOffset<=0&&Number.isFinite(height)&&height>0)this.expanded=height;
  }
  height(previous:number):number{
    return this.expanded>0?this.expanded:previous;
  }
}
