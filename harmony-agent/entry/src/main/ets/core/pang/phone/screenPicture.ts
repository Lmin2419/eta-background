// Ported from agent/operate/ScreenPicture.kt @ bc97071. 解码和缩图由平台给，这里只比较和换算。
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
const CELL=15,STATUS=0.04,INK=48,POINTS=5,EDGE=8;
export const PICTURE_WIDTH=270,SEND_EDGE=1280,SEND_QUALITY=75;
/** 缩成 PICTURE_WIDTH 宽的灰度图。 */
export interface GrayPicture {width:number;height:number;gray:Uint8Array}
/** 发给模型的图：长边缩小、补黑成正方形；across、down 把图上的 0–999 换回屏幕的 0–999。 */
export interface SentPicture {image:string;across:number;down:number}
export interface PictureCodec {gray(image:string):Promise<GrayPicture|undefined>;light(image:string):Promise<SentPicture>}
/** 读不出来时照原样发，位置不用换算。 */
export const plainPictures:PictureCodec={gray:async()=>undefined,light:async image=>({image,across:1,down:1})};
/** 屏幕上的位置；落在补出来的黑边里为 undefined。 */
export function toScreen(sent:SentPicture,x:number,y:number):{x:number;y:number}|undefined{
  const left=Math.round(x*sent.across),top=Math.round(y*sent.down);
  return left>999+EDGE||top>999+EDGE?undefined:{x:Math.min(left,999),y:Math.min(top,999)};
}
/** 粗略认是不是同一屏：分成 6×12 块，每块亮度分四档。 */
export function placeOf(picture:GrayPicture|undefined):string{
  if(!picture)return '';
  const sums=new Array<number>(72).fill(0),counts=new Array<number>(72).fill(0);
  for(let y=0;y<picture.height;y++)for(let x=0;x<picture.width;x++){
    const block=Math.trunc(y*12/picture.height)*6+Math.trunc(x*6/picture.width);
    sums[block]+=picture.gray[y*picture.width+x];counts[block]++;
  }
  return sums.map((sum,at)=>counts[at]?Math.trunc(sum/counts[at]/64):0).join('');
}
/** cells：变了几格；share：有内容的格子里变了多少（0–1）。 */
export interface PictureChange {cells:number;share:number}
/** 换了一屏、滑动过、弹了对话框（底下变暗）：原来看的位置不能再用。 */
export function pictureMoved(change:PictureChange):boolean{return change.share>0.4;}
/** 两屏差多少；有一张读不出为 undefined，大小不一样（转屏）算全变了。最上面状态栏那一截不算。 */
export function comparePictures(before?:GrayPicture,after?:GrayPicture):PictureChange|undefined{
  if(!before||!after)return undefined;
  if(before.width!==after.width||before.height!==after.height)return {cells:Number.MAX_SAFE_INTEGER,share:1};
  let changed=0,filled=0;
  for(let top=Math.trunc(before.height*STATUS);top<before.height;top+=CELL)for(let left=0;left<before.width;left+=CELL){
    let points=0,low1=255,high1=0,low2=255,high2=0;
    for(let y=top;y<Math.min(top+CELL,before.height);y++)for(let x=left;x<Math.min(left+CELL,before.width);x++){
      const a=before.gray[y*before.width+x],b=after.gray[y*before.width+x];
      if(Math.abs(a-b)>INK)points++;
      low1=Math.min(low1,a);high1=Math.max(high1,a);low2=Math.min(low2,b);high2=Math.max(high2,b);
    }
    if(points>=POINTS)changed++;
    if(points>=POINTS||high1-low1>INK||high2-low2>INK)filled++;
  }
  return {cells:changed,share:filled?changed/filled:0};
}
