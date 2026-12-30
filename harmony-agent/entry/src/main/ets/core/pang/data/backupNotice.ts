// EtaToast.kt @ bc970716 uses the accessibility-recommended reading time.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export function backupNoticeDuration(scale:number,screenReader:()=>boolean):number{
  const reading=Math.round(4000*(Number.isFinite(scale)&&scale>1?scale:1));
  // Harmony exposes the screen-reader state, but no equivalent of Android's
  // calculateRecommendedTimeoutMillis. Match the gallery's accessible timeout.
  try{if(screenReader())return Math.max(reading,10000);}catch(_){}
  return reading;
}
