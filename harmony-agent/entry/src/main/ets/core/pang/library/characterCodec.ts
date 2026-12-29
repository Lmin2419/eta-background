// CharacterCardCodec.kt, CharacterCardCompatibility.kt and CharacterShareLink.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { JsonObject,array,object,string } from '../../eta/protocol/providerTypes';
import { characterMacroValues } from '../../eta/context/roleplayRequestProjection';
import { utf8Size } from '../../eta/searchSuggestionsBudget';
import { LocalRole,roleCard,validLocalRoleDraft } from '../../role/localRoleLibrary';
import { editBook,unsupported } from './worldbook';

export interface CardEncoding {
  utf8(text:string):Uint8Array;
  text(bytes:Uint8Array):string;
  base64(bytes:Uint8Array):string;
  decode64(value:string):Uint8Array;
}
export interface CardPreview {
  name:string;description:string;creator:string;favorite:boolean;format:'PNG'|'JSON';cardJson:string;warnings:CompatibilityNote[];
}
export type CardIssue='macros'|'html'|'regex'|'script'|'depth'|'worldbook'|'assets'|'group';
export interface CompatibilityNote {issue:CardIssue;count:number}
export const cardLimit=16*1024*1024;
const linkPrefix='etax://character/v1#';
export const linkLimit=linkPrefix.length+12*1024/3*4;
const fields=['name','description','personality','scenario','first_mes','mes_example','creator_notes',
  'system_prompt','post_history_instructions','creator','character_version'];
const check=(ok:boolean)=>{if(!ok)throw Error('CARD_INVALID_DATA');};
function fieldList(value:unknown):void{
  check(value===undefined||Array.isArray(value)&&value.every(x=>typeof x==='string'));
}
function validateBook(value:unknown):void{
  const book=object(value);
  if(!book)throw Error('CARD_INVALID_DATA');
  for(const key of ['scan_depth','token_budget']){
    const n=book[key];
    if(n!==undefined)check(typeof n==='number'&&Number.isInteger(n)&&n>=0&&n<=2147483647);
  }
  check(book.recursive_scanning===undefined||typeof book.recursive_scanning==='boolean');
  check(book.extensions===undefined||!!object(book.extensions));
  if(book.entries===undefined)return;
  check(Array.isArray(book.entries));
  for(const value of array(book.entries)){
    const row=object(value);
    if(!row)throw Error('CARD_INVALID_DATA');
    fieldList(row.keys);fieldList(row.secondary_keys);
    check(row.content===undefined||typeof row.content==='string');
    for(const key of ['enabled','constant','selective','case_sensitive','use_regex'])check(row[key]===undefined||typeof row[key]==='boolean');
    for(const key of ['insertion_order','priority'])check(row[key]===undefined||Number.isFinite(row[key]));
    check(row.extensions===undefined||!!object(row.extensions));
  }
}
function complete(source:JsonObject):JsonObject{
  const data={...source};
  for(const key of fields)if(data[key]===undefined)data[key]='';
  data.tags??=[];data.alternate_greetings??=[];data.extensions??={};
  return data;
}
export function parseCharacter(raw:string):JsonObject{
  if(utf8Size(raw)>cardLimit)throw Error('CARD_TOO_LARGE');
  let root:JsonObject|null;
  try{root=object(JSON.parse(raw));}catch(_){throw Error('CARD_INVALID_JSON');}
  if(!root)throw Error('CARD_INVALID_JSON');
  const spec=string(root.spec);
  if(spec&&spec!=='chara_card_v2'&&spec!=='chara_card_v3')throw Error('CARD_UNSUPPORTED_SPEC');
  const data=spec?object(root.data):root;
  if(!data||!string(data.name).trim())throw Error('CARD_INVALID_DATA');
  for(const key of fields)check(data[key]===undefined||typeof data[key]==='string');
  for(const key of ['tags','alternate_greetings','group_only_greetings'])fieldList(data[key]);
  check(data.extensions===undefined||!!object(data.extensions));
  if(data.character_book!==undefined)validateBook(data.character_book);
  if(spec)return root;
  const migrated=complete(data);
  if(data.creator_notes===undefined)migrated.creator_notes=string(data.creatorcomment);
  return {...root,spec:'chara_card_v2',spec_version:root.spec_version??'2.0',data:migrated};
}
export function compatibility(card:JsonObject):CompatibilityNote[]{
  const data=object(card.data)||card,extras=object(data.extensions)||{},depth=object(extras.depth_prompt);
  const book=editBook(JSON.stringify(card));
  const texts=['description','personality','scenario','first_mes','mes_example','system_prompt','post_history_instructions'].map(k=>string(data[k]));
  for(const greeting of array(data.alternate_greetings))texts.push(string(greeting));
  texts.push(string(depth?.prompt));
  for(const entry of book.entries)texts.push(entry.content);
  const notes:CompatibilityNote[]=[];
  const note=(issue:CardIssue,count=0)=>notes.push({issue,count});
  const macros=characterMacroValues({card,userName:'',userDescription:''});
  const unknown=(key:string)=>!key.startsWith('//')&&!Object.prototype.hasOwnProperty.call(macros,key);
  function unsupportedMacro(text:string):boolean{
    for(const re of [/\{\{([^{}]+)\}\}/gi,/\{\{\s*([^\s:{}]+)/gi]){
      let match:RegExpExecArray|null;
      while((match=re.exec(text)))if(unknown(match[1].trim().toLowerCase()))return true;
    }
    return false;
  }
  if(texts.some(unsupportedMacro))note('macros');
  if(texts.some(t=>/<\s*\/?\s*(?:script|iframe|style|div|span|details|summary|html|body|button|input|img|audio|video|canvas|table|p|br|a)(?=[\s/>])/i.test(t)))note('html');
  const keys:string[]=[];
  function collect(value:JsonObject,level:number):void{
    if(level>=4)return;
    for(const key of Object.keys(value)){
      const child=value[key],nested=object(child);
      const active=Array.isArray(child)?child.length>0:nested?Object.keys(nested).length>0:child!=null&&!!String(child).trim()&&String(child)!=='false';
      if(active)keys.push(key.toLowerCase());
      if(nested)collect(nested,level+1);
    }
  }
  collect(extras,0);
  if(keys.some(key=>key.includes('regex')))note('regex');
  if(keys.some(key=>key.includes('script')))note('script');
  if(extras.depth_prompt!=null&&(!depth||string(depth.prompt).trim()&&!macros.chardepthprompt))note('depth');
  const count=book.entries.filter(entry=>unsupported(entry).length>0).length;
  if(count)note('worldbook',count);
  if(array(data.assets).length)note('assets');
  if(array(data.group_only_greetings).length)note('group');
  return notes;
}
export function previewCharacter(bytes:Uint8Array,encoding:CardEncoding,format:'JSON'|'PNG'='JSON'):CardPreview{
  if(bytes.length>cardLimit)throw Error('CARD_TOO_LARGE');
  let raw:string;
  try{raw=encoding.text(bytes);}catch(_){throw Error('CARD_INVALID_UTF8');}
  return previewCharacterJson(raw,format);
}
export function previewCharacterJson(raw:string,format:'JSON'|'PNG'='JSON'):CardPreview{
  const card=parseCharacter(raw),data=object(card.data)!;
  const name=string(data.name),description=string(data.description),creator=string(data.creator);
  check(validLocalRoleDraft({name,description}));
  const cardJson=JSON.stringify(card);
  if(utf8Size(cardJson)>cardLimit)throw Error('CARD_TOO_LARGE');
  const favorite=object(data.extensions)?.fav??card.fav;
  return {name,description,creator,format,cardJson,favorite:favorite===true||favorite==='true',warnings:compatibility(card)};
}
export function exportCard(record:LocalRole,version?:2|3):string{
  const card=parseCharacter(roleCard(record)),data=object(card.data)!;
  const extensions=object(data.extensions)||{};
  if(record.favorite||extensions.fav!==undefined||card.fav!==undefined){
    data.extensions={...extensions,fav:!!record.favorite};
    if(card.fav!==undefined)card.fav=!!record.favorite;
  }
  if(version){
    const next=complete(data);
    if(version===3)next.group_only_greetings??=[];
    card.spec='chara_card_v'+version;card.spec_version=version+'.0';card.data=next;
    for(const key of fields)if(card[key]!==undefined)card[key]=next[key];
  }
  return JSON.stringify(card,null,4);
}
function urlPayload(bytes:Uint8Array,encoding:CardEncoding):string{
  return encoding.base64(bytes).replace(/\+/g,'-').replace(/\//g,'_').replace(/=+$/,'');
}
export function shareCharacterLink(record:LocalRole,encoding:CardEncoding):string|null{
  const json=exportCard(record);
  if(json.length>12*1024)return null;
  const bytes=encoding.utf8(json);
  return bytes.length>12*1024?null:linkPrefix+urlPayload(bytes,encoding);
}
export function previewCharacterLink(input:string,encoding:CardEncoding,fromQr=false):CardPreview{
  const link=input.trim(),payload=link.slice(linkPrefix.length);
  const code=fromQr?'CARD_QR_FOREIGN':'CARD_LINK_INVALID';
  if(link.length>linkLimit)throw Error('CARD_LINK_TOO_LARGE');
  if(!link.startsWith(linkPrefix)||!/^[a-zA-Z0-9_-]+$/.test(payload)||payload.length%4===1)throw Error(code);
  let bytes:Uint8Array;
  try{bytes=encoding.decode64(payload.replace(/-/g,'+').replace(/_/g,'/')+'='.repeat((4-payload.length%4)%4));}
  catch(_){throw Error(code);}
  if(urlPayload(bytes,encoding)!==payload)throw Error(code);
  return previewCharacter(bytes,encoding);
}
export function cardExcerpt(text:string,limit:number):string{
  if(text.length<=limit)return text;
  return text.slice(0,limit).replace(/[\ud800-\udbff]$/,'')+'…';
}
