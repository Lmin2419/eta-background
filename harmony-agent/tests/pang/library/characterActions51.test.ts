// CharacterDetailScreen.kt, CharacterLibraryScreen.kt, CharacterEditorScreen.kt,
// CharacterCardImportMessages.kt and CharacterSharePreference.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import { characterCompactTitle } from '../../../entry/src/main/ets/core/pang/library/characterPresentation';
import test from 'node:test';
import { notebook } from '../../../entry/src/main/ets/core/pang/library/story';
import { utf8Size } from '../../../entry/src/main/ets/core/eta/searchSuggestionsBudget';
import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import { ScriptTarget,transpileModule } from 'typescript';
import { LocalRole,PangLocalRoleRepository,roleNameProblem,validLocalRoleDraft } from '../../../entry/src/main/ets/core/role/localRoleLibrary';
import { PangLinePageStack } from '../../../entry/src/main/ets/core/pang/base/linePages';
import { defaultCharacter } from '../../../entry/src/main/ets/core/pang/library/defaultCharacter';
import { shareCharacterLink,CardEncoding,previewCharacterLink } from '../../../entry/src/main/ets/core/pang/library/characterCodec';

// Execute the actual non-rendering ArkTS handlers, with only the state and OS
// dependencies supplied by this test. Repository and route stack are real.
function section(name:string,begin:string,end:string):string{
 const source=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/library/'+name+'.ets',import.meta.url),'utf8');
 const from=source.indexOf(begin),to=source.indexOf(end,from+1);
 assert.ok(from>=0&&to>from);
 return source.slice(from,to);
}
function instance<T>(body:string,extra:Record<string,unknown>={}):T{
 const code=transpileModule(body,{compilerOptions:{target:ScriptTarget.ES2022}}).outputText;
 return runInNewContext(code,{Error,$r:(key:string)=>key,...extra}) as T;
}

test('a blank, oversized or malformed name explains the disabled save without truncating a valid 512 character name',async()=>{
 const exact='A'.repeat(512);
 assert.equal(roleNameProblem(' '),'required');assert.equal(roleNameProblem(exact+'A'),'length');
 assert.equal(roleNameProblem('A\u0000'),'invalid');assert.equal(roleNameProblem(exact),'');
 assert.equal(validLocalRoleDraft({name:exact,description:''}),true);
 let raw='';
 const repo=new PangLocalRoleRepository({read:async()=>raw,write:async next=>{raw=next;}},()=> '1');
 await assert.rejects(repo.save({name:exact+'A',description:''},null));
 assert.equal(raw,'');await repo.save({name:exact,description:''},null);
 assert.equal((await repo.list())[0].name,exact);
});

test('cancel, failed save and confirmed deletion keep the list search and only pop the real detail route on success',async()=>{
 let raw='',rejected=false;
 const store={read:async()=>raw,write:async(value:string)=>{if(rejected)throw Error('private');raw=value;}};
 const repository=new PangLocalRoleRepository(store,()=> 'first',defaultCharacter);
 const pages=new PangLinePageStack();
 const actions=section('PangCharacterScreen','private async load()', 'private choose(')+
  section('PangCharacterScreen','private async remove()', 'private pageTitle(');
 interface Screen {load():Promise<void>;remove():Promise<void>;busy:boolean;selected?:LocalRole;
  records:LocalRole[];confirmingDelete:boolean;notice:string;query:string;available:boolean}
 function screen(route:string,roleId:string){
  const target=instance<Screen>('class Screen {'+actions+'} new Screen()');
  return Object.assign(target,{repository,route,roleId,query:'满',activeRoute:true,generation:1,busy:false,available:false,
   controller:{navigation:{linePages:pages},log:()=>{}},removeUnused:()=>{},onBack:()=>pages.back(),records:[] as LocalRole[]});
 }
 assert.ok(pages.open('Characters'));const library=screen('Characters','');await library.load();
 assert.equal(library.records[0].name,'小满');
 assert.ok(pages.open('CharacterDetail','first'));const detail=screen('CharacterDetail','first');await detail.load();
 const snapshot=raw;
 detail.confirmingDelete=false;await detail.remove();assert.equal(raw,snapshot);assert.equal(pages.size,2);
 detail.confirmingDelete=true;rejected=true;await detail.remove();
 assert.equal(raw,snapshot);assert.equal(detail.notice,'app.string.character_error_delete');
 assert.equal(detail.confirmingDelete,true);assert.equal(detail.busy,false);assert.equal(pages.size,2);
 rejected=false;await detail.remove();assert.equal(pages.size,1);assert.equal(pages.snapshot()[0].name,'Characters');
 const refresh=library.load();assert.equal(library.available,true);
 await refresh;assert.equal(library.query,'满');assert.equal(library.notice,'app.string.pang_role_removed');
 assert.equal(library.records.length,0);
 const reopened=new PangLocalRoleRepository(store,()=> 'first',defaultCharacter);await reopened.ensureDefaultCharacter();
 assert.deepEqual(await reopened.list(),[]);
});

test('import maps the twelve Android failures and never leaks unknown SDK details or throws on a missing rejection object',async()=>{
 const body=section('CharacterImportDialog','function importMessage(', 'export function compatibilityText(')+
  'class Import {'+section('CharacterImportDialog','private async choose()', 'private previewLink(')+'} new Import()';
 const target=instance<{choose():Promise<void>;waiting:boolean}>(body);
 let code:unknown,message='';
 Object.assign(target,{version:0,controller:{ports:{pickCharacterFile:async()=>{throw code;}},log:()=>{}},
   onError:(key:string)=>{message=key;}});
 const cases={QR_MISSING:'role_qr_missing',QR_FOREIGN:'role_qr_foreign',LINK_INVALID:'role_link_invalid',
   LINK_TOO_LARGE:'role_link_large',V3_INVALID:'character_import_error_v3_invalid',
   METADATA_MISSING:'character_import_error_metadata_missing',INVALID_JSON:'character_import_error_invalid_json',
   TOO_LARGE:'character_import_error_too_large',INVALID_UTF8:'character_import_error_invalid_utf8',
   UNSUPPORTED_SPEC:'character_import_error_unsupported_spec',INVALID_PNG:'character_import_error_invalid_png',
   INVALID_DATA:'character_import_error_invalid_data'};
 for(const [name,key] of Object.entries(cases)){
   code=Error('CARD_'+name);await target.choose();assert.equal(message,'app.string.'+key);assert.equal(target.waiting,false);
 }
 for(code of [null,undefined,Error('private file contents')]){
   await target.choose();assert.equal(message,'app.string.character_error_import_generic');assert.equal(target.waiting,false);
 }
});

test('share errors leave a retryable action, and an oversized card offers export without opening a chooser',async()=>{
 const encoding:CardEncoding={utf8:b=>new TextEncoder().encode(b),text:b=>new TextDecoder().decode(b),
  base64:b=>Buffer.from(b).toString('base64'),decode64:v=>new Uint8Array(Buffer.from(v,'base64'))};
 const source=section('CharacterSharePreference','async function sendCharacterLink(', '@Component')+
   'class Share {'+section('CharacterSharePreference','private async share()', '@Builder private offer(')+'} new Share()';
 const target=instance<{share():Promise<void>;showing:boolean;sharing:boolean}>(source,{shareCharacterLink});
 let attempts=0,failure=0,link='';
 const role={name:'Acacia',id:'a',description:'short'};
 Object.assign(target,{role,isEnabled:true,onFailure:()=>{failure++;},getUIContext:()=>({getHostContext:()=>({})}),
   controller:{ports:{characterEncoding:encoding,shareSelectionText:async(value:string)=>{
    if(++attempts===1)throw Error('chooser unavailable');link=value;
   }},log:()=>{}}});
 await target.share();assert.equal(failure,1);assert.equal(target.sharing,false);
 await target.share();assert.equal(failure,1);assert.equal(attempts,2);
 assert.equal(previewCharacterLink(link,encoding).name,'Acacia');
 role.description='b'.repeat(50000);await target.share();assert.equal(target.showing,true);
 assert.equal(attempts,2);assert.equal(target.sharing,false);
});

test('the title stays compact while a detail or editor is loading and after retry, but the library starts expanded',()=>{
 for(const route of ['CharacterDetail','CharacterEditor']){
   assert.equal(characterCompactTitle(route,false,false),true);
   assert.equal(characterCompactTitle(route,true,false),true);
   assert.equal(characterCompactTitle(route,false,true),true);
 }
 assert.equal(characterCompactTitle('Characters',false,false),false);
 assert.equal(characterCompactTitle('Characters',true,false),true);
 assert.equal(characterCompactTitle('Characters',false,true),true);
});

interface NotesPage {
  name:string;content:string;ready:boolean;notice:string|null;busy:boolean;editing:boolean;backs:number;
  closeEditor():boolean;load():Promise<void>;save():Promise<void>;aboutToDisappear():void;
}
function notesPage(repository:PangLocalRoleRepository,characterId='',lookup:(key:string)=>unknown=()=> '用户',
  previewSettingLabels:Record<string,string>={}):NotesPage {
 const text=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/shell/SettingText.ets',import.meta.url),'utf8');
 const settingText=instance<(ui:unknown,key:string)=>string>('('+text.slice(text.indexOf('function settingText('))+')',{previewSettingLabels});
 const actions=section('CharacterNotes','  private closeEditor()', '  private labelContent()');
 return instance<NotesPage>(`new class {
   repository=repository;characterId=role;ready=false;busy=false;name='';content='';opened='';generation=0;backs=0;
   editing=false;notice=null;
   onBack(){this.backs++;}
   releaseBack(){}
   getUIContext(){return {getHostContext:()=>({resourceManager:{getStringSync:lookup,getStringByNameSync:lookup}})};}
   ${actions}
 }`,{repository,role:characterId,utf8Size,notebook,lookup,settingText});
}

test('persona first load and write refusals keep the draft for retry, clearing the name restores the default on reopen',async()=>{
 let raw='',readable=false,writable=false;
 const store={read:async()=>{if(!readable)throw undefined;return raw;},
   write:async(value:string)=>{if(!writable)throw null;raw=value;}};
 const repository=()=>new PangLocalRoleRepository(store,()=> 'role');
 const page=notesPage(repository());
 await page.load();
 assert.equal(page.notice,'app.string.character_error_load_persona');
 assert.equal(page.ready,false);
 await page.save();assert.equal(page.backs,0);
 readable=true;await page.load();
 assert.equal(page.ready,true);assert.equal(page.name,'用户');assert.equal(page.content,'');
 page.editing=true;page.content='first line\nother lines';page.name='  river  ';
 assert.equal(page.closeEditor(),true);assert.equal(page.closeEditor(),false);
 await page.save();
 assert.equal(page.notice,'app.string.character_error_save_persona');
 assert.equal(page.backs,0);assert.equal(page.content,'first line\nother lines');assert.equal(raw,'');
 writable=true;await page.save();
 assert.equal(page.backs,1);
 const next=notesPage(repository());await next.load();
 assert.equal(next.name,'river');assert.equal(next.content,page.content);
 next.name='   ';await next.save();
 assert.equal((await repository().notes()).persona.name,'用户');
});

test('persona applies Android trimmed 256-character and UTF-8 1 MiB limits at save without truncating the editor',async()=>{
 let raw='';
 const storage={read:async()=>raw,write:async(value:string)=>{raw=value;}};
 const repository=new PangLocalRoleRepository(storage,()=> 'role');
 const page=notesPage(repository);await page.load();
 page.name='役'.repeat(257);await page.save();
 assert.equal(page.notice,'app.string.character_repo_persona_name_length');
 assert.equal(page.name.length,257);assert.equal(raw,'');
 page.name='  '+'役'.repeat(256)+' ';page.content='海'.repeat(349525)+'ab';await page.save();
 assert.equal(page.notice,'app.string.character_repo_persona_too_large');
 assert.equal(page.content.endsWith('ab'),true);assert.equal(raw,'');
 page.content=page.content.slice(0,-1);await page.save();
 assert.equal(page.backs,1);
 const reopened=await new PangLocalRoleRepository(storage,()=> 'other').notes();
 assert.equal(reopened.persona.name,'役'.repeat(256));
 assert.equal(reopened.persona.description,page.content);
});

test('a failed memory reload and a concurrent edit leave the draft, an explicit successful reload adopts the newer revision',async()=>{
 let raw='',readable=true;
 const store={read:async()=>{if(!readable)throw undefined;return raw;},write:async(value:string)=>{raw=value;}};
 const repository=new PangLocalRoleRepository(store,()=> 'role',defaultCharacter);
 await repository.ensureDefaultCharacter();
 const page=notesPage(repository,'role');await page.load();
 page.content='kept';await page.save();assert.equal(page.notice,'app.string.character_notice_memory_saved');
 page.content='draft';readable=false;await page.load();
 assert.equal(page.notice,'app.string.character_error_load_memory');
 assert.equal(page.content,'draft');assert.equal(page.ready,true);
 readable=true;assert.equal(await repository.saveMemory('role','newer','kept'),true);
 await page.save();
 assert.equal(page.notice,'app.string.character_notice_memory_conflict');assert.equal(page.content,'draft');
 await page.load();assert.equal(page.content,'newer');assert.equal(page.notice,null);
 page.content='late';const pending=page.save();page.aboutToDisappear();await pending;
 assert.equal((await repository.notes()).memories[0].memoryMd,'newer');
});

test('blank persona name uses translated resources and the Android fallback when system string loading fails',async()=>{
 const interrupted=()=>{throw undefined;};
 const cases:[(key:string)=>unknown,Record<string,string>,string][]=[
   [interrupted,{},'用户'],[()=> null,{},'用户'],[()=> '   ',{},'用户'],
   [key=>key==='character_default_user_name'?'User':'',{},'User'],
   [interrupted,{character_default_user_name:'使用者'},'使用者'],
 ];
 for(const [lookup,staged,expected] of cases){
   let raw='';
   const store={read:async()=>raw,write:async(value:string)=>{raw=value;}};
   const repository=()=>new PangLocalRoleRepository(store,()=> 'role');
   await repository().savePersona({name:'river',description:'river guide'});
   const page=notesPage(repository(),'',lookup,staged);await page.load();
   page.name=' ';await page.save();
   assert.equal(page.backs,1);assert.equal(page.notice,null);
   const next=notesPage(repository());await next.load();
   assert.equal(next.name,expected);assert.equal(next.content,'river guide');
 }
});
