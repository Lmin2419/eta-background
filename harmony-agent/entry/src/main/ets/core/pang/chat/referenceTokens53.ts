// Ported from ui/app/composer/{ReferenceTokens,ComposerInlineTokenTracker,ComposerTriggerDetector,
// ComposerSubmissionResolver}.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type ReferenceKind='file'|'chat'|'mcp'|'memory';
/** Keep Android's wire shape. Never parse reference JSON from message text. */
export interface ReferencePayload {
  name:string; file?:string; chat?:string; mcp?:string; tool?:string; memory?:string;
}
export interface ReferenceToken extends ReferencePayload { start:number; text:string }
export interface ReferenceHit { start:number; end:number; query:string; quoted:boolean }
export interface ReferenceEdit { text:string; tokens:ReferenceToken[]; cursor?:number }
export function referenceKind(row:ReferencePayload):ReferenceKind {
  return row.file?'file':row.chat?'chat':row.mcp?'mcp':'memory';
}
export function referenceKey(row:ReferencePayload):string {
  return JSON.stringify([referenceKind(row),row.file||row.chat||row.mcp||row.memory,row.tool||'']);
}
export function referenceLabel(row:ReferencePayload,title:string):string {
  if(row.mcp){
    const name=row.name.trim().replace(/\s+/g,'-')||'server', tool=row.tool?.trim().replace(/\s+/g,'-');
    return '@MCP:'+name+(tool?'/'+tool:'');
  }
  return '@'+title.replace(/\s+/g,' ').slice(0,48).replace(/[\ud800-\udbff]$/,'');
}
export function withinReferenceLimit(tokens:ReferenceToken[]):boolean {
  return tokens.length<=16&&tokens.filter(token=>token.chat).length<=3;
}
export function reconcileReferences(tokens:ReferenceToken[],text:string):ReferenceToken[] {
  return tokens.filter(token=>token.start>=0&&token.text.length>0&&text.startsWith(token.text,token.start)).sort((a,b)=>a.start-b.start);
}
export function decodeReferences(raw:string|undefined,text?:string):ReferenceToken[]{
  if(!raw||typeof raw!=='string')return [];
  try{
    const data=JSON.parse(raw) as ReferenceToken[];
    if(!Array.isArray(data))return [];
    const result:ReferenceToken[]=[];
    let end=0;
    for(const item of data){
      if(!item||typeof item.name!=='string'||typeof item.text!=='string'||!item.text.trim()||
         !Number.isSafeInteger(item.start)||item.start<end||item.start+item.text.length>2147483647)return [];
      const key=item.chat||item.file||item.memory||item.mcp;
      if(typeof key!=='string'||!key||/[\0\r\n]/.test(key))return [];
      const token:ReferenceToken={start:item.start,text:item.text,name:item.name};
      if(item.chat)token.chat=key;
      else if(item.file)token.file=key;
      else if(item.memory)token.memory=key;
      else{
        token.mcp=key;
        if(item.tool){
          if(typeof item.tool!=='string'||/[\0\r\n]/.test(item.tool))return [];
          token.tool=item.tool;
        }
      }
      end=item.start+item.text.length;
      result.push(token);
    }
    return text===undefined?result:reconcileReferences(result,text);
  }catch(_){return [];}
}
export function encodeReferences(tokens:ReferenceToken[]):string|undefined{
  return tokens.length?JSON.stringify(tokens.map(t=>({start:t.start,text:t.text,name:t.name,chat:t.chat,file:t.file,memory:t.memory,mcp:t.mcp,tool:t.tool}))):undefined;
}
export function shiftedReferences(tokens:ReferenceToken[],delta:number):ReferenceToken[]{
  return delta===0?tokens:tokens.map(token=>({...token,start:token.start+delta}));
}
export function alignedReferences(raw:string|undefined,source:string,target:string):string|undefined {
  const offset=source.indexOf(target);
  if(!raw||offset<0||!target)return undefined;
  return encodeReferences(reconcileReferences(shiftedReferences(decodeReferences(raw,source),-offset),target));
}
function literal(text:string,index:number):boolean{
  const before=text.slice(0,index),word=before.slice(Math.max(before.lastIndexOf(' '),before.lastIndexOf('\n'),before.lastIndexOf('\t'))+1).split(/\s/).pop()||'';
  if(word.includes('://')||word.startsWith('www.')||word.includes(']('))return true;
  let open='';
  for(const fence of before.match(/`{3,}|~{3,}/g)||[]){
    if(!open)open=fence[0];
    else if(open===fence[0])open='';
  }
  return !!open||(before.slice(before.lastIndexOf('\n')+1).match(/`/g)||[]).length%2!==0;
}
const punctuation="([{<`,;!?'\"，。、；：！？（）【】《》「」『』“”‘’";
function atBoundary(text:string,index:number,floor:number):boolean{
  if(index===floor)return true;
  const prev=text[index-1];
  return /\s/.test(prev)||punctuation.includes(prev)||').:]}-'.includes(prev)||/\p{Ideographic}$/u.test(text.slice(Math.max(0,index-2),index));
}
/** ReferenceEditor uses CLAIMED. Slash remains owned by the local command panel. */
export function referenceTrigger(text:string,start:number,end:number,tokens:ReferenceToken[]):ReferenceHit|null{
  if(start!==end||end<1||end>text.length)return null;
  let floor=0;
  for(const token of tokens){
    const tail=token.start+token.text.length;
    if(start>token.start&&start<=tail)return null;
    if(tail<=start)floor=Math.max(floor,tail);
  }
  const quoted=text.lastIndexOf('"',end-1);
  if(quoted>floor&&'@＠'.includes(text[quoted-1])&&atBoundary(text,quoted-1,floor)&&
      !/[\r\n]/.test(text.slice(quoted,end))&&!literal(text,quoted-1)){
    return {start:quoted-1,end,quoted:true,query:text.slice(quoted+1,end)};
  }
  for(let i=start-1;i>=floor;i--){
    const ch=text[i];
    if(ch==='@'||ch==='＠'){
      if(!atBoundary(text,i,floor)||literal(text,i))return null;
      return {start:i,end,quoted:false,query:text.slice(i+1,end)};
    }
    if(/\s/.test(ch)||punctuation.includes(ch))break;
  }
  return null;
}
export function typedReferences(text:string,tokens:ReferenceToken[],self:string,title:(id:string)=>string|undefined):ReferenceToken[]{
  const result=reconcileReferences(tokens,text);
  const ids=/[@＠](?:(session:)([A-Za-z0-9._:-]{1,128})|((?:conv-|assistant-|archive-)[A-Za-z0-9_-]{4,120}|(?:import-)?[a-f\d]{8}-[a-f\d]{4}-[a-f\d]{4}-[a-f\d]{4}-[a-f\d]{12}))/gi;
  for(const match of text.matchAll(ids)){
    const start=match.index!,id=(match[2]||match[3]).replace(/[.:,;]+$/,'');
    const end=start+(match[1]?9:1)+id.length;
    if(!id||id.toLowerCase()===self.toLowerCase()||/[a-zA-Z0-9._-]/.test(text[start-1]||'')||
      (end<text.length&&!/\s/.test(text[end])&&!",.;:!?，。；：！？、)）]】》\"'’”".includes(text[end]))||literal(text,start))continue;
    if(!result.some(item=>start<item.start+item.text.length&&item.start<end)){
      result.push({start,text:text.slice(start,end),name:title(id)?.trim()||id,chat:id});
    }
  }
  return result.sort((a,b)=>a.start-b.start);
}
export function referenceCaret(tokens:ReferenceToken[],cursor:number):number{
  for(const token of tokens){
    const end=token.start+token.text.length;
    if(token.start<cursor&&cursor<end)return cursor-token.start<end-cursor?token.start:end;
  }
  return cursor;
}
export function insertReference(text:string,hit:ReferenceHit,tokens:ReferenceToken[],payload:ReferencePayload,label:string):ReferenceEdit{
  const next=text.slice(0,hit.start)+label+text.slice(hit.end);
  const kept=tokens.filter(t=>t.start+t.text.length<=hit.start||t.start>=hit.end)
    .map(t=>t.start<hit.end?t:{...t,start:t.start+label.length-(hit.end-hit.start)});
  kept.push({...payload,start:hit.start,text:label});
  return {text:next,tokens:reconcileReferences(kept,next),cursor:hit.start+label.length};
}
/** Native TextArea sends the entire changed buffer. Prefer the old selection when a repeated
 * label could otherwise make an insertion/deletion appear to happen after a different token. */
export function editReferences(before:string,text:string,tokens:ReferenceToken[],composing=false,selection=-1):ReferenceEdit{
  if(!tokens.length||before===text)return {text,tokens};
  let start=0,end=before.length,tail=text.length;
  while(start<end&&start<tail&&before[start]===text[start])start++;
  const change=text.length-before.length;
  const preferred=selection+Math.min(0,change);
  if(preferred>=0&&preferred<start&&before.slice(selection)===text.slice(selection+change))start=preferred;
  while(end>start&&tail>start&&before[end-1]===text[tail-1]){end--;tail--;}
  let cursor:number|undefined;
  if(!composing&&start===tail&&end>start){
    const touched=tokens.find(t=>start<t.start+t.text.length&&t.start<end);
    if(touched){
      start=Math.min(start,touched.start);
      end=Math.max(end,touched.start+touched.text.length);
      text=before.slice(0,start)+before.slice(end);
      cursor=start;
    }
  }
  const delta=text.length-before.length;
  const updated=tokens.filter(t=>t.start>=end||t.start+t.text.length<=start)
    .map(t=>t.start>=end?{...t,start:t.start+delta}:t);
  return {text,tokens:reconcileReferences(updated,text),cursor};
}
export interface ReferencePart { text:string;start:number;token?:ReferenceToken }
/** Use the original spans for editing. Only exact matches within the masked text become links. */
export function referenceParts(text:string,tokens:ReferenceToken[]):ReferencePart[]{
  const result:ReferencePart[]=[];
  let at=0;
  for(const token of reconcileReferences(tokens,text)){
    if(token.start<at)continue;
    if(token.start>at)result.push({start:at,text:text.slice(at,token.start)});
    result.push({start:token.start,text:token.text,token});
    at=token.start+token.text.length;
  }
  if(at<text.length)result.push({start:at,text:text.slice(at)});
  return result;
}
