// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/GeneratedImageMessageCard.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ToolActivityStatusUi } from '../../eta/model/conversation';
import type { ImageEntry, ImageProgress } from './imageGen';

export interface GeneratedCard {
  id:string;
  status:ToolActivityStatusUi;
  tiles:ImageEntry[];
  progress?:ImageProgress;
}
export function placeholderRatio(value:string):number{
  const ratio=value.trim();
  if(!['16:9','9:16','4:3','3:4','3:2','2:3'].includes(ratio))return 1;
  const [w,h]=ratio.split(':').map(Number);return w/h;
}
export function generatedRatio(tile:ImageEntry):number{
  return tile.width>0&&tile.height>0?Math.max(0.62,Math.min(1.85,tile.width/tile.height)):1;
}
// The journal holds tool outcomes and the gallery owns ordered, private images.
// A missing gallery batch must never suppress the result for a failed call.
export function generatedCards(tiles:ImageEntry[],steps:ToolActivityStatusUi[],progress?:ImageProgress):GeneratedCard[]{
  const batches=new Map<string,GeneratedCard>();
  for(const tile of tiles){
    const id=tile.batch||tile.id;
    if(!batches.has(id))batches.set(id,{id,status:'Success',tiles:[]});
    batches.get(id)!.tiles.push(tile);
  }
  const queued=[...batches.values()],cards:GeneratedCard[]=[];
  for(const [index,status] of steps.entries()){
    if(status==='Running')continue;
    const batch=status==='Success'?queued.shift():undefined;
    cards.push(batch||{id:'notice-'+String(index),status,tiles:[]});
  }
  cards.push(...queued);
  if(progress)cards.push({id:'pending-'+String(progress.startedAt),status:'Running',progress,tiles:[]});
  return cards;
}
