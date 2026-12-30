// ui/voice/SpeechControls.kt @ bc970716. ArkUI supplies touch positions in vp.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export const speechHoldThresholdMs=150;

export function isInHoldCancelZone(x:number,y:number,width:number,height:number):boolean{
  const margin=36;
  return !Number.isFinite(x)||!Number.isFinite(y)||
    x< -margin||y< -margin||x>width+margin||y>height+margin;
}
