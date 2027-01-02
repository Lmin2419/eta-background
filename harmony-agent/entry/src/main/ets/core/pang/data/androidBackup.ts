import { appendRetry, retrySeries, retrySummary } from '../chat/retryCountdown';
// Ported from app/src/main/kotlin/io/github/mangi/eta/data/repository/EtaBackupRepository.kt,
// EtaBackupValidation.kt and CharacterBackupData.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { decodeReferences,encodeReferences } from '../chat/referenceTokens53';
import { normalizedSources,sourceListFromJson } from '../chat/messageSources';
import { androidModelFields, exportModelFields, stageBodies, encodeBody, OVERRIDE_FAILURE, BODY_FAILURE } from './androidModelFields';
import { bodyChunks, readBodies } from '../model/customBody';
import { JsonObject, array, object, integer } from '../../eta/protocol/providerTypes';
import { fromPlanSummary } from '../chat/planTool';
import { ChatTurn, Conversation, ConversationDocument, parseConversationDocument, TOOL_LABELS } from '../../conversations';
import { ProfileDocument, ModelProfile, parseProfileDocument, SecretStorage } from '../../profiles';
import { mergeBuiltinProviders } from '../../eta/builtinProviders';
import { modelEndpoint } from '../../model';
import { parseMetadata, safeHeaders } from '../../modelMetadata';
import type { ImportTextPreview } from '../../import/conversationPreview';
import { restoreInventory, BackupInventory } from '../../import/backupInventory';
import { parseBoundedLocalJson, exceedsLocalJsonByteLimit } from '../../import/boundedLocalJson';
import { BackupRevisionIndex,exportStoryRevisions } from './storyRevisions';
import { BackupRecordIds } from './backupRecordIds';
import { MAX_BACKUP_BYTES } from './backupEncryption';
import { ChildSettings, childDefaults, efforts } from '../tools/subagents';
import { isChatImage } from '../media/attachmentKeys';
import { textCheckpointJournal } from '../../eta/context/legacyContextCheckpoint';
import { decodeContextSnapshot } from '../../eta/context/agentContextSession';
import { encodeTranscript } from '../../eta/storage/conversationCodec';
import { usageOf } from '../../usage';
import { utf8Size } from '../../eta/searchSuggestionsBudget';
import { StoryNotebook, notebook, parseStory } from '../library/story';
import { LocalRole, roleCard, validLocalRoleDraft } from '../../role/localRoleLibrary';

export type SkipKind='provider'|'model'|'project'|'conversation'|'message'|'attachment'|'avatar'|'checkpoint'|'role'|'persona'|'memory'|'settings'|'selection'|'revision';
export interface BackupIssue {kind:SkipKind;index:number}
export interface BackupMedia {
  // Invalid images return false. Storage errors must throw and roll back the restore.
  stage(owner:string,key:string,base64:string,avatar:boolean):Promise<boolean>;
  publish():Promise<void>;
  installed():void;
  discard():Promise<void>;
}
export interface BackupPlan {
  skipped?:BackupIssue[];
  subagents?:ChildSettings;
  files?:BackupMedia;
  inventory:BackupInventory;
  chats:ConversationDocument;
  profiles:ProfileDocument;
  memory:string;
  preserveMemory?:boolean;
  roles?:LocalRole[];
  notebook?:StoryNotebook;
  // Ephemeral values only. RDB receives no credentials or raw Android document.
  secrets:Map<string,string>;
}
export interface RestoreRows {chats:ConversationDocument; profiles:string; memory:string; preserveMemory?:boolean; roles?:string; subagents?:ChildSettings;}
export interface BackupPort {
  protectedExport?:boolean;
  /** Previewer only. The system file picker is unavailable there. */
  previewExternalDocument?:()=>Promise<ImportTextPreview[]>;
  previewTextDocument?:()=>Promise<ImportTextPreview[]>;
  choose():Promise<Uint8Array|null>;
  open?(bytes:Uint8Array,password:string):Promise<string>;
  preview?(bytes:Uint8Array,password:string,uuid:()=>string):Promise<BackupPlan>;
  apply(plan:BackupPlan):Promise<void>;
  save(chats:ConversationDocument,profiles:ProfileDocument,password:string,subagents?:ChildSettings):Promise<boolean>;
}
function invalid():never {throw Error('INVALID_BACKUP');}
function row(value:unknown):JsonObject{return object(value)||invalid();}
function text(value:unknown,fallback=''):string {
  return value==null?fallback:typeof value==='string'?value:invalid();
}
function time(value:unknown,fallback:number):number{
  return value==null?fallback:typeof value==='number'&&Number.isSafeInteger(value)&&value>=0?value:invalid();
}
function ordered(value:unknown,by:string):JsonObject[]{
  return array(value).map(row).sort((a,b)=>integer(a[by],0)-integer(b[by],0));
}
/** Keep imported card extensions such as character_book in both restore paths.
 * Normalize the two fields that CharacterRepository updates on export. */
export function backupCharacter(c:JsonObject):LocalRole{
  const cardJson=text(c.cardJson),card=row(JSON.parse(cardJson)),body=object(card.data)||card;
  const role:LocalRole={id:text(c.id),name:text(c.name,text(body.name)),description:text(body.description),cardJson};
  if(!/^[A-Za-z0-9_-]{1,128}$/.test(role.id)||!validLocalRoleDraft(role))invalid();
  if(c.favorite===true||c.isFavorite===true)role.favorite=true;
  role.cardJson=roleCard(role);
  return role;
}
export function backupProvider(value:JsonObject,selected:string,models:Map<string,{id:string;model:string}>,secrets:Map<string,string>,uuid:()=>string):ModelProfile {
  const p=row(value.provider),id=text(p.id),baseUrl=text(p.baseUrl);
  const auth=text(p.authMode,'api_key');
  if(!['api_key','openai_chatgpt','xai_grok'].includes(auth))invalid();
  const entries=ordered(value.models,'sortOrder');
  const vertex=p.type==='gemini'&&p.endpointMode==='vertex_ai';
  if(vertex&&(!baseUrl||p.vertexProject!=null&&typeof p.vertexProject!=='string'||
    p.vertexLocation!=null&&typeof p.vertexLocation!=='string'))throw Error(OVERRIDE_FAILURE);
  if(new Set(entries.map(m=>text(m.modelId))).size!==entries.length)throw Error(OVERRIDE_FAILURE);
  for(const m of entries){
    if(!text(m.modelId).trim())invalid();
    models.set(text(m.id),{id,model:text(m.modelId)});
  }
  const meta=parseMetadata(entries.map(m=>({
    ...m,id:m.modelId,name:m.displayName||m.modelId,enabled:m.isEnabled!==false,
    source:m.source==='manual'?'custom':m.source==='remote'?'provider':m.source,
    ...androidModelFields(m,baseUrl,p.type==='gemini'&&p.endpointMode==='generate_content'),inputModalities:JSON.parse(text(m.inputModalitiesJson,'[]')),
    outputModalities:JSON.parse(text(m.outputModalitiesJson,'[]'))
  })));
  const profile:ModelProfile={id,name:text(p.name,id),
    ...(p.hostedWebSearchEnabled===true&&(p.type==='gemini'&&p.endpointMode==='ai_studio'||p.endpointMode==='responses')?
      {hostedWebSearchEnabled:true}:{}),
    ...(vertex?{geminiVertex:true,geminiGenerateContent:true,vertexProject:text(p.vertexProject).trim(),
      vertexLocation:text(p.vertexLocation).trim().toLowerCase()||'global'}:
      p.type==='gemini'&&p.endpointMode==='generate_content'?{geminiGenerateContent:true}:{}),baseUrl,models:meta.map(m=>m.id),metadata:meta,
    model:text(entries.find(m=>m.id===selected)?.modelId,meta.find(m=>m.enabled!==false)?.id||meta[0]?.id||''),
    systemPrompt:text(p.systemPrompt),isEnabled:p.isEnabled!==false&&auth==='api_key',isBuiltIn:p.isBuiltIn===true,
    protocol:p.type==='anthropic'?'anthropic':p.type==='gemini'?'gemini':p.endpointMode==='responses'?'responses':'chat_completions',
    anthropicVersion:text(p.anthropicVersion)||undefined,screenshots:false,allowInsecureHttp:false};
  if(baseUrl)modelEndpoint({...profile,apiKey:'',allowInsecureHttp:true});
  const key=auth==='api_key'?text(p.apiKey):'';
  if(/[\r\n\0]/.test(key))invalid();
  if(key){
    profile.secretRef='model-key-'+uuid();
    secrets.set(profile.secretRef,key);
  }
  const headers=JSON.parse(text(p.customHeadersJson,'[]')) as unknown;
  if(!Array.isArray(headers))invalid();
  if(headers.length){
    profile.extraHeaders=safeHeaders(Object.fromEntries(headers.map(item=>[text(row(item).name),text(row(item).value)])));
    profile.headersRef='model-headers-'+uuid();
    secrets.set(profile.headersRef,JSON.stringify(profile.extraHeaders));
  }
  Object.assign(profile,stageBodies(p,entries,secrets,uuid));
  return profile;
}

/** EtaBackupRepository.import clears pins from legacy or archived rows. */
export function androidPinDate(c:JsonObject,schema:number):number|undefined{
  return schema>=6&&c.archived_at==null&&c.pinned_at!=null?time(c.pinned_at,0):undefined;
}

export function appendBackupMessages(messages:JsonObject[],created:number,result:ChatTurn[]=[],
  models?:ReadonlyMap<string,{id:string;model:string}>,revisions?:BackupRevisionIndex):ChatTurn[]{
  for(const message of messages){
    const type=text(message.type).toLowerCase(),content=text(message.content);
    let turn=result[result.length-1];
    // Android rows are individual speakers. Preserve a gap when a reply
    // immediately follows a different turn whose question was not deleted.
    // The explicit marker on our own exported row prevents accidental folding
    // into a preceding answer even when there are several orphaned messages.
    const singleAnswer=type==='assistant'&&!!content&&(!turn||turn.deletedAssistant||/^pang-single-assistant-[0-9]+$/.test(text(message.id)));
    const singleQuestion=type==='user'&&!!content&&/^pang-single-user-[0-9]+$/.test(text(message.id));
    let reviewFailures=0;
    if(type==='system_notice'&&content==='marker'&&typeof message.resultSummary==='string'){
      try{
        const info=object(JSON.parse(message.resultSummary));
        if(info?.icon==='review'){
          const failures=typeof info.failures==='number'?info.failures:Number(typeof info.details==='string'?info.details.match(/[0-9]+/)?.[0]:'');
          if(Number.isSafeInteger(failures)&&failures>0)reviewFailures=failures;
        }
      }catch(_){/* Unrecognized markers are plain notices. */}
    }
    const waiting=type==='system_notice'&&content==='marker'&&text(message.id).startsWith('offline37-');
    if(waiting&&(!turn||text(message.id)!=='offline37-'+turn.id||!turn.request.trim()||turn.reply||turn.notice||
      turn.steps.length||turn.deletedUser||turn.deletedAssistant||turn.waitingNetwork))invalid();
    if(type==='user'||!turn||singleAnswer){
      turn={id:text(message.id),request:'',reply:'',modelLabel:'',status:'completed',startedAt:created,endedAt:created,steps:[],notice:'',mode:'chat'};
      if(singleAnswer)turn.deletedUser=true;
      if(singleQuestion)turn.deletedAssistant=true;
      result.push(turn);
    }
    revisions?.add(text(message.id),turn,type,content);
    if(waiting){
      turn.waitingNetwork=true;turn.status='interrupted';
    }else if(reviewFailures&&turn&&!turn.waitingNetwork){
      turn.reviewFailures=reviewFailures;
    }else if(type==='system_notice'&&content==='model_retry'){
      if(turn.waitingNetwork)invalid();
      const rounds=turn.retryRounds??=[];
      appendRetry(rounds,message.argumentsSummary);
    }else if(type==='user'){
      turn.request=content;
      const references=encodeReferences(decodeReferences(text(message.argumentsSummary),content));
      if(references)turn.references=references;
    }
    else if(type==='assistant'){
      turn.reply+=(turn.reply?'\n':'')+content;
      const sources=sourceListFromJson(message.sourcesJson??message.sources_json);
      if(sources.length)turn.sources=normalizedSources([...(turn.sources||[]),...sources]);
      // The router was retired upstream. Only historical answers can have
      // these fields, and only a known enabled profile is actionable in UI.
      const savings=text(message.savingsModelName),fallback=models?.get(text(message.savingsDefaultModelId));
      if(savings){
        turn.savingsModelName=savings;
        if(fallback)turn.savingsDefaultModelId=fallback.id+':'+fallback.model;
      }
      turn.usage=usageOf({input:message.inputTokens,output:message.outputTokens})||turn.usage;
    }else if(type==='thinking'||type==='reasoning'){
      turn.reasoning=(turn.reasoning||'')+content;
      if(content&&typeof message.elapsedSeconds==='number'&&Number.isSafeInteger(message.elapsedSeconds)&&message.elapsedSeconds>=0)
        turn.reasoningSeconds=(turn.reasoningSeconds||0)+message.elapsedSeconds;
    }
    else if(type==='tool'||type==='tool_call'){
      const name=text(message.toolName,'unknown'),label=Object.keys(TOOL_LABELS).includes(name)?name:'unknown';
      const summary=text(message.resultSummary)||content;
      const args=label==='update_plan'?text(message.argumentsSummary):'';
      const plan=args&&args.length<=500&&fromPlanSummary(args,true).length?args:'';
      turn.steps.push({id:text(message.id),tool:label,startedAt:created,endedAt:created,
        status:text(message.toolStatus).toLowerCase()==='failed'?'failed':text(message.toolStatus).toLowerCase()==='running'?'interrupted':'completed',
        ...(plan?{argsLength:plan.length,detail:[plan,summary].filter(Boolean).join('\n')}:{detail:(name===label?'':name+' · ')+summary})});
    }else if(content)turn.notice=(turn.notice?turn.notice+'\n':'')+content;
  }
  return result;
}

export function backupProfiles(doc:JsonObject,imported:ModelProfile[],secrets:Map<string,string>):ProfileDocument{
  const merged=mergeBuiltinProviders({profiles:imported,selectedId:text(doc.selectedProviderId),officialCatalogRevision:integer(doc.catalogRevision,0)});
  const profiles=parseProfileDocument(JSON.stringify(merged));
  for(const p of profiles.profiles)if(p.headersRef)p.extraHeaders=safeHeaders(JSON.parse(secrets.get(p.headersRef)||'{}'));
  // parseProfileDocument intentionally ignores plaintext body fields. Install only
  // the validated, in-memory projection for the running session after the swap.
  for(const p of profiles.profiles)if(p.bodyRefs){
    const source=imported.find(item=>item.id===p.id);
    if(!source||source.modelBodies?.some(row=>!p.models?.includes(row.id)))throw Error(OVERRIDE_FAILURE);
    p.customBody=source.customBody;p.modelBodies=source.modelBodies;
  }
  return profiles;
}

// Android SubagentSettings.kt stores a model row ID, never a provider API key.
// Restore choices without reviving old child sessions or auto-starting tools.
export function backupSubagents(raw:unknown,models:Map<string,{id:string;model:string}>,issues:BackupIssue[]):ChildSettings|undefined{
  if(raw==null)return;
  const source=object(raw),settings=childDefaults();
  const bad=():void=>{issues.push({kind:'settings',index:1});};
  if(!source){bad();return;}
  let invalidField=false;
  if(source.modelId!=null){
    const model=typeof source.modelId==='string'?models.get(source.modelId):undefined;
    if(model){settings.profile=model.id;settings.model=model.model;}
    else invalidField=true;
  }
  const effort=source.reasoningEffort;
  if(effort!=null&&effort!=='default'){
    if(typeof effort==='string'&&efforts.some(value=>value===effort))settings.effort=effort;
    else invalidField=true;
  }
  for(const name of ['maxConcurrent','maxSteps'] as const){
    const n=source[name];
    if(n==null)continue;
    if(typeof n!=='number'||!Number.isSafeInteger(n)){invalidField=true;continue;}
    settings[name]=name==='maxConcurrent'?Math.max(1,Math.min(8,n)):Math.max(8,Math.min(64,n));
  }
  if(invalidField)bad();
  settings.enabled=false;
  return settings;
}

export function prepareAndroidBackup(raw:string,uuid:()=>string):BackupPlan {
  if(exceedsLocalJsonByteLimit(raw,MAX_BACKUP_BYTES))invalid();
  const doc=row(parseBoundedLocalJson(raw,raw.length,128)),memory=text(doc.memoryMd);
  const inventory=restoreInventory(doc);
  const local=new BackupRecordIds();
  for(const key of ['conversationGroups','conversations','messages','contextCheckpoints','providers'])
    for(const record of array(doc[key]))local.translate(key,row(record));
  local.translate('header',doc);
  if(doc.conversationState!=null)local.translate('conversationState',row(doc.conversationState));
  if(utf8Size(memory)>1024*1024)invalid();
  const now=time(doc.exportedAt,0),secrets=new Map<string,string>(),models=new Map<string,{id:string;model:string}>();
  const imported=array(doc.providers).map(row).sort((a,b)=>integer(row(a.provider).sortOrder,0)-integer(row(b.provider).sortOrder,0))
    .map(p=>backupProvider(p,text(doc.selectedModelId),models,secrets,uuid));
  const profiles=backupProfiles(doc,imported,secrets);
  const names=new Set<string>();
  const projects=inventory.schema<6?[]:ordered(doc.conversationGroups,'sort_order').map(g=>{
    const name=text(g.name);
    if(name!==name.trim()||!name||Array.from(name).length>20||names.has(name.toLowerCase()))invalid();
    names.add(name.toLowerCase());
    return {id:text(g.id),name,...(g.collapsed===true||g.collapsed===1?{collapsed:true}:{}),instructions:text(g.instructions),createdAt:time(g.created_at,now),updatedAt:time(g.updated_at,now)};
  });
  const perChat=new Map<string,JsonObject[]>();
  for(const m of ordered(doc.messages,'sortIndex')){
    const id=text(m.conversationId);
    if(!perChat.has(id))perChat.set(id,[]);
    perChat.get(id)!.push(m);
  }
  const conversations:Conversation[]=array(doc.conversations).map(row).filter(c=>c.deleted_at==null).map(c=>{
    const id=text(c.id),createdAt=time(c.createdAt,now),model=models.get(text(c.modelId));
    const story=text(c.roleplayJson).trim()?parseStory({...row(JSON.parse(text(c.roleplayJson))),avatarKey:undefined}):undefined;
    const projectId=inventory.schema>=6?text(c.group_id)||undefined:undefined;
    const pinnedAt=androidPinDate(c,inventory.schema);
    const revisions=story&&c.revisionsJson?new BackupRevisionIndex(id=>local.messageId(id)):undefined;
    const turns=appendBackupMessages(perChat.get(id)||[],createdAt,[],models,revisions);
    if(revisions)revisions.apply(text(c.revisionsJson));
    return {id,title:text(c.title),createdAt,updatedAt:time(c.updatedAt,createdAt),mode:'chat',pinned:pinnedAt!==undefined,
      archived:c.archived_at!=null,...(pinnedAt!==undefined?{pinnedAt}:{}),
      ...(c.archived_at!=null?{archivedAt:time(c.archived_at,createdAt)}:{}),story,projectId,profileId:model?.id||profiles.selectedId,preferredModel:model?.model,
      turns};
  });
  if(!conversations.length)conversations.push({id:uuid(),title:'',createdAt:now,updatedAt:now,profileId:profiles.selectedId,mode:'chat',turns:[]});
  const selectedId=text(object(doc.conversationState)?.selectedConversationId)||conversations[0].id;
  const chats=parseConversationDocument(JSON.stringify({version:1,selectedId,conversations,projects}));
  // A normalized turn may gain defaults. Verify exactly the payload that will
  // be accepted in memory and on restart before any irreversible authority.
  parseConversationDocument(JSON.stringify(chats));
  const roles=doc.roleplay==null?undefined:array(row(doc.roleplay).characters).map(row).map(c=>
    backupCharacter({...c,cardJson:text(c.cardJson,'{}')}));
  const source=object(doc.roleplay),notes=source?notebook({
    persona:source.persona||{name:'用户',description:''},
    memories:array(source.assets).map(row).filter(a=>!!a.memoryMd).map(a=>({characterId:a.characterId,memoryMd:a.memoryMd}))
  }):undefined;
  const skipped:BackupIssue[]=[];
  const subagents=inventory.schema>=6?backupSubagents(doc.subagentSettings,models,skipped):undefined;
  return {inventory,chats,profiles,memory,roles,notebook:notes,secrets,subagents,skipped};
}

/** Pending previews only. Clear provider material before any asynchronous
 * file cleanup. A second attempt touches only paths the first could not remove. */
export async function discardBackupPreview(plan:BackupPlan):Promise<void>{
  plan.secrets.clear();
  if(!plan.files)return;
  try{await plan.files.discard();}
  catch(_){await plan.files.discard();}
}

export async function installAndroidBackup(plan:BackupPlan,store:SecretStorage,commit:(rows:RestoreRows)=>Promise<void>):Promise<void>{
  const written:string[]=[];
  try{
    for(const p of plan.profiles.profiles){
      const refs=p.bodyRefs||[],chunks=bodyChunks(p);
      if(refs.length!==chunks.length||refs.some((key,i)=>plan.secrets.get(key)!==chunks[i]))throw Error(BODY_FAILURE);
    }
    for(const [alias,value] of plan.secrets){
      await store.put(alias,value);
      written.push(alias);
      if(await store.get(alias)!==value)throw Error('BACKUP_VERIFY_FAILED');
    }
    const profiles=JSON.stringify({...plan.profiles,profiles:plan.profiles.profiles.map(p=>{
      const {extraHeaders,hasApiKey,customBody,modelBodies,...record}=p;
      return record;
    })});
    parseProfileDocument(profiles);
    await plan.files?.publish();
    await commit({chats:plan.chats,profiles,memory:plan.memory,preserveMemory:plan.preserveMemory,subagents:plan.subagents,
      roles:plan.roles?JSON.stringify({version:1,roles:plan.roles,notebook:plan.notebook}):undefined});
    plan.files?.installed();
  }catch(error){
    const cleanup=written.map(key=>store.remove(key));
    if(plan.files)cleanup.push(plan.files.discard());
    const clean=await Promise.allSettled(cleanup);
    if(clean.some(r=>r.status==='rejected'))throw Error('BACKUP_CLEANUP_FAILED');
    throw error;
  }finally{plan.secrets.clear();}
}

export interface BackupOutput {
  write(fragment:string):Promise<void>;
  image?(owner:string,key:string,avatar:boolean):Promise<string>;
}

// Android v6 uses database model row IDs for selection and separate modelId wire names.
export async function streamAndroidBackup(out:BackupOutput,chats:ConversationDocument,profiles:ProfileDocument,memory:string,roles:LocalRole[],
    store:SecretStorage,now=Date.now(),notes?:StoryNotebook,subagents?:ChildSettings):Promise<void>{
  if(utf8Size(memory)>1024*1024)invalid();
  const modelIds=new Map<string,string>();
  let providers=0;
  await out.write('{"format":"eta-backup","schemaVersion":6,"exportedAt":'+time(now,0)+',"providers":[');
  for(const p of profiles.profiles){
    const apiKey=p.secretRef?await store.get(p.secretRef):'';
    const customHeadersJson=JSON.stringify(Object.entries(p.extraHeaders||{}).map(([name,value])=>({name,value})));
    // Resolve the committed ASSET projection even for a cold metadata-only export.
    const bodies=p.bodyRefs?await readBodies(store,p.bodyRefs).catch(()=>{throw Error(BODY_FAILURE);}):p;
    const modelBodies=new Map((bodies.modelBodies||[]).map(row=>[row.id,row.json]));
    if([...modelBodies.keys()].some(id=>!p.models?.includes(id)))throw Error(BODY_FAILURE);
    const geminiRows=(p.models||[]).map(id=>p.metadata?.find(row=>row.id===id)).filter(m=>!m?.protocolOverride||m.protocolOverride==='gemini');
    const generateContent=p.protocol==='gemini'&&!p.geminiGenerateContent&&geminiRows.some(m=>m?.geminiGenerateContent);
    if(generateContent&&geminiRows.some(m=>!m?.geminiGenerateContent))throw Error(OVERRIDE_FAILURE);
    const provider={id:p.id,name:p.name,apiKey,customHeadersJson,customBodyJson:encodeBody(bodies.customBody),isEnabled:p.isEnabled!==false,
      isBuiltIn:p.isBuiltIn===true,sortOrder:providers,baseUrl:p.baseUrl,systemPrompt:p.systemPrompt||null,createdAt:now,
      type:p.protocol==='gemini'?'gemini':p.protocol==='anthropic'?'anthropic':'openai_compatible',
      endpointMode:p.protocol==='responses'?'responses':p.protocol==='gemini'?(p.geminiVertex?'vertex_ai':p.geminiGenerateContent||generateContent?'generate_content':'ai_studio'):'chat_completions',
      ...(p.protocol==='gemini'&&p.geminiVertex?{vertexProject:p.vertexProject||'',vertexLocation:p.vertexLocation||'global'}:{}),
      anthropicVersion:p.anthropicVersion||'2023-06-01',hostedWebSearchEnabled:p.hostedWebSearchEnabled===true};
    const models=(p.models||[]).map((modelId,index)=>{
      const m=p.metadata?.find(row=>row.id===modelId),id='model_'+providers+'_'+index;
      modelIds.set(JSON.stringify([p.id,modelId]),id);
      return {id,providerId:p.id,modelId,displayName:m?.name||modelId,isEnabled:m?.enabled!==false,isBuiltIn:m?.source==='catalog',
        sortOrder:index,ownedBy:m?.ownedBy||null,...exportModelFields(m,p.baseUrl,generateContent||!!p.geminiGenerateContent),
        inputModalitiesJson:JSON.stringify(m?.inputModalities||[]),outputModalitiesJson:JSON.stringify(m?.outputModalities||[]),
        attachment:m?.attachment??null,toolCall:m?.toolCall??null,reasoning:m?.reasoning??null,reasoningOverride:m?.reasoningOverride??null,
        structuredOutput:m?.structuredOutput??null,supportsTemperature:m?.supportsTemperature??null,customHeadersJson:'[]',customBodyJson:encodeBody(modelBodies.get(modelId)),
        source:m?.source==='catalog'?'catalog':m?.source==='provider'?'remote':'manual',createdAt:now};
    });
    await out.write((providers++?',':'')+JSON.stringify({provider,models}));
  }
  const selected=profiles.profiles.find(p=>p.id===profiles.selectedId);
  const conversationGroups=(chats.projects||[]).map((g,index)=>({id:g.id,name:g.name,...(g.collapsed?{collapsed:true}:{}),instructions:g.instructions||'',sort_order:index,created_at:g.createdAt,updated_at:g.updatedAt}));
  const subagentSettings=subagents?{modelId:modelIds.get(JSON.stringify([subagents.profile,subagents.model]))||null,
    reasoningEffort:subagents.effort||null,maxConcurrent:subagents.maxConcurrent,maxSteps:subagents.maxSteps}:null;
  const header={conversationGroups,subagentSettings,selectedProviderId:selected?.id,selectedModelId:selected?modelIds.get(JSON.stringify([selected.id,selected.model])):null,
    memoryMd:memory,conversationState:chats.selectedId?{selectedConversationId:chats.selectedId}:null,catalogRevision:profiles.officialCatalogRevision||0};
  await out.write('],'+JSON.stringify(header).slice(1,-1)+',"conversations":[');
  let count=0,nextMessage=0;
  const roleOffsets=new Map<string,number>();
  const legacyModels=new Map<string,string>();
  for(const profile of profiles.profiles)for(const name of profile.models||[]){
    const id=modelIds.get(JSON.stringify([profile.id,name]));
    if(id)legacyModels.set(profile.id+':'+name,id);
  }
  for(const c of chats.conversations){
    const body=exportStoryRevisions(c,nextMessage);
    if(body.json)roleOffsets.set(c.id,nextMessage);
    nextMessage=body.next;
    const model=c.preferredModel||profiles.profiles.find(p=>p.id===c.profileId)?.model;
    await out.write((count++?',':'')+JSON.stringify({id:c.id,title:c.title,revisionsJson:body.json,roleplayJson:c.story?JSON.stringify({...c.story,avatarKey:undefined}):'',thinkingEnabled:true,createdAt:c.createdAt,updatedAt:c.updatedAt,
      modelId:modelIds.get(JSON.stringify([c.profileId,model]))||null,group_id:c.projectId,archived_at:c.archived?c.archivedAt??c.updatedAt:null,
      pinned_at:c.pinned?c.pinnedAt??c.updatedAt:null}));
  }
  await out.write('],"messages":[');
  let messages=0;
  for(const c of chats.conversations){
    let sortIndex=0;
    const append=(type:string,content:string,fields:JsonObject={},single=false):Promise<void>=>{
      const index=messages++;
      return out.write((index?',':'')+JSON.stringify({id:single?'pang-single-'+type+'-'+index:'message_'+index,conversationId:c.id,sortIndex:sortIndex++,type,content,...fields}));
    };
    for(const t of c.turns){
      const images:string[]=[];
      if(out.image)for(const key of t.attachments||[])if(isChatImage(key))images.push(await out.image(c.id,key,false));
      const question='message_'+String(messages);
      if(!t.deletedUser)await append('user',[t.request,...(t.supplements||[]).map(s=>s.text)].join('\n'),{imagesJson:JSON.stringify(images),argumentsSummary:t.references},!!t.deletedAssistant);
      if(t.waitingNetwork){await append('system_notice','marker',{id:'offline37-'+question});continue;}
      if(t.reviewFailures)await append('system_notice','marker',{resultSummary:JSON.stringify({
        icon:'review',failures:t.reviewFailures,title:'已自动复核',details:'回答前还有 '+t.reviewFailures+' 个失败没解决，已让它先排查、能修就修，再给结论。'
      })});
      for(const group of retrySeries(t.retryRounds))await append('system_notice','model_retry',{argumentsSummary:retrySummary(group)});
      if(t.reasoning)await append('thinking',t.reasoning,{elapsedSeconds:t.reasoningSeconds});
      for(const step of t.steps){
        const split=step.tool==='update_plan'?step.argsLength:undefined;
        await append('tool','',{toolName:step.tool,toolStatus:step.status,argumentsSummary:split?step.detail?.slice(0,split):undefined,
          resultSummary:split?step.detail?.slice(split+1):step.detail});
      }
      if(t.reply&&!t.deletedAssistant)await append('assistant',t.reply,{inputTokens:t.usage?.input,outputTokens:t.usage?.output,
        ...(t.sources?.length?{sourcesJson:JSON.stringify(t.sources)}:{}),savingsModelName:t.savingsModelName,savingsDefaultModelId:legacyModels.get(t.savingsDefaultModelId||'')},!!t.deletedUser);
      if(t.notice)await append('system',t.notice);
    }
  }
  await out.write('],"contextCheckpoints":[');
  count=0;
  for(const c of chats.conversations){
    const checkpoint=c.modelCheckpoint;
    const offset=roleOffsets.get(c.id);
    if(offset!==undefined&&!checkpoint){
      const messages=exportStoryRevisions(c,offset).history;
      if(messages?.length){
        const historyJson=encodeTranscript(messages);
        await out.write((count++?',':'')+JSON.stringify({conversationId:c.id,historyJson,journalJson:historyJson}));
      }
      continue;
    }
    if(!checkpoint||checkpoint.sourceTurnIds.length!==c.turns.length||checkpoint.sourceTurnIds.some((id,i)=>id!==c.turns[i].id))continue;
    const snapshot=decodeContextSnapshot(checkpoint.snapshot);
    if(snapshot)await out.write((count++?',':'')+JSON.stringify({conversationId:c.id,historyJson:encodeTranscript(snapshot.messages),
      journalJson:checkpoint.journalJson?textCheckpointJournal(checkpoint.journalJson):'[]'}));
  }
  await out.write('],"roleplay":{"characters":[');
  count=0;
  for(const r of roles)await out.write((count++?',':'')+JSON.stringify({id:r.id,name:r.name,cardJson:roleCard(r),isFavorite:r.favorite===true,createdAt:now,updatedAt:now}));
  await out.write('],"persona":'+JSON.stringify(notes?.persona??null)+',"assets":[');
  const avatars=new Map<string,string>(),memories=new Map((notes?.memories||[]).map(m=>[m.characterId,m.memoryMd]));
  for(const chat of chats.conversations)if(chat.story?.avatarKey)avatars.set(chat.story.characterId,chat.story.avatarKey);
  for(const role of roles)if(role.avatarKey)avatars.set(role.id,role.avatarKey);
  count=0;
  for(const characterId of new Set([...avatars.keys(),...memories.keys()])){
    const avatar=avatars.get(characterId);
    const avatarBase64=avatar&&out.image?await out.image('role_'+characterId,avatar,true):null;
    await out.write((count++?',':'')+JSON.stringify({characterId,avatarBase64,memoryMd:memories.get(characterId)||''}));
  }
  await out.write(']}}');
}

/** In-memory adapter retained for small fixtures and local format conversions.
 * Device exports always use the staged stream above. */
export async function writeAndroidBackup(chats:ConversationDocument,profiles:ProfileDocument,memory:string,roles:LocalRole[],
    store:SecretStorage,now=Date.now(),notes?:StoryNotebook,subagents?:ChildSettings):Promise<string>{
  const parts:string[]=[];
  let size=0;
  await streamAndroidBackup({async write(fragment){
    size+=utf8Size(fragment);if(size>MAX_BACKUP_BYTES)invalid();parts.push(fragment);
  }},chats,profiles,memory,roles,store,now,notes,subagents);
  const raw=parts.join('');
  restoreInventory(row(JSON.parse(raw)));
  return raw;
}
