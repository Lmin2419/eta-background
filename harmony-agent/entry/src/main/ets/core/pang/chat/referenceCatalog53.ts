// Ported from ui/app/composer/{ReferenceCatalog,ReferenceIndex}.kt and agent/model/ComposerMemoryEntries.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { FoundationDependencies } from '../../foundation/controller';
import { McpServer,activeMcpTools } from '../../eta/mcp/mcpTypes';
import { sessionNameUuid } from '../../eta/protocol/providerRequestHeaders';
import { attachmentKey,attachmentLabel,validAttachment } from '../media/attachmentKeys';
import { propagateCancellation } from '../../operationCancellation';
import { referenceAttachments53,availableAttachment53 } from '../media/conversationAttachments53';
import { ReferenceKind,ReferencePayload,ReferenceToken,referenceKey,referenceKind,referenceLabel } from './referenceTokens53';
import { projectRelativePath } from '../library/projectDirectory';

export interface ReferenceChoice {
  kind:ReferenceKind; title:string; alias:string; key:string; label:string; payload:ReferencePayload;
}
export interface ReferenceItem {
  kind:ReferenceKind; key:string; title:string; more:boolean; choice?:ReferenceChoice;
}
export function memoryEntries(content:string):Map<string,string>{
  const entries=new Map<string,string>();
  for(const line of content.split(/\r\n?|\n/)){
    const text=line.trim();
    if(text)entries.set('mem-'+sessionNameUuid(text),text);
  }
  return entries;
}
export function referenceChoice(payload:ReferencePayload,title=payload.name,alias=''):ReferenceChoice{
  return {kind:referenceKind(payload),key:referenceKey(payload),label:referenceLabel(payload,title),title,alias,payload};
}
export class ReferenceIndex {
  private groups=new Map<ReferenceKind,ReferenceChoice[]>();
  private small:boolean;
  constructor(choices:ReferenceChoice[]){
    const seen=new Set<string>();
    let chars=0;
    for(const choice of choices){
      if(seen.has(choice.key))continue;
      seen.add(choice.key);
      const group=this.groups.get(choice.kind);
      if(group)group.push(choice);else this.groups.set(choice.kind,[choice]);
      chars+=choice.title.length+choice.alias.length;
    }
    this.small=choices.length<=4096&&chars<=96*1024;
  }
  immediate(query:string,expanded:ReferenceKind[]):boolean{
    return !expanded.length&&(!query.trim()||(this.small&&query.length<=2&&!/[\u0000-\u2fff]/.test(query)));
  }
  private *rows(query:string,expanded:ReferenceKind[]):Generator<ReferenceItem|null>{
    const needle=query.trim().toLowerCase();
    for(const [kind,choices] of this.groups){
      const more=!expanded.includes(kind);
      let shown=0;
      for(const choice of choices){
        if(needle&&!choice.title.toLowerCase().includes(needle)&&!choice.alias.toLowerCase().includes(needle)){
          yield null;continue;
        }
        if(more&&shown===5){yield {key:'more-'+kind,title:'',kind,more:true};break;}
        shown++;
        yield {key:choice.key,title:choice.title,kind,more:false,choice};
      }
    }
  }
  preview(query:string):ReferenceItem[]{
    const result:ReferenceItem[]=[];
    for(const item of this.rows(query,[]))if(item)result.push(item);
    return result;
  }
  async search(query:string,expanded:ReferenceKind[],active:()=>boolean):Promise<ReferenceItem[]>{
    const result:ReferenceItem[]=[];
    let scanned=0;
    for(const item of this.rows(query,expanded)){
      if(!(scanned++%512)){
        await new Promise<void>(resolve=>setTimeout(resolve,0));
        if(!active())return [];
      }
      if(item)result.push(item);
    }
    return result;
  }
}
function availableKeys(ports:FoundationDependencies,id:string,keys:string[],visible?:Set<string>):string[]{
  const chat=ports.chats.get(id);
  if(!chat)return [];
  const loaded=visible?chat.turns.filter(t=>visible.has(t.id)):chat.turns;
  return referenceAttachments53(keys,chat,loaded);
}
export function referenceDirectory(ports:FoundationDependencies,id:string):string{
  const projectId=ports.chats.get(id)?.projectId;
  return projectId?ports.chats.projectFor(projectId)?.directory||'':'';
}
export async function loadReferences(ports:FoundationDependencies,id:string,keys:string[],active:()=>boolean,visible?:Set<string>):Promise<ReferenceIndex>{
  if(!active())return new ReferenceIndex([]);
  const choices:ReferenceChoice[]=[];
  for(const file of availableKeys(ports,id,keys,visible)){
    choices.push(referenceChoice({name:attachmentLabel(file),file},attachmentLabel(file),file));
  }
  const directory=referenceDirectory(ports,id);
  if(directory&&ports.projectDirectory?.files){
    const files=await ports.projectDirectory.files(directory,active).catch(error=>{propagateCancellation(error);return [];});
    if(!active())return new ReferenceIndex([]);
    for(const file of files){
      const title=projectRelativePath(directory,file);
      if(title)choices.push(referenceChoice({file,name:title.split('/').pop()!},title,file));
    }
  }
  if(!active())return new ReferenceIndex([]);
  for(const chat of ports.chats.list().filter(c=>c.id!==id).sort((a,b)=>b.updatedAt-a.updatedAt)){
    const name=chat.title.trim()?chat.title:chat.id;
    choices.push(referenceChoice({name,chat:chat.id},name,chat.id));
  }
  const servers=await ports.mcp?.list().catch(error=>{propagateCancellation(error);return [];})||[];
  if(!active())return new ReferenceIndex([]);
  for(const server of servers){
    const tools=activeMcpTools(server);
    if(!tools.length)continue;
    const name=server.name.trim()||server.id;
    choices.push(referenceChoice({mcp:server.id,name}));
    for(const tool of tools)choices.push(referenceChoice({mcp:server.id,name,tool:tool.name},name+'/'+tool.name,tool.title));
  }
  if(!active())return new ReferenceIndex([]);
  const memory=await ports.memory?.snapshot().catch(error=>{propagateCancellation(error);return undefined;});
  if(!active())return new ReferenceIndex([]);
  if(memory){
    const seen=new Set<string>();
    let scanned=0;
    for(const line of memory.content.split(/\r\n?|\n/)){
      const content=line.trim();
      if(!content||seen.has(content))continue;
      seen.add(content);
      if(!(++scanned%256)){
        await new Promise<void>(resolve=>setTimeout(resolve,0));
        if(!active())return new ReferenceIndex([]);
      }
      const name=content.slice(0,80).replace(/[\ud800-\udbff]$/,'');
      choices.push(referenceChoice({memory:'mem-'+sessionNameUuid(content),name},name,content));
    }
  }
  return new ReferenceIndex(choices);
}
export interface ReferenceResolution {
  missing?:ReferenceToken; memory:Map<string,string>; servers:McpServer[]; files:string[]; projects:Map<string,string>;
}
/** A name or serialized absolute path does not establish ownership. Resolve it against the
 * current chat, current project grant or live catalog again each time an action is taken. */
export async function validateReferences(ports:FoundationDependencies,id:string,keys:string[],tokens:ReferenceToken[]):Promise<ReferenceResolution>{
  const memory=tokens.some(token=>token.memory)?await ports.memory?.snapshot().catch(error=>{propagateCancellation(error);return undefined;}):undefined;
  const servers=tokens.some(token=>token.mcp)?await ports.mcp?.list().catch(error=>{propagateCancellation(error);return [];}):undefined;
  const result:ReferenceResolution={memory:memoryEntries(memory?.content||''),servers:servers||[],files:[],projects:new Map()};
  const available=tokens.some(token=>token.file)?availableKeys(ports,id,keys):[];
  for(const token of tokens){
    if(token.chat&&token.chat!==id&&ports.chats.get(token.chat))continue;
    if(token.memory&&result.memory.has(token.memory))continue;
    if(token.mcp&&result.servers.some(server=>server.id===token.mcp&&activeMcpTools(server).some(tool=>!token.tool||tool.name===token.tool)))continue;
    if(token.file&&ports.attachments){
      if(validAttachment(token.file)){
        if(await availableAttachment53(ports.attachments,id,available,token.file)){
          if(!result.files.includes(token.file))result.files.push(token.file);
          continue;
        }
      }else{
        const root=referenceDirectory(ports,id),title=projectRelativePath(root,token.file);
        if(title&&ports.attachments.receive&&await ports.projectDirectory?.readable?.(root,token.file).catch(error=>{propagateCancellation(error);return false;})){
          const key=attachmentKey(sessionNameUuid(token.file),title);
          result.projects.set(key,token.file);
          if(!result.files.includes(key))result.files.push(key);
          continue;
        }
      }
    }
    result.missing=token;break;
  }
  return result;
}
