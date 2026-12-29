// Android MessageSelectionState, MessageSelectionBottomBar and AgentAppRoot
// @ bc970716. Independent ephemeral APP-OWNED text selection model ONLY.
// No persisted state, navigation registration, clipboard, share, delete, tools,
// files, network or model calls. The actual chat controller must own the facts.
import type { Conversation, ChatTurn } from '../../conversations';
import type { AgentChatMessageUi } from '../../eta/model/conversation';
import { ExplicitLongImageSelection, LongImageTextBlock, projectSelectedChatText, projectSelectedLongImageText } from './selectedLongImageText';
import { LONG_IMAGE_MAX_BLOCKS,LONG_IMAGE_MAX_CHARS } from './longImageMemoryLayout';

/** The legacy single-bitmap consumer keeps its native budget. The homepage
 * applies the Android article budget only at the point of image export. */
interface SelectionLimits {readonly blocks:number;readonly characters:number;readonly blockCharacters:number}
export const plainTextSelection:SelectionLimits={
  blocks:Infinity,characters:Infinity,blockCharacters:Infinity
};
const singleBitmap:SelectionLimits={blocks:LONG_IMAGE_MAX_BLOCKS,characters:LONG_IMAGE_MAX_CHARS,blockCharacters:LONG_IMAGE_MAX_CHARS};

export interface LocalMessageSelectionContext {
  conversation:Conversation|null;
  selectedConversationId:string;
  // Optional committed-document identity supplied only with an exact durable
  // projection (no live runtime overlay); never substitutes for intent checks.
  sourceRevision?:number;
  // Current presented message page (not pixel viewport). Never manufacture IDs
  // from a file, other conversation or raw repository-only hidden rows.
  visibleMessages:readonly AgentChatMessageUi[];
  ready:boolean;busy:boolean;active:boolean;editing:boolean;mutationPending:boolean;
  visible:boolean;actionsEnabled:boolean;
}
export interface LocalMessageSelectionSnapshot {
  readonly conversationId:string;
  readonly selectedIds:readonly string[];
  readonly session:number;
  readonly active:boolean;
  readonly previewOpen:boolean;
}
interface Witness { readonly id:string; readonly block:LongImageTextBlock;readonly keys:readonly string[] }
interface SelectionState {
 readonly conversationId:string;
 readonly revision:number;
 readonly session:number;
 readonly turnStamp:string;
 readonly witnesses:readonly Witness[];
 readonly previewOpen:boolean;
}
function allowed(context:LocalMessageSelectionContext):Conversation|null {
  const c=context.conversation;
  return context.ready&&!context.busy&&!context.active&&!context.editing&&!context.mutationPending&&context.visible&&context.actionsEnabled&&
    c&&c.id!==''&&c.id===context.selectedConversationId&&c.mode==='chat'&&Number.isFinite(c.updatedAt)&&
    Array.isArray(c.turns)&&c.turns.every(t=>t.status!=='running')&&Array.isArray(context.visibleMessages)?c:null;
}
function turnStamp(c:Conversation):string {
  // No message content, model/step/attachment data, or persisted fingerprint.
  // Even a newly completed reply that appears between two view updates clears.
  return JSON.stringify(c.turns.map(t=>[t.id,t.mode,t.status,t.startedAt,t.endedAt??null]));
}
interface SourceIndex { visible:Map<string,AgentChatMessageUi|null>; turns:Map<string,ChatTurn|null> }
function putUnique<T>(map:Map<string,T|null>,id:string,value:T):void {
  map.set(id,map.has(id)?null:value);
}
/** Build one index for the live presented page and durable identities. Null
 * marks duplicates permanently (including a third duplicate); no ID is inferred. */
function indexSource(c:Conversation,visible:readonly AgentChatMessageUi[]):SourceIndex {
  const messages=new Map<string,AgentChatMessageUi|null>(),turns=new Map<string,ChatTurn|null>();
  for(const m of visible)putUnique(messages,m.id,m);
  for(const t of c.turns){putUnique(turns,t.id+'-user',t);putUnique(turns,t.id+'-assistant',t);}
  return {visible:messages,turns};
}
function witness(c:Conversation,index:SourceIndex,id:string,limits:SelectionLimits):Witness|null {
  if(!id)return null;
  const m=index.visible.get(id),turn=index.turns.get(id);
  if(!m||!turn)return null;
  if(turn.mode!=='chat'||turn.status!=='completed'||!Array.isArray(turn.steps)||turn.steps.length!==0)return null;
  // A visible UI message must agree with the actual selected durable record,
  // not an invented row with a matching ID. Reasoning/tool/notice never qualify.
  const keys=turn.attachments??[];
  if(!Array.isArray(keys))return null;
  if(m.kind==='user'){
    const shown=m.attachments??[];
    if(!Array.isArray(shown)||shown.length!==keys.length||shown.some((k,i)=>keys[i]!==k))return null;
    if(id!==turn.id+'-user'||m.content!==turn.request||!Array.isArray(m.images)||m.images.length!==0)return null;
  }else if(m.kind==='assistant'){
    if(id!==turn.id+'-assistant'||m.isStreaming||m.characterEditable||m.candidateCount!==1||m.selectedCandidate!==0||m.content!==turn.reply)return null;
  }else return null;
  // Both exact source identity and duplicates were already checked globally.
  // Reuse the single-turn projector on the indexed actual durable turn, not an
  // N-turn scan for every candidate. Whole-selection preview rechecks full c.
  const blocks=projectSelectedChatText({...c,turns:[turn]},{conversationId:c.id,messageIds:[id]});
  return blocks?.length===1&&blocks[0].text.length<=limits.blockCharacters?{id,block:blocks[0],keys:keys.slice()}:null;
}
/** IDs of exact, currently presented complete literal rows only. Used for
 * ordinary menus; the reducer revalidates each tap again. */
export function eligibleLocalMessageIds(context:LocalMessageSelectionContext,limits:SelectionLimits=singleBitmap):string[]{
  const c=allowed(context);if(!c)return [];
  const index=indexSource(c,context.visibleMessages);
  return context.visibleMessages.filter(m=>!!witness(c,index,m.id,limits)).map(m=>m.id);
}
function fits(witnesses:readonly Witness[],limits:SelectionLimits):boolean {
  return witnesses.length<=limits.blocks&&witnesses.reduce((n,w)=>n+w.block.text.length,0)<=limits.characters;
}
function sameWitness(a:Witness,b:Witness|null):boolean {
  return !!b&&a.id===b.id&&a.block.speaker===b.block.speaker&&a.block.text===b.block.text&&
    a.block.omittedImages===b.block.omittedImages&&a.keys.length===b.keys.length&&a.keys.every((key,i)=>b.keys[i]===key);
}
/** Immutable state transitions. Only an explicit, currently visible message
 * intent may enter or toggle selection. Public snapshots expose IDs only. */
export class LocalMessageSelection {
 constructor(private readonly limits:SelectionLimits=singleBitmap){}
 private state:SelectionState|null=null;
 private epoch:number=0;
 snapshot():LocalMessageSelectionSnapshot {
   const s=this.state;
   return {conversationId:s?.conversationId??'',selectedIds:s?s.witnesses.map(w=>w.id):[],session:s?.session??0,active:!!s,previewOpen:s?.previewOpen??false};
 }
 clear():boolean {const changed=this.state!==null;this.state=null;return changed;}
 /** Call on every real owner snapshot/update and again before any intent.
  * Clear on switch/edit/run/overlay/navigation or selected source change. */
 sync(context:LocalMessageSelectionContext):boolean {
   const s=this.state;if(!s)return false;
   const c=allowed(context);
   if(!c||c.id!==s.conversationId||c.updatedAt!==s.revision||turnStamp(c)!==s.turnStamp||!fits(s.witnesses,this.limits))return this.clear();
   const index=indexSource(c,context.visibleMessages);
   if(!s.witnesses.every(w=>sameWitness(w,witness(c,index,w.id,this.limits))))return this.clear();
   return false;
 }
 start(context:LocalMessageSelectionContext,expectedConversationId:string,firstId?:string):boolean {
   this.sync(context);const c=allowed(context);
   if(!c||c.id!==expectedConversationId||this.state)return false;
   const index=indexSource(c,context.visibleMessages);
   const first=firstId===undefined?null:witness(c,index,firstId,this.limits);
   if(firstId!==undefined&&!first)return false;
   if(firstId===undefined&&!context.visibleMessages.some(m=>!!witness(c,index,m.id,this.limits)))return false;
   if(!Number.isSafeInteger(this.epoch+1))return false;
   this.state={conversationId:c.id,revision:c.updatedAt,session:++this.epoch,turnStamp:turnStamp(c),witnesses:first?[first]:[],previewOpen:false};
   return true;
 }
 toggle(context:LocalMessageSelectionContext,expectedConversationId:string,session:number,id:string):boolean {
   this.sync(context);const s=this.state,c=allowed(context);
   if(!s||!c||s.conversationId!==expectedConversationId||c.id!==expectedConversationId||s.session!==session||s.previewOpen)return false;
   const w=witness(c,indexSource(c,context.visibleMessages),id,this.limits);if(!w)return false;
   const selected=s.witnesses.some(v=>v.id===id),next=selected?s.witnesses.filter(v=>v.id!==id):[...s.witnesses,w];
   // Reject the entire attempted toggle when over limit; never truncate or
   // silently remove prior selections. UI owner may show existing limit copy.
   if(!fits(next,this.limits))return false;
   this.state={...s,witnesses:next};return true;
 }
 /** Return an ID-only intent, never rendered text or a retained conversation.
  * Recheck all selected literal messages atomically in current source. */
 private currentIntent(context:LocalMessageSelectionContext,expectedConversationId:string,session:number):ExplicitLongImageSelection|null {
   this.sync(context);const s=this.state,c=allowed(context);
   if(!s||!c||s.conversationId!==expectedConversationId||c.id!==expectedConversationId||s.session!==session||!s.witnesses.length)return null;
   const intent:ExplicitLongImageSelection={conversationId:c.id,messageIds:s.witnesses.map(w=>w.id)};
   const blocks=projectSelectedLongImageText(c,intent);
   if(!blocks||blocks.length!==intent.messageIds.length||blocks.length>this.limits.blocks||
     blocks.reduce((n,b)=>n+b.text.length,0)>this.limits.characters)return null;
   // Durable source order comes from projectSelectedLongImageText, never tap order.
   return intent;
 }
 openPreview(context:LocalMessageSelectionContext,expectedConversationId:string,session:number):ExplicitLongImageSelection|null {
   const intent=this.currentIntent(context,expectedConversationId,session),s=this.state;
   if(!intent||!s||s.previewOpen)return null;
   this.state={...s,previewOpen:true};return intent;
 }
 readPreviewSelection(context:LocalMessageSelectionContext,expectedConversationId:string,session:number):ExplicitLongImageSelection|null {
   const intent=this.currentIntent(context,expectedConversationId,session);
   return this.state?.previewOpen?intent:null;
 }
 cancel(context:LocalMessageSelectionContext,expectedConversationId:string,session:number):boolean {
   this.sync(context);return this.state?.conversationId===expectedConversationId&&this.state.session===session?this.clear():false;
 }
 closePreview(context:LocalMessageSelectionContext,expectedConversationId:string,session:number):boolean {
   this.sync(context);const s=this.state;
   if(!s||s.conversationId!==expectedConversationId||s.session!==session||!s.previewOpen)return false;
   this.state={...s,previewOpen:false};return true;
 }
 /** Controller integrates only after pre-existing confirmations/overlays are
  * handled. First back closes preview, second exits selection; no nav otherwise. */
 back(context:LocalMessageSelectionContext):boolean {
   this.sync(context);const s=this.state;if(!s)return false;
   if(s.previewOpen){this.state={...s,previewOpen:false};return true;}
   return this.clear();
 }
}
