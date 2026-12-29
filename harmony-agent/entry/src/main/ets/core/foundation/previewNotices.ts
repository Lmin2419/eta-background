// An isolated notification service for PangLaunchHomePreview. Never request
// a system grant from Previewer. The first request is refused, then allowed.
import { FoundationController } from './controller';
import { ChatNotifications } from '../notices/chatNotifications';
import { TaskLedger } from '../runtime';
import { NoticeView } from '../notifications';
import { ConversationStorage } from '../conversations';

function memory():ConversationStorage{
  let value='';
  return {read:async()=>value,write:async(next:string)=>{value=next;}};
}

export async function preparePreviewNotices(controller:FoundationController):Promise<void>{
  let sequence=0,requests=0;
  const ledger=new TaskLedger(memory(),()=>String(++sequence).padStart(20,'0'));
  const cards=new Map<number,NoticeView>();
  await ledger.load();
  const notices=new ChatNotifications(ledger,memory(),{
    request:async()=>++requests>1,
    enabled:async()=>requests>1,
    activeIds:async()=>Array.from(cards.keys()),
    canAlert:async()=>false,
    publish:async(view:NoticeView)=>{cards.set(view.id,view);},
    cancel:async(id:number)=>{cards.delete(id);}
  },()=>controller.changed(),memory());
  await notices.load();
  controller.ports.chatNotifications=notices;
}
