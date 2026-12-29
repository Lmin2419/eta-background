// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/EtaSheet.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type SheetRelease='expand'|'dismiss'|'collapse'|'stay';
export function sheetRelease(expanded:boolean,allowDismiss:boolean,dy:number,height:number,velocity:number):SheetRelease {
  if(dy<0&&(dy< -48||velocity< -600))return 'expand';
  if(allowDismiss&&dy>0&&(velocity>600||dy>Math.max(1,height)/2&&velocity> -600))return 'dismiss';
  if(expanded&&dy>48)return 'collapse';
  return 'stay';
}
