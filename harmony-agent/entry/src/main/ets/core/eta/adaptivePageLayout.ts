// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/layout/AdaptivePageLayout.kt
// @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).

// The fixed Android short-window rule uses the current window height in dp;
// ArkUI supplies the actual page viewport height in vp.
const ShortWindowMaxHeight = 600;

export function isShortPageWindow(heightVp: number): boolean {
  return Number.isFinite(heightVp) && heightVp > 0 && heightVp < ShortWindowMaxHeight;
}
