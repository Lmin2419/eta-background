// Ported from ProviderUrls.kt and ui/pages/providers/ProviderConfigDraft.kt.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {vertexModelRoot,vertexInference,VERTEX_DEFAULT} from '../../../entry/src/main/ets/core/pang/model/providerDeployment';
import { ModelProfile,ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { OpenAIClient,modelEndpoint } from '../../../entry/src/main/ets/core/model';
import { RunControl } from '../../../entry/src/main/ets/core/types';
import { modelSnapshot,profileDraft,sameModelRequest } from '../../../entry/src/main/ets/core/modelForm';
import { writeAndroidBackup,prepareAndroidBackup } from '../../../entry/src/main/ets/core/pang/data/androidBackup';
import { providerWireOptions } from '../../../entry/src/main/ets/core/pang/model/providerProtocolOptions';

const model='gemini-4-demo';
const profile:ModelProfile={id:'',protocol:'gemini',name:'Demo',baseUrl:VERTEX_DEFAULT,model,models:[model],
  screenshots:false,allowInsecureHttp:false,geminiVertex:true,vertexProject:'example',vertexLocation:'EU'};
test('Vertex regional and scoped routes preserve the project, version and model identifier',()=>{
  assert.deepEqual(providerWireOptions(true,'gemini').map(x=>x.id),['gemini','gemini_generate_content','gemini_vertex_ai']);
  assert.equal(vertexInference(profile,'publishers/google/models/'+model,true),
    'https://aiplatform.eu.rep.googleapis.com/v1beta1/projects/example/locations/eu/publishers/google/models/'+model+':streamGenerateContent?alt=sse');
  assert.equal(vertexInference({baseUrl:'https://aiplatform.googleapis.com/v1/projects/123/locations/us-east1'},'models/'+model,false),
    'https://us-east1-aiplatform.googleapis.com/v1/projects/123/locations/us-east1/publishers/google/models/'+model+':generateContent');
  assert.equal(vertexModelRoot({baseUrl:'http://localhost:1234/v1'}),'http://localhost:1234/v1/publishers/google/models');
  assert.equal(vertexModelRoot({baseUrl:'https://aiplatform.googleapis.com',vertexProject:'999'}),
    VERTEX_DEFAULT+'/projects/999/locations/global/publishers/google/models');
});
test('reject malformed Vertex targets, missing scope, conflicts and incompatible models before transport',()=>{
  for(const patch of [{vertexProject:''},{vertexProject:'bad/id'},{vertexLocation:'bad region'},
    {baseUrl:'http://remote.invalid/v1',allowInsecureHttp:true},{baseUrl:'https://user@example.invalid/v1'},
    {baseUrl:VERTEX_DEFAULT+'?x=1'},{baseUrl:VERTEX_DEFAULT+'/other'},
    {baseUrl:VERTEX_DEFAULT+'/projects/wrong/locations/eu'}]){
    assert.throws(()=>modelEndpoint({...profile,...patch,apiKey:''}));
  }
  assert.equal(vertexInference(profile,'legacy',true),vertexModelRoot(profile)+'/legacy:streamGenerateContent?alt=sse');
  for(const id of ['legacy/invalid','','./legacy','models/../x','-bad','___','x?new','=','/legacy/','模型','bad name']){
    assert.throws(()=>vertexInference(profile,id,true),/VERTEX_MODEL_INVALID/);
  }
});
test('save, reopen, send through the selected endpoint and preserve the same deployment in an Android backup',async()=>{
  let raw='',seq=0;
  const disk={async read(){return raw;},async write(value:string){raw=value;}};
  const secrets={async get(){throw Error('unexpected read');},async put(){throw Error('unexpected write');},async remove(){}};
  const open=async()=>{const r=new ProfileRepository(disk,secrets,()=>String(++seq));await r.load();return r;};
  const first=await open(),saved=await first.save(profile,'',false);
  const second=await open(),stored=second.document.profiles.find(p=>p.id===saved.id)!;
  const draft=profileDraft(stored,''),request=modelSnapshot(draft);
  assert.equal(request.geminiGenerateContent,true);assert.equal(request.vertexLocation,'eu');
  assert.equal(sameModelRequest({...draft,vertexProject:'other'},request),false);
  const urls:string[]=[];
  const client=new OpenAIClient({...request,streaming:false},{cancel(){},async post(url,_headers,body){
    urls.push(url);
    assert.ok(JSON.parse(body).contents.length>0);
    return JSON.stringify({candidates:[{content:{parts:[{text:'ok'}]}}]});
  }},[]);
  const answer=await client.complete([{role:'user',content:'hello'}],new RunControl());
  assert.equal(answer.message.content,'ok');assert.deepEqual(urls,[vertexInference(profile,model,false)]);
  const exported=await writeAndroidBackup({version:1,selectedId:'',conversations:[]},{selectedId:stored.id,profiles:[stored]},'',[],secrets);
  const restored=prepareAndroidBackup(exported,()=>String(++seq)).profiles.profiles[0];
  assert.equal(restored.geminiVertex,true);assert.equal(restored.vertexProject,'example');assert.equal(restored.vertexLocation,'eu');
});

import { etaModelConfig } from '../../../entry/src/main/ets/core/eta/protocol/foundationProviderBridge';
import { buildResponsesRequest } from '../../../entry/src/main/ets/core/eta/protocol/responsesRequestBuilder';
import { buildGeminiRequest } from '../../../entry/src/main/ets/core/eta/protocol/geminiInteractionsRequest';
import { providerDeployment } from '../../../entry/src/main/ets/core/pang/model/providerDeployment';

test('hosted search is opt-in, scoped to supported chat protocols and survives Android export and reopening',async()=>{
  let raw='',seq=0;
  const disk={async read(){return raw;},async write(value:string){raw=value;}};
  const secrets={async get(){throw Error('unexpected read');},async put(){throw Error('unexpected write');},async remove(){}};
  const open=async()=>{const r=new ProfileRepository(disk,secrets,()=>String(++seq));await r.load();return r;};
  const baseUrl='https://example.invalid/v1';
  const data={id:'',name:'Demo',baseUrl,model:'gemini-3.8-flash',screenshots:false,allowInsecureHttp:false,
    hostedWebSearchEnabled:true};
  for(const protocol of ['responses','gemini'] as const){
    const first=await open(),saved=await first.save({...data,protocol},'',false);
    const second=await open(),stored=second.document.profiles.find(p=>p.id===saved.id)!;
    const draft=profileDraft(stored,''),request=modelSnapshot(draft);
    assert.equal(request.hostedWebSearchEnabled,true);
    assert.equal(sameModelRequest({...draft,hostedWebSearchEnabled:false},request),false);
    const config=etaModelConfig({...request,purpose:'chat'},baseUrl);
    const messages=[{role:'user',content:'news'}];
    const body=protocol==='responses'?buildResponsesRequest(config,messages,[{type:'function',function:{name:'web_search'}}]):
      buildGeminiRequest(config,messages,[]);
    assert.deepEqual(body.tools,[{type:protocol==='responses'?'web_search':'google_search'}]);
    assert.ok(!etaModelConfig({...request,purpose:'title_generation'},baseUrl).hostedWebSearchEnabled);
    const exported=await writeAndroidBackup({version:1,selectedId:'',conversations:[]},{selectedId:stored.id,profiles:[stored]},'',[],secrets);
    const restored=prepareAndroidBackup(exported,()=>String(++seq)).profiles.profiles[0];
    assert.equal(restored.hostedWebSearchEnabled,true);
  }
  assert.deepEqual(providerDeployment({...data,protocol:'anthropic'}),{});
  assert.equal(providerDeployment({...data,protocol:'gemini',geminiGenerateContent:true}).hostedWebSearchEnabled,undefined);
});

import { testVertexConnection } from '../../../entry/src/main/ets/core/model';
import { ProviderEditor } from '../../../entry/src/main/ets/core/foundation/providerEditor';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';

test('Vertex connection validation counts a fixed ping, never sends a private prompt or generates a reply',async()=>{
  const urls:string[]=[];
  let response='{"totalTokens":2}';
  const io={cancel(){},async post(url:string,_headers:Record<string,string>,body:string){
    urls.push(url);assert.deepEqual(JSON.parse(body),{contents:[{role:'user',parts:[{text:'ping'}]}]});return response;
  }};
  const source={...profile,apiKey:'fictional',systemPrompt:'private prompt'};
  assert.equal(await testVertexConnection(source,io),model);
  assert.deepEqual(urls,[vertexInference(profile,model,false).replace(':generateContent',':countTokens')]);
  response='{"other":1}';await assert.rejects(testVertexConnection(source,io),/VERTEX_COUNT_INVALID/);
  await assert.rejects(testVertexConnection({...source,apiKey:''},io),/VERTEX_KEY_REQUIRED/);
  await assert.rejects(testVertexConnection({...source,model:''},io),/VERTEX_MODEL_REQUIRED/);
  assert.equal(urls.length,2);
});
test('editor differentiates deleted providers, creation, disabled save, and non-mutating catalog diagnostics',async()=>{
  let raw='',draft='',seq=0;
  const store={async read(){return raw;},async write(v:string){raw=v;}};
  const secrets={async get(){return '';},async put(){},async remove(){}};
  const profiles=new ProfileRepository(store,secrets,()=>String(++seq));await profiles.load();
  const drafts=new DraftRepository({async read(){return draft;},async write(v:string){draft=v;}});await drafts.load();
  const editor=new ProviderEditor(profiles,drafts,()=>({cancel(){},async post(){throw Error('no generation expected');},async get(){return '{"data":[{"id":"a"}]}';}}),()=>{});
  await editor.open('absent');
  assert.equal(editor.state.outcome,'missing');assert.equal(await editor.save(),false);assert.equal(await editor.testConnection(),false);
  await editor.open();editor.text('name','Sample');editor.text('baseUrl','https://sample.invalid/v1');
  assert.equal(await editor.save(),true);assert.equal(editor.state.outcome,'created');
  const before=raw;assert.equal(await editor.testConnection(),true);assert.equal(editor.state.testCount,1);
  assert.deepEqual(editor.state.draft.models,[]);assert.deepEqual(editor.state.catalog,[]);assert.equal(raw,before);
  editor.flag('isEnabled',false);assert.equal(await editor.save(),true);assert.equal(editor.state.outcome,'disabled');
  editor.flag('isEnabled',true);assert.equal(await editor.save(),true);assert.equal(editor.state.outcome,'saved');
  await editor.flush();
});

import { officialModels,PANG_CATALOG_REVISION } from '../../../entry/src/main/ets/core/eta/officialModelCatalog';
import { geminiThinking,geminiSupportsHostedSearch,normalizedGeminiId } from '../../../entry/src/main/ets/core/eta/geminiModelCapabilities';
import { foundationReasoningChoices,foundationReasoningConfig } from '../../../entry/src/main/ets/core/eta/foundationReasoningConfig';
import { fetchModels } from '../../../entry/src/main/ets/core/model';
test('263f2bc56 regional suggestions do not limit manual Vertex deployments or restore deleted presets',async()=>{
  const targets=['gemini-helium','gemini-4-neon','gemini-4-hydrogen','gemini-4-carbon'];
  assert.equal(PANG_CATALOG_REVISION,7);
  const list=(vertexLocation:string,baseUrl=VERTEX_DEFAULT)=>officialModels({...profile,vertexLocation,baseUrl},7).map(m=>m.id);
  for(const region of ['us','eu','global'])assert.deepEqual(list(region),targets);
  assert.deepEqual(list('asia-east1'),[]);
  assert.deepEqual(list('global',VERTEX_DEFAULT+'/projects/demo/locations/asia-east1'),[]);
  assert.deepEqual(list('asia-east1','https://models.example.org/v1'),targets);
  const model='publishers/google/models/Gemini-Helium';
  const cfg={...profile,apiKey:'sample',vertexLocation:'asia-east1',model};
  assert.equal(normalizedGeminiId(model),'gemini-helium');
  assert.equal(geminiSupportsHostedSearch(model),true);
  assert.equal(geminiSupportsHostedSearch('custom.new_model'),false);
  const requests:string[]=[];
  const io={cancel(){},async get(url:string){
    requests.push(url);return JSON.stringify({publisherModels:[{name:model},{name:'models/custom.new_model'},{name:'bad/name'},{name:'gemini-helium'}]});
  },async post(url:string,_headers:Record<string,string>,body:string){
    requests.push(url);
    if(url.endsWith(':countTokens'))return '{"totalTokens":1}';
    assert.deepEqual(JSON.parse(body).generationConfig.thinkingConfig,{includeThoughts:true,thinkingLevel:'XHIGH'});
    return '{"candidates":[{"content":{"parts":[{"text":"reply"}]}}]}';
  }};
  assert.deepEqual((await fetchModels(cfg,io)).ids,['gemini-helium','custom.new_model']);
  assert.equal(await testVertexConnection(cfg,io),'gemini-helium');
  const efforts=foundationReasoningChoices(cfg,model);
  assert.deepEqual(efforts,['default','minimal','low','medium','high','xhigh']);
  const reasoning=foundationReasoningConfig(cfg,model,{thinkingEnabled:true,autoCompactionEnabled:false},'xhigh');
  const client=new OpenAIClient({...cfg,...reasoning,streaming:false},io,[]);
  assert.equal((await client.complete([{role:'user',content:'go'}],new RunControl())).message.content,'reply');
  const base=vertexModelRoot(cfg);
  assert.deepEqual(requests,[base,base+'/gemini-helium:countTokens',base+'/gemini-helium:generateContent']);
  assert.deepEqual(geminiThinking(cfg),{includeThoughts:true});
  for(const reasoningEffort of ['off','max','invalid'])assert.throws(()=>geminiThinking({...cfg,reasoningEffort}),/VERTEX_THINKING_UNSUPPORTED/);
});
test('GenerateContent uses numeric budgets only for old generations and models with declared budgets',()=>{
  const cfg={...profile,geminiVertex:false,geminiGenerateContent:true,apiKey:'',reasoningEffort:'high'};
  for(const model of ['gemini-helium','models/gemini-3.8-flash','custom-name','gemini-23-variant']){
    assert.deepEqual(geminiThinking({...cfg,model}),{includeThoughts:true,thinkingLevel:'HIGH'});
  }
  assert.equal(geminiThinking({...cfg,model:'gemini-2.5-pro'})?.thinkingBudget,32768);
  assert.equal(geminiThinking({...cfg,model:'gemini-2.5-flash-lite',reasoningEffort:'minimal'})?.thinkingBudget,512);
  assert.equal(geminiThinking({...cfg,model:'gemini-2.5-flash',reasoningEffort:'minimal'})?.thinkingBudget,128);
  assert.equal(geminiThinking({...cfg,model:'gemini-1.5-pro'})?.thinkingBudget,-1);
  assert.deepEqual(geminiThinking({...cfg,model:'custom',reasoningCapabilities:{supportedEfforts:['high'],supportsBudget:true,maxBudgetTokens:4096}}),
    {includeThoughts:true,thinkingBudget:4096});
});
