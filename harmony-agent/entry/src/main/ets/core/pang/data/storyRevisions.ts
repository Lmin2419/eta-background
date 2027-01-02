import { retrySeries } from '../chat/retryCountdown';
// Ported from data/repository/CharacterBackupData.kt and agent/roleplay/RoleplayMessageState.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ChatTurn,Conversation } from '../../conversations';
import type { RoleplayReplyRevision } from '../../eta/model/runtimeProjection';
import { conversationMessage,ConversationMessage } from '../../eta/model/conversation';
import { readRevision } from '../chat/replyActions';

interface SourceBlock {turn:ChatTurn;assistant:boolean;content:string;revision?:RoleplayReplyRevision}
interface Link {transcriptMessageId:string;blockOrder:number}
interface PendingBody {turn:ChatTurn;assistant:boolean;revision:RoleplayReplyRevision}
interface ExportRevisions {next:number;json?:string;history?:ConversationMessage[]}
function record(raw:unknown):Record<string,unknown>{
  if(!raw||typeof raw!=='object'||Array.isArray(raw))throw Error('invalid roleplay revisions');
  return raw as Record<string,unknown>;
}

// Index Android message IDs while streaming. Retain only text and ownership,
// and install revisions after checking every link and candidate for this chat.
export class BackupRevisionIndex{
  private blocks=new Map<string,SourceBlock>();
  constructor(private normalize:(id:string)=>string){}
  add(id:string,turn:ChatTurn,type:string,content:string):void{
    if(type==='user'||type==='assistant')this.blocks.set(id,{turn,assistant:type==='assistant',content});
  }
  apply(value:string):void{
    const state=record(JSON.parse(value)),links=record(state.links??{}),revisions=record(state.revisions??{});
    const pending=record(state.pendingRewrites??{});
    for(const id of Object.keys(links)){
      const link=record(links[id]),order=link.blockOrder??0;
      if(!this.blocks.has(this.normalize(id))||typeof link.transcriptMessageId!=='string'||!link.transcriptMessageId.trim()||
        typeof order!=='number'||!Number.isSafeInteger(order)||order<0)throw Error('invalid roleplay link');
    }
    for(const id of Object.keys(revisions)){
      const block=this.blocks.get(this.normalize(id));
      if(!block||!Object.prototype.hasOwnProperty.call(links,id))throw Error('invalid roleplay revision');
      block.revision=readRevision(revisions[id],block.content);
    }
    const interrupted:ChatTurn[]=[];
    for(const key of Object.keys(pending)){
      const target=pending[key];
      if(!key.trim()||typeof target!=='string'||!Object.prototype.hasOwnProperty.call(links,target))throw Error('invalid roleplay rewrite');
      const block=this.blocks.get(this.normalize(target));
      if(!block?.assistant)throw Error('invalid roleplay target');
      interrupted.push(block.turn);
    }
    const groups=new Map<ChatTurn,SourceBlock[]>(),updates:PendingBody[]=[];
    for(const block of this.blocks.values()){
      if(block.assistant){
        const group=groups.get(block.turn)||[];group.push(block);groups.set(block.turn,group);
      }else if(block.revision)updates.push({turn:block.turn,assistant:false,revision:readRevision(block.revision,block.turn.request)});
    }
    for(const [turn,blocks] of groups){
      if(!blocks.some(b=>b.revision))continue;
      // PANG stores an answer as one row. For segmented Android answers,
      // retain each alternate with the other segments at their selected text.
      const join=(values:string[]):string=>values.filter(Boolean).join('\n');
      const original=join(blocks.map(b=>b.revision?.original??b.content));
      const candidates:string[]=[];let selected=-1;
      blocks.forEach((block,index)=>{
        const source=block.revision;
        if(!source)return;
        source.candidates.forEach((text,n)=>{
          if(n===source.selected){if(selected>=0)return;selected=candidates.length;}
          candidates.push(join(blocks.map((b,i)=>i===index?text:b.content)));
        });
      });
      updates.push({turn,assistant:true,revision:readRevision({original,candidates,selected},turn.reply)});
    }
    for(const row of updates){
      if(row.assistant)row.turn.replyCandidates=row.revision;
      else row.turn.questionCandidates=row.revision;
    }
    for(const turn of interrupted)turn.rewriteInterrupted=true;
  }
}
export function exportStoryRevisions(chat:Conversation,start:number):ExportRevisions{
  const links:Record<string,Link>={},revisions:Record<string,RoleplayReplyRevision>={},history:ConversationMessage[]=[];
  let next=start;
  const emit=(assistant:boolean,single:boolean,text:string,revision?:RoleplayReplyRevision):void=>{
    const type=assistant?'assistant':'user';
    const id=(single?'pang-single-'+type+'-':'message_')+String(next++);
    if(!chat.story)return;
    links[id]={transcriptMessageId:id,blockOrder:0};
    if(revision)revisions[id]=readRevision(revision,text);
    history.push({...conversationMessage(type,text),messageId:id});
  };
  for(const turn of chat.turns){
    if(!turn.deletedUser){
      const suffix=(turn.supplements||[]).map(s=>'\n'+s.text).join(''),q=turn.questionCandidates;
      emit(false,!!turn.deletedAssistant,turn.request+suffix,q&&suffix?
        {original:q.original+suffix,candidates:q.candidates.map(value=>value+suffix),selected:q.selected}:q);
    }
    next+=Number(!!turn.reasoning)+turn.steps.length+retrySeries(turn.retryRounds).length+Number(!!turn.reviewFailures);
    if(turn.reply&&!turn.deletedAssistant)emit(true,!!turn.deletedUser,turn.reply,turn.replyCandidates);
    if(turn.notice||turn.waitingNetwork)next++;
  }
  return {next,...(chat.story&&Object.keys(revisions).length?{json:JSON.stringify({links,revisions,pendingRewrites:{}}),history}:{})};
}
