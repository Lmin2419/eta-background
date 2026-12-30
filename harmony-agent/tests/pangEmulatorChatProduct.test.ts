import {firstGuide} from '../entry/src/main/ets/core/pang/shell/onboarding49';
import test from 'node:test';
import assert from 'node:assert/strict';
import {existsSync,readFileSync} from 'node:fs';
import {ConversationRepository} from '../entry/src/main/ets/core/conversations';
import {ProfileRepository} from '../entry/src/main/ets/core/profiles';
import {DraftRepository} from '../entry/src/main/ets/core/drafts';
import {FoundationController,emptyShellState} from '../entry/src/main/ets/core/foundation/controller';
import {SyntheticChatFixture,prepareSyntheticChat,syntheticFixtureReady,FIXTURE_LABEL,FIXTURE_BASE,FIXTURE_MODEL} from '../entry/src/emulator/ets/platform/SyntheticChatFixture';
class Store{raw='';writes=0;async read(){return this.raw;}async write(raw:string){this.writes++;this.raw=raw;}}
test('fixture source is exclusively emulator target; default uses original production HTTP and no seed',()=>{
 const root=new URL('../entry/',import.meta.url),read=(p:string)=>readFileSync(new URL(p,root),'utf8');
 const targets=JSON.parse(read('build-profile.json5')).targets;
 assert.deepEqual(targets.find((x:{name:string})=>x.name==='default').source.sourceRoots,['./src/default']);
 assert.deepEqual(targets.find((x:{name:string})=>x.name==='emulator').source.sourceRoots,['./src/emulator']);
 assert.equal(existsSync(new URL('src/default/ets/platform/ChatProduct.ets',root)),false);
 assert.equal(existsSync(new URL('src/main/ets/platform/SyntheticChatFixture.ts',root)),false);
 const normal=read('src/main/ets/platform/ChatProduct.ets');assert.match(normal,/new HarmonyHttpTransport\(\)/);assert.doesNotMatch(normal,/SyntheticChat|PANG-Q|synthetic.invalid|profiles.save/);
 const emulator=read('src/emulator/ets/platform/ChatProduct.ets');assert.match(emulator,/new SyntheticChatFixture\(\)/);assert.doesNotMatch(emulator,/HarmonyHttpTransport|ModelHttp/);
 const host=read('src/main/ets/platform/FoundationHost.ets');assert.match(host,/new DatabaseConversationStorage\(db, context.filesDir\)/);assert.match(host,/new DatabaseProfileStorage\(db, context.filesDir\)/);assert.match(host,/await chats.load\(\); recordProductChatStage\('CONVERSATIONS_READY'\);\s*await prepareProductChat\(profiles,chats\)/);
 assert.match(normal,/productChatFixtureBadge\(_state:ShellState\):string\{return '';\}/);assert.match(normal,/recordProductChatStage\(_stage:ProductChatStage\):void\{\}/);assert.doesNotMatch(normal,/hilog|PangFixture/);
});
test('three real controller text turns through fixture require exactly preserved prior turn history on each cold core reopen',async()=>{
 const profileStore=new Store(),chatStore=new Store(),draftStore=new Store();let seq=0,requests=0,secretCalls=0;
 const id=()=>`synthetic-${++seq}`,secret={async put(){secretCalls++;},async get(){secretCalls++;return '';},async remove(){secretCalls++;}};
 async function reopen(){
  const profiles=new ProfileRepository(profileStore,secret,id),chats=new ConversationRepository(chatStore,id),drafts=new DraftRepository(draftStore);
  const c=new FoundationController({chats,profiles,drafts,uuid:id,
    paneDate:()=>({now:Date.now(),locale:'en',timeZone:'UTC',use24HourClock:true,yesterdayLabel:'Yesterday',recentLabel:'Recent',
      formatter:{calendarDate:ms=>{const d=new Date(ms);return {year:d.getUTCFullYear(),month:d.getUTCMonth()+1,day:d.getUTCDate()};},
        format:ms=>new Date(ms).toISOString().slice(11,16),mediumDate:ms=>new Date(ms).toISOString().slice(0,10)}}),
    chatTools:()=>{throw Error('text-only provider must never discover tools');},transport:()=>{requests++;return new SyntheticChatFixture();},load:async()=>{await profiles.load();await profiles.ensureBuiltInsMerged();await chats.load();await prepareSyntheticChat(profiles,chats);await drafts.load();}});
  await c.initialize();const actual=c.snapshot();assert.equal(actual.ready,true);assert.equal(actual.chat.provider,FIXTURE_LABEL);assert.equal(syntheticFixtureReady(actual),true);
  const view=c.shellProperties();
  assert.equal(syntheticFixtureReady(view),true);
  assert.deepEqual(firstGuide(false,true,view.ready,profiles.document.profiles,syntheticFixtureReady(view)),
    {remember:true,show:false});
  const unconfigured={...view,selectedProviderId:'other'};
  assert.deepEqual(firstGuide(false,true,view.ready,profiles.document.profiles,syntheticFixtureReady(unconfigured)),
    {remember:true,show:true});
  assert.equal(syntheticFixtureReady({...actual,ready:false}),false);assert.equal(syntheticFixtureReady({...actual,busy:true}),false);
  assert.equal(syntheticFixtureReady({...actual,selectedProviderId:'other'}),false);assert.equal(syntheticFixtureReady({...actual,picker:{...actual.picker,selectedModel:null}}),false);
  assert.equal(syntheticFixtureReady({...actual,providers:actual.providers.map(p=>p.id===actual.chat.profileId?{...p,baseUrl:'https://other.invalid'}:p)}),false);
  assert.equal(syntheticFixtureReady({...actual,picker:{...actual.picker,selectedModel:{...actual.picker.selectedModel!,providerId:'other'}}}),false);return {c,profiles,chats};
 }
 let conversationId='',profileId='';
 for(let round=1;round<=3;round++){
  const f=await reopen();if(round===1){conversationId=f.c.snapshot().chat.id;profileId=f.profiles.document.selectedId;}else{assert.equal(f.c.snapshot().chat.id,conversationId);assert.equal(f.profiles.document.selectedId,profileId);}
  assert.deepEqual(f.chats.get(conversationId)?.turns.map(t=>t.reply),Array.from({length:round-1},(_,i)=>`PANG-SYNTHETIC-A${i+1}`));
  assert.equal(requests,round-1);f.c.draft(`PANG-Q${round}`);await f.c.send();await f.c.runtime.idle();
  assert.equal(f.chats.get(conversationId)?.turns.at(-1)?.status,'completed');assert.equal(f.chats.get(conversationId)?.turns.at(-1)?.reply,`PANG-SYNTHETIC-A${round}`);
 }
 const f=await reopen();assert.equal(f.c.snapshot().chat.id,conversationId);assert.deepEqual(f.c.snapshot().chat.rows.map(r=>r.reply),['PANG-SYNTHETIC-A1','PANG-SYNTHETIC-A2','PANG-SYNTHETIC-A3']);assert.equal(requests,3);assert.equal(secretCalls,0);
 f.c.drawer(true);
 const rows=f.c.snapshot().paneGroups.flatMap(group=>group.items);
 assert.equal(rows.length,1);
 assert.equal(rows[0].id,conversationId);
 assert.equal(rows[0].title,'PANG-Q1');
 assert.equal(rows[0].runStatus,null);
 assert.equal(rows[0].isActiveRun,false);
 f.c.requestPaneMutation(conversationId,'rename');
 assert.equal(f.c.snapshot().paneMutation?.input,'PANG-Q1');
 f.c.paneRenameInput('PANG-ALPHA');
 await f.c.confirmPaneMutation();
 f.c.dismissPaneMutation();
 f.c.searchConversations('PANG-ALPHA');
 assert.equal(f.c.snapshot().paneGroups[0].items[0].title,'PANG-ALPHA');
 const renamed=await reopen();
 assert.equal(renamed.chats.get(conversationId)?.title,'PANG-ALPHA');
 assert.equal(requests,3);assert.equal(secretCalls,0);
});
test('fixture rejects external URLs, non-synthetic payload, missing prior history, tools, credentials and non-stream',async()=>{
 const f=new SyntheticChatFixture(),url=FIXTURE_BASE+'/chat/completions',request={model:FIXTURE_MODEL,stream:true,messages:[{role:'system',content:'test'},{role:'user',content:'PANG-Q1'}]};let chunks=0;const receive=()=>{chunks++;};
 for(const [u,h,b] of [[url,{Authorization:'synthetic-token'},request],['https://outside.invalid/v1',{},request],[url,{}, {...request,tools:[{}]}],[url,{}, {...request,messages:[{role:'system',content:'test'},{role:'user',content:'unknown'}]}],[url,{}, {...request,messages:[{role:'system',content:'test'},{role:'user',content:'PANG-Q2'}]}]] as const)await assert.rejects(f.stream(u,h,JSON.stringify(b),receive));
 await assert.rejects(f.post(url,{},JSON.stringify(request)));assert.equal(chunks,0);
});
test('nonblank nonfixture installation is refused, not overwritten or reset',async()=>{
 const storage=new Store(),profiles=new ProfileRepository(storage,{async put(){},async get(){return '';},async remove(){}},()=> 'profile');await profiles.load();await profiles.save({id:'',name:'non-fixture',baseUrl:'https://outside.invalid',model:'other',screenshots:false,allowInsecureHttp:false},'',false);
 const chats=new ConversationRepository(new Store(),()=> 'c');await chats.load();const before=storage.raw,writes=storage.writes;
 await assert.rejects(prepareSyntheticChat(profiles,chats));assert.equal(storage.raw,before);assert.equal(storage.writes,writes);
});

test('ordinary preview, unready shell, and arbitrary selection never qualify for a fixture badge',()=>{assert.equal(syntheticFixtureReady(emptyShellState()),false);});
