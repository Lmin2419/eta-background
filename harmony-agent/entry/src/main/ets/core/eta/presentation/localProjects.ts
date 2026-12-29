// Project metadata plus the local, non-exportable picker grant.
// Adapted from data/model/Project.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { projectUri } from '../../pang/library/projectDirectory';
import type { ConversationDocument } from '../../conversations';
export interface LocalProject { directory?:string; collapsed?:boolean; instructions?:string; id: string; name: string; createdAt: number; updatedAt: number }
export interface LocalProjectSummary { id: string; name: string; updatedAt: number; conversationCount: number }
export interface LocalProjectConversation { id: string; title: string; projectId: string | null; running: boolean }
export interface LocalProjectDeletionTarget {
  id:string; name:string; createdAt:number; updatedAt:number; memberIds:string[]; count:number;
}
/** Confirmation binds the named visible project and actual membership,
 * including empty drafts and archived conversations, not only the visible rows. */
export function localProjectDeletionTarget(document:ConversationDocument,id:string):LocalProjectDeletionTarget|null{
  const project=document.projects?.find(p=>p.id===id);
  if(!project)return null;
  const members=document.conversations.filter(c=>c.projectId===id);
  return {id:project.id,name:project.name,createdAt:project.createdAt,updatedAt:project.updatedAt,
    memberIds:members.map(c=>c.id).sort(),count:members.filter(c=>c.turns.length>0).length};
}
export function sameLocalProjectDeletionTarget(a:LocalProjectDeletionTarget,b:LocalProjectDeletionTarget):boolean{
  return a.id===b.id&&a.name===b.name&&a.createdAt===b.createdAt&&a.updatedAt===b.updatedAt&&a.count===b.count&&
    a.memberIds.length===b.memberIds.length&&a.memberIds.every((id,index)=>id===b.memberIds[index]);
}
/** Android ConversationGroupDialogs/ProjectsHubTab @ bc970716: the explicit
 * up/down actions swap neighbouring projects. This adapter's persisted project
 * array is the authority for display order; no extra order field or schema. */
export type LocalProjectMoveDirection = -1 | 1;
export interface LocalProjectOrderTarget { id:string; name:string; createdAt:number; orderedIds:string[] }
export function localProjectOrderTarget(document:ConversationDocument,id:string):LocalProjectOrderTarget|null{
  const project=document.projects?.find(p=>p.id===id);
  return project?{id:project.id,name:project.name,createdAt:project.createdAt,orderedIds:(document.projects||[]).map(p=>p.id)}:null;
}
export function sameLocalProjectOrderTarget(a:LocalProjectOrderTarget,b:LocalProjectOrderTarget):boolean{
  return a.id===b.id&&a.name===b.name&&a.createdAt===b.createdAt&&a.orderedIds.length===b.orderedIds.length&&
    a.orderedIds.every((id,index)=>id===b.orderedIds[index]);
}
export function projectOrderAfterMove(target:LocalProjectOrderTarget,direction:LocalProjectMoveDirection):string[]|null{
  if(direction!==-1&&direction!==1)return null;
  const index=target.orderedIds.indexOf(target.id),destination=index+direction;
  if(index<0||destination<0||destination>=target.orderedIds.length)return null;
  const order=target.orderedIds.slice();
  const neighbour=order[destination];order[destination]=order[index];order[index]=neighbour;return order;
}

/** AgentAppState.groupNameError counts Unicode code points, including supplementary ideographs. */
export type GroupNameError='empty'|'long'|'duplicate'|'invalid'|'';
export function groupNameError(projects:readonly LocalProject[],name:string,id?:string):GroupNameError{
  const clean=name.trim();
  if(!clean)return 'empty';
  if(Array.from(clean).length>20)return 'long';
  if(projects.some(group=>group.id!==id&&group.name.toLowerCase()===clean.toLowerCase()))return 'duplicate';
  try{validLocalProjectName(clean);}catch{return 'invalid';}
  return '';
}
export function validLocalProjectName(name: string): string {
  const trimmed = name.trim();
  if (!trimmed || trimmed.length > 80 || /[\u0000-\u001f\u007f]/.test(trimmed)) throw Error('项目名称须为 1 至 80 个字符');
  return trimmed;
}

/** Optional additive v1 metadata. Never silently discard malformed project membership. */
export function parseLocalProjects(value: unknown): LocalProject[] | undefined {
  if (value === undefined) return undefined;
  if (!Array.isArray(value)) throw Error('项目记录无效，已保留原文件');
  const result: LocalProject[] = [];
  const ids = new Set<string>();
  for (const candidate of value) {
    if (!candidate || typeof candidate !== 'object' || Array.isArray(candidate)) throw Error('项目记录无效，已保留原文件');
    const item = candidate as Record<string,unknown>;
    if (Object.keys(item).some(key => !['id','name','createdAt','updatedAt','instructions','collapsed','directory'].includes(key)) ||
        item.collapsed!==undefined&&typeof item.collapsed!=='boolean'||
        typeof item.id !== 'string' || !item.id || item.id.length > 128 || ids.has(item.id) ||
        typeof item.name !== 'string' || validLocalProjectName(item.name) !== item.name ||
        typeof item.createdAt !== 'number' || !Number.isFinite(item.createdAt) || item.createdAt < 0 ||
        typeof item.updatedAt !== 'number' || !Number.isFinite(item.updatedAt) || item.updatedAt < 0)
      throw Error('项目记录无效，已保留原文件');
    ids.add(item.id);
    const instructions=validProjectInstructions(item.instructions),directory=projectUri(item.directory);
    result.push({...(item.collapsed?{collapsed:true}:{}),id:item.id,name:item.name,createdAt:item.createdAt,updatedAt:item.updatedAt,...(directory?{directory}:{}),...(instructions?{instructions}:{})});
  }
  return result;
}

/** Existing conversation_meta row, not a new table or schema. Used by ordinary writes and restore. */
export function localProjectConversationMeta(document: ConversationDocument): string {
  return JSON.stringify({version:document.version,selectedId:document.selectedId,
    ...(document.projects!==undefined?{projects:document.projects}:{})});
}

export function localProjectSummaries(document: ConversationDocument, query = ''): LocalProjectSummary[] {
  const term = query.trim().toLocaleLowerCase();
  return (document.projects || []).filter(project => !term || project.name.toLocaleLowerCase().includes(term))
    .map(project => ({id:project.id,name:project.name,updatedAt:project.updatedAt,
      conversationCount:document.conversations.filter(c => c.projectId===project.id && c.turns.length>0).length}))
    .sort((a,b) => b.updatedAt-a.updatedAt);
}
export function localProjectConversations(document: ConversationDocument, projectId: string): LocalProjectConversation[] {
  if (!(document.projects || []).some(project=>project.id===projectId)) return [];
  return document.conversations.filter(c=>c.turns.length>0).sort((a,b)=>b.updatedAt-a.updatedAt)
    .map(c=>({id:c.id,title:c.title,projectId:c.projectId??null,running:c.turns.some(t=>t.status==='running')}));
}

// ProjectRepository.MAX_INSTRUCTIONS_LENGTH and ProjectRunContext.buildSystemGuidance @ bc97071.
export function validProjectInstructions(value:unknown):string {
  if(value===undefined)return '';
  if(typeof value!=='string'||value.length>16000)throw Error('项目说明最多 16000 个字符');
  return value.trim();
}
export function projectGuidance(project:LocalProject|undefined):string{
  if(!project)return '';
  const header='当前会话属于项目 '+JSON.stringify(project.name)+'。';
  return project.instructions?header+'\n\n<project_instructions>\n'+project.instructions+'\n</project_instructions>':header;
}
