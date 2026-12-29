// Ported from ui/screens/characters/CharacterHero.kt and CharacterDetailScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { LocalRole,roleCard } from '../../role/localRoleLibrary';
import { StoryPersona,notebook } from './story';
import { characterMacroValues } from '../../eta/context/roleplayRequestProjection';
import { expandCharacterMacros } from '../../eta/storage/characterMacroExpansion';
import { editCharacter } from './characterDraft';

export interface HeroCard {
  id:string;description:string;creator:string;version:string;tags:string[];greetings:string[];
}
export function describeRole(role:LocalRole|null=null,persona:StoryPersona=notebook(undefined).persona):HeroCard{
  if(!role)return {id:'',description:'',creator:'',version:'',tags:[],greetings:[]};
  const raw=roleCard(role),draft=editCharacter(raw),fields=draft.fields;
  const vars=characterMacroValues({card:JSON.parse(raw),userName:persona.name,userDescription:persona.description});
  const values=fields.first_mes.trim()||draft.alternatives.length?[fields.first_mes,...draft.alternatives]:[];
  return {id:role.id,description:expandCharacterMacros(role.description,vars),creator:fields.creator.trim(),version:fields.character_version.trim(),
    tags:fields.tags?fields.tags.split('\n'):[],greetings:values.map(text=>expandCharacterMacros(text,vars))};
}
