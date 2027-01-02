// ProviderModelsTab.kt, GeminiModelCapabilities.kt. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import {ProviderEditor} from '../../../entry/src/main/ets/core/foundation/providerEditor';
import {ProfileRepository, ModelProfile, outputBudget} from '../../../entry/src/main/ets/core/profiles';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import {foundationReasoningConfig,foundationReasoningChoices} from '../../../entry/src/main/ets/core/eta/foundationReasoningConfig';
import {geminiDraft,geminiEdit,nativeGeminiCapabilities,toggleEffort,toggleReasoning} from '../../../entry/src/main/ets/core/eta/modelCapabilityEditor';
import {metadataFor} from '../../../entry/src/main/ets/core/modelMetadata';
import {etaModelConfig} from '../../../entry/src/main/ets/core/eta/protocol/foundationProviderBridge';
import {buildGeminiRequest} from '../../../entry/src/main/ets/core/eta/protocol/geminiInteractionsRequest';

const provider:ModelProfile={id:'catalog',name:'Source',model:'unknown',models:['unknown','second','third'],
  baseUrl:'https://sample.invalid/v1',protocol:'gemini',screenshots:false,allowInsecureHttp:false};
function harness(){
  const vault=new Map<string,string>();let seq=0,fail=false,answer='';
  const secrets={async get(k:string){return vault.get(k)||'';},async put(k:string,v:string){vault.set(k,v);},async remove(k:string){vault.delete(k);}};
  let raw=JSON.stringify({profiles:[provider,{...provider,id:'other'}],selectedId:'other'}),draft='';
  const store={async read(){return raw;},async write(v:string){if(fail)throw Error('full');raw=v;}};
  const open=async()=>{
    const repo=new ProfileRepository(store,secrets,()=>String(++seq));await repo.load();
    const drafts=new DraftRepository({async read(){return draft;},async write(v:string){draft=v;}});await drafts.load();
    const editor=new ProviderEditor(repo,drafts,()=>({cancel(){},async get(){if(!answer)throw Error('bad');return answer;},async post(){throw Error('unused');}}),()=>{});
    await editor.open(provider.id);return {repo,editor};
  };
  return {open,raw:()=>raw,vault,fail:(v:boolean)=>{fail=v;},answer:(s:string)=>{answer=s;}};
}
test('manual Gemini efforts work for an unknown server model and disable emits default only',()=>{
  const config=geminiDraft('unknown','interactions');assert.equal(config.enabled,false);
  const chosen=toggleEffort(toggleReasoning(config,true),'xhigh');
  const metadata={id:'unknown',name:'User',source:'custom' as const,...geminiEdit(chosen,'unknown','interactions')};
  const profile={...provider,metadata:[metadata]};
  assert.deepEqual(foundationReasoningChoices(profile,'unknown'),['default','xhigh']);
  const settings=foundationReasoningConfig(profile,'unknown',{thinkingEnabled:true,autoCompactionEnabled:false},'xhigh');
  assert.equal(settings.reasoningEffort,'xhigh');
  assert.equal((buildGeminiRequest(etaModelConfig({...provider,apiKey:'',...settings},provider.baseUrl),[],[]).generation_config as any).thinking_level,'xhigh');
  const off={...metadata,...geminiEdit(toggleReasoning(chosen,false),'unknown','interactions')};
  assert.deepEqual(foundationReasoningChoices({...profile,metadata:[off]},'unknown'),[]);
  assert.equal(foundationReasoningConfig({...profile,metadata:[off]},'unknown',{thinkingEnabled:true,autoCompactionEnabled:false},'xhigh').reasoningEffort,'default');
  assert.deepEqual(nativeGeminiCapabilities('gemini-4-argon','vertex',off).supportedEfforts,[]);
  assert.deepEqual(nativeGeminiCapabilities('gemini-4-argon','vertex',metadata).supportedEfforts,['xhigh']);
  assert.deepEqual(geminiDraft('gemini-4-argon','vertex',off,true).efforts,['default','low','medium','high']);
});
test('confirm catalog independently of connection edits, protect custom body on write failure and reopen filtered deletion',async()=>{
  const h=harness(),{repo,editor}=await h.open();editor.text('name','Unrelated edit');
  const body='{"temperature":0.2}';
  const saved=editor.editModel('unknown','renamed','Display','512000',undefined,undefined,{maxOutput:'131072',customBody:body,baseUrl:''});
  assert.ok(saved);assert.equal(repo.document.profiles[0].model,'unknown');
  assert.ok(await editor.persistModels('saved','Display'));assert.equal(editor.state.modelNotice,'saved');
  assert.equal(repo.document.selectedId,'other');assert.equal(repo.document.profiles[0].name,'Source');
  assert.ok(!h.raw().includes('temperature'));assert.equal(h.vault.size,1);
  assert.equal(repo.document.profiles[0].metadata?.[0].maxOutputTokensOverride,131072);
  const stored=h.raw();editor.removeModel('renamed');h.fail(true);
  assert.equal(await editor.persistModels('deleted','Display'),false);assert.equal(stored,h.raw());assert.equal(h.vault.size,1);
  assert.equal(editor.state.modelNotice,undefined);assert.equal(editor.state.draft.model,'renamed');
  await editor.flush();h.fail(false);
  const next=await h.open();assert.equal(next.repo.document.profiles[0].modelBodies?.[0].json,body);
  const reloaded=next.editor;
  reloaded.beginModelSelection('renamed');reloaded.modelSearch('third');reloaded.toggleAllModels();
  assert.deepEqual(reloaded.state.modelSelection,['renamed','third']);reloaded.deleteSelectedModels();
  assert.ok(await reloaded.persistModels());await reloaded.flush();
  const reopened=await h.open();assert.deepEqual(reopened.repo.document.profiles[0].models,['second']);
  assert.equal(h.vault.size,0);await editor.flush();
});
test('provider output budget accepts the same positive Int range as the Android model editor',()=>{
  for(const value of [1,10,65537,131072,2147483647]){
    assert.equal(outputBudget(value),value);
    assert.equal(metadataFor({context_window:value},'id').contextWindow,value);
  }
  for(const value of [0,-1,2.4,2147483648])assert.throws(()=>outputBudget(value));
});
