// Adapted from CommunityCatalogParserTest.kt and CommunityCatalogRepositoryTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {FoundationController} from '../../../entry/src/main/ets/core/foundation/controller';
import {ConversationRepository} from '../../../entry/src/main/ets/core/conversations';
import {DraftRepository} from '../../../entry/src/main/ets/core/drafts';
import {ProfileRepository,parseProfileDocument} from '../../../entry/src/main/ets/core/profiles';
import {PANG_CATALOG_REVISION} from '../../../entry/src/main/ets/core/eta/officialModelCatalog';
import {mergeBuiltinProviders} from '../../../entry/src/main/ets/core/eta/builtinProviders';
import {modelRoute} from '../../../entry/src/main/ets/core/eta/catalogRouting';
import {CommunityCatalogRepository,parseCommunityCatalog,newCommunityProvider,completeCatalogSnapshot,catalogProtocolNames} from '../../../entry/src/main/ets/core/eta/communityCatalog';
const asset=(name:string)=>readFileSync('entry/src/main/resources/rawfile/catalog/'+name+'.json','utf8');
const row={name:'Chat',tool_call:true,reasoning:true,reasoning_options:[{type:'effort',values:['high','minimal','none','x-high','high']},
 {type:'budget_tokens',max:1024},{type:'budget_tokens',max:4096}],interleaved:{field:'reasoning_content'},
 limit:{context:128000,output:2048},modalities:{input:['text','image'],output:['text']}};
const url='https://models.example.com/v1';
const mixed={name:'Sample',npm:'@ai-sdk/openai-compatible',api:url,models:{
 basic:row,anthropic:{...row,provider:{npm:'@ai-sdk/anthropic',api:'https://models.example.com/anthropic'}},
 responses:{...row,provider:{shape:'responses'}},gemini:{...row,provider:{npm:'@ai-sdk/google',api:'https://models.example.com/v1beta'}},
 foreign:{...row,provider:{api:'https://other.example.com/v1'}},port:{...row,provider:{api:'https://models.example.com:555/v1'}},
 unsupported:{...row,provider:{npm:'unknown'}},invalid:{...row,provider:'bad'}
}};
const raw=JSON.stringify({mixed});
const memory=()=>({raw:'',async read(){return this.raw;},async write(v:string){this.raw=v;}});
test('PANG bundled catalog reconstructs every eligible model from the pinned Android snapshot offline',()=>{
 const c=parseCommunityCatalog(completeCatalogSnapshot(asset('models-dev-api'),asset('models-dev-pang')),'snapshot');
 assert.equal(c.providers.length,186);
 assert.equal(c.providers.reduce((n,p)=>n+p.models.length,0),5200);
 assert.equal(c.providers.find(p=>p.id==='302ai')?.models.length,113);
 assert.equal(c.providers.find(p=>p.id==='xai')?.protocol,'responses');
 assert.ok(c.providers.some(p=>p.models.some(m=>m.protocolOverride)));
});
test('native NPM, protocol shape, model path and reasoning limits survive import and persistence, while foreign overrides are dropped',()=>{
 const catalog=parseCommunityCatalog(JSON.stringify({mixed,xai:mixed,open:{...mixed,npm:'@ai-sdk/openai'},google:{...mixed,npm:'@ai-sdk/google'},claude:{...mixed,npm:'@ai-sdk/anthropic'}}),'online');
 const p=catalog.providers.find(p=>p.id==='mixed')!;
 assert.deepEqual(p.models.map(m=>m.modelId),['basic','anthropic','responses','gemini']);
 assert.equal(catalogProtocolNames(p),'OpenAI Chat Completions · OpenAI Responses · Anthropic Messages · Gemini GenerateContent');
 assert.deepEqual(catalog.providers.find(p=>p.id==='xai')?.models.map(m=>m.modelId),['basic','responses']);
 assert.equal(catalog.providers.find(p=>p.id==='open')?.protocol,'responses');
 assert.equal(catalog.providers.find(p=>p.id==='google')?.protocol,'gemini');
 assert.equal(catalog.providers.find(p=>p.id==='claude')?.protocol,'anthropic');
 const draft=newCommunityProvider(p,['anthropic','gemini','responses']);
 const profile=parseProfileDocument(JSON.stringify({selectedId:'',profiles:[{...draft,id:'mixed',maxOutputTokens:4096}]})).profiles[0];
 assert.equal(profile.isEnabled,false);
 const routed=modelRoute(profile,'anthropic'),metadata=routed.metadata![0];
 assert.equal(routed.baseUrl,'https://models.example.com/anthropic');assert.equal(routed.protocol,'anthropic');
 assert.equal(routed.maxOutputTokens,2048);assert.equal(metadata.reasoningField,'reasoning_content');
 assert.deepEqual(metadata.reasoningCapabilities?.supportedEfforts,['high','xhigh']);
 assert.equal(metadata.reasoningCapabilities?.maxBudgetTokens,4096);assert.equal(metadata.reasoningCapabilities?.canDisable,true);
 assert.equal(modelRoute(profile,'gemini').geminiGenerateContent,true);
 assert.equal(modelRoute(profile,'responses').protocol,'responses');
 assert.throws(()=>modelRoute({...profile,baseUrl:'https://example.org/v1'},'anthropic'),/来源不一致/);
});
test('PANG launch, upgrade and reset load Android revisions 6 and 7, retaining user endpoints, selected model and deletions',async()=>{
 let n=0;const store=memory(),secrets=new Map<string,string>();
 const open=()=>new ProfileRepository(store,{async put(k,v){secrets.set(k,v);},async get(k){return secrets.get(k)||'';},async remove(k){secrets.delete(k);}},()=>String(++n));
 let repo=open();await repo.ensureBuiltInsMerged(PANG_CATALOG_REVISION);
 const presets=mergeBuiltinProviders({profiles:[],selectedId:''},6).profiles;
 const current=repo.document.profiles;
 assert.equal(current.length,15);assert.equal(current.reduce((n,p)=>n+(p.models?.length||0),0),45);
 assert.equal(current[2].model,'gemini-helium');
 assert.equal(current[2].metadata?.[0].reasoningCapabilities?.defaultEffort,'high');
 assert.deepEqual(current[2].models?.slice(1),presets[2].models);
 assert.equal(current[7].model,'glm-5.4');assert.equal(current[7].protocol,'responses');
 assert.equal(current[9].baseUrl,'https://api.moonshot.cn/anthropic');
 assert.equal(presets.length,15);assert.equal(presets.reduce((n,p)=>n+(p.models?.length||0),0),44);
 assert.equal(presets[2].model,'gemini-4-neon');assert.equal(presets[2].metadata?.[0].reasoningCapabilities?.defaultEffort,'high');
 assert.equal(presets[7].model,'glm-5.4');assert.equal(presets[7].protocol,'responses');
 assert.equal(presets[9].baseUrl,'https://api.moonshot.cn/anthropic');
 await repo.save({...presets[7],baseUrl:'https://different.example/v1'},'fixture',true);
 repo=open();await repo.load();await repo.ensureBuiltInsMerged(PANG_CATALOG_REVISION);
 assert.equal(repo.document.profiles[7].baseUrl,'https://different.example/v1');
 const restored=await repo.resetBuiltIn('builtin-zhipu');
 assert.equal(restored.baseUrl,'https://open.bigmodel.cn/api/v1');assert.equal(await repo.key(restored),'');
 const old=mergeBuiltinProviders({profiles:[],selectedId:''});
 const gemini=old.profiles.find(p=>p.protocol==='gemini')!;
 gemini.models=gemini.models?.slice(0,1);gemini.metadata=gemini.metadata?.slice(0,1);
 const upgraded=mergeBuiltinProviders(old,6);
 const next=mergeBuiltinProviders(old,PANG_CATALOG_REVISION);
 assert.equal(next.profiles.length,15);assert.equal(next.officialCatalogRevision,7);
 assert.equal(next.profiles.find(p=>p.id==='builtin-kimi')?.baseUrl,'https://api.moonshot.cn/v1');
 assert.deepEqual(next.profiles.find(p=>p.protocol==='gemini')?.models,['gemini-3.8-flash','gemini-helium','gemini-4-neon','gemini-4-hydrogen','gemini-4-carbon']);
 const fromSix=mergeBuiltinProviders(upgraded,PANG_CATALOG_REVISION);
 const previousModel=upgraded.profiles.find(p=>p.protocol==='gemini')!;
 const migratedModel=fromSix.profiles.find(p=>p.id===previousModel.id)!;
 assert.deepEqual(migratedModel.models,[...previousModel.models!,'gemini-helium']);
 assert.equal(migratedModel.model,previousModel.model);
 for(const row of upgraded.profiles.filter(p=>p.protocol!=='gemini')){
   assert.deepEqual(fromSix.profiles.find(p=>p.id===row.id)?.models,row.models);
 }
 assert.equal(upgraded.profiles.length,15);assert.equal(upgraded.officialCatalogRevision,6);
 assert.equal(upgraded.profiles.find(p=>p.id==='builtin-kimi')?.baseUrl,'https://api.moonshot.cn/v1');
 assert.deepEqual(upgraded.profiles.find(p=>p.protocol==='gemini')?.models,['gemini-3.8-flash','gemini-4-neon','gemini-4-hydrogen','gemini-4-carbon']);
 const full=mergeBuiltinProviders({profiles:Array.from({length:50},(_,i)=>({...presets[0],id:String(i),isBuiltIn:false})),selectedId:'1'},PANG_CATALOG_REVISION);
 assert.equal(parseProfileDocument(JSON.stringify(full)).profiles.length,65);
});
test('import, explicitly enable and securely save, restart, select mixed protocol model, send and reopen the durable reply',async()=>{
 let n=0;const uuid=()=>String(++n),storage=memory(),threads=memory(),drafts=memory(),keys=new Map<string,string>(),calls:string[]=[];
 const make=()=>{
  const profiles=new ProfileRepository(storage,{async put(k,v){keys.set(k,v);},async get(k){return keys.get(k)||'';},async remove(k){keys.delete(k);}},uuid);
  let c:FoundationController;
  const chats=new ConversationRepository(threads,uuid,Date.now,()=>c?.changed(),2),draft=new DraftRepository(drafts);
  const catalog=new CommunityCatalogRepository({readCache:async()=>({raw,fetchedAt:Date.now()}),readSnapshot:async()=>raw,fetch:async()=>{throw Error('offline');},writeCache:async()=>{},cancel(){}});
  c=new FoundationController({profiles,chats,drafts:draft,uuid,communityCatalog:catalog,
   transport:()=>({cancel(){},async post(target,headers,body){
    calls.push(target);assert.equal(headers['x-goog-api-key'],'synthetic-key');assert.equal(JSON.parse(body).contents[0].parts[0].text,'Hello');
    return JSON.stringify({candidates:[{content:{parts:[{text:'Synthetic reply'}]},finishReason:'STOP'}]});
   }}),load:async()=>{await profiles.load();await chats.load();await draft.load();}});
  return {c,profiles,chats};
 };
 const first=make();await first.c.initialize();first.c.openCommunity();await first.c.community!.ensureLoaded();first.c.chooseCommunity('mixed');
 first.c.community!.toggle('basic');first.c.community!.filterProtocol('gemini');
 assert.deepEqual(first.c.community!.models().map(m=>m.modelId),['gemini']);
 first.c.community!.selectVisible();first.c.community!.filterProtocol();
 assert.deepEqual(first.c.community!.state.selectedIds,['basic','gemini']);await first.c.importCommunity();
 assert.equal(first.c.snapshot().screen,'provider');assert.equal(first.c.editor.state.draft.isEnabled,false);
 first.c.editor.text('apiKey','synthetic-key');first.c.editor.flag('isEnabled',true);first.c.editor.flag('rememberKey',true);
 await first.c.saveProvider();await first.c.flush();assert.ok(!storage.raw.includes('synthetic-key'));
 const second=make();await second.c.initialize();const profile=second.profiles.document.profiles[0];assert.equal(second.profiles.document.selectedId,profile.id);
 await second.c.useModel({key:'gemini',profileId:profile.id,provider:profile.name,model:'gemini'});
 second.c.draft('Hello');await second.c.send();await second.c.runtime.idle();await second.c.flush();
 assert.deepEqual(calls,['https://models.example.com/v1beta/models/gemini:generateContent']);
 const third=make();await third.c.initialize();assert.equal(third.chats.get(third.chats.selectedId)?.preferredModel,'gemini');
 assert.ok(JSON.stringify(third.chats.get(third.chats.selectedId)).includes('Synthetic reply'));
});

test('a 200-character unnamed catalog model keeps its full fallback label when imported',()=>{
 const id='vendor/'+ 'x'.repeat(193),name='示例'.repeat(61);
 const model={...row,name:''};
 const sample={...mixed,name,models:{[id]:model,[id+'x']:model,explicit:{...model,name}}};
 const provider=parseCommunityCatalog(JSON.stringify({sample}),'online').providers[0];
 assert.equal(provider.name,name.slice(0,120));
 assert.equal(provider.models.length,2);
 assert.equal(provider.models.find(m=>m.modelId==='explicit')?.displayName,name.slice(0,120));
 assert.equal(provider.models.find(m=>m.modelId===id)?.displayName,id);
 const imported=newCommunityProvider(provider,[id]);
 assert.equal(imported.model,id);assert.equal(imported.metadata![0].name,id);
});

test('community model capabilities after the twentieth modality survive import, enable, save and relaunch',async()=>{
 const id='sample-model',long='custom-'+ 'm'.repeat(42);
 const input=['text',long,...Array.from({length:20},(_,i)=>'fixture-'+i),'image'];
 const sample={...mixed,models:{[id]:{...row,modalities:{input:[...input,'  '],output:['text','  ']}}}};
 const body=JSON.stringify({sample});
 let serial=0;const uuid=()=>String(++serial),storage=memory(),threads=memory(),drafts=memory();
 const make=()=>{
  const profiles=new ProfileRepository(storage,{async put(){throw Error('unexpected key');},async get(){return '';},async remove(){}},uuid);
  let c:FoundationController;
  const chats=new ConversationRepository(threads,uuid,Date.now,()=>c?.changed(),2),draft=new DraftRepository(drafts);
  const catalog=new CommunityCatalogRepository({readCache:async()=>({raw:body,fetchedAt:Date.now()}),readSnapshot:async()=>body,
   fetch:async()=>{throw Error('offline');},writeCache:async()=>{},cancel(){}});
  c=new FoundationController({profiles,chats,drafts:draft,uuid,communityCatalog:catalog,transport:()=>{throw Error('unexpected request');},
   load:async()=>{await profiles.load();await chats.load();await draft.load();}});
  return c;
 };
 const first=make();await first.initialize();first.openCommunity();await first.community!.ensureLoaded();
 first.chooseCommunity('sample');first.community!.selectVisible();await first.importCommunity();
 assert.equal(first.snapshot().screen,'provider');
 assert.equal(first.editor.state.draft.isEnabled,false);
 first.editor.flag('isEnabled',true);await first.saveProvider();await first.flush();
 const second=make();await second.initialize();
 const saved=second.ports.profiles.document.profiles[0];
 assert.equal(saved.isEnabled,true);assert.equal(saved.model,id);
 assert.deepEqual(saved.metadata![0].inputModalities,input);
 assert.equal(saved.metadata![0].vision,true);
 const catalogId='catalog-'+id.repeat(31),output=[...input,'audio'];
 await second.ports.profiles.save({...saved,metadata:[{...saved.metadata![0],catalogId,outputModalities:output}]},'',false);
 const after=make();await after.initialize();
 const reopened=after.ports.profiles.document.profiles[0].metadata![0];
 assert.equal(reopened.catalogId,catalogId);assert.deepEqual(reopened.outputModalities,output);
});

test('a long catalog path keeps its authority and model override without accepting foreign paths',()=>{
 const root='https://models.example.com/'+('route/'.repeat(390))+'account';
 const selection={...mixed,api:root,models:{basic:row,
  hosted:{...row,provider:{api:root+'/hosted'}},
  foreign:{...row,provider:{api:root.replace('models.example.com','other.example.com')}},
  query:{...row,provider:{api:root+'?access=0'}}}};
 const provider=parseCommunityCatalog(JSON.stringify({selection}),'online').providers[0];
 assert.equal(provider.baseUrl,root);
 assert.deepEqual(provider.models.map(m=>m.modelId),['basic','hosted']);
 const draft=newCommunityProvider(provider,['hosted']);
 const profile=parseProfileDocument(JSON.stringify({selectedId:'',profiles:[{...draft,id:'selection'}]})).profiles[0];
 assert.equal(modelRoute(profile,'hosted').baseUrl,root+'/hosted');
});
