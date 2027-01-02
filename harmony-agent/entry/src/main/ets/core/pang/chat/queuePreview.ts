import type { QueuedMessageUi } from '../../eta/model/conversation';
import { isChatImage } from '../media/attachmentKeys';
// Ported from SecretMask.kt and AgentChatQueueStrip.kt
// @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Display only: never return matches, store data, alter the queued item,
// or use this summary for editing, copying, or sending.
interface MaskSpan {start:number;end:number;masked:string}
const KEEP=8;
const DOT='•';
const keyBlock=/-----BEGIN [A-Z0-9 ]{0,40}PRIVATE KEY-----[\s\S]{1,16384}?-----END [A-Z0-9 ]{0,40}PRIVATE KEY-----/g;
const address=/[a-z][a-z0-9+.-]{0,30}:\/\/[^\s/:@?#]{0,256}:([^\s/@?#]{1,256})@/g;
const prefixed:RegExp[]=[
  /sk-[A-Za-z0-9_-]{20,}/g,
  /AIza[A-Za-z0-9_-]{35}/g,
  /gh[pousr]_[A-Za-z0-9]{36,}/g,
  /github_pat_\w{22,}/g,
  /glpat-[A-Za-z0-9_-]{20,}/g,
  /npm_[A-Za-z0-9]{36,}/g,
  /hf_[A-Za-z0-9]{30,}/g,
  /A[KS]IA[A-Z0-9]{16}\b/g,
  /LTAI[A-Za-z0-9]{12,20}\b/g,
  /AKID[A-Za-z0-9]{28,36}\b/g,
  /xox[abprs]-[A-Za-z0-9-]{10,}/g,
  /[sr]k_(?:live|test)_[A-Za-z0-9]{16,}/g,
  /whsec_[A-Za-z0-9]{24,}/g,
  /eyJ[A-Za-z0-9_-]{8,2048}\.eyJ[A-Za-z0-9_-]{8,2048}\.[A-Za-z0-9_-]{8,2048}/g
];
function maskKeyBlock(value:string):string {
  const begin=value.match(/^-----BEGIN [A-Z0-9 ]{0,40}PRIVATE KEY-----/)?.[0]??'';
  const end=value.match(/-----END [A-Z0-9 ]{0,40}PRIVATE KEY-----$/)?.[0]??'';
  // Same begin/end markers and whitespace as Android; also protect known
  // key bodies on the marker line rather than exposing a one-line key.
  return begin+value.slice(begin.length,value.length-end.length).replace(/[^\s]/g,DOT)+end;
}
function collectMatches(text:string):MaskSpan[]{
  if(text.length<12)return [];
  const found:MaskSpan[]=[];
  let match:RegExpExecArray|null;
  keyBlock.lastIndex=0;
  while((match=keyBlock.exec(text))!==null){
    found.push({start:match.index,end:match.index+match[0].length,masked:maskKeyBlock(match[0])});
  }
  address.lastIndex=0;
  while((match=address.exec(text))!==null){
    const end=match.index+match[0].length-1;
    found.push({start:end-match[1].length,end,masked:DOT.repeat(match[1].length)});
  }
  for(const pattern of prefixed){
    pattern.lastIndex=0;
    while((match=pattern.exec(text))!==null){
      const value=match[0];
      // Fixed Android exception: ordinary sk- identifiers with no digits.
      if(value.startsWith('sk-')&&!/\d/.test(value))continue;
      found.push({start:match.index,end:match.index+value.length,masked:value.slice(0,KEEP)+DOT.repeat(value.length-KEEP)});
    }
  }
  found.sort((a,b)=>a.start-b.start||b.end-a.end);
  const out:MaskSpan[]=[];
  for(const span of found)if(out.length===0||span.start>=out[out.length-1].end)out.push(span);
  return out;
}
/** Best-effort original PANG queue privacy presentation, not a general secret
 * detector. Unknown formats are not identified. The caller retains the exact
 * underlying item; recall/edit/send must never use this display value. */
export function maskPangQueuePreview(content:string):string {
  return maskReferenceText(content).replace(/\s+/g,' ').trim();
}
/** Keep line breaks in read-only reference previews and history transcripts. */
export function overlapsMaskedText(content:string,start:number,end:number):boolean{
  return collectMatches(content).some(span=>start<span.end&&end>span.start);
}
export function maskReferenceText(content:string):string {
  const spans=collectMatches(content);
  let at=0,result='';
  for(const span of spans){result+=content.slice(at,span.start)+span.masked;at=span.end;}
  result+=content.slice(at);
  return result;
}

export interface QueuedPreview {text:string;images:number;files:number}
export function queuedPreview(item:QueuedMessageUi):QueuedPreview{
  const text=maskPangQueuePreview(item.content);
  // In an imported draft the two attachment lists are already split. Local
  // drafts store only opaque shelf IDs, which are never displayed here.
  if(!item.attachments?.length)return {text,images:item.pendingImages.length,files:item.pendingFileReferences.length};
  const images=item.attachments.filter(isChatImage).length;
  return {text,images,files:item.attachments.length-images};
}
