// Ported from ui/components/ChatImageViewer.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export interface ImagePan {x:number;y:number;}
export function imageScale(value:number):number{return Math.min(4,Math.max(0.85,value));}
export function boundImagePan(viewWidth:number,viewHeight:number,aspect:number,scale:number,x:number,y:number):ImagePan{
  if(viewWidth<=0||viewHeight<=0||scale<=1||aspect<=0)return {x:0,y:0};
  const width=Math.min(viewWidth,viewHeight*aspect),height=Math.min(viewHeight,viewWidth/aspect);
  const maxX=Math.max(0,(width*scale-viewWidth)/2),maxY=Math.max(0,(height*scale-viewHeight)/2);
  return {x:Math.min(maxX,Math.max(-maxX,x)),y:Math.min(maxY,Math.max(-maxY,y))};
}
// Use the same swipe distance on a failed photo. The user can still go back
// to a readable neighbour without dismissing the viewer.
export function adjacentPhoto(index:number,count:number,width:number,x:number,y:number,velocityX:number):number|undefined{
  if(width<=0||index<0||index>=count||Math.abs(x)<=Math.abs(y))return undefined;
  if(Math.abs(x)<=width*0.18&&Math.abs(velocityX)<=600)return undefined;
  const target=index+(x<0?1:-1);
  return target>=0&&target<count?target:undefined;
}
export function privatePhotoPath(path:string,filesDir:string):boolean{
  if(!path.startsWith(filesDir+'/'))return false;
  const parts=path.slice(filesDir.length+1).split('/');
  if(parts.some(p=>!p||p==='.'||p==='..'||/[\\%\x00-\x1f]/.test(p)))return false;
  return parts[0]==='generated-images'&&parts.length===2&&parts[1].endsWith('.png')||
    parts[0]==='chat-attachments'&&parts.length===3&&/\.(jpg|jpeg|png|webp|heic|heif|gif|bmp)$/i.test(parts[2]);
}

// PhotoAccessHelper can return a per-item error code in place of a URI.
// Reject the whole selection before opening any image for writing.
export function photoDestinationsValid(targets:string[],sources:string[]):boolean{
  if(targets.length!==sources.length||new Set(targets).size!==targets.length)return false;
  return targets.every((target:string)=>typeof target==='string'&&/^(file|datashare):\/\/\S+$/.test(target)&&!sources.includes(target));
}
