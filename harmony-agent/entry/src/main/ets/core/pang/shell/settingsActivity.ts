// SettingsHome.kt and AgentAppRoot.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type {ConversationSummary} from '../../conversations';
export interface SettingsActivity { today:number; running:number; desktop:number }
interface Updated {updatedAt:number}
export function settingsActivity(conversations:readonly ConversationSummary[],isRunning:(id:string)=>boolean,
  desktopRows:readonly Updated[],now:number=Date.now()):SettingsActivity {
  const start=new Date(now).setHours(0,0,0,0);
  let today=0,running=0,desktop=0;
  for(const chat of conversations){
    if(chat.updatedAt>=start&&!chat.archived)today++;
    if(isRunning(chat.id))running++;
  }
  for(const row of desktopRows)if(row.updatedAt>=start)desktop++;
  return {today,running,desktop};
}

// RegenerateWithModel.kt uses RegenerateMenuLimit = 8. This chooses a
// presentation only. The same full set remains selectable above the cutoff.
export function defaultModelPresentation(count:number):'providers'|'menu'|'sheet' {
  return count===0?'providers':count<=8?'menu':'sheet';
}
