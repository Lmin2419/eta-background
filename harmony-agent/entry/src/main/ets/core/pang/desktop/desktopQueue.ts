// Ported from DesktopSessionState.kt and DesktopBridge.kt @ bc97071
import {DeskFrame,list,object,str} from './desktopControls';

export interface DeskQueued {
  id:string; rpcId:string; text:string; steering:boolean;
  echo:boolean; leaving:number;
}
export const DESK_HANDOFF_MS=3000;
function same(a:DeskQueued,b:DeskQueued):boolean{
  return a.id===b.id||!!a.rpcId&&a.rpcId===b.rpcId;
}
function delivered(row:DeskQueued,items:DeskFrame[]):boolean{
  return items.some(item=>item.k==='user'&&(row.id===item.id||!!row.rpcId&&row.rpcId===item.rpcId));
}

/** A server queue supersedes local sends by rpcId. A steering bubble stays in place
 * between the inbox removal and the committed user record, as in DesktopSessionState. */
export function desktopQueue(previous:DeskQueued[],frame:DeskFrame,running:boolean,now:number):DeskQueued[]{
  const snapshot=frame.t==='snapshot';
  const items=snapshot?list(frame.items):frame.t==='item'?[object(frame.item)]:[];
  const replace=snapshot||Array.isArray(frame.queue);
  const rows:DeskQueued[]=[];
  if(replace){
    for(const item of list(frame.queue)){
      const id=str(item.id);
      if(!id)continue;
      const row:DeskQueued={id,rpcId:str(item.rpcId),text:str(item.text),steering:item.placement==='steering',echo:false,leaving:0};
      if(!delivered(row,items)&&!rows.some(known=>same(known,row)))rows.push(row);
    }
  }
  for(const row of previous){
    if(delivered(row,items)||rows.some(known=>same(known,row)))continue;
    if(snapshot||row.echo&&!running)continue;
    if(row.leaving){
      if(running&&now-row.leaving<DESK_HANDOFF_MS)rows.push(row);
    }else if(!replace||row.echo&&running)rows.push(row);
    else if(row.steering&&running)rows.push({...row,leaving:now});
  }
  return rows;
}
