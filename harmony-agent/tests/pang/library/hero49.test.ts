// CharacterHero.kt and CharacterMacros.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { describeRole } from '../../../entry/src/main/ets/core/pang/library/characterHero';
import { characterMacroValues } from '../../../entry/src/main/ets/core/eta/context/roleplayRequestProjection';
import { expandCharacterMacros } from '../../../entry/src/main/ets/core/eta/storage/characterMacroExpansion';
import { storyGreeting } from '../../../entry/src/main/ets/core/pang/library/story';
import { PangLocalRoleRepository } from '../../../entry/src/main/ets/core/role/localRoleLibrary';

test('Hero byline, tags, greetings and fresh conversations reflect the same persona',async()=>{
  let raw='';
  const repo=new PangLocalRoleRepository({read:async()=>raw,write:async(next:string)=>{raw=next;}},()=> 'cass');
  const data={nickname:'C',creator:'   Author ',character_version:'  v1',tags:['sun','moon'],
    first_mes:'{{original}}Hello {{user}}',alternate_greetings:['{{persona}}\n{{description}}',...Array(19).fill('hey')]};
  const {record}=await repo.save({name:'Cass',description:'I am {{char}}, ask <USER>',cardJson:JSON.stringify({data})},null);
  const persona={name:'Moon',description:'reader'};
  await repo.savePersona(persona);
  const enabled=describeRole(record,persona),disabled=describeRole(record);
  assert.equal(enabled.creator,'Author');assert.equal(enabled.version,'v1');assert.deepEqual(enabled.tags,data.tags);
  assert.equal(enabled.description,'I am C, ask Moon');assert.equal(enabled.greetings.length,21);
  assert.equal(enabled.greetings[0],'Hello Moon');assert.equal(enabled.greetings[1],'reader\nI am C, ask Moon');
  assert.equal(disabled.greetings[0],'Hello 用户');assert.equal(disabled.greetings[1],'\nI am C, ask 用户');
  for(const active of [true,false]){
    const story=await repo.story(record,active);
    for(const [i,text] of (active?enabled:disabled).greetings.entries())assert.equal(storyGreeting(story,i),text);
  }
  const reopened=(await repo.list())[0];
  assert.deepEqual(describeRole(reopened,persona),enabled);
});
test('Cards without a greeting have no pager. Blank first greetings preserve the indices of other pages',()=>{
  const base={id:'id',name:'Cass',description:''};
  assert.deepEqual(describeRole(base).greetings,[]);
  assert.deepEqual(describeRole({...base,cardJson:JSON.stringify({first_mes:'   '})}).greetings,[]);
  assert.deepEqual(describeRole({...base,cardJson:JSON.stringify({alternate_greetings:['other']})}).greetings,['','other']);
});
test('All Android macros use local calendar dates, localized weekday, valid depth, nested expansion and comments',()=>{
  const card={name:'Cass',nickname:'C',system_prompt:'sys',first_mes:'greet',mes_example:'example',post_history_instructions:'end',
    extensions:{depth_prompt:{role:'assistant',prompt:'depth',depth:2}},scenario:'<CHAR> and <BOT>',personality:'{{persona}}'};
  const input={card,userName:'  ',userDescription:'reader'};
  const vars=characterMacroValues(input,'prompt',new Date(2026,1,8,9,5,10));
  assert.equal(expandCharacterMacros('{{date}} {{isodate}} {{time}} {{isotime}} {{weekday}}',vars),'2026-02-08 2026-02-08 09:05 09:05 星期日');
  assert.equal(expandCharacterMacros('{{mesexamples}} {{mesexamplesraw}} {{charfirstmessage}} {{charprompt}} {{charinstruction}} {{chardepthprompt}}',vars),'example example greet sys end depth');
  assert.equal(expandCharacterMacros('{{bot}} {{group}} {{charifnotgroup}} {{notchar}} {{original}}{{newline}}{{noop}}{{//private}}{{scenario}} {{personality}}',vars),'C C C 用户 prompt\nC and C reader');
  card.extensions.depth_prompt.role='invalid';
  assert.equal(characterMacroValues(input).chardepthprompt,'');
  card.extensions.depth_prompt.role='user';card.extensions.depth_prompt.depth=-1;
  assert.equal(characterMacroValues(input).chardepthprompt,'');
});
