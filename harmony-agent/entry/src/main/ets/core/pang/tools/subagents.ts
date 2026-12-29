// Ported from agent/subagent/AgentSubagentToolCatalog.kt, SubagentExecutor.kt and
// data/model/SubagentSettings.kt @ bc97071. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ChatTools,chatToolNames,combineChatTools } from '../../foundation/chatTools';
import { ModelProfile,ProfileRepository,ProfileStorage,modelCatalog } from '../../profiles';
import { HttpTransport,OpenAIClient,field,tool } from '../../model';
import { Message,RunControl,ToolResult,UnknownToolOutcomeError } from '../../types';
import { foundationReasoningChoices } from '../../eta/foundationReasoningConfig';
import { REASONING_EFFORTS } from '../../eta/protocol/providerTypes';
import { modelRoute } from '../../eta/catalogRouting';
import { redactSecrets } from '../../conversations';

export interface ChildSettings {enabled:boolean;profile:string;model:string;effort:string;maxConcurrent:number;maxSteps:number;}
export const childDefaults=():ChildSettings=>({enabled:false,profile:'',model:'',effort:'',maxConcurrent:4,maxSteps:24});
export const efforts=['',...REASONING_EFFORTS];
export function childEfforts(profile:ModelProfile|undefined,model:string):string[]{
  if(!profile||!model)return [''];
  const metadata=profile.metadata?.find(m=>m.id===model);
  if(metadata?.reasoningOverride===false||(metadata?.reasoningOverride!==true&&metadata?.reasoning===false))return [''];
  const options=foundationReasoningChoices(profile,model);
  if(options.length||metadata?.reasoningCapabilities||metadata?.reasoningCapabilitiesOverride)return ['',...options];
  // Providers with no published capability record retain the existing wire choices.
  return ['','low','medium','high'];
}
function available(profile:ModelProfile|undefined,model:string):boolean{
  return !!profile&&profile.isEnabled!==false&&modelCatalog(profile.models,profile.model).includes(model)&&
    !profile.metadata?.some(m=>m.id===model&&m.enabled===false);
}
interface ChildSession {chat:string;name:string;readonly:boolean;history:Message[];}
interface Document {settings:ChildSettings;sessions:ChildSession[];}
// SubagentSessionStore.boundHistoryWithNotice. Android's 16 scopes / 24 agents
// are RAM cache eviction values. Persistent sessions are not deleted on eviction.
export function childHistory(history:Message[]):Message[]{
  if(history.length<=96)return history;
  const drop=history.length-96;
  const boundary=history.findIndex((item,i)=>i>=drop&&item.role==='user');
  const start=boundary<0?drop:boundary;
  return [{role:'user',content:'[Eta 子智能体历史裁剪提示：更早的 '+start+' 条消息已超出保留窗口并省略，以下为最近保留的完整对话轮次。]'},...history.slice(start)];
}
function validName(name:string):boolean{return /^[a-z][a-z0-9-]{0,31}$/.test(name)&&name!=='lead';}
function validSettings(s:ChildSettings):boolean{
  return typeof s.enabled==='boolean'&&typeof s.profile==='string'&&typeof s.model==='string'&&!!s.model===!!s.profile&&
    efforts.includes(s.effort)&&Number.isInteger(s.maxConcurrent)&&s.maxConcurrent>=1&&s.maxConcurrent<=8&&
    Number.isInteger(s.maxSteps)&&s.maxSteps>=8&&s.maxSteps<=64;
}
function error(code:string):ToolResult{return {ok:false,code,message:code};}
const declaration=tool('subagent','Delegate a task and return its answer. No nested delegation. Resume by subagent_id in this conversation.',{
  description:field('string','Task title up to 120 characters'),prompt:field('string','Task instructions'),
  name:field('string','Optional new agent name, lowercase letters, digits and hyphens'),
  readonly:field('boolean','Only allow read tools'),fork:field('boolean','Include completed parent turns with the primary model'),
  resume:field('string','Existing subagent_id, incompatible with name or fork')
},['description','prompt']);
const read=['file_read','file_list','file_search','time_now','web_fetch','web_search','system_status'];
const write=['file_write','file_edit','file_delete','calendar_draft'];

// The profile catalog and chat IDs both change on an Android restore.
export function emptyChildDocument():Document{return {settings:childDefaults(),sessions:[]};}
export class Subagents {
  acceptRestore(settings?:ChildSettings):void{
    this.state=emptyChildDocument();
    this.readFailed=false;
    if(settings&&validSettings(settings))this.state.settings={...settings,enabled:false};
  }
  private state:Document=emptyChildDocument();
  private queue:Promise<void>=Promise.resolve();
  private running=new Set<string>();
  constructor(private storage:ProfileStorage){}
  private readFailed=false;
  get unavailable():boolean{return this.readFailed;}
  private requireReadable():void{
    if(this.readFailed)throw Error('SUBAGENTS_UNAVAILABLE');
  }
  snapshot():ChildSettings{
    this.requireReadable();
    return {...this.state.settings};
  }
  // Reads and writes share one queue. A failed read must not turn an existing
  // document into an empty one on the next settings change or chat deletion.
  private enqueue(run:()=>Promise<void>):Promise<void>{
    const task=this.queue.then(run);
    this.queue=task.catch(()=>{});return task;
  }
  private update(change:(doc:Document)=>Document):Promise<void>{
    return this.enqueue(async()=>{
      this.requireReadable();
      const next=change(this.state);
      if(next===this.state)return;
      await this.storage.write(JSON.stringify(next));this.state=next;
    });
  }
  load():Promise<void>{
    return this.enqueue(async()=>{
      try{
        const raw=await this.storage.read();
        const doc=raw===''?emptyChildDocument():JSON.parse(raw) as Document;
        if(!validSettings(doc.settings)||!Array.isArray(doc.sessions)||!doc.sessions.every(s=>typeof s.chat==='string'&&typeof s.name==='string'&&validName(s.name)&&
          typeof s.readonly==='boolean'&&Array.isArray(s.history)&&s.history.every((m:Message)=>['assistant','user'].includes(m.role)&&typeof m.content==='string'&&!m.tool_calls)))
          throw Error('INVALID_SUBAGENTS');
        this.state=doc;
        this.readFailed=false;
      }catch(e){this.readFailed=true;throw e;}
    });
  }
  async ensureReadable():Promise<void>{
    await this.queue;
    if(this.readFailed){
      try{await this.load();}
      catch(_){throw Error('SUBAGENTS_UNAVAILABLE');}
    }
  }
  async save(s:ChildSettings):Promise<void>{
    if(!validSettings(s))throw Error('INVALID_SETTINGS');
    const settings={...s};await this.update(doc=>({...doc,settings}));
  }
  async forget(chat:string):Promise<void>{
    await this.update(doc=>doc.sessions.some(s=>s.chat===chat)?{...doc,sessions:doc.sessions.filter(s=>s.chat!==chat)}:doc);
  }
  connect(chat:string,parent:ModelProfile,profiles:ProfileRepository,transport:()=>HttpTransport,history:()=>Message[],local?:ChatTools):ChatTools|undefined{
    if(this.readFailed||!this.state.settings.enabled)return local;
    const clients=new Set<OpenAIClient>();
    const children:ChatTools={definitions:[declaration],device:{
      invalidate:()=>clients.forEach(c=>c.cancel()),
      execute:async(_name,args,control)=>this.run(chat,parent,profiles,transport,history,local,args,control,clients)
    }};
    return combineChatTools(local?[local,children]:[children]);
  }
  private async run(chat:string,parent:ModelProfile,profiles:ProfileRepository,transport:()=>HttpTransport,history:()=>Message[],
    local:ChatTools|undefined,args:Record<string,unknown>,control:RunControl,clients:Set<OpenAIClient>):Promise<ToolResult>{
    if(this.readFailed)return error('SUBAGENTS_UNAVAILABLE');
    const cfg=this.snapshot();
    if(!cfg.enabled)return error('DISABLED');
    if(typeof args.description!=='string'||!args.description.trim()||
      typeof args.prompt!=='string'||!args.prompt.trim()||
      ['fork','readonly'].some(k=>args[k]!==undefined&&typeof args[k]!=='boolean')||
      ['name','resume'].some(k=>args[k]!==undefined&&(typeof args[k]!=='string'||!validName(String(args[k]))))||
      (args.resume&&(args.fork||args.name)))return error('INVALID_SUBAGENT');
    const sessions=this.state.sessions.filter(s=>s.chat===chat);
    let i=1;
    while(sessions.some(s=>s.name==='agent-'+i)||this.running.has(chat+':agent-'+i))i++;
    const name=String(args.resume||args.name||('agent-'+i)),key=chat+':'+name;
    const previous=sessions.find(s=>s.name===name);
    if(!!args.resume!==!!previous)return error(previous?'DUPLICATE_SUBAGENT':'UNKNOWN_SUBAGENT');
    if(this.running.has(key)||this.running.size>=cfg.maxConcurrent)return error('SUBAGENT_BUSY');
    const catalog=profiles.document.profiles;
    const configured=catalog.find(p=>p.id===cfg.profile);
    const inherit=args.fork===true||!cfg.profile||!available(configured,cfg.model);
    const profile=inherit?catalog.find(p=>p.id===parent.id):configured;
    const model=inherit?parent.model:cfg.model;
    if(!profile||!available(profile,model))return error('CHILD_MODEL_UNAVAILABLE');
    const effectiveEffort=childEfforts(profile,model).includes(cfg.effort)?cfg.effort:'';
    this.running.add(key);
    let client:OpenAIClient|undefined;
    try{
      const readonly=previous?.readonly===true||args.readonly===true;
      const allowed=readonly?read:read.concat(write);
      const defs=profile.metadata?.some(m=>m.id===model&&m.toolCall===false)?[]:
        local?.definitions.filter(d=>allowed.includes(chatToolNames([d])[0]))||[];
      const names=chatToolNames(defs);
      const apiKey=await profiles.key(profile);
      const scrub=(t:string):string=>redactSecrets(t,[apiKey,...Object.values(profile.extraHeaders||{})]);
      await control.checkpoint();
      client=new OpenAIClient({...modelRoute(profile,model),model,apiKey,screenshots:false,sessionId:chat+'-child-'+name,
        reasoningEffort:effectiveEffort||profile.reasoningEffort},transport(),defs);
      clients.add(client);
      const user:Message={role:'user',content:scrub((previous?'':'['+args.description.trim().slice(0,120).replace(/[\uD800-\uDBFF]$/,'')+']\n')+args.prompt.trim())};
      const seed=previous?.history||(args.fork?history():[]);
      const messages:Message[]=[...seed,user];
      for(let step=0;step<cfg.maxSteps;step++){
        await control.checkpoint();
        const reply=await client.complete(messages,control);
        control.check();
        const answer=reply.message;
        if(!answer.tool_calls?.length){
          if(typeof answer.content!=='string'||!answer.content.trim())return error('EMPTY_SUBAGENT_RESULT');
          const result=scrub(answer.content);
          const session:ChildSession={chat,name,readonly,history:childHistory([...seed,user,{role:'assistant',content:result}])};
          await this.update(doc=>({...doc,sessions:[...doc.sessions.filter(s=>s.chat!==chat||s.name!==name),session]}));
          return {ok:true,message:result,data:{subagent_id:name,steps:step+1}};
        }
        messages.push(answer);
        for(const call of answer.tool_calls){
          await control.checkpoint();
          if(!local||!names.includes(call.function.name))return error('CHILD_TOOL_DENIED');
          const params=JSON.parse(call.function.arguments) as Record<string,unknown>;
          if(typeof params!=='object'||!params||Array.isArray(params))return error('CHILD_BAD_ARGUMENTS');
          const output=await local.device.execute(call.function.name,params,control);
          messages.push({role:'tool',tool_call_id:call.id,content:scrub(JSON.stringify(output))});
        }
      }
      return error('CHILD_STEP_LIMIT');
    }catch(e){
      control.check();if(e instanceof UnknownToolOutcomeError)throw e;
      return error('SUBAGENT_FAILED');
    }finally{this.running.delete(key);if(client)clients.delete(client);}
  }
}
