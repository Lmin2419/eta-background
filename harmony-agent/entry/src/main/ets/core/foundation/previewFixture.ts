import { scheduleSamples } from './scheduleSamples';
import { previewPhone } from './previewPhone';
import { FrameWindow,RenderFactory } from '../diagnostic/renderMetrics';
import { UsageLedger } from '../pang/model/usageLedger';
import { previewChild } from './previewChild';
import { combineChatTools } from './chatTools';
import { planTools } from '../pang/chat/planTool';
import { TaskEvidence } from '../pang/tasks/taskEvidence';
import { WorkspaceTools,WORKSPACE_TOOLS } from '../workspace';
import { previewPaneDate } from './previewPaneDate';
import { CommunityCatalogRepository } from '../eta/communityCatalog';
import { LocalMcp } from '../pang/tools/localMcp';
import { WorkspaceFiles } from '../pang/tools/workspaceFiles';
import { Subagents } from '../pang/tools/subagents';
import { previewAccountVoices } from './previewVoices';
import {CloudSpeechStore} from '../speech/cloudSpeech';
import {VoicePreferencesRepository} from '../speech/voicePreferences';
import { UserSkills } from '../pang/tools/userSkills';
import { ActiveSkills } from '../pang/tools/activeSkills';
import { PANG_SOURCE_URL } from '../pang/shell/appUpdate';
import { ToolSettingsStore } from '../pang/tools/toolSettings';
import { RuntimePreferencesRepository } from '../eta/runtimePreferences';
import { McpTransport } from '../eta/mcp/mcpHttpClient';
import { McpServerRepository } from '../eta/mcp/mcpRepository';
import { previewBackup } from '../pang/data/previewBackup';
import { attachmentPreviewShelf } from '../pang/media/attachmentPreviewShelf';
import { ConversationRepository, MAX_ACTIVE_CHAT_RUNS } from '../conversations';
import { DraftRepository } from '../drafts';
import { ProfileRepository,ProfileStorage,SecretStorage } from '../profiles';
import { AppearanceSettingsRepository, defaultAppearance } from '../eta/appearanceSettings';
import { ScheduledTasks, textTaskRunner } from '../pang/tasks/scheduledTasks';
import { TaskScreen } from '../pang/tasks/taskScreen';
import { SavedTasks } from '../pang/tasks/savedTasks';
import { previewCleanup } from '../pang/tasks/storagePreview';
import { previewImageStudio } from '../pang/media/imagePreview';
import { FoundationController } from './controller';
import { ModelPresetRepository } from '../pang/model/modelPresets';
import { PangLocalRoleRepository } from '../role/localRoleLibrary';
import { previewSystemCall } from './previewSystemTools';
import { BROWSER_TOOLS } from '../browser';
import { WEB_TOOLS } from '../webTools';
import { HttpTransport } from '../model';
import { array, object } from '../eta/protocol/providerTypes';
import { previewOrdinaryHttpFailure, previewOrdinaryIncompleteChunk } from '../pang/model/modelFailurePreviewFixture';
import { FakePhoneOpsTransport } from '../eta/device/phoneOpsController';
import { setPhoneOpsPreviewTransport } from '../eta/device/phoneOpsPreview';

// This exact command is a Previewer fixture only. Inspect the last message,
// never older history or a substring; all other requests retain the old bytes.
export const LOCAL_ARTIFACT_FIXTURE_REQUEST = 'artifact-fixture-40';
function previewCompactionAnswer(command:string):string{
  return 'History '+command+'. '+('Keep this original answer. '.repeat(command==='compact-save-48'?26:7)).trim();
}
export function previewReplyChunks(body:string):string[] {
  let matches=false;
  try {
    const messages=array(object(JSON.parse(body))?.messages);
    const last=object(messages[messages.length-1]);
    const parts=array(last?.content);
    const part=parts.length===1?object(parts[0]):null;
    const command=last?.role==='user'?(part?.type==='text'?part.text:last.content):null;
    // Explicit offline inputs shared with the installable home scenarios.
    if(command==='compact-stop-48'||command==='compact-error-48'||command==='compact-save-48'){
      return [previewCompactionAnswer(command)];
    }
    if(command==='catalog-49'||command==='revise-catalog-49'){
      const initial=command==='catalog-49';
      return ['```csv\nQuarter,Revenue\n'+(initial?'Spring,11':'Summer,22')+'\nQ1,1\nQ2,2\nQ3,3\nQ4,4\nQ5,5\nQ6,6\nQ7,7\n```\n\n'+(initial?'Initial catalog entry.':'Revised catalog entry.')];
    }
    if(command==='table-48')return ["| Team | Count |\n| --- | ---: |\n", "| Gold | 42 |\n| Blue | 13 |"];
    if(command==='code-48')return ["```text\n", "copy the entire source\n", "line 48\n```"];
    if(command==='math-48')return ["$$n \\ge 10$$\n\n", "Inline $x^2$ and $y_1$."];
    if(command==='link-48')return ["[Inspect reference](https://example.invalid/guide?q=48#part)"];
    if(command==='switch-49')return ['Switch fixture.',' First response complete.'];
    if(command==='stop-48')return ["```text\nstored source 48\n```", "\n\nUnexpected late answer."];
    if(command==='lost-48')return ["```text\nstored source 48\n```"];
    if(command==='thinking-fixture-41')return ['Synthetic final answer.'];
    if(command==='work-48')return ["Recorded final answer."];
    if(command==='paragraphs-48')return [
      '旧版很多段。\n\n'.repeat(750), '旧版很多段。\n\n'.repeat(750), '到此为止'
    ];
    if(command==='chart-card-49'||command==='revise-chart-49'){
      const amount=command==='chart-card-49'?24:57;
      return ['```chart\n{"kind":"bar","title":"Weekly","data":[["Mon",',String(amount)+'],["Tue",33]]}\n```'];
    }
    if(command==='page-card-47')return [
      '```html\n<!doctype html><html><head><title>Sample page</title></head>\n',
      '<body><button onclick="this.textContent=2">1</button></body></html>\n```'
    ];
    if(command==='drawing-card-47')return [
      '```svg\n<svg viewBox="0 0 100 100" xmlns="http://www.w3.org/2000/svg"><title>Sample drawing</title>\n',
      '<circle cx="50" cy="50" r="32" fill="teal"/></svg>\n```'
    ];
    matches=last?.role==='user' && (last.content===LOCAL_ARTIFACT_FIXTURE_REQUEST ||
      (part?.type==='text' && part.text===LOCAL_ARTIFACT_FIXTURE_REQUEST));
  } catch (_) {}
  if(matches) return [
    'Local artifact fixture.\n\n',
    '```chart\n{"kind":"bar","title":"Local bar fixture","data":[["Loss",-25],["Gain",50],["Zero",0]]}\n```\n\n',
    '```csv\nColumn A,Column B,Column C,Outside column\nSample A,1,2,3\nSample B,4,5,6\nSample C,7,8,9\nExcluded fixture row,10,11,12\nF,13,14,15\nG,16,17,18\nH,19,20,21\nI,22,23,24\n```\n\n',
    '| Item | Count | Note |\n| --- | ---: | --- |\n| Native row A | 12 | plain text |\n| Native row B | 34 | plain text |\n\n',
    'Artifact fixture complete.'
  ];
  return ['这是预览数据。', '\n\n', '回复会逐段显示，', '也可以点击停止。', '\n\n**可以继续切换会话、编辑模型或查看侧栏。**', '\n\n1. 列表第一项\n', '2. 列表第二项'];
}

// Exact synthetic usage trigger, Previewer only. Valid OpenAI Chat Completions
// terminal usage event, never inferred from body size or supplied by production transport.
export const LOCAL_USAGE_FIXTURE_REQUEST = 'usage-fixture-40';
export function previewTerminalChunk(body:string):string{
  let matches=false;
  try{
    const messages=array(object(JSON.parse(body))?.messages),last=object(messages[messages.length-1]);
    const parts=array(last?.content),part=parts.length===1?object(parts[0]):null;
    matches=last?.role==='user'&&(last.content===LOCAL_USAGE_FIXTURE_REQUEST||
      (part?.type==='text'&&part.text===LOCAL_USAGE_FIXTURE_REQUEST));
  }catch(_){}
  const finish='data: '+JSON.stringify({choices:[{delta:{},finish_reason:'stop'}]})+'\n\n';
  const usage=matches?'data: '+JSON.stringify({choices:[],usage:{prompt_tokens:12,completion_tokens:3,total_tokens:15}})+'\n\n':'';
  return finish+usage+'data: [DONE]\n\n';
}

/** Preview-only data and transport. The production entry does not import this module. */
export interface PreviewServices {
  localMemory?:import('../eta/memory/agentMemoryRepository').AgentMemoryRepository;
  settingsGallery?:boolean;
  chatClock?:()=>number;
  voice?:import('../speech/voiceSession').VoiceDevice;
  skillEncode?:(text:string)=>Uint8Array;
  pickSkill?:()=>Promise<import('../pang/tools/userSkills').ImportedSkill|null>;
  beforeLoad?:()=>void;
  beforeStream?:()=>void;
  profileSecrets?:SecretStorage;
  observeChatRequest?:(prompt:string)=>void;
  beforeChatWrite?:(document:string)=>void;
  readCatalog?:()=>Promise<string>;
  mcpTransport?:()=>McpTransport;
  subagents?:Subagents;
  mcpStorage?:ProfileStorage;
  hostStorage?:ProfileStorage;
  primaryModel?:string;
}
export function previewController(withLocalRoles:boolean=false,configuredLanguage?:string,
  services:PreviewServices={}): FoundationController {
  const beforeChatWrite=services.beforeChatWrite;
  const readCatalog=services.readCatalog;
  // The phone-operation page uses a fake transport in the preview only (x86 cannot load the arm64 HDC library).
  setPhoneOpsPreviewTransport(() => new FakePhoneOpsTransport());
  let counter = 0;
  let roleCounter=0;
  const memory = (initial = '') => { let raw = initial; return { read: async () => raw, write: async (value: string) => { raw = value; } }; };
  const usageData=new Map<string,string>();
  const usageLedger=new UsageLedger((name:string)=>({read:async()=>usageData.get(name)??'',
    write:async(value:string)=>{usageData.set(name,value);}}),async()=>{});
  const chatData=memory(),draftData=memory();
  if(beforeChatWrite){
    const write=chatData.write;
    chatData.write=async(document:string)=>{beforeChatWrite(document);await write(document);};
  }
  const primaryModel=services.settingsGallery?'GPT-6.1 Sol':(services.primaryModel||'示例模型');
  const profileData=memory(JSON.stringify({ selectedId: 'preview', profiles: [{ id: 'preview',
    metadata:services.settingsGallery?[{id:'GPT-6.1 Sol',name:'GPT-6.1 Sol',source:'catalog',reasoning:true,
      reasoningCapabilities:{defaultEnabled:true,mandatory:false,supportedEfforts:['low','medium','high']}}]:undefined,
    name:services.settingsGallery?'OpenAI':'示例模型服务',baseUrl:'https://preview.example/v1',
    model:primaryModel,models:services.settingsGallery?[primaryModel]:[primaryModel,'示例推理模型'], streaming: true, screenshots: false, allowInsecureHttp: false }] }));
  const profiles = new ProfileRepository(profileData, services.profileSecrets??{ put: async () => {}, get: async () => '', remove: async () => {} }, () => 'p' + ++counter);
  let controller: FoundationController;
  const document=Array.from({length:14},(_,i)=>'Preview row '+(i+1)).join('\n');
  const workspace=new WorkspaceTools({
    list:async()=>[{name:'Notes.md',size:document.length,modifiedAt:1}],
    read:async name=>{if(name!=='Notes.md')throw Error('missing');return document;},
    write:async()=>{throw Error('read only');},remove:async()=>{throw Error('read only');}
  });
  let evidenceId=0;
  const copies=new Map<string,string>();
  const evidence=new TaskEvidence(memory(),{
    select:async()=>undefined,write:async(id,content)=>{copies.set(id,String(content));},
    discard:async id=>{copies.delete(id);},read:async id=>copies.get(id)||'',
    photo:async()=>'',open:async()=> 'unavailable'
  },()=> '00000000-0000-4000-8000-'+String(++evidenceId).padStart(12,'0'));
  const chats = new ConversationRepository(chatData, () => 'c' + ++counter, services.chatClock??Date.now, () => controller?.changed(), MAX_ACTIVE_CHAT_RUNS), drafts = new DraftRepository(draftData);
  const transport = (): HttpTransport => {
    let cancelled = false;
    return { cancel: () => { cancelled = true; }, post: async () => JSON.stringify({ choices: [{ message: { role: 'assistant', content: 'OK' }, finish_reason: 'stop' }] }),
      get: async () => JSON.stringify({ data: ['示例模型', '示例推理模型', '新增模型 A', '新增模型 B', '新增模型 C'].map(id => ({ id })) }),
      stream: async (_url, _headers, _body, chunk) => {
        services.beforeStream?.();
        if((_body.includes('child49')||_body.includes('parallel49')||_body.includes('parallel-1')||_body.includes('行程助手')||_body.includes('天气助手')||_body.includes('child-search-49')||_body.includes('child-preview-49'))&&
          await previewChild(_body,chunk,()=>cancelled))return;
        const messages=array(object(JSON.parse(_body))?.messages);
        const last=object(messages[messages.length-1]);
        if(last?.role==='user'){
          const payload=typeof last.content==='string'?last.content:object(array(last.content)[0])?.text;
          const systemCall=typeof payload==='string'?previewSystemCall(payload):'';
          if(payload==='review-fixture-49'){
            const call={index:0,id:'review-49',type:'function',function:{name:'file_read',arguments:JSON.stringify({name:'Missing.md'})}};
            chunk('data: '+JSON.stringify({choices:[{delta:{tool_calls:[call]},finish_reason:'tool_calls'}]})+'\n\ndata: [DONE]\n\n');
            return;
          }
          if(payload==='file-fixture-49'){
            const call={index:0,id:'file-49',type:'function',function:{name:'file_read',arguments:JSON.stringify({name:'Notes.md'})}};
            chunk('data: '+JSON.stringify({choices:[{delta:{tool_calls:[call]},finish_reason:'tool_calls'}]})+'\n\ndata: [DONE]\n\n');
            return;
          }
          if(payload==='plan-fixture-49'||payload==='notice-fixture-49'){
            const steps=[{text:'Map',status:'done'},{text:'Draft',status:'doing'},{text:'Record',status:'skipped'},{text:'Review',status:'todo'}];
            const call={index:0,id:'plan-49',type:'function',function:{name:'update_plan',arguments:JSON.stringify({steps})}};
            chunk('data: '+JSON.stringify({choices:[{delta:{tool_calls:[call]},finish_reason:'tool_calls'}]})+'\n\ndata: [DONE]\n\n');
            return;
          }
          if(systemCall){chunk(systemCall);return;}
          if(payload==='receipts-49'){
            const calls=['browser_read','browser_input'].map((name,index)=>({index,id:'browser-49-'+index,type:'function',
              function:{name,arguments:'{}'}}));
            chunk('data: '+JSON.stringify({choices:[{delta:{tool_calls:calls},finish_reason:'tool_calls'}]})+'\n\ndata: [DONE]\n\n');
            return;
          }
        }
        const sourcesQuery=last?.role==='user'?(typeof last.content==='string'?last.content:object(array(last.content)[0])?.text):'';
        if(sourcesQuery==='sources-49'||sourcesQuery==='many-sources-49'){
          const call={index:0,id:'source-search-49',type:'function',function:{name:'web_search',arguments:JSON.stringify({query:sourcesQuery})}};
          chunk('data: '+JSON.stringify({choices:[{delta:{tool_calls:[call]},finish_reason:'tool_calls'}]})+'\n\ndata: [DONE]\n\n');
          return;
        }
        if(last?.role==='tool'&&last.tool_call_id==='source-search-49'){
          chunk('data: '+JSON.stringify({choices:[{delta:{content:'天气晴朗 [1]。明天有风 [2]。'},finish_reason:'stop'}]})+'\n\ndata: [DONE]\n\n');
          return;
        }
        if(last?.role==='user'&&(last.content==='search-fixture-45'||object(array(last.content)[0])?.text==='search-fixture-45')){
          const call={index:0,id:'fixture-45',type:'function',function:{name:'web_search',arguments:JSON.stringify({query:'Fixture weather'})}};
          chunk('data: '+JSON.stringify({choices:[{delta:{tool_calls:[call]},finish_reason:'tool_calls'}]})+'\n\ndata: [DONE]\n\n');
          return;
        }
        if(last?.role==='user'&&object(array(last.content)[0])?.text==='cite-fixture-45'){
          const url='https://files.pang.invalid/00000000-0000-0000-0000-000000000001.txt?page=1';
          chunk('data: '+JSON.stringify({choices:[{delta:{content:'[文档出处]('+url+')'},finish_reason:'stop'}]})+'\n\ndata: [DONE]\n\n');return;
        }
        const first=object(messages[0]);
        if(first?.role==='system'&&String(first.content).startsWith('你负责为随身助手生成继续任务所需的上下文摘要')&&
          last?.role==='user'&&String(last.content).startsWith('待整理的历史：')&&!array(object(JSON.parse(_body))?.tools).length){
          // The compactor keeps the latest user request outside the history.
          // Only the final answer from a dedicated synthetic turn selects a failure.
          const tail=object(JSON.parse(String(last.content).trimEnd().split('\n').pop()||'{}'));
          if(tail?.role==='assistant'&&tail.content===previewCompactionAnswer('compact-stop-48')){
            for(let i=0;i<60&&!cancelled;i++)await new Promise(resolve=>setTimeout(resolve,250));
            if(cancelled)throw new Error('CANCELLED');
          }
          if(tail?.role==='assistant'&&tail.content===previewCompactionAnswer('compact-error-48')){
            chunk('data: [DONE]\n\n');return;
          }
          chunk('data: '+JSON.stringify({choices:[{delta:{content:'预览摘要'},finish_reason:'stop'}]})+'\n\ndata: [DONE]\n\n');return;
        }
        const failure=previewOrdinaryHttpFailure(_body);
        if(failure)throw failure;
        const incomplete=previewOrdinaryIncompleteChunk(_body);
        if(incomplete){chunk(incomplete);return;}
        const parts=array(last?.content),one=parts.length===1?object(parts[0]):null;
        const prompt=last?.role==='user'?(one?.type==='text'?one.text:last.content):null;
        services.observeChatRequest?.(typeof prompt==='string'?prompt:'');
        if(prompt==='thinking-fixture-41'){
          for(const part of ['Recorded fixture thought A. ','Recorded fixture thought B.']){
            chunk('data: '+JSON.stringify({choices:[{delta:{reasoning_content:part},finish_reason:null}]})+'\n\n');
          }
        }
        if(prompt==='work-48'||prompt==='stop-48'||prompt==='lost-48'){
          chunk('data: '+JSON.stringify({choices:[{delta:{reasoning_content:'Recorded thought 48.'},finish_reason:null}]})+'\n\n');
        }
        if(last?.role==='tool'&&messages.some(m=>object(m)?.role==='user'&&
          (object(m)?.content==='notice-fixture-49'||object(array(object(m)?.content)[0])?.text==='notice-fixture-49'))){
          for(let i=0;i<55&&!cancelled;i++)await new Promise(resolve=>setTimeout(resolve,250));
        }
        if(prompt==='wait-fixture-49'){
          for(let i=0;i<30&&!cancelled;i++)await new Promise(resolve=>setTimeout(resolve,250));
        }
        if(prompt==='running-strip-49'){
          chunk('data: '+JSON.stringify({choices:[{delta:{content:'Preparing\nCollecting sources'},finish_reason:null}]})+'\n\n');
          for(let i=0;i<240&&!cancelled;i++)await new Promise(resolve=>setTimeout(resolve,250));
        }
        for (const text of previewReplyChunks(_body)) {
          if(prompt==='switch-49'&&text===' First response complete.'){
            for(let i=0;i<80&&!cancelled;i++)await new Promise(resolve=>setTimeout(resolve,250));
          }
          // Keep the second delta pending while the user stops generation.
          if(prompt==='stop-48'&&text.startsWith('\n\n')){
            for(let i=0;i<40&&!cancelled;i++)await new Promise(resolve=>setTimeout(resolve,250));
          }
          await new Promise(resolve => setTimeout(resolve, 300)); if (cancelled) throw new Error('CANCELLED');
          chunk('data: ' + JSON.stringify({ choices: [{ delta: { content: text }, finish_reason: null }] }) + '\n\n');
        }
        if(prompt==='lost-48')return;
        chunk(previewTerminalChunk(_body));
      }
    };
  };
  const appearance = new AppearanceSettingsRepository(memory(JSON.stringify(defaultAppearance())), { apply: async () => {} }, () => controller?.changed());
  const runtimePreferences=new RuntimePreferencesRepository(memory(),()=>controller?.changed());
  const workspaceData=new Map<string,string>();
  const toolSettings=new ToolSettingsStore(memory(),{put:async()=>{},get:async()=>'',remove:async()=>{}},()=> 'web-'+ ++counter,profiles);
  // Linux Previewer returns empty labels from the mocked resourceManager.
  // Use the same localized fixture labels as the in-memory long image page.
  // Keep speech preferences local to this preview process. It has no
  // microphone, platform key store, network voice service or speech engine.
  const speechEntries=new Map<string,string>();
  let nextSpeechEntry=0;
  const cloudSpeech=new CloudSpeechStore(memory(),{
    put:async(alias:string,value:string)=>{speechEntries.set(alias,value);},
    get:async(alias:string)=>speechEntries.get(alias)||'',
    remove:async(alias:string)=>{speechEntries.delete(alias);}
  },()=>String(++nextSpeechEntry),profiles,previewAccountVoices);
  let scheduleNotifications=false;
  const previewProjectUri='file://docs/Projects/Garden';
  const projectGrants=new Set<string>();
  // The Linux previewer has no display session. Exercise failure, retry
  // and a two-second sample through the same observer the app subscribes to.
  let signal=true;
  const renderFactory:RenderFactory=(update,failed)=>({
    start(){
      if(signal){signal=false;failed('render subscribe');return;}
      const samples=new FrameWindow();
      samples.add(1e9,7500000);samples.add(2e9,22500000);samples.add(3e9,6000000);
      update(60,samples.stats(1e9/60));
    },
    stop(){}
  });
  controller = new FoundationController({ renderFactory,usageLedger,elapsed:Date.now,memory:services.localMemory,cloudSpeech,
    projectDirectory:{
      async choose(){return previewProjectUri;},
      async retain(uri:string){
        if(uri!==previewProjectUri)throw Error('preview directory');
        const fresh=!projectGrants.has(uri);projectGrants.add(uri);return fresh;
      },
      async release(uri:string){projectGrants.delete(uri);},
      async load(uri:string){
        if(!projectGrants.has(uri))throw Error('preview directory');
        return {name:'AGENTS.md',content:'Garden',truncated:false};
      }
    },
    selectionLabels:{user:configuredLanguage?.startsWith('en')?'Me':'我',app:'PANG'},
    voice:services.voice,voicePreferences:new VoicePreferencesRepository(memory()),chats, profiles, drafts, transport, appearance, runtimePreferences,
    // The home journey must have the same route as the app, with predictable
    // offline refresh and no credentials or HTTP in the preview environment.
    communityCatalog:readCatalog?new CommunityCatalogRepository({
      readCache:async()=>null,readSnapshot:readCatalog,
      async fetch(){throw Error('Offline preview');},
      async writeCache(){throw Error('Read-only bundled catalog');},
      cancel(){}
    }):undefined,
    localMcp:new LocalMcp(services.hostStorage||memory(),{put:async()=>{},get:async()=>'preview-only'.repeat(4),remove:async()=>{}},
      ()=>'fixture-'+ ++counter,{bind:async()=>({close:async()=>{}})},async()=>'local fixture',Date.now,()=>toolSettings.disabledTools()),
    subagents:services.subagents||new Subagents(memory()),
    activeSkills:new ActiveSkills(memory(),services.skillEncode),
    userSkills:new UserSkills(memory(),services.pickSkill??(async()=>null)),
    taskScreen:new TaskScreen(memory(),async()=>{}),
    savedTasks:new SavedTasks(memory(),()=> 'saved-'+ ++counter),
    images:previewImageStudio(profiles),storageCleanup:previewCleanup(),phone:previewPhone(),
    scheduled:new ScheduledTasks(memory(),()=> 'task-'+ ++counter,textTaskRunner(profiles,transport,{preferences:()=>runtimePreferences.snapshot()}),undefined,Date.now,{chats,labels:scheduleSamples,
      notificationsEnabled:()=>scheduleNotifications,openNotifications:async()=>{scheduleNotifications=true;}}),
    workspace:new WorkspaceFiles({
      list:async()=>Array.from(workspaceData.keys()).map(name=>({name,size:workspaceData.get(name)!.length,modifiedAt:0})),
      read:async name=>{if(!workspaceData.has(name))throw Error('Missing document');return workspaceData.get(name)!;},
      write:async(name,text)=>{workspaceData.set(name,text);},
      remove:async name=>{workspaceData.delete(name);}
    },{importFiles:async()=>[],exportFile:async()=>false}),
    // A closed Previewer fixture only. No metadata or installer is fetched.
    appUpdates:{installedCode:()=>90040,releases:async()=>JSON.stringify([{tag_name:'etax-2031010101-cafe42',
      html_url:PANG_SOURCE_URL+'/releases/tag/etax-2031010101-cafe42',assets:[{name:'pang.hap',state:'uploaded'}]}])},
    toolSettings,
    mcp:new McpServerRepository(services.mcpStorage||memory(),{put:async()=>{},get:async()=>'',remove:async()=>{}},()=> 'preview-mcp-'+ ++counter),
    mcpTransport:services.mcpTransport||(()=>({exchange:async()=>{throw Error('Preview offline');},cancel(){},release(){}})),
    backup:previewBackup(chatData,profileData,draftData),
    attachments:attachmentPreviewShelf(),
    pickCharacterFile:async()=>JSON.stringify({spec:'chara_card_v3',spec_version:'3.0',data:{
      name:'Nova',creator:'Field Notes',description:'Your guide through the night sky.',first_mes:'Welcome aboard.',
      personality:'{{unknown}}',scenario:'<p>At the observatory</p>',extensions:{scripts:['unsupported'],regex:true},
      alternate_greetings:['Look up!'],tags:['Astronomy']}}),
    evidence,
    chatTools:(owner:string)=>combineChatTools([planTools(),evidence.attach({
      definitions:WORKSPACE_TOOLS.filter(item=>(item.function as {name:string}).name==='file_read'&&!toolSettings.disabledTools().includes('file_read')),
      device:workspace},owner,()=>controller.runtime.activity(owner)?.id||'',()=>[],()=>controller.log('ui','task.evidence.store')),
    {definitions:[...(controller.browserAvailable(owner)&&!toolSettings.disabledTools().includes('browser_use')?BROWSER_TOOLS:[]),...WEB_TOOLS.filter(item=>(item.function as {name:string}).name==='web_search'&&!toolSettings.disabledTools().includes('web_search'))],device:{
      invalidate(){},
      execute:async(_name,_args,control)=>{
        if(_name==='browser_input'||_name==='browser_read'){
          control.check();return {ok:true,message:'Fixture task completed'};
        }
        await new Promise(resolve=>setTimeout(resolve,2200));
        control.check();
        if(_args.query==='many-sources-49')return {ok:true,data:{results:Array.from({length:16},(_,i)=>({
          title:'气象报告 '+(i+1),url:'https://weather.example/forecast/'+(i+1)
        }))}};
        if(_args.query==='sources-49')return {ok:true,data:{results:[
          {title:'今日天气',url:'https://www.weather.example/today'},
          {title:'明日风力',url:'https://wind.example/preview'}
        ]}};
        return {ok:true,data:{results:[{title:'Fixture forecast: sunny'}]}};
      }
    }}]),
    // Previewer cannot change the system locale. Keep the same preference
    // lifetime as its other in-memory settings and exercise the real menu.
    language:()=>configuredLanguage||'default',
    setLanguage:(language:string):void=>{configuredLanguage=language;},
    localRoles:withLocalRoles?new PangLocalRoleRepository(memory(),()=> 'role-fixture-'+String(++roleCounter)):undefined, modelPresets: new ModelPresetRepository(memory(), () => 'preset' + ++counter), paneDate:previewPaneDate, uuid: () => 'r' + ++counter, load: async () => { services.beforeLoad?.(); await profiles.load(); await chats.load(); await drafts.load(); await appearance.load(); await runtimePreferences.load(); } });
  return controller;
}
