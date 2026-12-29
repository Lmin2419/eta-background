// ui/app/AgentAppRoot.kt: ScheduledTaskDetail.onOpenRun @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type {FoundationController} from '../../foundation/controller';

// Never create a replacement conversation for a run whose archive was removed.
// selectConversation may return without navigating if a write is in progress.
export async function openScheduledArchive(controller:FoundationController|undefined,id:string|undefined):Promise<boolean>{
  if(!controller||!id?.trim()||!controller.ports.chats.get(id))return false;
  try{
    await controller.selectConversation(id);
    return controller.navigation.screen==='chat'&&controller.ports.chats.selectedId===id&&
      !controller.navigation.linePages.size&&!controller.navigation.localPanel;
  }catch(_){controller.log('ui','scheduled.archive.open');return false;}
}
