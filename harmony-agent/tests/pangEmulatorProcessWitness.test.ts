import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {ConversationRepository} from '../entry/src/main/ets/core/conversations';
import {ModelProfile,ProfileRepository} from '../entry/src/main/ets/core/profiles';
import {DraftRepository} from '../entry/src/main/ets/core/drafts';
import {FoundationController,ShellState,emptyShellState} from '../entry/src/main/ets/core/foundation/controller';
import {prepareSyntheticChat,syntheticFixtureReady,syntheticFixtureProcessWitness} from '../entry/src/emulator/ets/platform/SyntheticChatFixture';

class Store{raw='';async read(){return this.raw;}async write(raw:string){this.raw=raw;}}
async function seededSnapshot():Promise<ShellState>{
  let seq=0;const id=()=>`witness-${++seq}`;
  const profiles=new ProfileRepository(new Store(),{async put(){throw Error('no credentials');},async get(){throw Error('no credentials');},async remove(){throw Error('no credentials');}},id);
  const chats=new ConversationRepository(new Store(),id),drafts=new DraftRepository(new Store());
  const c=new FoundationController({chats,profiles,drafts,uuid:id,transport:()=>{throw Error('no request');},load:async()=>{await profiles.load();await profiles.ensureBuiltInsMerged();await chats.load();await prepareSyntheticChat(profiles,chats);await drafts.load();}});
  await c.initialize();const state=c.snapshot();assert.equal(syntheticFixtureReady(state),true);return state;
}

test('only ready exact no-credential fixture reads its own process witness',async()=>{
  const actual=await seededSnapshot();let reads=0;const reader=()=>{reads++;return {pid:123,start:456};};
  assert.equal(syntheticFixtureProcessWitness(actual,reader),'PANG FIXTURE PID 123 START 456');assert.equal(reads,1);
  const changedProfile=(change:Partial<ModelProfile>):ShellState=>({...actual,providers:actual.providers.map(p=>p.id===actual.chat.profileId?{...p,...change}:p)});
  for(const state of [emptyShellState(),{...actual,ready:false},{...actual,busy:true},{...actual,selectedProviderId:'other'},
    {...actual,chat:{...actual.chat,model:'other'}},{...actual,picker:{...actual.picker,selectedModel:null}},
    {...actual,picker:{...actual.picker,selectedModel:{...actual.picker.selectedModel!,providerId:'other'}}},
    changedProfile({baseUrl:'https://other.invalid'}),changedProfile({secretRef:'model-key-synthetic'}),
    changedProfile({headersRef:'synthetic-ref'}),changedProfile({hasApiKey:true}),changedProfile({extraHeaders:{'X-Test':'synthetic'}}),
    changedProfile({isBuiltIn:true}),changedProfile({model:'other'}),changedProfile({allowInsecureHttp:true})]){
    assert.equal(syntheticFixtureProcessWitness(state,reader),'');
  }
  assert.equal(reads,1);
});

test('unavailable, malformed or unsafe self identity yields no witness; no cached fallback',async()=>{
  const state=await seededSnapshot();
  const valid={pid:1,start:0};assert.equal(syntheticFixtureProcessWitness(state,()=>valid),'PANG FIXTURE PID 1 START 0');
  for(const v of [NaN,Infinity,-1,0,1.25,Number.MAX_SAFE_INTEGER+1])assert.equal(syntheticFixtureProcessWitness(state,()=>({pid:v,start:3})), '');
  for(const v of [NaN,Infinity,-1,1.25,Number.MAX_SAFE_INTEGER+1])assert.equal(syntheticFixtureProcessWitness(state,()=>({pid:3,start:v})), '');
  assert.equal(syntheticFixtureProcessWitness(state,()=>{throw new Error('unavailable');}), '');
  assert.equal(syntheticFixtureProcessWitness(state,()=>({pid:2,start:4})), 'PANG FIXTURE PID 2 START 4');
});

test('default real product has no process import or witness text; only emulator uses the self-only SDK API',()=>{
  const root=new URL('../entry/',import.meta.url),read=(p:string)=>readFileSync(new URL(p,root),'utf8');
  const normal=read('src/main/ets/platform/ChatProduct.ets'),emulator=read('src/emulator/ets/platform/ChatProduct.ets');
  assert.match(normal,/productChatProcessWitness\(_state:ShellState\):string\{return '';\}/);
  assert.doesNotMatch(normal,/process\.|\{ process \}|PANG FIXTURE PID/);
  assert.match(emulator,/import \{ process \} from '@kit.ArkTS'/);
  assert.match(emulator,/syntheticFixtureProcessWitness\(state,\(\)=>\(\{pid:process\.pid,start:process\.getStartRealtime\(\)\}\)\)/);
});
