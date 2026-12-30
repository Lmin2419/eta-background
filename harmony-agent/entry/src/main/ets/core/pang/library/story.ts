// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/roleplay/RoleplayRunContext.kt
// and data/model/Character.kt @ bc97071. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { editCharacter } from './characterDraft';
import { isChatImage } from '../media/attachmentKeys';
import { Message } from '../../types';
import { editBook, resolveBook, entryTokens, dialogueLines } from './worldbook';
import { expandCharacterMacros } from '../../eta/storage/characterMacroExpansion';
import { characterMacroValues, personaMessage, expandRoleplayText, projectRoleplayMessages } from '../../eta/context/roleplayRequestProjection';
import { JsonObject, object, string } from '../../eta/protocol/providerTypes';
import { utf8Size } from '../../eta/searchSuggestionsBudget';

export interface StoryPersona { name:string;description:string; }
export interface StoryMemory { characterId:string;memoryMd:string; }
export interface StoryNotebook { persona:StoryPersona; memories:StoryMemory[]; }
export interface CharacterStory {
  characterId:string;
  avatarKey?:string;
  characterName:string;
  cardSnapshotJson:string;
  userName:string;
  userDescription:string;
}
function validText(value:unknown):string{
  if(typeof value!=='string'||utf8Size(value)>1048576)throw Error('CHARACTER_TEXT_INVALID');
  return value;
}
export function persona(value:unknown):StoryPersona{
  const data=object(value);
  if(!data||typeof data.name!=='string'||!data.name.trim()||data.name.length>256)throw Error('CHARACTER_PERSONA_INVALID');
  return {name:data.name.trim(),description:validText(data.description)};
}
export function defaultPersona(localizedName=''):StoryPersona{
  return {name:localizedName.trim()||'用户',description:''};
}
export function notebook(value:unknown):StoryNotebook{
  if(value===undefined)return {persona:defaultPersona(),memories:[]};
  const doc=object(value);
  if(!doc||!Array.isArray(doc.memories))throw Error('CHARACTER_MEMORY_INVALID');
  const ids=new Set<string>();
  const memories=doc.memories.map(item=>{
    const entry=object(item),id=entry?.characterId;
    if(typeof id!=='string'||!/^[A-Za-z0-9_-]{1,128}$/.test(id)||ids.has(id))throw Error('CHARACTER_MEMORY_INVALID');
    ids.add(id);return {characterId:id,memoryMd:validText(entry?.memoryMd)};
  });
  return {persona:persona(doc.persona),memories};
}
export function parseStory(value:unknown):CharacterStory{
  const data=object(value);
  if(!data||typeof data.characterId!=='string'||!/^[A-Za-z0-9_-]{1,128}$/.test(data.characterId)||
     typeof data.characterName!=='string'||!data.characterName.trim()||data.characterName.length>512)throw Error('CHARACTER_INVALID');
  const cardSnapshotJson=data.cardSnapshotJson;
  if(typeof cardSnapshotJson!=='string'||utf8Size(cardSnapshotJson)>16*1024*1024)throw Error('CARD_TOO_LARGE');
  if(!object(JSON.parse(cardSnapshotJson)))throw Error('CHARACTER_INVALID');
  const user=persona({name:data.userName??'用户',description:data.userDescription??''});
  const avatar=data.avatarKey;
  if(avatar!==undefined&&(typeof avatar!=='string'||!isChatImage(avatar)))throw Error('CHARACTER_INVALID');
  return {...(avatar?{avatarKey:avatar as string}:{}),characterName:data.characterName,characterId:data.characterId,cardSnapshotJson,userName:user.name,userDescription:user.description};
}
function profile(story:CharacterStory){
  const data=object(JSON.parse(story.cardSnapshotJson))!;
  const card={...(object(data.data)||data),name:story.characterName};
  return {card,userName:story.userName,userDescription:story.userDescription};
}
export function storyGreeting(story:CharacterStory,index=0):string{
  const draft=editCharacter(story.cardSnapshotJson);
  const raw=(index>0?draft.alternatives[index-1]:undefined)??draft.fields.first_mes;
  return expandCharacterMacros(raw,characterMacroValues(profile(story)));
}
export function storyProjection(story?:CharacterStory):((messages:Message[])=>Message[])|undefined{
  if(!story)return undefined;
  const input=profile(story),card:JsonObject=input.card;
  if(!string(card.post_history_instructions).trim()&&!object(object(card.extensions)?.depth_prompt))return undefined;
  return messages=>projectRoleplayMessages(input,messages as unknown as JsonObject[]) as unknown as Message[];
}
export function storyGuidance(story:CharacterStory,memory:string,history:Message[]=[],current='',window=128000):string{
  const input=profile(story);
  const projection=resolveBook(editBook(story.cardSnapshotJson),dialogueLines(history,current),window,
    value=>entryTokens(expandRoleplayText(input,value)));
  const prompt=string(personaMessage({...input,...projection}).content);
  return memory.trim()?prompt+'\n<character_memory_core>\n'+memory.slice(0,12000)+'\n</character_memory_core>':prompt;
}
