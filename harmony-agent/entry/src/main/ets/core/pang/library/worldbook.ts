// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/roleplay/CharacterWorldbook.kt,
// CharacterWorldbookDraft.kt and CharacterWorldbookSupport.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { JsonObject, array, object } from '../../eta/protocol/providerTypes';
import { Message } from '../../types';

export interface BookEntry {
  name:string; content:string; keys:string[]; secondaryKeys:string[];
  enabled:boolean; constant:boolean; selective:boolean; position:string;
  insertionOrder:number; originalIndex:number; raw:string;
}
export interface BookDraft {
  name:string; scanDepth:number|null; recursiveScanning:boolean|null;
  tokenBudget:number|null; entries:BookEntry[]; dirty:boolean;
}

function text(value:unknown):string {
  return value==null||typeof value==='object'?'':String(value);
}
function strings(value:unknown):string[]{
  return array(value).filter(x=>x!=null&&typeof x!=='object').map(text);
}
function bool(value:unknown):boolean|null{
  return value===true||value==='true'?true:value===false||value==='false'?false:null;
}
function int(value:unknown):number|null{
  if(!/^[+-]?\d+$/.test(text(value)))return null;
  const n=Number(value);
  return Number.isInteger(n)&&n>=-2147483648&&n<=2147483647?n:null;
}
export function entryNumber(input:string):number|null{
  const value=int(input);
  return value!==null&&value>=0?value:null;
}
function position(entry:JsonObject):string{
  const stored=int(object(entry.extensions)?.position);
  return stored===0?'before_char':stored===1?'after_char':text(entry.position)||'after_char';
}
function unpack(raw:JsonObject,index:number):BookEntry {
  return {name:text(raw.name)||text(raw.comment),content:text(raw.content),keys:strings(raw.keys),
    secondaryKeys:strings(raw.secondary_keys),enabled:bool(raw.enabled)??true,constant:bool(raw.constant)??false,
    selective:bool(raw.selective)??false,position:position(raw),insertionOrder:int(raw.insertion_order)??index,
    originalIndex:index,raw:JSON.stringify(raw)};
}
export function emptyEntry(index:number):BookEntry{return unpack({},index);}
function parse(input:string):JsonObject{
  const card=object(JSON.parse(input));
  if(!card)throw Error('CHARACTER_INVALID');
  return card;
}
export function editBook(input='{}'):BookDraft{
  const card=parse(input),book=object((object(card.data)||card).character_book)||{};
  const entries:BookEntry[]=[];
  array(book.entries).forEach((value,index)=>{const entry=object(value);if(entry)entries.push(unpack(entry,index));});
  return {name:text(book.name),scanDepth:int(book.scan_depth),tokenBudget:int(book.token_budget),
    recursiveScanning:bool(book.recursive_scanning),entries,dirty:false};
}
function pack(entry:BookEntry):JsonObject{
  const value=parse(entry.raw),fresh=!Object.keys(value).length;
  const base=unpack(value,entry.originalIndex);
  if(entry.name!==base.name){
    value.name=entry.name;
    if('comment' in value)value.comment=entry.name;
  }
  if(fresh||entry.content!==base.content)value.content=entry.content;
  if(fresh||JSON.stringify(entry.keys)!==JSON.stringify(base.keys))value.keys=entry.keys;
  if(JSON.stringify(entry.secondaryKeys)!==JSON.stringify(base.secondaryKeys))value.secondary_keys=entry.secondaryKeys;
  if(fresh||entry.enabled!==base.enabled)value.enabled=entry.enabled;
  if(entry.constant!==base.constant)value.constant=entry.constant;
  if(entry.selective!==base.selective)value.selective=entry.selective;
  if(fresh||entry.insertionOrder!==base.insertionOrder){
    if(entryNumber(String(entry.insertionOrder))===null)throw Error('WORLDBOOK_ORDER_INVALID');
    value.insertion_order=entry.insertionOrder;
  }
  if(fresh||entry.position!==base.position){
    if(!['before_char','after_char'].includes(entry.position))throw Error('WORLDBOOK_POSITION_INVALID');
    value.position=entry.position;
    const ext=object(value.extensions);
    if(ext&&'position' in ext)ext.position=entry.position==='before_char'?0:1;
    if(fresh)value.extensions={};
  }
  return value;
}
export function writeBook(input:string|undefined,draft:BookDraft):string{
  const card=parse(input||'{}'),data=object(card.data)||card;
  const book=object(data.character_book)||{extensions:{}};
  if([draft.scanDepth,draft.tokenBudget].some(n=>n!==null&&entryNumber(String(n))===null))throw Error('WORLDBOOK_BUDGET_INVALID');
  if(text(book.name)!==draft.name)book.name=draft.name;
  if(draft.scanDepth===null)delete book.scan_depth;else if(draft.scanDepth!==int(book.scan_depth))book.scan_depth=draft.scanDepth;
  if(draft.tokenBudget===null)delete book.token_budget;else if(draft.tokenBudget!==int(book.token_budget))book.token_budget=draft.tokenBudget;
  if(draft.recursiveScanning===null)delete book.recursive_scanning;
  else if(draft.recursiveScanning!==bool(book.recursive_scanning))book.recursive_scanning=draft.recursiveScanning;
  book.entries=draft.entries.map(pack);
  data.character_book=book;
  return JSON.stringify(card);
}

function nonzero(value:unknown):boolean{
  if(value==null)return false;
  if(Array.isArray(value))return value.length>0;
  if(typeof value==='object')return true;
  return bool(value)??Number(value)!==0;
}
function regexKey(key:string):boolean{
  const i=key.lastIndexOf('/');
  return key.startsWith('/')&&i>0&&/^\p{L}*$/u.test(key.slice(i+1));
}
const conditionFlags=['exclude_recursion','prevent_recursion','ignore_budget','match_whole_words','vectorized',
  'match_persona_description','match_character_description','match_character_personality','match_character_depth_prompt',
  'match_scenario','match_creator_notes'];
export function unsupported(entry:BookEntry):string[]{
  const value=parse(entry.raw),ext=object(value.extensions)||{},out:string[]=[];
  if(bool(value.use_regex)!==false&&entry.keys.concat(entry.secondaryKeys).some(regexKey))out.push('regex');
  if(entry.content.split(/\r\n?|\n/).some(line=>line.trimStart().startsWith('@@')))out.push('decorator');
  const explicit=int(ext.position);
  if(!['before_char','after_char'].includes(entry.position)||
    (position(value)===entry.position&&((ext.position!=null&&explicit!==0&&explicit!==1)||
     (!!text(value.position)&&!['before_char','after_char'].includes(text(value.position))))))out.push('position');
  if(nonzero(ext.selectiveLogic))out.push('selective');
  if(bool(ext.useProbability)!==false&&text(ext.probability).trim()&&Number.isFinite(Number(ext.probability))&&Number(ext.probability)!==100)out.push('probability');
  if(nonzero(ext.group))out.push('group');
  if(['sticky','cooldown','delay','delay_until_recursion'].some(k=>nonzero(ext[k])))out.push('timing');
  if(conditionFlags.some(k=>bool(ext[k])===true))out.push('extended');
  if(array(ext.triggers).length)out.push('trigger');
  if(text(ext.automation_id).trim())out.push('script');
  return out;
}
export function dialogueLines(history:Message[],current:string):string[]{
  const lines:string[]=[];
  for(const m of history){
    if(m.role==='user'&&!m._eta_observation||m.role==='assistant'&&!m._eta_context_summary&&!m.tool_calls?.length){
      const line=typeof m.content==='string'?m.content:(m.content||[]).map(c=>c.text||'').join('\n');
      if(line.trim())lines.push(line);
    }
  }
  if(current.trim())lines.push(current);
  return lines;
}
export function entryTokens(value:string):number{
  let ascii=0,other=0;
  for(const c of value){if(c.charCodeAt(0)<128)ascii++;else other++;}
  return Math.ceil(ascii/3)+other;
}
export interface BookProjection { beforeCharacter:string;afterCharacter:string;usedTokens:number; }
interface ActiveEntry { index:number;entry:BookEntry;priority:number;order:number;depth:number;sensitive:boolean; }
function byOrder(a:ActiveEntry,b:ActiveEntry):number{return a.order-b.order||a.index-b.index;}
function joined(entries:ActiveEntry[],before:boolean):string{
  return entries.filter(e=>(e.entry.position==='before_char')===before).map(e=>e.entry.content).join('\n\n');
}
export function resolveBook(book:BookDraft,messages:string[],window:number,estimate:(s:string)=>number=entryTokens):BookProjection{
  const budget=Math.min(Math.max(0,book.tokenBudget??Math.floor(window/4)),window);
  const result:BookProjection={beforeCharacter:'',afterCharacter:'',usedTokens:0};
  if(budget<=0)return result;
  const entries:ActiveEntry[]=[];
  for(const entry of book.entries){
    if(!entry.enabled||!entry.content.trim()||unsupported(entry).length)continue;
    const raw=parse(entry.raw),ext=object(raw.extensions)||{};
    entries.push({entry,index:entries.length,priority:int(raw.priority)??0,order:int(raw.insertion_order)??0,
      depth:Math.max(0,int(ext.scan_depth)??book.scanDepth??2),sensitive:bool(raw.case_sensitive)??bool(ext.case_sensitive)??false});
  }
  const matched=new Map<number,ActiveEntry>();
  for(;;){
    const previous=matched.size;
    const recursive=book.recursiveScanning?[...matched.values()].map(e=>e.entry.content).join('\n'):'';
    for(const e of entries){
      if(matched.has(e.index))continue;
      const scanned=(e.depth?messages.slice(-e.depth).join('\n'):'')+'\n'+recursive;
      const normalized=e.sensitive?scanned:scanned.toLowerCase();
      const matches=(key:string):boolean=>!!key&&normalized.includes(e.sensitive?key:key.toLowerCase());
      if(e.entry.constant||e.entry.keys.some(matches)&&(!e.entry.selective||e.entry.secondaryKeys.some(matches)))matched.set(e.index,e);
    }
    if(!book.recursiveScanning||previous===matched.size)break;
  }
  const selected:ActiveEntry[]=[];
  for(const e of [...matched.values()].sort((a,b)=>Number(b.entry.constant)-Number(a.entry.constant)||b.priority-a.priority||byOrder(a,b))){
    const trial=selected.concat(e).sort(byOrder);
    const before=joined(trial,true),after=joined(trial,false);
    const cost=Math.max(0,estimate(before))+Math.max(0,estimate(after));
    if(cost<=budget){
      selected.push(e);
      result.beforeCharacter=before;result.afterCharacter=after;result.usedTokens=cost;
    }
  }
  return result;
}

// The editor owns one immutable draft until the enclosing character is saved.
// Resolve against a stable index; a deleted entry never reuses a captured object.
export function changeBook(book:BookDraft,apply:(next:BookDraft)=>void):BookDraft{
  const next={...book,entries:book.entries.slice(),dirty:true};apply(next);return next;
}
export function changeEntry(book:BookDraft,index:number,apply:(next:BookEntry)=>void):BookDraft{
  if(!book.entries[index])throw Error('WORLDBOOK_ENTRY_MISSING');
  return changeBook(book,next=>{
    const edit={...book.entries[index]};apply(edit);next.entries[index]=edit;
  });
}
export function multiline(entry:BookEntry,field:string):string {
  return field==='content'?entry.content:(field==='keys'?entry.keys:entry.secondaryKeys).join('\n');
}
export function firstLine(value:string):string{
  return (value.split(/\r\n?|\n/).find(line=>!!line.trim())||'').slice(0,80);
}
