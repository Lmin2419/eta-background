// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentChatBody.kt,
// ChatHistoryPaging.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { Revisions,completedWindow,revisionGroups } from '../../../core/pang/data/artifactHistory49';
import { ChatScrollEdges } from './ChatScrollEdges';
import { messagePage } from '../../../core/eta/conversationDrawer';
import { FoundationController, ChatView, emptyShellState } from '../../../core/foundation/controller';
import { MarkdownBlock } from '../../../core/eta/markdown/markdownModel';
import { mayNeedReplyPages, ReplyPages } from '../../../core/eta/markdown/replyPages';
import { AgentTimelineEntry, expandReplyPages, toTimelineEntries } from '../../../core/eta/agentChatTimelineEntries';
import { AgentChatMessageUi } from '../../../core/eta/model/conversation';
import { LengthMetrics } from '@kit.ArkUI';
import { historyPrepend, ChatHistoryPagingController, VisibleHistoryItem, PagingConfiguration, HistoryViewport, ChatHistoryBoundaryKey, ChatBottomSentinelKey } from '../../../core/eta/chatHistoryPaging';
import { resolveBottomFollowDecision, resolveBottomUnread, resolveKeepBottomAnchored, smoothBottomFollowStep } from '../../../core/eta/agentChatScrollPolicy';
import { MarkdownRenderStore } from '../../../core/eta/markdown/markdownRendering';
import { EtaMessageDefaults as C, EtaComponentSizes as S } from '../../../core/eta/tokens';
import { parseEtaMarkdown } from '../../../platform/EtaMarkdownParser';
import { EtaFrameLoop } from '../../../platform/EtaFrameLoop';
import { TurnTextSource, turnSegments } from '../../../core/pang/chat/turnTextSelection';
import { ContextCompactionNotice } from '../../pang/chat/ContextCompactionNotice';
import { foldFinishedTurns } from '../../../core/eta/turnProcessFold';
import { ChatMessageItem } from './ChatMessageItem';
import { AgentWorkProcess } from './AgentWorkProcess';
import { inlineFailureId } from '../../../core/tasks/localTaskView';
import { failedNoticeRetryEligible } from '../../../core/pang/chat/failedNoticeRetry';
import { ChatMessageSelectionView, ChatSelectionRow, emptyChatMessageSelection } from '../../../core/pang/data/presentedChatSelection';
@Observed
class TimelineItem {
  highlighted:boolean=false;
  revisions:Revisions|undefined=undefined;
  latestAnswer:boolean=false;
  startsTurn:boolean=false;
  data:AgentTimelineEntry;
  showTurnStats:boolean;
  selection:ChatSelectionRow;
  constructor(data:AgentTimelineEntry,showTurnStats:boolean,selection:ChatSelectionRow){this.data=data;this.showTurnStats=showTurnStats;this.selection=selection;}
}
class ChatDataSource implements IDataSource {
  items:TimelineItem[]=[];
  private listeners:DataChangeListener[]=[];
  private showTurnStats:boolean=true;
  private selection:ChatMessageSelectionView=emptyChatMessageSelection();
  private eligible=new Set<string>();private selected=new Set<string>();
  private rowSelection(entry:AgentTimelineEntry):ChatSelectionRow{const key=entry.kind==='message'?entry.message.id:entry.key;return {active:this.selection.active,selectable:this.eligible.has(key),selected:this.selected.has(key),pageToken:this.selection.pageToken,session:this.selection.session,conversationId:this.selection.conversationId};}
  setSelection(view:ChatMessageSelectionView):void{
    this.selection=view;this.eligible=new Set(view.eligibleIds);this.selected=new Set(view.selectedIds);
    for(const item of this.items){const value=this.rowSelection(item.data),old=item.selection;
      if(old.active!==value.active||old.selectable!==value.selectable||old.selected!==value.selected||old.pageToken!==value.pageToken||old.session!==value.session||old.conversationId!==value.conversationId)item.selection=value;}
  }
  setTurnStatsVisibility(visible:boolean):void{
    if(this.showTurnStats===visible)return;this.showTurnStats=visible;
    for(const item of this.items){if(item.showTurnStats!==visible)item.showTurnStats=visible;}
  }
  totalCount():number{return this.items.length;}
  getData(index:number):TimelineItem{return this.items[index];}
  private completed:AgentChatMessageUi[]=[];
  private groups=new Map<string,Revisions>();
  update(entries:AgentTimelineEntry[],messages:AgentChatMessageUi[]=[]):void {
    const window=completedWindow(messages,this.completed);
    if(window!==this.completed){
      this.groups=revisionGroups(window);
      this.completed=window;
    }
    const old=new Map<string,TimelineItem>();for(const item of this.items)old.set(item.data.key,item);
    const keysChanged=this.items.length!==entries.length||entries.some((entry,index)=>this.items[index]?.data.key!==entry.key);
    const prepended=entries.length>this.items.length?historyPrepend(this.items.map(item=>item.data.key),entries.map(row=>row.key)):0;
    // A long reply can share one message across hundreds of rows. Comparing
    // the entire message again for each page makes stream updates quadratic.
    const changed=new Map<string,boolean>();
    this.items=entries.map(entry=>{
      const item=old.get(entry.key);
      const group=entry.kind==='message'?this.groups.get(entry.message.id):undefined;
      if(!item){
        const added=new TimelineItem(entry,this.showTurnStats,this.rowSelection(entry));
        added.revisions=group;
        return added;
      }
      if(item.revisions!==group)item.revisions=group;
      const prior=item.data;
      if(entry.kind==='message'&&prior.kind==='message'&&(entry.page||prior.page)){
        const id=entry.message.id;
        if(!changed.has(id))changed.set(id,JSON.stringify(prior.message)!==JSON.stringify(entry.message));
        if(changed.get(id)||prior.page!==entry.page)item.data=entry;
      }else if(JSON.stringify(prior)!==JSON.stringify(entry))item.data=entry;
      return item;
    });
    // Only the final answer keeps its actions expanded. Re-evaluate both old and
    // new holders when a streaming turn changes, without resetting Markdown state.
    let seenAnswer=false;
    for(let i=this.items.length-1;i>=0;i--){
      const item=this.items[i],entry=item.data;
      const starts=i>0&&entry.kind==='message'&&entry.message.kind==='user';
      const answer=entry.kind==='message'&&entry.message.kind==='assistant'&&!entry.page?.prefix;
      const latest=answer&&!seenAnswer;
      if(item.latestAnswer!==latest)item.latestAnswer=latest;
      if(item.startsTurn!==starts)item.startsTurn=starts;
      if(answer)seenAnswer=true;
    }
    if(keysChanged){
      // Use one ArkUI update family for this entire LazyForEach. ADD keeps
      // mounted rows and native scroll position while a drag is in progress.
      const changes:DataOperation[]=[];
      if(prepended)changes.push({type:DataOperationType.ADD,index:0,count:prepended});
      else changes.push({type:DataOperationType.RELOAD});
      this.listeners.forEach(listener=>listener.onDatasetChange(changes));
    }
  }
  registerDataChangeListener(listener:DataChangeListener):void{if(!this.listeners.includes(listener))this.listeners.push(listener);}
  unregisterDataChangeListener(listener:DataChangeListener):void{this.listeners=this.listeners.filter(l=>l!==listener);}
}
@Component
struct TimelineEntryView {
  controller:FoundationController|undefined=undefined;
  @ObjectLink item:TimelineItem;
  @Prop activeWork:string='';
  onUserExpansion:(key:string,expanded:boolean)=>void=()=>{};
  @Prop actionsEnabled:boolean=true;
  @Prop retryConversationId:string='';
  store:MarkdownRenderStore|undefined=undefined;
  build(){Column(){if(this.item.data.kind==='message'){ChatMessageItem({message:this.item.data.message,revisions:this.item.revisions,latestAnswer:this.item.latestAnswer,startsTurn:this.item.startsTurn,replyPage:this.item.data.page,selection:this.item.selection,actionsEnabled:this.actionsEnabled,retryConversationId:this.retryConversationId,showTurnStats:this.item.showTurnStats,controller:this.controller,store:this.store})}else{AgentWorkProcess({controller:this.controller,foldedTurn:this.item.data.foldedTurn,subagents:this.controller?.ports.subagents,chat:this.controller?.ports.chats.selectedId||'',evidence:this.controller?.ports.evidence,identity:this.item.data.key,onUserExpansion:this.onUserExpansion,messages:this.item.data.messages,active:this.activeWork===this.item.data.key,store:this.store}).enabled(!this.item.selection.active)}}.width('100%').backgroundColor(this.item.highlighted?$r('app.color.pang_control_fill'):$r('app.color.eta_transparent'))
    .id(this.item.highlighted?'chat-find-highlight':'')}
}
@Component
export struct AgentChatBody {
  @Prop @Watch('chatChanged') chat:ChatView=emptyShellState().chat;
  @Prop failedRetryAllowed:boolean=false;
  @Prop mutationPending:boolean=false;
  @Prop @Watch('updateTurnStats') showTurnStats:boolean=true;
  controller:FoundationController|undefined=undefined;
  @Provide('pangTurnTextSource') private turnTextSource:TurnTextSource={
    read:(id:string,content:string)=>turnSegments(this.chat.messages,id,content)
  };
  @State @Watch('bottomChanged') private anchored:boolean=true;
  @State private earlier:boolean=false;
  @State private activeWork:string='';
  @Consume('pangFoldFinished') @Watch('chatChanged') private foldFinished:boolean=true;
  private expandedTurns:Set<string>=new Set<string>();
  private source:ChatDataSource=new ChatDataSource();
  private scroller:Scroller=new Scroller();
  private pages:ReplyPages=new ReplyPages();
  private store:MarkdownRenderStore=new MarkdownRenderStore(parseEtaMarkdown,
    (id:string,blocks:MarkdownBlock[])=>this.documentChanged(id,blocks));
  private identity:string='';
  private pendingReply:string='';
  private limit:number=C.PageSize;
  private start:number=0;
  private entries:AgentTimelineEntry[]=[];
  private paging:ChatHistoryPagingController|undefined=undefined;
  private frames:EtaFrameLoop|undefined=undefined;
  @Provide('pangCompletionViewport') private viewportHeight:number=0;
  private firstIndex:number=0;
  private lastIndex:number=0;
  private dragging:boolean=false;
  @State @Watch('bottomChanged') private atBottom:boolean=false;
  @State private unreadBelow:boolean=false;
  private readingWork:string='';
  private readingTurn:string='';
  private readingStartLength:number=-1;
  private mounted:boolean=false;
  private compacting:boolean=false;
  private lastFollow:boolean=true;
  private lastMessageCount:number=0;
  private pageOwner:number=0;
  private pageReceiptTimer:number=-1;
  aboutToAppear():void {
    this.mounted=true;
    this.pageOwner=this.controller?.claimMessageSelectionPage()??0;
    this.updateTurnStats();
    this.frames=new EtaFrameLoop(this.getUIContext(),(seconds:number)=>this.follow(seconds));
    this.refresh();
  }
  aboutToDisappear():void {
    clearTimeout(this.findTimer);this.mounted=false;this.frames?.stop();this.rememberViewport();this.store.clear();this.pages.clear();clearTimeout(this.pageReceiptTimer);
    const controller=this.controller,owner=this.pageOwner;this.pageOwner=0;
    if(controller&&owner)setTimeout(()=>controller.releaseMessageSelectionPage(owner),0);
  }
  private reportPage(start:number,messages:AgentChatMessageUi[]):void {
    clearTimeout(this.pageReceiptTimer);const controller=this.controller,owner=this.pageOwner,id=this.identity,ids=messages.map(m=>m.id);
    if(!controller||!owner||!id)return;
    // Defer publication until ArkUI has finished this real layout update. A
    // late refresh from the old mounted conversation may never publish its IDs.
    this.pageReceiptTimer=setTimeout(()=>{if(this.mounted&&this.pageOwner===owner&&this.identity===id)controller.presentMessageSelectionPage(owner,id,start,ids);},0);
  }
  private updateTurnStats():void{this.source.setTurnStatsVisibility(this.showTurnStats);}
  private viewport():HistoryViewport {
    const visible:VisibleHistoryItem[]=[];
    for(let index=this.firstIndex;index<=this.lastIndex;index++){
      const data=this.entries[index-(this.earlier?1:0)];if(data){try{visible.push({key:data.key,offset:this.scroller.getItemRect(index).y});}catch(_){}}
    }
    return {measured:this.viewportHeight>0,firstVisibleItemIndex:this.firstIndex,visibleItems:visible,isScrollInProgress:this.dragging,canScrollForward:!this.atBottom};
  }
  private configuration():PagingConfiguration {return {entryKeys:this.entries.map(e=>e.key),messageStartIndex:(this.chat.earlierTurns||0)+this.start,messageCount:this.chat.messages.length-this.start,hasEarlier:this.earlier,loadState:this.chat.historyLoadState||'Idle',enabled:!this.chat.active,canReleasePages:!this.chat.active&&!this.chat.messageSelection.active,keepBottomAnchored:this.anchored};}
  private chatChanged():void {this.refresh();}
  private documentChanged(id:string,blocks:MarkdownBlock[]):void {
    if(!this.mounted)return;
    if(this.pendingReply===id){this.refresh();return;}
    if(!this.entries.some(e=>e.kind==='message'&&e.message.kind==='assistant'&&e.message.id===id))return;
    if(this.pages.update(id,blocks))this.refresh(true);
  }
  private bottomChanged():void {
    // The list can overflow on the layout pass *after* a final stream chunk.
    // Only count growth since the reader actually opened this work card.
    const grew=!!this.readingWork&&this.readingStartLength>=0&&
      (this.chat.rows[this.chat.rows.length-1]?.reply.length||0)>this.readingStartLength;
    const unread=resolveBottomUnread(this.unreadBelow,this.chat.active,this.anchored,this.atBottom,grew);
    if(unread!==this.unreadBelow)this.unreadBelow=unread;
  }
  private previousFindTarget:string='';
  private previousFindSequence:number=0;
  private findTimer:number=-1;
  private glow:string='';
  private highlight(target:string):void{
    this.glow=target;
    for(const item of this.source.items){
      const matched=!!target&&item.data.kind==='message'&&item.data.message.id===target;
      if(item.highlighted!==matched)item.highlighted=matched;
    }
  }
  private revealFindTarget():void{
    const target=this.chat.find?.target||'',sequence=this.chat.find?.sequence||0;
    if(this.previousFindTarget===target&&this.previousFindSequence===sequence){this.highlight(this.glow);return;}
    this.previousFindTarget=target;this.previousFindSequence=sequence;
    clearTimeout(this.findTimer);
    this.highlight(target);
    if(!target)return;
    this.anchored=false;this.frames?.stop();
    const id=this.identity;
    new EtaFrameLoop(this.getUIContext(),()=>{
      if(!this.mounted||id!==this.identity||this.chat.find?.target!==target||this.chat.find?.sequence!==sequence)return false;
      // User and assistant messages are individual entries even when the tool process is collapsed.
      // Re-read the index after layout so earlier pages and a deleted hit cannot shift the selected row.
      const index=this.entries.findIndex(entry=>entry.kind==='message'&&entry.message.id===target);
      if(index>=0){
        try{
          this.scroller.scrollToIndex(index+(this.earlier?1:0),false,ScrollAlign.CENTER);
          this.findTimer=setTimeout(()=>{if(this.mounted&&this.identity===id)this.highlight('');},1800);
          return false;
        }catch(_){}
      }
      const find=this.controller?.findInChat;
      if(find?.owner===id&&find.unavailable(target,sequence)){
        this.getUIContext().getPromptAction().showToast({message:$r('app.string.find_chat_unavailable')});
      }
      return false;
    }).start();
  }
  private refresh(newPages:boolean=false):void {
    if(!this.mounted)return;
    const switched=this.identity!==this.chat.id;
    if(switched){this.expandedTurns.clear();this.pendingReply='';this.rememberViewport();this.readingWork='';this.store.clear();this.pages.clear();this.identity=this.chat.id;this.limit=C.PageSize;this.anchored=this.chat.followBottom;this.paging=undefined;this.entries=[];}
    if(this.readingWork&&this.readingTurn!==this.tailTurn()){
      this.readingWork='';
      this.anchored=this.chat.followBottom;
    }
    if(switched||this.lastFollow!==this.chat.followBottom)this.anchored=this.chat.followBottom;
    // A manual command must bring its cancel action into reach. Background
    // compaction leaves a reader's position untouched.
    const manual=this.chat.compaction==='manual';
    if(manual&&(switched||!this.compacting)){this.readingWork='';this.anchored=true;}
    this.compacting=manual;
    if(switched)this.unreadBelow=false;
    this.bottomChanged();
    this.lastFollow=this.chat.followBottom;
    if(!switched&&!this.anchored&&this.chat.messages.length>this.lastMessageCount)this.limit+=this.chat.messages.length-this.lastMessageCount;
    this.lastMessageCount=this.chat.messages.length;
    if(this.chat.find?.target){
      const target=this.chat.find.target;
      const index=this.chat.messages.findIndex(m=>m.id===target);
      if(index>=0)this.limit=Math.max(this.limit,this.chat.messages.length-index);
    }
    const page=messagePage(this.chat.messages,this.chat.messages.length,this.limit);this.start=page.startIndex;this.earlier=page.hasEarlierMessages||(this.chat.earlierTurns||0)>0;
    this.controller?.referencePage(this.identity,this.limit);
    const latest=page.messages[page.messages.length-1];
    const waiting=!!this.pendingReply;
    if((switched||waiting)&&this.anchored&&latest?.kind==='assistant'&&!latest.isStreaming&&mayNeedReplyPages(latest.content)){
      const session=this.store.get(latest.id);
      if(!session.primeCompleted(latest.content)){
        // Never flash the question or the first paragraphs above a pending
        // tail. Keep the rest of the shell responsive while the worker runs.
        this.pendingReply=latest.id;
        this.entries=[];this.source.update(this.entries);this.frames?.stop();
        return;
      }
      this.pages.update(latest.id,session.document.blocks);
    }
    this.pendingReply='';
    const raw=toTimelineEntries(page.messages,this.entries);
    const visible=this.foldFinished?foldFinishedTurns(raw,this.chat.active,this.expandedTurns,this.entries,
      new Set<string>(),this.chat.find?.target||''):raw;
    this.entries=expandReplyPages(visible,this.pages);
    const last=this.entries[this.entries.length-1];this.activeWork=last?.kind==='work'&&this.chat.active?last.key:'';
    this.source.setSelection(this.chat.messageSelection);this.source.update(this.entries,this.chat.messages);
    this.revealFindTarget();
    if(!newPages)this.reportPage(page.startIndex,page.messages);
    // Place the existing tail and sentinel before the next layout. Otherwise
    // insertion at the head briefly exposes the first page before follow().
    if((switched||waiting||newPages)&&this.anchored&&this.viewportHeight>0&&!this.dragging){
      this.scroller.scrollToIndex(this.entries.length+(this.earlier?1:0),false,ScrollAlign.END);
    }
    const retained=new Set<string>(this.chat.messages.slice(this.start).map(m=>m.id));for(const entry of this.entries)retained.add(entry.key);this.store.retain(retained);this.pages.retain(retained);
    if(!this.paging)this.paging=new ChatHistoryPagingController(this.configuration(),{
      loadEarlier:()=>{
        if(this.start===0&&(this.chat.earlierTurns||0)>0){this.controller?.pageHistory(this.identity,true);return;}
        this.limit+=C.PageSize;this.refresh();
      },
      bottomAnchorChanged:(value:boolean)=>{this.anchored=value;},
      viewportChanged:(latest:boolean)=>{if(latest&&!this.chat.find&&!this.chat.messageSelection.active&&this.limit>C.PageSize*3){this.limit=C.PageSize;this.controller?.pageHistory(this.identity,false);this.refresh();}},
      requestScrollToItem:(index:number,offset:number)=>{
        // Set the anchor before layout. A delayed frame could replace a
        // newer drag position or show the first row for one frame.
        if(!this.mounted||this.dragging||this.anchored)return;
        try{this.scroller.scrollToIndex(index,false,ScrollAlign.START,{extraOffset:LengthMetrics.vp(offset)});}
        catch(_){/* Native maintainVisibleContentPosition keeps the existing visible cells. */}
      }
    });
    else this.paging.configure(this.configuration(),this.viewport());
    if(switched&&!this.anchored){const id=this.identity,scroll=this.chat.scroll;new EtaFrameLoop(this.getUIContext(),()=>{if(this.mounted&&this.identity===id)try{this.scroller.scrollTo({xOffset:S.Dp0,yOffset:scroll});}catch(_){}return false;}).start();}
    if(this.anchored)this.frames?.start();
  }
  private follow(seconds:number):boolean {
    if(!this.mounted||!this.anchored||this.dragging||this.viewportHeight<=0)return false;
    const bottom=this.entries.length+(this.earlier?1:0);let sentinel:number|null=null;
    if(this.lastIndex>=bottom){try{const rect=this.scroller.getItemRect(bottom);sentinel=rect.y+rect.height+S.Dp16;}catch(_){}}
    const decision=resolveBottomFollowDecision(true,bottom,sentinel,this.viewportHeight,this.lastIndex);
    if(decision.requestIndex!==null)this.scroller.scrollToIndex(decision.requestIndex,false,ScrollAlign.END);
    else if(decision.scrollByPx>0)this.scroller.scrollBy(S.Dp0,smoothBottomFollowStep(decision.scrollByPx,seconds,1));
    else return false;
    return true;
  }
  private tailTurn():string {return this.chat.rows[this.chat.rows.length-1]?.id||'';}
  private workExpansion(key:string,expanded:boolean):void {
    if(!this.mounted)return;
    const row=this.entries.find(e=>e.kind==='work'&&e.key===key);
    if(!row||row.kind!=='work')return;
    if(row.foldedTurn!==undefined){
      if(expanded)this.expandedTurns.add(key);else this.expandedTurns.delete(key);
      // Freeze the reader's position before expanding rows above the answer.
      if(expanded){this.anchored=false;this.frames?.stop();}
      this.refresh();
    }
    if(expanded){
      if(!this.anchored&&!this.readingWork)return;
      this.readingWork=key;this.readingTurn=this.tailTurn();
      this.readingStartLength=this.chat.active?(this.chat.rows[this.chat.rows.length-1]?.reply.length||0):-1;
      this.anchored=false;
      this.frames?.stop();
    }else if(this.readingWork===key){
      this.readingWork='';
      // A collapsed work card may fit again. Let reach-end resume in that
      // case, without pulling the reader past text that just arrived.
      this.anchored=this.atBottom;
      if(this.anchored)this.frames?.start();
      else this.rememberViewport();
    }
  }
  private contentResized():void {
    if(this.anchored)this.frames?.start();
    else if(this.readingWork){
      try{this.atBottom=this.scroller.isAtEnd();}catch(_){}
    }
  }
  private returnToBottom():void {
    this.readingWork='';
    // scrollToIndex may not fire onScrollStop when the sentinel is already
    // in view. Persist the user's intent before a selection or layout refresh.
    this.anchored=true;this.atBottom=true;this.lastFollow=true;
    this.scroller.scrollToIndex(this.entries.length+(this.earlier?1:0),false,ScrollAlign.END);
    this.rememberViewport();
    this.frames?.start();
  }
  private rememberViewport():void {try{this.controller?.viewport(this.identity,this.scroller.currentOffset().yOffset,this.anchored||!!this.readingWork);}catch(_){}}
  private retryConversationFor(item:TimelineItem):string{
    if(!this.failedRetryAllowed||!this.controller||this.chat.messageSelection.active||this.chat.active||this.chat.messageEdit||item.data.kind!=='message')return '';
    const message=item.data.message;
    if(message.kind!=='notice'||message.code!=='RuntimeFailed')return '';
    const partial=inlineFailureId(this.chat);
    if(partial&&message.id===partial+'-notice'&&this.chat.rows[this.chat.rows.length-1].reply&&
      this.chat.queuedMessages.length===0)return this.chat.id;
    if(!this.chat.failedRetryNoticeIds.includes(message.id))return '';
    const rows=this.chat.rows.filter(row=>row.id+'-notice'===message.id);
    if(rows.length!==1)return '';
    return failedNoticeRetryEligible(this.chat.id,this.chat.id,true,message.id,rows[0],message)?this.chat.id:'';
  }
  build(){Stack({alignContent:Alignment.BottomEnd}){
    // The fixed 40vp start inset and the first bubble's 8vp top gap clear
    // the 48vp floating status row. The inset scrolls away with the first
    // message and never changes when a request starts or finishes.
    List({scroller:this.scroller,initialIndex:this.anchored?this.entries.length+(this.earlier?1:0):0}){
      if(this.earlier){ListItem(){Button(this.chat.historyLoadState==='Loading'?$r('app.string.conversation_loading'):$r('app.string.conversation_retry_earlier_messages')).accessibilityText(this.chat.historyLoadState==='Loading'?$r('app.string.conversation_loading'):$r('app.string.conversation_retry_earlier_messages')).constraintSize({minHeight:S.Dp48}).width('100%').backgroundColor($r('app.color.eta_transparent')).fontColor($r('app.color.miuix_on_surface_variant_summary')).enabled(!this.chat.active&&this.chat.historyLoadState!=='Loading').onClick(()=>this.paging?.requestEarlier(this.viewport()))}}
      LazyForEach(this.source,(item:TimelineItem)=>{ListItem(){TimelineEntryView({item,activeWork:this.activeWork,onUserExpansion:(key:string,expanded:boolean)=>this.workExpansion(key,expanded),actionsEnabled:!this.mutationPending&&!this.chat.active&&!this.chat.messageEdit&&!this.chat.messageSelection.active,retryConversationId:this.retryConversationFor(item),controller:this.controller,store:this.store}).onAreaChange(()=>this.contentResized())}},(item:TimelineItem)=>item.data.key)
      ListItem(){
        if(this.chat.compaction||this.chat.compactionProblem){
          ContextCompactionNotice({conversationId:this.chat.id,phase:this.chat.compaction||'',problem:this.chat.compactionProblem||'',reason:this.chat.compactionReason||'',summaryLength:this.chat.summarySize||0,limit:this.chat.summaryLimit||0,controller:this.controller})
            .onAreaChange(()=>this.contentResized())
        }else{
          // Offset the last row from the composer fade. The sentinel itself
          // carries the inset so follow(), search and return-to-bottom all
          // use the same item rectangle and the same final position.
          Row(){}.width('100%').height(S.Dp1+S.Dp24+S.Dp6)
        }
      }
    }.width('100%').height('100%').contentStartOffset(39).padding({bottom:S.Dp16}).scrollBar(BarState.Off).maintainVisibleContentPosition(true).id('eta-chat-message-list')
      .onAreaChange((_old,area)=>{const height=Number(area.height);
        if(Number.isFinite(height)&&height!==this.viewportHeight){this.viewportHeight=height;this.contentResized();}})
      .onScrollIndex((start:number,end:number)=>{this.firstIndex=start;this.lastIndex=end;this.paging?.maybeLoad(this.viewport());})
      .onWillScroll((offset:number,state:ScrollState,source:ScrollSource)=>{
        const user=source===ScrollSource.DRAG||source===ScrollSource.FLING;
        if(user&&offset!==S.Dp0)this.readingWork='';
        if(user&&offset<S.Dp0){this.anchored=false;this.atBottom=false;this.frames?.stop();}
        this.paging?.onPreScroll(-offset,user,this.viewport());return {offsetRemain:offset};
      })
      .onTouch((event:TouchEvent)=>{this.dragging=event.type===TouchType.Down||event.type===TouchType.Move;if(!this.dragging&&this.anchored)this.frames?.start();})
      .onReachEnd(()=>{this.atBottom=true;this.anchored=resolveKeepBottomAnchored(this.anchored,this.dragging&&!this.readingWork,true,!!this.readingWork);})
      .onDidScroll((offset:number)=>{if(offset<S.Dp0)this.atBottom=false;this.paging?.onPostScroll(-offset,this.viewport());})
      .onScrollStop(()=>{this.dragging=false;this.paging?.notifyViewport(this.viewport());this.rememberViewport();})
    ChatScrollEdges().hitTestBehavior(HitTestMode.None)
    if(!this.anchored&&!this.atBottom){
      Stack({alignContent:Alignment.TopEnd}){
        Button({type:ButtonType.Circle}){
          Image($r('app.media.ic_rounded_arrow_downward'))
            .width(S.Dp20).height(S.Dp20).fillColor($r('app.color.miuix_on_surface'))
        }.width(S.Dp48).height(S.Dp48).padding(S.Dp0)
          .backgroundColor($r('app.color.miuix_surface_container_high'))
          .border({width:S.Dp0_5,color:$r('app.color.eta_input_outline')})
          .shadow({radius:S.Dp8,color:$r('app.color.eta_input_shadow')})
          .accessibilityText($r('app.string.ui_back_to_bottom_32282e'))
          .id('pang-back-to-bottom').onClick(()=>this.returnToBottom())
        if(this.unreadBelow){
          Row(){}.width(S.Dp6).height(S.Dp6).borderRadius(S.Dp3)
            .backgroundColor($r('app.color.pang_brand')).margin({top:S.Dp3,right:S.Dp3})
            .hitTestBehavior(HitTestMode.None).id('pang-unread-below')
        }
      }.margin({right:S.Dp16,bottom:S.Dp12})
    }
  }.width('100%').height('100%')}
}
