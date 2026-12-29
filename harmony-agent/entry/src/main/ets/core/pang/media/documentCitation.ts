// Ported from agent/document/DocumentCitation.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { Conversation } from '../../conversations';
import { attachmentAlias,attachmentExt,isChatImage,validAttachment } from './attachmentKeys';
import { checkedQuery,DocumentQuery } from './tableReader';

export const DOCUMENT_ORIGIN='https://files.pang.invalid/';
export interface DocumentCitation {alias:string;query:DocumentQuery;}
export interface CitationPreview {key:string;query:DocumentQuery;}
export interface CitationHost {open:(link:string)=>void;}

export function documentLink(key:string,query:DocumentQuery):string{
  const q=checkedQuery(query);
  const args:string[]=[];
  if(!q.range)args.push('page='+String(q.page));
  if(q.sheet)args.push('sheet='+encodeURIComponent(q.sheet).replace(/\(/g,'%28').replace(/\)/g,'%29'));
  if(q.range)args.push('range='+encodeURIComponent(q.range));
  return DOCUMENT_ORIGIN+attachmentAlias(key)+'?'+args.join('&');
}

export function parseDocumentCitation(value:string):DocumentCitation|null{
  if(!value.startsWith(DOCUMENT_ORIGIN)||value.length>1024||value.includes('#')||/[\x00-\x20\x7f]/.test(value))return null;
  const parts=value.slice(DOCUMENT_ORIGIN.length).split('?'),alias=parts[0];
  if(parts.length>2||!validAttachment(alias+'~file')||attachmentAlias(alias+'~file')!==alias)return null;
  const args=new Map<string,string>();
  try{
    if(parts.length===2)for(const item of parts[1].split('&')){
      const pair=item.split('=');
      if(pair.length!==2||!['page','range','sheet'].includes(pair[0])||!pair[1]||args.has(pair[0]))return null;
      const decoded=decodeURIComponent(pair[1].replace(/\+/g,' '));
      if(/[\x00-\x1f\x7f-\x9f]/.test(decoded))return null;
      args.set(pair[0],decoded);
    }
    const page=args.get('page')??'1';
    if(!/^[1-9]\d{0,7}$/.test(page)||Number(page)>50000000)return null;
    const query=checkedQuery({page:Number(page),sheet:args.get('sheet'),range:args.get('range')});
    return {alias,query};
  }catch(_){return null;}
}

/** Only committed snapshots visible to that particular answer are eligible.
 * Never infer a path from the URL, browse a draft, or follow it on the web. */
export function resolveDocumentCitation(conversation:Conversation|undefined,message:string,content:string,link:string):CitationPreview|null{
  const citation=parseDocumentCitation(link);
  if(!conversation||!citation||!content.includes(link))return null;
  const turns=conversation.turns;
  const index=turns.findIndex(turn=>turn.id+'-assistant'===message);
  if(index<0||turns[index].reply!==content||turns[index].status==='running')return null;
  for(let i=index;i>=0;i--){
    if(turns[i].waitingNetwork)continue;
    for(const key of turns[i].attachments||[]){
      if(!validAttachment(key)||isChatImage(key)||attachmentAlias(key)!==citation.alias)continue;
      if((citation.query.sheet||citation.query.range)&&!['csv','tsv','xlsx'].includes(attachmentExt(key)))return null;
      return {key,query:citation.query};
    }
  }
  return null;
}
