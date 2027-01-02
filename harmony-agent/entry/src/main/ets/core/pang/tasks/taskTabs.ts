// TasksScreen.kt and HomeBackgroundTasks.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type {DeskState} from '../desktop/desktopClient';
import type {DesktopReferenceRow} from '../desktop/desktopReference';
import type {LocalTaskAvailability} from '../../tasks/localTaskView';

export function activeDesktopTasks(state:DeskState):DesktopReferenceRow[]{
  if(!state.online||!state.rowsLoaded||state.cached)return [];
  return state.rows.filter(row=>row.busy&&!row.subagent&&!row.archived);
}

// Choose once on entry. A later completion must not move controls under a finger.
export function initialTaskTab(saved:boolean,local:LocalTaskAvailability,remote:DesktopReferenceRow[]):'running'|'saved'{
  if(saved)return 'saved';
  return local==='idle'&&!remote.length?'saved':'running';
}

export interface TaskActionLayout {side:number;right:number}
// The adjusted cover uses a 320vp content area. Preserve physical tap
// bounds without moving the clock or overlapping the adjacent add button.
export function taskActionLayout(cover:boolean,unitRatio:number):TaskActionLayout{
  const side=Number.isFinite(unitRatio)?Math.max(48,44*unitRatio):48;
  // The compact toolbar centers Schedule 32.5 physical dp from the
  // edge. Account for its 8vp end inset and the enlarged hit target.
  const right=cover&&Number.isFinite(unitRatio)?32.5*unitRatio-8-side/2:4;
  return {side,right:Math.max(4,right)};
}

// EtaSegmented.kt @ 263f2bc56. For two or three tabs only the entire row
// or one item per row divides the number of items evenly.
export function taskTabStacked(pane:number,count:number,widest:number):boolean{
  const width=Math.min(800,pane>0?pane:320)-2*(16+3);
  return (widest+16)*count>width;
}
export function taskTabPosition(x:number,width:number,count:number):number{
  if(!Number.isFinite(x)||!Number.isFinite(width)||width<=0||count<2)return -1;
  return Math.min(count-1,Math.max(0,x/width*count-0.5));
}
