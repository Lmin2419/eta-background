// TasksScreen.kt and HomeBackgroundTasks.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type {DeskState} from '../desktop/desktopClient';
import type {DesktopReferenceRow} from '../desktop/desktopReference';
import type {LocalTaskAvailability} from '../../tasks/localTaskView';

export function activeDesktopTasks(state:DeskState):DesktopReferenceRow[]{
  if(!state.online||!state.rowsLoaded)return [];
  return state.rows.filter(row=>row.busy&&!row.subagent&&!row.archived);
}

// Choose once on entry. A later completion must not move controls under a finger.
export function initialTaskTab(saved:boolean,local:LocalTaskAvailability,remote:DesktopReferenceRow[]):'running'|'saved'{
  if(saved)return 'saved';
  return local==='idle'&&!remote.length?'saved':'running';
}
