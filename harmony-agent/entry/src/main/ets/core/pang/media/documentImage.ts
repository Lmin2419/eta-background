// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/document/DocumentPreview.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).

export interface DocumentTransform { scale:number; x:number; y:number; }
export interface DocumentPivot { x:number; y:number; }

export function originalDocumentView():DocumentTransform {
  return {scale:1,x:0,y:0};
}

/** Both gesture centers are in viewport coordinates, never in transformed image coordinates. */
export function moveDocumentImage(width:number,height:number,base:DocumentTransform,zoom:number,
  pivot:DocumentPivot,center:DocumentPivot):DocumentTransform {
  if(![width,height,base.scale,base.x,base.y,zoom,pivot.x,pivot.y,center.x,center.y].every(Number.isFinite)||
    width<=0||height<=0||base.scale<=0||zoom<=0)return originalDocumentView();
  const scale=Math.min(6,Math.max(1,base.scale*zoom));
  if(scale===1)return originalDocumentView();
  const shift=(size:number,offset:number,start:number,end:number):number=>{
    const limit=size*(scale-1)/2;
    const value=end-size/2+(offset+size/2-start)*(scale/base.scale);
    return Math.max(-limit,Math.min(limit,value));
  };
  return {scale,x:shift(width,base.x,pivot.x,center.x),y:shift(height,base.y,pivot.y,center.y)};
}
