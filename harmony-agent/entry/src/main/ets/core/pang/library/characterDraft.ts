// Adapted from CharacterEditorScreen.kt and agent/roleplay/CharacterCard.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { JsonObject, object } from '../../eta/protocol/providerTypes';

export type CharacterField='first_mes'|'personality'|'scenario'|'mes_example'|'system_prompt'|
  'post_history_instructions'|'creator_notes'|'tags'|'creator'|'character_version';
export interface CharacterDraft {
  fields:Record<CharacterField,string>;
  alternatives:string[];
}
function primitive(item:unknown):string{
  return typeof item==='string'||typeof item==='boolean'||typeof item==='number'?String(item):'';
}
function strings(value:unknown):string[]{
  return Array.isArray(value)?value.filter(v=>v!=null&&typeof v!=='object').map(primitive):[];
}
function root(raw:string|undefined):JsonObject{
  const data=object(JSON.parse(raw||'{}'));
  if(!data)throw Error('role card invalid');
  return data;
}
export function editCharacter(raw?:string):CharacterDraft{
  const card=root(raw),data=object(card.data)||card;
  return {
    fields:{first_mes:primitive(data.first_mes),personality:primitive(data.personality),scenario:primitive(data.scenario),
      mes_example:primitive(data.mes_example),system_prompt:primitive(data.system_prompt),
      post_history_instructions:primitive(data.post_history_instructions),creator_notes:primitive(data.creator_notes)||primitive(data.creatorcomment),
      tags:strings(data.tags).join('\n'),creator:primitive(data.creator),character_version:primitive(data.character_version)},
    alternatives:strings(data.alternate_greetings)
  };
}
export function characterField(draft:CharacterDraft,field:CharacterField):string{return draft.fields[field];}
export function setCharacterField(draft:CharacterDraft,field:CharacterField,value:string):CharacterDraft{
  return {...draft,fields:{...draft.fields,[field]:value}};
}
export function changeGreeting(draft:CharacterDraft,index:number,value?:string):CharacterDraft{
  const next=draft.alternatives.slice();
  if(index<0||index>next.length)return draft;
  if(value===undefined)next.splice(index,1);
  else next[index]=value;
  return {...draft,alternatives:next};
}
/** Patch only modified fields. Preserve unsupported extensions, root mirrors,
 * legacy aliases and primitive types on untouched imported cards. */
export function writeCharacter(raw:string|undefined,draft:CharacterDraft):string|undefined{
  const source=editCharacter(raw),card=root(raw),data=object(card.data)||card;
  let changed=false;
  const set=(key:string,value:string|string[])=>{
    data[key]=value;
    if(data!==card&&Object.prototype.hasOwnProperty.call(card,key))card[key]=value;
    changed=true;
  };
  for(const key of Object.keys(source.fields) as CharacterField[]){
    const value=draft.fields[key];
    if(value===source.fields[key])continue;
    set(key,key==='tags'?value.split(/\r\n?|\n/):value);
    if(key==='creator_notes'){
      if('creatorcomment' in data)data.creatorcomment=value;
      if('creatorcomment' in card)card.creatorcomment=value;
    }
  }
  if(source.alternatives.length!==draft.alternatives.length||source.alternatives.some((v,i)=>draft.alternatives[i]!==v))
    set('alternate_greetings',draft.alternatives);
  return changed?JSON.stringify(card):raw;
}
