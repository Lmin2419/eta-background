// Ported from app/src/main/kotlin/io/github/mangi/eta/data/repository/EtaBackupRepository.kt,
// EtaBackupValidation.kt and CharacterBackupData.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { androidModelFields, exportModelFields, stageBodies, encodeBody, OVERRIDE_FAILURE, BODY_FAILURE } from './androidModelFields';
import { bodyChunks, readBodies } from '../model/customBody';
import { JsonObject, array, object, integer } from '../../eta/protocol/providerTypes';
import { ChatTurn, Conversation, ConversationDocument, parseConversationDocument, TOOL_LABELS } from '../../conversations';
import { ProfileDocument, ModelProfile, parseProfileDocument, SecretStorage } from '../../profiles';
import { mergeBuiltinProviders } from '../../eta/builtinProviders';
import { modelEndpoint } from '../../model';
import { parseMetadata, safeHeaders } from '../../modelMetadata';
import { inspectBackupJson, BackupInventory } from '../../import/backupInventory';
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
  files?:BackupMedia;
  inventory:BackupInventory;
  chats:ConversationDocument;
  profiles:ProfileDocument;
  memory:string;
  roles?:LocalRole[];
  notebook?:StoryNotebook;
  // Ephemeral values only. RDB receives no credentials or raw Android document.
  secrets:Map<string,string>;
}
export interface RestoreRows {chats:ConversationDocument; profiles:string; memory:string; roles?:string;}
export interface BackupPort {
  choose():Promise<Uint8Array|null>;
  open?(bytes:Uint8Array,password:string):Promise<string>;
  preview?(bytes:Uint8Array,password:string,uuid:()=>string):Promise<BackupPlan>;
  apply(plan:BackupPlan):Promise<void>;
  save(chats:ConversationDocument,profiles:ProfileDocument,password:string):Promise<boolean>;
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
export function backupProvider(value:JsonObject,selected:string,models:Map<string,{id:string;model:string}>,secrets:Map<string,string>,uuid:()=>string):ModelProfile {
  const p=row(value.provider),id=text(p.id),baseUrl=text(p.baseUrl);
  const auth=text(p.authMode,'api_key');
  if(!['api_key','openai_chatgpt','xai_grok'].includes(auth))invalid();
  const entries=ordered(value.models,'sortOrder');
  if(p.type==='gemini'&&p.endpointMode==='vertex_ai')throw Error(OVERRIDE_FAILURE);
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
  const profile:ModelProfile={id,name:text(p.name,id),baseUrl,models:meta.map(m=>m.id),metadata:meta,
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

export function appendBackupMessages(messages:JsonObject[],created:number,result:ChatTurn[]=[]):ChatTurn[]{
  for(const message of messages){
    const type=text(message.type).toLowerCase(),content=text(message.content);
    let turn=result[result.length-1];
    if(type==='user'||!turn){
      turn={id:text(message.id),request:'',reply:'',modelLabel:'',status:'completed',startedAt:created,endedAt:created,steps:[],notice:'',mode:'chat'};
      result.push(turn);
    }
    if(type==='user')turn.request=content;
    else if(type==='assistant'){
      turn.reply+=(turn.reply?'\n':'')+content;
      turn.usage=usageOf({input:message.inputTokens,output:message.outputTokens})||turn.usage;
    }else if(type==='thinking'||type==='reasoning')turn.reasoning=(turn.reasoning||'')+content;
    else if(type==='tool'||type==='tool_call'){
      const name=text(message.toolName,'unknown'),label=Object.keys(TOOL_LABELS).includes(name)?name:'unknown';
      const summary=text(message.resultSummary)||content;
      turn.steps.push({id:text(message.id),tool:label,startedAt:created,endedAt:created,
        status:text(message.toolStatus).toLowerCase()==='failed'?'failed':text(message.toolStatus).toLowerCase()==='running'?'interrupted':'completed',
        detail:((name===label?'':name+' · ')+summary).slice(0,2000)});
    }else if(content)turn.notice=((turn.notice?turn.notice+'\n':'')+content).slice(0,1000);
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

export function prepareAndroidBackup(raw:string,uuid:()=>string):BackupPlan {
  const inventory=inspectBackupJson(raw);
  if(inventory.status!=='metadata'||inventory.source!=='pang')return invalid();
  const doc=row(JSON.parse(raw.replace(/^\uFEFF/,''))),memory=text(doc.memoryMd);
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
    return {id:text(g.id),name,instructions:text(g.instructions),createdAt:time(g.created_at,now),updatedAt:time(g.updated_at,now)};
  });
  const perChat=new Map<string,JsonObject[]>();
  for(const m of ordered(doc.messages,'sortIndex')){
    const id=text(m.conversationId);
    if(!perChat.has(id))perChat.set(id,[]);
    perChat.get(id)!.push(m);
  }
  const conversations:Conversation[]=array(doc.conversations).map(row).filter(c=>c.deleted_at==null).map(c=>{
    const id=text(c.id),createdAt=time(c.createdAt,now),model=models.get(text(c.modelId));
    const story=text(c.roleplayJson).trim()?parseStory(JSON.parse(text(c.roleplayJson))):undefined;
    const projectId=inventory.schema>=6?text(c.group_id)||undefined:undefined;
    return {id,title:text(c.title),createdAt,updatedAt:time(c.updatedAt,createdAt),mode:'chat',pinned:c.pinned_at!=null,
      archived:c.archived_at!=null,story,projectId,profileId:model?.id||profiles.selectedId,preferredModel:model?.model,
      turns:appendBackupMessages(perChat.get(id)||[],createdAt)};
  });
  if(!conversations.length)conversations.push({id:uuid(),title:'',createdAt:now,updatedAt:now,profileId:profiles.selectedId,mode:'chat',turns:[]});
  const selectedId=text(object(doc.conversationState)?.selectedConversationId)||conversations[0].id;
  const chats=parseConversationDocument(JSON.stringify({version:1,selectedId,conversations,projects}));
  // A normalized turn may gain defaults. Verify exactly the payload that will
  // be accepted in memory and on restart before any irreversible authority.
  parseConversationDocument(JSON.stringify(chats));
  const roles=doc.roleplay==null?undefined:array(row(doc.roleplay).characters).map(row).map(c=>{
    const card=row(JSON.parse(text(c.cardJson,'{}')));
    const description=text(card.description)||text(object(card.data)?.description);
    const role:LocalRole={id:text(c.id),name:text(c.name),description};
    if(!/^[A-Za-z0-9_-]{1,128}$/.test(role.id)||!validLocalRoleDraft(role))invalid();
    return role;
  });
  const source=object(doc.roleplay),notes=source?notebook({
    persona:source.persona||{name:'用户',description:''},
    memories:array(source.assets).map(row).filter(a=>!!a.memoryMd).map(a=>({characterId:a.characterId,memoryMd:a.memoryMd}))
  }):undefined;
  return {inventory,chats,profiles,memory,roles,notebook:notes,secrets};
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
    await commit({chats:plan.chats,profiles,memory:plan.memory,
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

// Android v6 uses database model row IDs for selection and separate modelId wire names.
export async function writeAndroidBackup(chats:ConversationDocument,profiles:ProfileDocument,memory:string,roles:LocalRole[],
    store:SecretStorage,now=Date.now(),notes?:StoryNotebook):Promise<string>{
  const providers:JsonObject[]=[],messages:JsonObject[]=[],modelIds=new Map<string,string>();
  for(const p of profiles.profiles){
    const apiKey=p.secretRef?await store.get(p.secretRef):'';
    const customHeadersJson=JSON.stringify(Object.entries(p.extraHeaders||{}).map(([name,value])=>({name,value})));
    // Resolve the committed ASSET projection even for a cold metadata-only export.
    const bodies=p.bodyRefs?await readBodies(store,p.bodyRefs).catch(()=>{throw Error(BODY_FAILURE);}):p;
    const modelBodies=new Map((bodies.modelBodies||[]).map(row=>[row.id,row.json]));
    if([...modelBodies.keys()].some(id=>!p.models?.includes(id)))throw Error(BODY_FAILURE);
    const geminiRows=(p.models||[]).map(id=>p.metadata?.find(row=>row.id===id)).filter(m=>!m?.protocolOverride||m.protocolOverride==='gemini');
    const generateContent=p.protocol==='gemini'&&geminiRows.some(m=>m?.geminiGenerateContent);
    if(generateContent&&geminiRows.some(m=>!m?.geminiGenerateContent))throw Error(OVERRIDE_FAILURE);
    const provider={id:p.id,name:p.name,apiKey,customHeadersJson,customBodyJson:encodeBody(bodies.customBody),isEnabled:p.isEnabled!==false,
      isBuiltIn:p.isBuiltIn===true,sortOrder:providers.length,baseUrl:p.baseUrl,systemPrompt:p.systemPrompt||null,createdAt:now,
      type:p.protocol==='gemini'?'gemini':p.protocol==='anthropic'?'anthropic':'openai_compatible',
      endpointMode:p.protocol==='responses'?'responses':p.protocol==='gemini'?(generateContent?'generate_content':'ai_studio'):'chat_completions',
      anthropicVersion:p.anthropicVersion||'2023-06-01',hostedWebSearchEnabled:false};
    const models=(p.models||[]).map((modelId,index)=>{
      const m=p.metadata?.find(row=>row.id===modelId),id='model_'+providers.length+'_'+index;
      modelIds.set(JSON.stringify([p.id,modelId]),id);
      return {id,providerId:p.id,modelId,displayName:m?.name||modelId,isEnabled:m?.enabled!==false,isBuiltIn:m?.source==='catalog',
        sortOrder:index,ownedBy:m?.ownedBy||null,...exportModelFields(m,p.baseUrl,generateContent),
        inputModalitiesJson:JSON.stringify(m?.inputModalities||[]),outputModalitiesJson:JSON.stringify(m?.outputModalities||[]),
        attachment:m?.attachment??null,toolCall:m?.toolCall??null,reasoning:m?.reasoning??null,reasoningOverride:m?.reasoningOverride??null,
        structuredOutput:m?.structuredOutput??null,supportsTemperature:m?.supportsTemperature??null,customHeadersJson:'[]',customBodyJson:encodeBody(modelBodies.get(modelId)),
        source:m?.source==='catalog'?'catalog':m?.source==='provider'?'remote':'manual',createdAt:now};
    });
    providers.push({provider,models});
  }
  const selected=profiles.profiles.find(p=>p.id===profiles.selectedId);
  const conversations=chats.conversations.map(c=>{
    let sortIndex=0;
    const append=(type:string,content:string,fields:JsonObject={}):void=>{
      messages.push({id:'message_'+messages.length,conversationId:c.id,sortIndex:sortIndex++,type,content,...fields});
    };
    for(const t of c.turns){
      append('user',t.request);
      if(t.reasoning)append('thinking',t.reasoning);
      for(const step of t.steps)append('tool','',{toolName:step.tool,toolStatus:step.status,resultSummary:step.detail});
      if(t.reply)append('assistant',t.reply,{inputTokens:t.usage?.input,outputTokens:t.usage?.output});
      if(t.notice)append('system',t.notice);
    }
    const model=c.preferredModel||profiles.profiles.find(p=>p.id===c.profileId)?.model;
    return {id:c.id,title:c.title,roleplayJson:c.story?JSON.stringify(c.story):'',thinkingEnabled:true,createdAt:c.createdAt,updatedAt:c.updatedAt,
      modelId:modelIds.get(JSON.stringify([c.profileId,model]))||null,group_id:c.projectId,archived_at:c.archived?c.updatedAt:null,
      pinned_at:c.pinned?c.updatedAt:null};
  });
  const conversationGroups=(chats.projects||[]).map((g,index)=>({id:g.id,name:g.name,instructions:g.instructions||'',sort_order:index,created_at:g.createdAt,updated_at:g.updatedAt}));
  const characters=roles.map(r=>({id:r.id,name:r.name,cardJson:roleCard(r),createdAt:now,updatedAt:now}));
  const raw=JSON.stringify({format:'eta-backup',schemaVersion:6,exportedAt:now,providers,conversations,conversationGroups,
    selectedProviderId:selected?.id,selectedModelId:selected?modelIds.get(JSON.stringify([selected.id,selected.model])):null,
    messages,memoryMd:memory,conversationState:chats.selectedId?{selectedConversationId:chats.selectedId}:null,
    roleplay:{characters,persona:notes?.persona,assets:notes?.memories||[]},catalogRevision:profiles.officialCatalogRevision||0});
  if(inspectBackupJson(raw).status!=='metadata')invalid();
  return raw;
}
