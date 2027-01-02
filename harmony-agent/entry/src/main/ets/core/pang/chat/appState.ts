// Ported from ui/app/AgentAppState.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ModelChoice } from '../../foundation/controller';
import type { ChatActivity } from '../../foundation/chatRuntime';
import type { ProfileDocument } from '../../profiles';
import type { Conversation } from '../../conversations';
import { projectModelPicker } from '../../eta/modelPicker';
import { foundationPickerProviders } from '../../eta/foundationModelPicker';
import { summaryDetails } from './contextCompaction';

export type FeedbackKey='conversation_model_unavailable'|'eta_model_queued_next_turn'|
  'composer_reference_deferred'|'chat_queue_steer_images_deferred'|'ui_misc_compaction_stopped'|'ui_misc_compaction_interrupted'|
  'conversation_load_failed'|'conversation_load_turn_start'|'state_ui_the_earlier_context_has_been_compressed_and_will_cf6c86';

/** A toast is confined to the current shell, never a stored message or a model prompt. */
export class ChatFeedback {
  private listeners=new Set<(name:FeedbackKey,argument:string)=>void>();
  subscribe(listener:(name:FeedbackKey,argument:string)=>void):()=>void{
    this.listeners.add(listener);return ()=>{this.listeners.delete(listener);};
  }
  show(name:FeedbackKey,argument=''):void{
    this.listeners.forEach(listener=>{try{listener(name,argument);}catch(_){/* Window may be closing. */}});
  }
}
export function chatFallback(doc:ProfileDocument):ModelChoice|undefined{
  const groups=projectModelPicker(foundationPickerProviders(doc.profiles),null,null).providerGroups;
  const chosen=groups.find(group=>group.providerId===doc.selectedId)||groups[0];
  if(!chosen)return;
  const preferred=doc.profiles.find(p=>p.id===chosen.providerId)?.model;
  const found=chosen.models.find(m=>m.modelId===preferred)||chosen.models[0];
  return found?{key:found.id,profileId:found.providerId,provider:found.providerName,model:found.modelId}:undefined;
}
export function historyPreview(activity:ChatActivity|undefined,previous:string,label:(key:string,fallback:string)=>string):string{
  if(!activity?.active)return previous;
  if(activity.lastTool)return label('conversation_preview_tool_call','调用工具：%1$s').replace(/%(?:1\$)?s/g,()=>activity.lastTool||'').slice(0,48);
  if(activity.reply.trim())return activity.reply.slice(0,48);
  return label('conversation_preview_reasoning','PANG 正在思考');
}
export function revisionWasCompacted(chat:Conversation|undefined,userMessageId:string):boolean{
  if(!chat?.modelCheckpoint||chat.story)return false;
  const index=chat.turns.findIndex(t=>t.id+'-user'===userMessageId);
  if(index<0||chat.modelCheckpoint.sourceTurnIds[index]!==chat.turns[index].id)return false;
  return chat.turns.slice(0,index+1).filter(t=>!t.deletedUser&&!t.waitingNetwork).length<=summaryDetails(chat).covered;
}
