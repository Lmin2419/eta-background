// DesktopSessionSheets.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// ArkUI can center a sheet inside a tall window. Apply Android's scroll
// fractions to that sheet, not to the obscured space above and below it.
export function desktopBodyLimit(windowHeight:number,sheetHeight:number,children:boolean=false):number|undefined{
  const available=Number.isFinite(sheetHeight)&&sheetHeight>0?Math.min(windowHeight,sheetHeight):windowHeight;
  return Number.isFinite(available)&&available>0?(children?available*3/4:available*4/5):undefined;
}
