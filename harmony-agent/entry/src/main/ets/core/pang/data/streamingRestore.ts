// EtaBackupJsonStreams.kt, EtaBackupValidation.kt and CharacterBackupData.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { Conversation, ConversationDocument, parseConversationDocument } from '../../conversations';
import { LocalProject, parseLocalProjects } from '../../eta/presentation/localProjects';
import { JsonObject, object, integer } from '../../eta/protocol/providerTypes';
import { BackupInventory } from '../../import/backupInventory';
import { ModelProfile, parseProfileDocument } from '../../profiles';
import { LocalRole } from '../../role/localRoleLibrary';
import { utf8Size } from '../../eta/searchSuggestionsBudget';
import { parseLegacyCheckpoint, textCheckpointJournal } from '../../eta/context/legacyContextCheckpoint';
import { encodeContextSnapshot } from '../../eta/context/agentContextSession';
import { contextSnapshot } from '../../eta/model/conversation';
import { decodeTranscript } from '../../eta/storage/conversationCodec';
import { notebook, parseStory } from '../library/story';
import { attachmentKey } from '../media/attachmentKeys';
import { BackupRevisionIndex } from './storyRevisions';
import { BackupIssue, BackupMedia, BackupPlan, SkipKind, androidPinDate, appendBackupMessages, backupCharacter, backupProfiles, backupProvider, backupSubagents } from './androidBackup';
import { MAX_AVATAR_BYTES } from './backupImage';
import { BackupRecordIds } from './backupRecordIds';
import { BackupJsonStream } from './backupJsonStream';
import { BackupCrypto, BackupSource, readBackup } from './backupEncryption';

/** Private temporary spool. Only record arrays are written, never provider
 * headers. Positions are local opaque slots, independent of untrusted IDs. */
export interface BackupJournal {
  put(raw:string):Promise<number>;
  get(slot:number):Promise<string>;
  close():Promise<void>;
}
export interface RestoreInput {
  source:BackupSource;
  crypto:BackupCrypto;
  decode(bytes:Uint8Array,more:boolean):string;
  uuid():string;
  journal:BackupJournal;
  files:BackupMedia;
}
interface Slot {idx:number;slot:number;order:number}
interface Item {idx:number;row:JsonObject}
interface ModelOwner {id:string;model:string}
function invalid():never{throw Error('INVALID_BACKUP');}
function str(value:unknown,otherwise=''):string{return value==null?otherwise:typeof value==='string'?value:invalid();}
function id(value:unknown):string{
  const key=str(value);
  return key.trim()?key:invalid();
}
function time(value:unknown,fallback=0):number{
  return value==null?fallback:typeof value==='number'&&Number.isSafeInteger(value)&&value>=0?value:invalid();
}
function row(value:unknown):JsonObject{return object(value)||invalid();}
function group(item:Item):JsonObject{return row(item.row.provider);}
function name(value:unknown):string{
  const s=str(value);
  if(!s||s!==s.trim()||Array.from(s).length>20)invalid();
  return s;
}
function characterId(value:unknown):string{
  const s=id(value);
  if(!/^[A-Za-z0-9_-]{1,128}$/.test(s))invalid();
  return s;
}
function assertList(value:unknown):unknown[]{if(!Array.isArray(value))invalid();return value;}
function extension(data:string):string{
  if(data.startsWith('iVBORw0KGgo'))return 'png';
  if(data.startsWith('/9j/'))return 'jpg';
  if(data.startsWith('UklGR'))return 'webp';
  if(data.startsWith('R0lGOD'))return 'gif';
  return '';
}
/** AgentFileReferencePromptCodec.kt stores file labels and Android absolute
 * paths in the prompt. They are never local file grants. Keep the request and
 * human-readable labels, and report that the original bytes were absent. */
function fileRequest(content:string):string|undefined{
  const prefix='# Files mentioned by the user:\n\n',delimiter='\n\n## My request:';
  if(!content.startsWith(prefix))return;
  const index=content.indexOf(delimiter,prefix.length);
  if(index<0)return;
  const request=content.slice(index+delimiter.length);
  if(request&&!request.startsWith('\n'))return;
  const entries=content.slice(prefix.length,index).split('\n\n## Local documents (untrusted data):\n')[0].split('\n\n');
  const labels:string[]=[];
  for(const entry of entries){
    const marker=entry.lastIndexOf(': /');
    if(!entry.startsWith('## ')||marker<=3||/[\u0000-\u001f\u007f-\u009f]/.test(entry))return;
    const label=entry.slice(3,marker).trim();
    if(!label||label==='/'||label.includes('\\')||label.startsWith('/'))return;
    labels.push('['+label+']');
  }
  return labels.join(' ')+request;
}
function checkpoint(chat:Conversation,raw:string):void{
  const messages=decodeTranscript(raw);
  if(!chat.turns.length||!messages.length||messages.some(m=>typeof m.content!=='string'||
    !['user','assistant'].includes(m.role)||m.contentJson||m.toolCallId||m.toolCallsJson||m.reasoningContent))invalid();
  const sourceTurnIds=chat.turns.map(t=>t.id);
  const snapshot=contextSnapshot(sourceTurnIds[sourceTurnIds.length-1],messages);
  snapshot.coveredUserTurns=chat.turns.filter(turn=>!turn.deletedUser).length;
  snapshot.consumedUserTurns=messages.filter(m=>m.role==='user').length;
  if(snapshot.consumedUserTurns>snapshot.coveredUserTurns)invalid();
  chat.modelCheckpoint=parseLegacyCheckpoint({version:1,sourceTurnIds,
    omittedTurns:snapshot.coveredUserTurns-snapshot.consumedUserTurns,snapshot:encodeContextSnapshot(snapshot)});
}

class Stage {
  private header:JsonObject={};
  private local=new BackupRecordIds();
  private messages=new Map<string,Slot[]>();
  private positions=new Map<string,Set<number>>();
  private messageIds=new Set<string>();
  private conversations:Slot[]=[];
  private characters:Slot[]=[];
  private assets:Slot[]=[];
  private checkpoints=new Map<string,Slot>();
  private groups:Item[]=[];
  private providers:Item[]=[];
  private indices=new Map<string,number>();
  private skipped:BackupIssue[]=[];
  private secrets=new Map<string,string>();
  private models=new Map<string,ModelOwner>();
  private modelCount=0;
  private messageCount=0;
  private checkpointCount=0;
  constructor(private input:RestoreInput){}
  private skip(kind:SkipKind,index:number):void{this.skipped.push({kind,index});}
  private next(key:string):number{
    const n=(this.indices.get(key)||0)+1;
    this.indices.set(key,n);return n;
  }
  private async store(value:JsonObject,index:number,order=0):Promise<Slot>{
    const slot=await this.input.journal.put(JSON.stringify(value));
    return {idx:index,slot,order};
  }
  private async read(item:Slot):Promise<JsonObject>{
    return row(JSON.parse(await this.input.journal.get(item.slot)));
  }
  async put(key:string,value:unknown,inRoles:boolean):Promise<void>{
    const idx=this.next(key),r=object(value);
    if(inRoles){
      if(key==='persona')row(this.header.roleplay).persona=value;
      if(key==='characters'||key==='assets'){
        if(!r)this.skip('role',idx);
        else (key==='characters'?this.characters:this.assets).push(await this.store(r,idx));
      }
      return;
    }
    if(r)this.local.translate(key,r);
    switch(key){
      case 'messages':{
        if(!r||typeof r.conversationId!=='string'||!r.conversationId.trim()||typeof r.id!=='string'||!r.id.trim()||
          typeof r.type!=='string'||!r.type||typeof r.content!=='string'||typeof r.sortIndex!=='number'||
          !Number.isSafeInteger(r.sortIndex)||r.sortIndex<0){this.skip('message',idx);return;}
        const owner=r.conversationId,orders=this.positions.get(owner)||new Set<number>();
        if(this.messageIds.has(r.id)||orders.has(r.sortIndex)){this.skip('message',idx);return;}
        this.messageIds.add(r.id);orders.add(r.sortIndex);this.positions.set(owner,orders);
        const messages=this.messages.get(owner)||[];
        messages.push(await this.store(r,idx,r.sortIndex));this.messages.set(owner,messages);return;
      }
      case 'conversations':
        if(!r){this.skip('conversation',idx);return;}
        this.conversations.push(await this.store(r,idx));return;
      case 'contextCheckpoints':
        if(!r||typeof r.conversationId!=='string'){this.skip('checkpoint',idx);return;}
        if(this.checkpoints.has(r.conversationId)){this.skip('checkpoint',idx);return;}
        this.checkpoints.set(r.conversationId,await this.store(r,idx));return;
      case 'providers':
        if(r&&object(r.provider))this.providers.push({idx,row:r});else this.skip('provider',idx);
        return;
      case 'conversationGroups':
        if(r)this.groups.push({idx,row:r});else this.skip('project',idx);
        return;
      default:
        if(['schemaVersion','format','exportedAt','memoryMd','roleplay','catalogRevision','selectedProviderId',
          'selectedModelId','conversationState','subagentSettings'].includes(key))this.header[key]=value;
    }
  }

  private projects(schema:number,now:number):LocalProject[]{
    const result:LocalProject[]=[],names=new Set<string>(),ids=new Set<string>();
    if(schema<6)return result;
    for(const {idx,row:g} of this.groups.sort((a,b)=>integer(a.row.sort_order,0)-integer(b.row.sort_order,0))){
      try{
        const key=id(g.id),label=name(g.name);
        if(ids.has(key)||names.has(label.toLowerCase()))invalid();
        const project=parseLocalProjects([{id:key,name:label,...(g.collapsed===true||g.collapsed===1?{collapsed:true}:{}),createdAt:time(g.created_at,now),
          updatedAt:time(g.updated_at,now),instructions:str(g.instructions)}])![0];
        result.push(project);names.add(label.toLowerCase());ids.add(key);
        if(g.working_dir_path||g.workingDirPath)this.skip('settings',idx);
      }catch(_){this.skip('project',idx);}
    }
    return result;
  }
  private profiles():ModelProfile[]{
    const result:ModelProfile[]=[],ids=new Set<string>();
    const selected=str(this.header.selectedModelId);
    for(const item of this.providers.sort((a,b)=>integer(group(a).sortOrder,0)-integer(group(b).sortOrder,0))){
      const p=group(item);
      try{
        const owner=id(p.id);
        if(ids.has(owner)||!['openai_compatible','custom','openai','anthropic','gemini'].includes(str(p.type,'openai_compatible')))invalid();
        const entries:JsonObject[]=[],seen=new Set<string>(),wire=new Set<string>();
        for(const raw of assertList(item.row.models??[])){
          const index=this.next('model');
          try{
            const m=row(raw),k=id(m.id),modelId=str(m.modelId);
            if(m.providerId!==owner||this.models.has(k)||seen.has(k)||wire.has(modelId))invalid();
            // Validate a model independently. A forbidden override never silently
            // falls back to the provider's host, headers or model body.
            const test=backupProvider({provider:p,models:[m]},selected,new Map(),new Map(),()=> 'validate');
            parseProfileDocument(JSON.stringify({profiles:[test],selectedId:owner}));
            entries.push(m);seen.add(k);wire.add(modelId);
          }catch(_){this.skip('model',index);}
        }
        const locals=new Map<string,ModelOwner>(),secrets=new Map<string,string>();
        const profile=backupProvider({provider:p,models:entries},selected,locals,secrets,()=>this.input.uuid());
        parseProfileDocument(JSON.stringify({profiles:[...result,profile],selectedId:owner}));
        for(const [k,v] of secrets)this.secrets.set(k,v);
        for(const [k,v] of locals)this.models.set(k,v);
        ids.add(owner);result.push(profile);this.modelCount+=entries.length;
        if(p.authMode&&p.authMode!=='api_key')this.skip('settings',item.idx);
      }catch(_){this.skip('provider',item.idx);}
    }
    if((this.header.selectedProviderId&&!ids.has(str(this.header.selectedProviderId)))||
       (selected&&this.models.get(selected)?.id!==this.header.selectedProviderId))this.skip('selection',1);
    return result;
  }

  private async image(owner:string,value:unknown,avatar=false):Promise<string|undefined>{
    if(typeof value!=='string'||!/^[A-Za-z0-9_-]{1,128}$/.test(owner))return;
    const data=value.replace(/^data:image\/(?:jpeg|jpg|png|webp|gif);base64,/i,'');
    const ext=extension(data);
    const pad=data.indexOf('=');
    if(!ext||data.length%4===1||/[^A-Za-z0-9+/=]/.test(data)||(pad>=0&&(data.length-pad>2||!/^={1,2}$/.test(data.slice(pad))))||
       (avatar&&(ext!=='png'||data.length>Math.ceil(MAX_AVATAR_BYTES/3)*4)))return;
    const key=attachmentKey(this.input.uuid(),(avatar?'avatar':'image')+'.'+ext,true);
    if(await this.input.files.stage(avatar?'role_'+owner:owner,key,data,avatar))return key;
    return;
  }
  private async restoreMessages(chat:Conversation,revisions?:BackupRevisionIndex):Promise<void>{
    const records=this.messages.get(chat.id)||[];
    for(const record of records.sort((a,b)=>a.order-b.order)){
      const msg=await this.read(record);
      const type=str(msg.type).toLowerCase();
      if(!['user','assistant','thinking','reasoning','tool','tool_call','system_notice','system'].includes(type)){
        this.skip('message',record.idx);continue;
      }
      try{
        if(type==='user'){
          const prompt=fileRequest(str(msg.content));
          if(prompt!==undefined){msg.content=prompt;this.skip('attachment',record.idx);}
        }
        if(type==='tool'||type==='tool_call'){str(msg.toolName);str(msg.toolStatus);str(msg.resultSummary);}
        if(type==='system_notice'&&msg.content==='marker'&&str(msg.id).startsWith('offline37-')){
          if(chat.story)invalid();
        }else if(type==='system_notice'&&msg.content!=='model_retry'&&msg.content!=='marker'&&msg.resultSummary)msg.content=str(msg.resultSummary);
        appendBackupMessages([msg],chat.createdAt,chat.turns,this.models,revisions);
      }catch(_){this.skip('message',record.idx);continue;}
      this.messageCount++;
      if(msg.imagesJson&&msg.imagesJson!=='[]'){
        let images:unknown[];
        try{images=assertList(JSON.parse(str(msg.imagesJson)));}
        catch(_){this.skip('attachment',record.idx);continue;}
        for(const data of images){
          const key=type==='user'?await this.image(chat.id,data):undefined;
          if(!key){this.skip('attachment',record.idx);continue;}
          const current=chat.turns[chat.turns.length-1];
          (current.attachments??=[]).push(key);
        }
      }
    }
    this.messages.delete(chat.id);
  }

  private async chats(now:number,projects:LocalProject[],selectedProfile:string,schema:number):Promise<ConversationDocument>{
    const chats:Conversation[]=[],ids=new Set<string>(),projectIds=new Set(projects.map(p=>p.id));
    for(const item of this.conversations){
      const c=await this.read(item);
      let chat:Conversation;
      try{
        const key=id(c.id),createdAt=time(c.createdAt,now),model=this.models.get(str(c.modelId));
        if(c.deleted_at!=null||typeof c.title!=='string'||ids.has(key))invalid();
        const projectId=schema>=6?str(c.group_id):'';
        if(projectId&&!projectIds.has(projectId))this.skip('project',item.idx);
        if(c.modelId&&!model)this.skip('selection',item.idx);
        const pinnedAt=androidPinDate(c,schema);
        const candidate:Conversation={id:key,createdAt,updatedAt:time(c.updatedAt,createdAt),title:c.title,
          mode:'chat',pinned:pinnedAt!==undefined,archived:c.archived_at!=null,
          ...(pinnedAt!==undefined?{pinnedAt}:{}),...(c.archived_at!=null?{archivedAt:time(c.archived_at)}:{}),
          profileId:model?.id||selectedProfile,preferredModel:model?.model,turns:[]};
        // Check a single header, not a JSON copy of every message in the backup.
        chat=parseConversationDocument(JSON.stringify({version:1,conversations:[candidate],selectedId:key})).conversations[0];
        if(projectIds.has(projectId))chat.projectId=projectId;
        ids.add(key);
      }catch(_){this.skip('conversation',item.idx);continue;}
      if(c.roleplayJson){
        try{
          const binding=row(JSON.parse(str(c.roleplayJson)));
          delete binding.avatarKey;delete binding.avatarPath;
          chat.story=parseStory(binding);
        }
        catch(_){this.skip('role',item.idx);}
      }
      const revisions=c.revisionsJson&&c.revisionsJson!=='{}'?new BackupRevisionIndex(id=>this.local.messageId(id)):undefined;
      await this.restoreMessages(chat,revisions);
      if(revisions){
        try{
          if(!chat.story)invalid();
          revisions.apply(str(c.revisionsJson));
        }catch(_){this.skip('revision',item.idx);}
      }
      const slot=this.checkpoints.get(chat.id),cp=slot?await this.read(slot):c;
      this.checkpoints.delete(chat.id);
      if(cp.historyJson&&cp.historyJson!=='[]'){
        try{
          // An external context snapshot has no independently checkable
          // message IDs. Rebuild from sent rows when there is an unsent marker.
          if(chat.turns.some(t=>t.waitingNetwork))invalid();
          checkpoint(chat,str(cp.historyJson));this.checkpointCount++;
        }
        catch(_){this.skip('checkpoint',slot?.idx??item.idx);}
      }
      if(cp.journalJson&&cp.journalJson!=='[]'){
        try{
          if(!chat.modelCheckpoint)invalid();
          chat.modelCheckpoint.journalJson=textCheckpointJournal(str(cp.journalJson));
        }catch(_){this.skip('revision',slot?.idx??item.idx);}
      }
      chats.push(chat);
    }
    for(const records of this.messages.values())for(const r of records)this.skip('message',r.idx);
    for(const cp of this.checkpoints.values())this.skip('checkpoint',cp.idx);
    if(!chats.length){
      if(this.indices.get('conversations'))invalid();
      chats.push({id:this.input.uuid(),createdAt:now,updatedAt:now,title:'',profileId:selectedProfile,mode:'chat',turns:[]});
    }
    const state=object(this.header.conversationState),selected=state?.selectedConversationId;
    const selectedId=typeof selected==='string'&&ids.has(selected)&&(state?.id===undefined||state.id==='main')?selected:chats[0].id;
    if(this.header.conversationState!=null&&selectedId!==selected)this.skip('selection',1);
    return {version:1,selectedId,conversations:chats,projects};
  }

  private async restoreRoles(plan:BackupPlan):Promise<void>{
    const roleplay=object(this.header.roleplay);
    if(!roleplay){if(this.header.roleplay!=null)this.skip('role',1);return;}
    const roles:LocalRole[]=[],byId=new Map<string,LocalRole>();
    for(const item of this.characters){
      const c=await this.read(item);
      try{
        const key=characterId(c.id);
        if(byId.has(key))invalid();
        const role=backupCharacter(c);
        roles.push(role);byId.set(key,role);
      }catch(_){this.skip('role',item.idx);}
    }
    const notes=notebook(undefined);
    if(roleplay.persona!=null){
      try{
        const persona=row(roleplay.persona);
        if(persona.id!=null&&persona.id!=='main')invalid();
        notes.persona=notebook({persona,memories:[]}).persona;
      }catch(_){this.skip('persona',1);}
    }
    const seen=new Set<string>();
    let count=0;
    for(const item of this.assets){
      const asset=await this.read(item),key=asset.characterId;
      if(typeof key!=='string'||seen.has(key)||(!byId.has(key)&&!plan.chats.conversations.some(c=>c.story?.characterId===key))){
        this.skip('role',item.idx);continue;
      }
      seen.add(key);
      if(asset.memoryMd){
        try{
          const memory=notebook({persona:notes.persona,memories:[{characterId:key,memoryMd:asset.memoryMd}]}).memories[0];
          notes.memories.push(memory);
        }catch(_){this.skip('memory',item.idx);}
      }
      if(asset.avatarBase64!=null){
        const role=byId.get(key),alias=await this.image(key,asset.avatarBase64,true);
        if(alias){
          if(role)role.avatarKey=alias;
          for(const c of plan.chats.conversations)if(c.story?.characterId===key)c.story.avatarKey=alias;
        }else this.skip('avatar',item.idx);
      }
      count++;
    }
    // Do not replace a whole local role library with an empty one because all
    // imported cards were incompatible. Bound chat portraits can still restore.
    if(roles.length||!this.indices.get('characters')){plan.roles=roles;plan.notebook=notes;}
    else if(roleplay.persona!=null||notes.memories.length)this.skip('settings',1);
    plan.inventory.counts.characters=roles.length;plan.inventory.counts.assets=count;
  }
  async finish():Promise<BackupPlan>{
    const h=this.header,schema=time(h.schemaVersion),now=time(h.exportedAt);
    if(h.format!=='eta-backup'||schema<1||h.exportedAt==null||time(h.catalogRevision)>2147483647)invalid();
    if(schema>6)throw Error('BACKUP_VERSION');
    let memory='',preserveMemory=false;
    if(h.memoryMd!=null){
      if(typeof h.memoryMd==='string'&&utf8Size(h.memoryMd)<=1024*1024)memory=h.memoryMd;
      else{this.skip('memory',1);preserveMemory=true;}
    }
    if((h.selectedProviderId!=null&&typeof h.selectedProviderId!=='string')||
       (h.selectedModelId!=null&&typeof h.selectedModelId!=='string')){
      this.skip('selection',1);delete h.selectedProviderId;delete h.selectedModelId;
    }
    this.local.translate('header',h);
    const imported=this.profiles(),profiles=backupProfiles(h,imported,this.secrets),projects=this.projects(schema,now);
    const chats=await this.chats(now,projects,profiles.selectedId,schema);
    const inventory:BackupInventory={status:'metadata',source:'pang',schema,counts:{
      conversations:chats.conversations.length,records:this.messageCount,projects:projects.length,providers:imported.length,
      models:this.modelCount,checkpoints:this.checkpointCount,characters:null,assets:null,workspaceFiles:null,verifiedWorkspaceBytes:null}};
    const plan:BackupPlan={chats,profiles,memory,preserveMemory,secrets:this.secrets,inventory,skipped:this.skipped,files:this.input.files};
    if(schema>=6)plan.subagents=backupSubagents(h.subagentSettings,this.models,this.skipped);
    await this.restoreRoles(plan);
    return plan;
  }
  forget():void{this.secrets.clear();}
}

export async function readAndroidBackup(input:RestoreInput,password:string):Promise<BackupPlan>{
  const stage=new Stage(input),stream=new BackupJsonStream((key,value,inRoles)=>stage.put(key,value,inRoles));
  try{
    try{
      await readBackup(input.source,password,input.crypto,bytes=>stream.feed(input.decode(bytes,true)));
      await stream.feed(input.decode(new Uint8Array(0),false));
      stream.finish();
      return await stage.finish();
    }finally{await input.journal.close();}
  }catch(error){
    stage.forget();await input.files.discard();throw error;
  }
}
