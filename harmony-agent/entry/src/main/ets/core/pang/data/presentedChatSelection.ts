// App-owned presented chat page receipt; adapted from Android MessageSelection and ChatHistoryPaging @ bc970716.
// Holds only the rendered message IDs, never a message body. The controller supplies live source.
import { AgentChatMessageUi } from '../../eta/model/conversation';
import { LocalMessageSelection, LocalMessageSelectionContext, LocalMessageSelectionSnapshot, eligibleLocalMessageIds } from './localMessageSelection';
import type { ExplicitLongImageSelection } from './selectedLongImageText';

interface PageReceipt { conversationId:string; start:number; ids:readonly string[] }
interface EligibilityCache {receipt:PageReceipt;revision:number;id:string;length:number;eligibleIds:readonly string[]}
export interface ChatMessageSelectionView extends LocalMessageSelectionSnapshot { pageToken:number; eligibleIds:readonly string[] }
export interface ChatSelectionRow { active:boolean; selectable:boolean; selected:boolean; pageToken:number; session:number; conversationId:string }
export function selectionRow(view:ChatMessageSelectionView,id:string):ChatSelectionRow{
  return {active:view.active,selectable:view.eligibleIds.includes(id),selected:view.selectedIds.includes(id),pageToken:view.pageToken,session:view.session,conversationId:view.conversationId};
}
export function emptyChatMessageSelection():ChatMessageSelectionView{return {conversationId:'',selectedIds:[],session:0,active:false,previewOpen:false,pageToken:0,eligibleIds:[]};}

/** One mounted chat body may report the actual page. Every action is rechecked
 * against the exact current suffix and current owner/token, so a delayed row
 * callback cannot select a hidden/foreign/stale record. */
export class PresentedChatSelection {
  private owner=0;
  private ownerEpoch=0;
  private pageToken=0;
  private receipt:PageReceipt|null=null;
  private selection=new LocalMessageSelection();
  private eligibility:EligibilityCache|null=null;
  claim():number {
    if(!Number.isSafeInteger(this.ownerEpoch+1))return 0;
    this.owner=++this.ownerEpoch;this.receipt=null;this.eligibility=null;this.selection.clear();this.pageToken++;return this.owner;
  }
  release(owner:number):boolean{
    if(!owner||owner!==this.owner)return false;
    this.owner=0;this.receipt=null;this.eligibility=null;this.selection.clear();this.pageToken++;return true;
  }
  present(owner:number,conversationId:string,start:number,ids:readonly string[]):boolean{
    if(!owner||owner!==this.owner||!conversationId||!Number.isSafeInteger(start)||start<0||!Array.isArray(ids)||!ids.length||ids.some(id=>typeof id!=='string'||!id))return false;
    if(this.receipt?.conversationId===conversationId&&this.receipt.start===start&&this.receipt.ids.length===ids.length&&this.receipt.ids.every((id,i)=>id===ids[i]))return false;
    this.receipt={conversationId,start,ids:ids.slice()};this.eligibility=null;this.pageToken++;return true;
  }
  private scope(context:LocalMessageSelectionContext):LocalMessageSelectionContext{
    const r=this.receipt,all=context.visibleMessages;
    const valid=!!this.owner&&!!r&&r.conversationId===context.selectedConversationId&&r.start>=0&&r.start+r.ids.length===all.length&&r.ids.every((id,i)=>all[r.start+i]?.id===id);
    return {...context,visible:context.visible&&valid,visibleMessages:valid&&r?all.slice(r.start):[]};
  }
  view(context:LocalMessageSelectionContext):ChatMessageSelectionView{
    const r=this.receipt,c=context.conversation,revision=context.sourceRevision;
    // Idle cache: a real repository commit/replace/load, page receipt, conversation,
    // overlay or any owner gate invalidates. Runtime overlays never opt in.
    const canCache=!!r&&!!this.owner&&!!c&&c.id===context.selectedConversationId&&c.mode==='chat'&&
      context.ready&&!context.busy&&!context.active&&!context.editing&&!context.mutationPending&&context.visible&&context.actionsEnabled&&
      typeof revision==='number'&&Number.isSafeInteger(revision);
    const prior=this.eligibility;
    const hit=canCache&&prior!==null&&prior.receipt===r&&prior.revision===revision&&prior.id===context.selectedConversationId&&prior.length===context.visibleMessages.length;
    if(!hit&&prior){this.eligibility=null;this.pageToken++;}
    let eligibleIds:readonly string[];
    if(hit&&!this.active()){
      // No full source/page traversal on repeated idle snapshots. The cached
      // array is never returned by reference; every actual gesture revalidates.
      eligibleIds=prior!.eligibleIds;
    }else{
      const scoped=this.scope(context);if(this.selection.sync(scoped))this.pageToken++;
      eligibleIds=hit?prior!.eligibleIds:eligibleLocalMessageIds(scoped);
      if(canCache&&!hit&&r&&typeof revision==='number')this.eligibility={receipt:r,revision,id:context.selectedConversationId,length:context.visibleMessages.length,eligibleIds};
    }
    const state=this.selection.snapshot();
    return {...state,conversationId:state.active?state.conversationId:eligibleIds.length?context.selectedConversationId:'',pageToken:this.pageToken,eligibleIds:eligibleIds.slice()};
  }
  active():boolean{return this.selection.snapshot().active;}
  clear():boolean{if(!this.selection.clear())return false;this.pageToken++;return true;}
  private matches(context:LocalMessageSelectionContext,token:number,conversationId:string):LocalMessageSelectionContext|null{
    const scoped=this.scope(context);if(this.selection.sync(scoped))this.pageToken++;
    return token===this.pageToken&&conversationId===scoped.selectedConversationId&&scoped.visible?scoped:null;
  }
  start(context:LocalMessageSelectionContext,token:number,conversationId:string,firstId?:string):boolean{
    const scoped=this.matches(context,token,conversationId);if(!scoped||!this.selection.start(scoped,conversationId,firstId))return false;
    this.pageToken++;return true;
  }
  toggle(context:LocalMessageSelectionContext,token:number,conversationId:string,session:number,id:string):boolean{
    const scoped=this.matches(context,token,conversationId);return !!scoped&&this.selection.toggle(scoped,conversationId,session,id);
  }
  openPreview(context:LocalMessageSelectionContext,token:number,conversationId:string,session:number):boolean{
    const scoped=this.matches(context,token,conversationId);return !!scoped&&!!this.selection.openPreview(scoped,conversationId,session);
  }
  readPreview(context:LocalMessageSelectionContext,conversationId:string,session:number):ExplicitLongImageSelection|null{
    const scoped=this.scope(context);if(this.selection.sync(scoped))this.pageToken++;
    return this.selection.readPreviewSelection(scoped,conversationId,session);
  }
  cancel(context:LocalMessageSelectionContext,conversationId:string,session:number):boolean{
    const scoped=this.scope(context);if(!this.selection.cancel(scoped,conversationId,session))return false;this.pageToken++;return true;
  }
  closePreview(context:LocalMessageSelectionContext,conversationId:string,session:number):boolean{
    return this.selection.closePreview(this.scope(context),conversationId,session);
  }
  back(context:LocalMessageSelectionContext):boolean{
    const prior=this.selection.snapshot();const handled=this.selection.back(this.scope(context));
    if(prior.active&&!this.selection.snapshot().active)this.pageToken++;
    return handled;
  }
}
