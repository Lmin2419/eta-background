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
  assert.throws(()=>vertexInference(profile,'legacy',true),/VERTEX_MODEL_INVALID/);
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
