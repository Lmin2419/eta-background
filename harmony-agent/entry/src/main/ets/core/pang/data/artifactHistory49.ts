// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/artifact/{Artifact,ArtifactHistory}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { AgentChatMessageUi } from '../../eta/model/conversation';
import { LocalChart,parseLocalChart } from '../../eta/presentation/localArtifactCatalog';
import { webArtifact,CARD_LIMIT } from '../media/webArtifact';

export interface ReplyArtifact {
  kind:string; body:string; title:string; complete:boolean; chart?:LocalChart;
}
export interface Revisions {items:ReplyArtifact[];superseded:boolean}

export function replyArtifact(language:string|null,body:string,streaming:boolean):ReplyArtifact|null {
  if(!language||!body||body.length>CARD_LIMIT)return null;
  const label=language.trim().toLowerCase();
  const kind=label==='htm'?'html':label==='tsv'?'csv':label;
  if(!['html','svg','csv','chart'].includes(kind)||!body.trim())return null;
  const text=kind==='csv'?body.replace(/^[\n\r]+|[\n\r]+$/g,''):body.trim();
  if(kind==='csv'){
    const rows=text.split(/\r\n?|\n/,9);
    const complete=rows.length===9&&rows.every(row=>/[,\t]/.test(row));
    return complete||streaming?{kind,body,title:rows[0].slice(0,64),complete}:null;
  }
  if(kind==='chart'){
    const chart=parseLocalChart(text);
    if(chart)return {kind,body:text,title:chart.title,complete:true,chart};
  }else{
    const page=webArtifact(kind,text);
    if(page)return {kind,body:text,title:page.title,complete:true};
    if(streaming)return {kind,body:text,title:/<title\b[^>]*>([^<]{1,180})<\/title\s*>/i.exec(text)?.[1].trim().slice(0,64)||'',complete:false};
  }
  return streaming?{kind,body:text,title:'',complete:false}:null;
}

export function cardVersions(original:ReplyArtifact,group?:Revisions):Revisions{
  const last=group?.items[group.items.length-1];
  return group&&last?.kind===original.kind&&last.body===original.body&&last.complete===original.complete&&last.title===original.title
    ?group:{items:[original],superseded:false};
}

function single(content:string,backtick:number,tilde:number):ReplyArtifact|null{
  if(backtick>=0&&tilde>=0)return null;
  const marker=tilde>=0?'~~~':'```';
  const start=Math.max(backtick,tilde);
  if(start<0||start>0&&content[start-1]!=='\n')return null;
  const first=content.indexOf('\n',start+3);
  if(first<start+4||first>start+15)return null;
  const end=content.indexOf(marker,first);
  if(end<=first||content[end-1]!=='\n'||content.indexOf(marker,end+3)>=0)return null;
  const body=content.slice(first+1,end).replace(/\r?\n$|\r$/,'');
  return replyArtifact(content.slice(start+3,first),body,false);
}

// These are Android's parsing budgets. They never trim the chat or its saved messages.
export function completedWindow(messages:AgentChatMessageUi[],previous:AgentChatMessageUi[]=[]):AgentChatMessageUi[]{
  let count=0;
  let changed:AgentChatMessageUi[]|undefined;
  for(let i=Math.max(messages.length-120,0);i<messages.length;i++){
    const row=messages[i];
    if(row.kind!=='user'&&(row.kind!=='assistant'||row.isStreaming))continue;
    if(!changed&&row!==previous[count])changed=previous.slice(0,count);
    changed?.push(row);
    count++;
  }
  return changed||(count===previous.length?previous:previous.slice(0,count));
}

export function revisionGroups(messages:AgentChatMessageUi[]):Map<string,Revisions>{
  const result=new Map<string,Revisions>();
  let previous:string|undefined;
  let versions:ReplyArtifact[]=[];
  let revise=false;
  let budget=1500000;
  for(const row of messages.slice(-120)){
    if(row.kind==='user'){
      revise=/调整|改为|改成|改一下|换成|一点|改回|上一版|上个版本|修改|修订|revise|change the|make it/i.test(row.content.slice(0,160));
      continue;
    }
    if(row.kind!=='assistant'||row.isStreaming)continue;
    let card:ReplyArtifact|null=null;
    const content=row.content;
    if(content.length<=330000){
      const backtick=content.indexOf('```'),tilde=content.indexOf('~~~');
      if(backtick>=0||tilde>=0){
        budget-=content.length;
        if(budget<0)break;
        card=single(content,backtick,tilde);
      }
    }
    const old=versions[versions.length-1];
    if(card&&old&&previous!==undefined&&revise&&card.kind===old.kind&&
       (card.title===old.title||!card.title||!old.title)){
      result.set(previous,{items:[old],superseded:true});
      versions=versions.slice(-7).concat(card);
      result.set(row.id,{items:versions,superseded:false});
    }else versions=card?[card]:[];
    previous=row.id;
    revise=false;
  }
  return result;
}
