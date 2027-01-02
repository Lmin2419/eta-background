import test from 'node:test';
import assert from 'node:assert/strict';
import { ProfileRepository, ModelProfile } from '../../../entry/src/main/ets/core/profiles';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { ProviderEditor } from '../../../entry/src/main/ets/core/foundation/providerEditor';
import { modelRoute } from '../../../entry/src/main/ets/core/eta/catalogRouting';
import { parseBody,requestBody,outputOverride,formattedBody,requestBodySummary } from '../../../entry/src/main/ets/core/pang/model/customBody';
import { buildChatRequest } from '../../../entry/src/main/ets/core/eta/protocol/openAiChatCompletionsProvider';
import { buildResponsesRequest } from '../../../entry/src/main/ets/core/eta/protocol/responsesRequestBuilder';
import { buildAnthropicRequest } from '../../../entry/src/main/ets/core/eta/protocol/anthropicMessagesProvider';
import { buildGeminiRequest } from '../../../entry/src/main/ets/core/eta/protocol/geminiInteractionsRequest';
import { etaModelConfig } from '../../../entry/src/main/ets/core/eta/protocol/foundationProviderBridge';
import { protocolRequest } from '../../../entry/src/main/ets/core/protocols';
import { ModelSettings } from '../../../entry/src/main/ets/core/model';
const provider:ModelProfile={id:'vendor',name:'Fixture',model:'m',models:['m','other'],baseUrl:'https://fixture.invalid/v1',
  protocol:'chat_completions',screenshots:false,allowInsecureHttp:false,metadata:[{id:'m',name:'Model',source:'custom',contextWindow:128000}]};
const settings:ModelSettings={...provider,apiKey:'',customBody:'{"temperature":0.1,"seed":0,"meta":{"provider":true}}',
  modelBodies:[{id:'m',json:'{"temperature":0.9,"meta":{"model":true}}'}],maxOutputTokens:3000,reasoningEffort:'default'};
test('Android custom body validation protects boundaries and rejects invalid JSON, blank keys, invalid output, and excess UTF-8 bytes',()=>{
 for(const key of ['model',' stream ','messages','input','contents','instructions','system','system_instruction','systemInstruction',
    'tools','tool_choice','toolConfig','store','previous_response_id','stream_options','previous_interaction_id','__proto__','constructor','prototype']){
   assert.throws(()=>parseBody(JSON.stringify({[key]:false})),/不能自定义/);
 }
 for(const invalid of ['{" ":0}','[1]','plain','null','{"n":1e400}',JSON.stringify({name:'中'.repeat(5500)})])assert.throws(()=>parseBody(invalid));
 assert.equal(formattedBody(' '),'');assert.deepEqual(parseBody(formattedBody('{"a":[0,null]}')),{a:[0,null]});
 for(const invalid of ['0','-1','2e3','2147483648','1.5'])assert.throws(()=>outputOverride(invalid));
 assert.equal(outputOverride('4096',4096),undefined);assert.equal(outputOverride(''),undefined);assert.equal(outputOverride('777'),777);
});
test('provider body and model override reach each concrete chat builder, with thinking controls and non-chat isolation',()=>{
 const c=etaModelConfig(settings,provider.baseUrl),messages=[{role:'user',content:'Hi'}];
 const bodies=[buildChatRequest(c,messages,[]),buildResponsesRequest(etaModelConfig({...settings,protocol:'responses'},provider.baseUrl),messages,[]),
  buildAnthropicRequest(etaModelConfig({...settings,protocol:'anthropic'},provider.baseUrl),messages,[]),
  buildGeminiRequest(etaModelConfig({...settings,protocol:'gemini'},provider.baseUrl),messages,[]),protocolRequest('gemini',settings,[],[],true)];
 for(const body of bodies){
  assert.equal(body.temperature,0.9);assert.deepEqual(body.meta,{model:true});assert.equal(body.seed,0);
 }
 assert.equal(bodies[0].max_tokens,3000);assert.equal(bodies[1].max_output_tokens,3000);assert.equal(bodies[2].max_tokens,3000);
 assert.equal((bodies[3].generation_config as Record<string,unknown>).max_output_tokens,3000);assert.equal((bodies[4].generationConfig as Record<string,unknown>).maxOutputTokens,3000);
 assert.equal(buildChatRequest(etaModelConfig({...settings,model:'other'},provider.baseUrl),messages,[]).temperature,0.1);
 const thinking={...settings,customBody:'{"thinking":{"type":"enabled"},"enable_thinking":true,"seed":0}'};
 assert.equal(requestBody(thinking).some(r=>r.key==='thinking'),true);
 for(const effort of ['high','off'])assert.deepEqual(requestBody({...thinking,reasoningEffort:effort}).map(r=>r.key),['seed','temperature','meta']);
 assert.deepEqual(requestBody({...settings,purpose:'compaction'}),[]);
 assert.throws(()=>etaModelConfig({...settings,customBody:'{"tools":[]}'},provider.baseUrl));
});
function fixture(){
 let disk=JSON.stringify({profiles:[provider],selectedId:'vendor'}),cache='',seq=0,fail=false;
 const secure=new Map<string,string>();
 const storage={async read(){return disk;},async write(value:string){if(fail)throw Error('write interrupted');disk=value;}};
 const drafts={async read(){return cache;},async write(value:string){cache=value;}};
 const secrets={async get(ref:string){return secure.get(ref)||'';},async put(ref:string,text:string){assert.ok(Buffer.byteLength(text)<=1024);secure.set(ref,text);},async remove(ref:string){secure.delete(ref);}};
 return {disk:()=>disk,cache:()=>cache,secure,rejectWrite:()=>{fail=true;},async start(){
   const repo=new ProfileRepository(storage,secrets,()=>String(++seq)),draft=new DraftRepository(drafts);await repo.load();await draft.load();
   const editor=new ProviderEditor(repo,draft,()=>{throw Error('unexpected request');},()=>{});await editor.open('vendor');return {repo,editor};
 }};
}
test('provider editor stages real headers, reasoning and request overrides, saves to ASSET chunks, reopens and clears destination credentials',async()=>{
 const f=fixture(),{editor,repo}=await f.start();
 editor.addHeader();const id=editor.state.draft.headerDrafts![0].id;
 editor.header(id,'name','X-Local');editor.header(id,'value','hidden-header');
 editor.text('customBody','{"stream":false}');assert.equal(await editor.save(),false);assert.equal(f.secure.size,0);
 const body=JSON.stringify({note:'private-body'+'🌍'.repeat(1200),temperature:0.9});
 editor.text('customBody',body);
 const edit={maxOutput:'777',customBody:'{"note":"model-private"}',protocol:'responses' as const,baseUrl:'https://fixture.invalid/alternate'};
 assert.equal(editor.editModel('m','renamed','Test','128000',undefined,undefined,{...edit,baseUrl:'https://other.invalid'}),false);
 assert.equal(editor.editModel('m','renamed','Test','128000',undefined,undefined,{...edit,customBody:'{"input":1}'}),false);
 assert.equal(editor.editModel('m','renamed','Test','128000',undefined,{reasoningOverride:true,reasoningCapabilitiesOverride:{supportedEfforts:['high']}},edit),true);
 assert.equal(repo.document.profiles[0].model,'m');assert.equal(await editor.save(),true);await editor.flush();editor.close();
 assert.ok(f.secure.size>=6);assert.doesNotMatch(f.disk()+f.cache(),/hidden-header|private-body|model-private/);
 const reopened=await f.start(),stored=reopened.repo.document.profiles[0],route=modelRoute(stored,'renamed');
 assert.equal(route.protocol,'responses');assert.equal(route.maxOutputTokens,777);assert.equal(route.baseUrl,edit.baseUrl);
 assert.equal(route.metadata![0].reasoningOverride,true);assert.deepEqual(route.metadata![0].reasoningCapabilitiesOverride?.supportedEfforts,['high']);
 assert.equal(reopened.editor.state.draft.customBody,body);assert.equal(reopened.editor.state.draft.modelBodies![0].json,edit.customBody);
 assert.equal(reopened.editor.state.draft.headerDrafts![0].value,'hidden-header');
 reopened.editor.text('baseUrl','https://new.invalid');
 assert.equal(reopened.editor.state.draft.customBody,'');assert.deepEqual(reopened.editor.state.draft.modelBodies,[]);assert.deepEqual(reopened.editor.state.draft.headerDrafts,[]);
 assert.equal(await reopened.editor.save(),true);assert.equal(f.secure.size,0);
});
test('failed profile commit rolls back all fresh chunks and retains original bodies',async()=>{
 const f=fixture(),{repo}=await f.start();
 const first=await repo.save({...provider,customBody:'{"seed":42}'},'',false);const saved=[...f.secure];
 f.rejectWrite();await assert.rejects(repo.save({...first,customBody:JSON.stringify({note:'中'.repeat(1500)})},'',false),/interrupted/);
 assert.deepEqual([...f.secure],saved);assert.equal((await f.start()).repo.document.profiles[0].customBody,first.customBody);
});

test('one provider can cold-open and replace more than 256 secure records, preserving rollback',async()=>{
 const f=fixture(),{repo}=await f.start();
 const models=Array.from({length:24},(_,i)=>'extension-'+i);
 const modelBodies=models.map((id,i)=>({id,json:JSON.stringify({note:'fixture-note-'+i+'📝'.repeat(3100)})}));
 const saved=await repo.save({...provider,model:models[0],models,modelBodies},'',false);
 assert.ok(saved.bodyRefs!.length>256);assert.equal(f.secure.size,saved.bodyRefs!.length);
 assert.doesNotMatch(f.disk()+f.cache(),/fixture-note-/);
 const fresh=await f.start();
 assert.deepEqual(fresh.repo.document.profiles[0].modelBodies,modelBodies);
 const fewer=modelBodies.slice(0,1);
 await fresh.repo.save({...saved,modelBodies:fewer},'',false);
 const prior=Array.from(f.secure.entries());
 assert.ok(prior.length<20);
 f.rejectWrite();
 await assert.rejects(fresh.repo.save({...saved,modelBodies},'',false),/write interrupted/);
 assert.deepEqual(Array.from(f.secure.entries()),prior);
 assert.deepEqual((await f.start()).repo.document.profiles[0].modelBodies,fewer);
});

test('nested JSON and long model names retain request extensions, subject to Android per-body byte validation',async()=>{
 const f=fixture(),{repo}=await f.start();
 const id='long-model-'+ 'a'.repeat(280);
 const json='{"note":'+'['.repeat(85)+'true'+']'.repeat(85)+'}';
 const modelBodies=[{id,json}];
 await repo.save({...provider,model:'m',models:['m',id],modelBodies},'',false);
 assert.deepEqual((await f.start()).repo.document.profiles[0].modelBodies,modelBodies);
 assert.throws(()=>parseBody(json.replace('true','1e400')),/数值/);
});

test('reverting a request extension keeps other edits and never restores it to a different origin',async()=>{
 const f=fixture(),{repo}=await f.start();
 const saved='{"temperature":0.6}';
 await repo.save({...provider,customBody:saved},'',false);
 const {editor}=await f.start();
 assert.equal(editor.canRevertRequestBody(),false);
 editor.text('name','Changed label');
 editor.text('customBody','1');
 assert.equal(editor.canRevertRequestBody(),true);
 editor.revertRequestBody();
 assert.equal(editor.state.draft.name,'Changed label');
 assert.equal(editor.state.draft.customBody,saved);
 assert.equal(editor.canRevertRequestBody(),false);
 editor.text('baseUrl','https://changed.invalid/v1');
 editor.text('customBody','2');
 editor.revertRequestBody();
 assert.equal(editor.state.draft.customBody,'');
 assert.equal(editor.state.draft.baseUrl,'https://changed.invalid/v1');
 await editor.flush();
 assert.doesNotMatch(f.cache(),/temperature/);
});

test('request-body validation gives the editor field counts and typed reasons, never the input values',()=>{
 assert.deepEqual(requestBodySummary('{}'),{count:0,thinking:false});
 assert.deepEqual(requestBodySummary('{"temperature":0,"thinking":false}'),{count:2,thinking:true});
 for(const [raw,reason] of [['{','json'],['1','object'],['{" ":1}','blank'],['{"input":"private-note"}','protected'],
   ['{"n":1e400}','number'],[JSON.stringify({note:'中'.repeat(5500)}),'size']]){
  const issue=requestBodySummary(raw).issue;
  assert.equal(issue?.kind,reason);
  assert.equal(issue?.key,reason==='protected'?'input':'');
  assert.doesNotMatch(issue?.message||'',/private-note/);
 }
});
test('Nested thinking keys use the same rule in preview, disabled sends and explicit model effort',()=>{
 const customBody=JSON.stringify({temperature:0.5,extra:{items:[{note:'reasoning',enable_thinking:true},
   [{nested:{'thinking-budget':99,seed:7}}]],reasoning:{effort:'high'}}});
 const modelBody=JSON.stringify({config:{thinkingConfig:{budget:98},other:'keep'}});
 const settings={baseUrl:'https://example.org/v1',apiKey:'',model:'sample',screenshots:false,customBody,
   modelBodies:[{id:'sample',json:modelBody}]};
 assert.deepEqual(requestBodySummary(customBody),{count:2,thinking:true});
 assert.deepEqual(requestBodySummary(modelBody),{count:1,thinking:true});
 assert.deepEqual(requestBodySummary('{"extra":[{"note":"reasoning"}]}'),{count:1,thinking:false});
 for(const overrides of [{thinkingEnabled:false},{reasoningEffort:'high'},{reasoningEffort:'off'}]){
  const body=Object.fromEntries(requestBody({...settings,...overrides}).map(row=>[row.key,row.value]));
  assert.deepEqual(body,{temperature:0.5,extra:{items:[{note:'reasoning'},[{nested:{seed:7}}]]},config:{other:'keep'}});
 }
 const restored=Object.fromEntries(requestBody({...settings,thinkingEnabled:true,reasoningEffort:'default'}).map(row=>[row.key,row.value]));
 assert.deepEqual(restored,{...JSON.parse(customBody),...JSON.parse(modelBody)});
});
test('custom Gemini GenerateContent gateways persist per-model routes independently of provider, reasoning and output',async()=>{
 const f=fixture(),initial=await f.start();
 initial.editor.protocol('gemini','generate');
 assert.equal(await initial.editor.save(),true);await initial.editor.flush();initial.editor.close();
 const {editor}=await f.start();
 const edit={maxOutput:'132101',customBody:'',protocol:'responses' as const,baseUrl:'https://fixture.invalid/replies'};
 assert.equal(editor.editModel('m','m','Model','128000',undefined,undefined,{...edit,baseUrl:'https://foreign.invalid'}),false);
 assert.equal(editor.editModel('m','m','Model','128000',undefined,{reasoningOverride:true},edit),true);
 assert.equal(await editor.persistModels(),true);await editor.flush();editor.close();
 const reopened=await f.start(),profile=reopened.repo.document.profiles[0];
 assert.equal(profile.protocol,'gemini');assert.equal(profile.geminiGenerateContent,true);
 const route=modelRoute(profile,'m');assert.equal(route.protocol,'responses');assert.equal(route.baseUrl,edit.baseUrl);
 assert.equal(route.maxOutputTokens,132101);assert.equal(route.metadata![0].reasoningOverride,true);
 assert.equal(modelRoute({...profile,geminiGenerateContent:undefined},'m').protocol,'gemini');
 assert.equal(modelRoute({...profile,geminiVertex:true},'m').baseUrl,profile.baseUrl);
 assert.equal(modelRoute({...profile,isBuiltIn:true,id:'builtin-gemini'},'m').baseUrl,profile.baseUrl);
 assert.equal(reopened.editor.editModel('m','m','Model','128000',undefined,{reasoningOverride:false},{maxOutput:'',customBody:'',baseUrl:''}),true);
 assert.equal(await reopened.editor.persistModels(),true);await reopened.editor.flush();reopened.editor.close();
 const reset=modelRoute((await f.start()).repo.document.profiles[0],'m');
 assert.equal(reset.protocol,'gemini');assert.equal(reset.geminiGenerateContent,true);
 assert.equal(reset.baseUrl,profile.baseUrl);assert.equal(reset.maxOutputTokens,undefined);
 assert.equal(reset.metadata![0].reasoningOverride,false);
});

test('Anthropic caching skips one-use compaction instructions, including through OpenRouter, without changing caller history',()=>{
 const config=etaModelConfig({...settings,model:'anthropic/claude',protocol:'anthropic'},provider.baseUrl);
 const rows=[{role:'system',content:'sys'},{role:'user',content:'first'},{role:'assistant',content:'stable'},
   {role:'user',content:'summarize now'}];
 const original=structuredClone(rows);
 const tools=[{type:'function',function:{name:'a',parameters:{type:'object'}}}];
 const router={...config,providerSourceType:'openrouter',openAiEndpointMode:'chat_completions'};
 const marker={type:'ephemeral'};
 for(const wire of [buildAnthropicRequest(config,rows,[],true),buildChatRequest(router,rows,tools,true)]){
   const messages=wire.messages as {role:string;content:{cache_control?:object}[]}[];
   assert.deepEqual(messages.at(-2)!.content[0].cache_control,marker);
   assert.doesNotMatch(JSON.stringify(messages.at(-1)),/cache_control|_eta_transient/);
 }
 const normal=buildChatRequest(router,rows,tools);
 assert.match(JSON.stringify(normal.tools),/cache_control/);
 assert.match(JSON.stringify((normal.messages as unknown[]).at(-1)),/cache_control/);
 assert.doesNotMatch(JSON.stringify(buildChatRequest({...router,model:'other'},rows,tools)),/cache_control/);
 const observed=buildAnthropicRequest(config,[...rows.slice(0,-1),{...rows.at(-1)!,_eta_observation:true}],[]);
 assert.match(JSON.stringify((observed.messages as unknown[]).at(-2)),/cache_control/);
 assert.deepEqual(rows,original);
 assert.doesNotMatch(JSON.stringify(tools),/cache_control/);
});
