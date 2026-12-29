// Port of ProjectsHubTab.kt @ bc970716: local theme projects only.
import type {ConversationDocument} from '../../conversations';
export interface ProjectHubChat{ id:string;title:string;projectId:string|null;updatedAt:number;running:boolean }
export interface ProjectHubManagementChat extends ProjectHubChat{archived:boolean}
export interface ProjectHubCard{ id:string;name:string;rows:ProjectHubChat[];count:number;directory?:string }
export const PROJECT_PREVIEW_ROWS=3;
export function projectHubCards(document:ConversationDocument):ProjectHubCard[]{
 const chats=projectHubChats(document);
 return (document.projects||[]).map(p=>{
  const rows=chats.filter(c=>c.projectId===p.id);
  // Fixed Android AgentAppState.kt builds groupCounts from all grouped conversations;
  // ProjectsHubTab.kt uses that count but renders only active rows. Retain the
  // existing Harmony history policy: a never-saved empty draft is not a record.
  const count=document.conversations.filter(c=>c.projectId===p.id&&c.turns.length>0).length;
  const card:ProjectHubCard={id:p.id,name:p.name,rows,count};
  if(p.directory)card.directory=p.directory;
  return card;
 });
}
export function projectHubChats(document:ConversationDocument):ProjectHubChat[]{
 return document.conversations.filter(c=>!c.archived&&c.turns.length>0).map(c=>({id:c.id,title:c.title.trim()?c.title:c.turns[0].request,projectId:c.projectId??null,updatedAt:c.updatedAt,running:c.turns.some(t=>t.status==='running')})).sort((a,b)=>b.updatedAt-a.updatedAt);
}
/** Management preserves the old local project's full nonempty member/move list,
 * including archived history. Active card rows use the separate projection. */
export function projectHubManagementChats(document:ConversationDocument):ProjectHubManagementChat[]{
 return document.conversations.filter(c=>c.turns.length>0).map(c=>({id:c.id,title:c.title.trim()?c.title:c.turns[0].request,projectId:c.projectId??null,updatedAt:c.updatedAt,running:c.turns.some(t=>t.status==='running'),archived:c.archived===true})).sort((a,b)=>b.updatedAt-a.updatedAt);
}
export function projectHubVisibleRows(card:ProjectHubCard,expanded:boolean):ProjectHubChat[]{return expanded?card.rows.slice():card.rows.slice(0,PROJECT_PREVIEW_ROWS);}
