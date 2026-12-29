// Ported from app/src/main/kotlin/io/github/mangi/eta/data/library/LibraryIndex.kt
// and ui/library/LibraryScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ConversationDocument,Conversation,ChatTurn,ChatStep } from '../../conversations';
import type { CatalogResult,CatalogEntry } from '../../eta/presentation/localArtifactCatalog';
import { libraryCardsForTurn } from '../../eta/presentation/localArtifactCatalog';
import { safeWorkspaceName } from '../../workspace';

interface LibraryImage {id:string;batch?:string;}
export type LibraryImages=(owner:string,turn:string)=>LibraryImage[];
const revise=/调整|調整|改为|改為|改成|改一下|换成|換成|一点|一點|改回|上一版|上个版本|上個版本|修改|修订|修訂|revise|change the|make it/i;
function fileName(step:ChatStep):string{
  if(step.status!=='completed'||!['file_write','file_edit'].includes(step.tool)||!step.argsLength||!step.detail)return '';
  if(step.argsLength>step.detail.length)return '';
  const name=step.detail.slice(0,step.argsLength);
  try{
    if(safeWorkspaceName(name)!==name||name.trim()!==name||/^MEMORY(?:-role-.*)?\.md$/i.test(name))return '';
    return name;
  }catch{return '';}
}
function tools(chat:Conversation,turn:ChatTurn,images:LibraryImages):CatalogEntry[]{
  const rows:CatalogEntry[]=[];
  const add=(kind:'image'|'file',offset:number,key:string):void=>{
    const reference={conversationId:chat.id,turnId:turn.id,offset,kind};
    rows.push({reference,id:JSON.stringify([chat.id,turn.id,offset,kind]),asset:key,
      title:kind==='image'?'':key.slice(0,96),time:turn.endedAt??turn.startedAt});
  };
  turn.steps.forEach((step,index)=>{
    const name=fileName(step);
    if(name)add('file',index,name);
  });
  if(turn.steps.some(step=>step.status==='completed'&&step.tool==='generate_image')){
    const batches=new Map<string,number>();
    for(const [index,image] of images(chat.id,turn.id).entries()){
      const key=image.batch||image.id,count=batches.get(key)||0;
      if(!image.id||count>=4)continue;
      batches.set(key,count+1);
      add('image',index,image.id);
    }
  }
  return rows;
}

export function currentLibraryAsset(doc:ConversationDocument|null,selected:CatalogEntry,images:LibraryImages):CatalogEntry|undefined{
  const chats=doc?.conversations.filter(c=>c.id===selected.reference.conversationId);
  if(!chats||chats.length!==1)return;
  const found=chats[0].turns.filter(t=>t.id===selected.reference.turnId);
  if(found.length!==1)return;
  return tools(chats[0],found[0],images).find(row=>row.id===selected.id&&row.asset===selected.asset&&row.time===selected.time);
}
export function selectedLibraryVersion(entry:CatalogEntry,version:string):CatalogEntry{
  return entry.versions?.find(item=>item.id===version)||entry.versions?.[entry.versions.length-1]||entry;
}

// Keep only source references, titles and dates. Android processes 12 rows a
// batch, then yields before reading more. A newer refresh supersedes this one.
export async function scanLibraryCatalog(document:ConversationDocument,current:()=>boolean,images:LibraryImages=()=>[],
  pause:()=>Promise<void>=()=>new Promise(resolve=>setTimeout(resolve,0))):Promise<CatalogResult|null>{
  const entries:CatalogEntry[]=[];
  let read=0;
  for(const chat of document.conversations){
    const files=new Map<string,number>();
    let prior:number|undefined;
    const append=(entry:CatalogEntry,index?:number):number=>{
      if(index===undefined){entries.push(entry);return entries.length-1;}
      const old=entries[index];
      entries[index]={...old,title:entry.title||old.title,versions:[...(old.versions||[old]),entry]};
      return index;
    };
    for(const turn of chat.turns){
      if(!current())return null;
      if(++read%12===0){await pause();if(!current())return null;}
      for(const entry of tools(chat,turn,images)){
        if(entry.reference.kind==='file'&&entry.asset)files.set(entry.asset,append(entry,files.get(entry.asset)));
        else append(entry);
      }
      const cards=libraryCardsForTurn(chat,turn);
      if(cards.length!==1){prior=undefined;for(const card of cards)append(card);continue;}
      const card=cards[0],previous=prior!==undefined?entries[prior]:undefined;
      const edited=previous&&previous.reference.kind===card.reference.kind&&revise.test(turn.request.slice(0,160))&&
        (!previous.title||!card.title||card.title===previous.title);
      prior=append(card,edited?prior:undefined);
    }
  }
  if(!current())return null;
  entries.sort((a,b)=>b.time-a.time||a.id.localeCompare(b.id));
  return {entries,complete:true};
}
