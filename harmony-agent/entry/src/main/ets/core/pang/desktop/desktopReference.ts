// Display-only projection of the fixed Android DesktopSessionsScreen.kt, bc970716.
// Synthetic reference data only. No connection, command, storage, credential or action interface.
// PangHome.kt homeTouchSize, used by DesktopSessionsScreen's adjacent
// group toggle and add action. Both own the full physical touch target.
export function desktopTouchSize(unitRatio:number):number{
  return Number.isFinite(unitRatio)&&unitRatio>0?Math.max(48,44*unitRatio):48;
}
export interface DesktopReferenceRow {
  id:string; title:string; snippet?:string; cwd?:string; workspaceId:string|null; updatedAt:number;
  pinned:boolean; busy:boolean; attention:boolean; unread:boolean;
  archived:boolean; blank:boolean; subagent:boolean;
}
export interface DesktopReferenceWorkspace { id:string; title:string }
export interface DesktopReferenceGroup { key:string; title:string; rows:DesktopReferenceRow[]; kind:string; expanded:boolean }
export interface DesktopReferenceProjection { groups:DesktopReferenceGroup[]; results:DesktopReferenceRow[]; searching:boolean; showRecent:boolean }
export const DESKTOP_RECENT_LIMIT=5;
export type DesktopReferenceStatus = 'attention' | 'running' | 'none';
// The original row gives attention precedence and shows unread only after the active status clears.
export function referenceRowStatus(row:DesktopReferenceRow):DesktopReferenceStatus {
  return row.attention?'attention':row.busy?'running':'none';
}
export function referenceRowShowsUnread(row:DesktopReferenceRow):boolean {
  return row.unread&&referenceRowStatus(row)==='none';
}
// The fixed Android group hides the summary ring when expanded and never draws it on the archive header.
export function referenceGroupStatus(group:DesktopReferenceGroup):DesktopReferenceStatus {
  if(group.expanded||group.kind==='archived')return 'none';
  if(group.rows.some(row=>row.attention))return 'attention';
  return group.rows.some(row=>row.busy)?'running':'none';
}

export function referenceListed(row:DesktopReferenceRow):boolean { return !row.archived&&!row.blank&&!row.subagent; }
export function referenceArchived(row:DesktopReferenceRow):boolean { return row.archived&&!row.blank&&!row.subagent; }
function updatedOrder(a:DesktopReferenceRow,b:DesktopReferenceRow):number{return b.updatedAt-a.updatedAt;}
function groupOrder(a:DesktopReferenceRow,b:DesktopReferenceRow):number{return Number(b.pinned)-Number(a.pinned)||updatedOrder(a,b);}
function recentOrder(a:DesktopReferenceRow,b:DesktopReferenceRow):number{return Number(b.attention)-Number(a.attention)||Number(b.busy)-Number(a.busy)||updatedOrder(a,b);}
// DesktopSessionsScreen.kt uses the same recent order for the toolbar as for
// the visible group. A query, a folded group or a missing workspace cannot
// redirect the new session to whichever unrelated row happened to render first.
export function recentDesktopWorkspace(rows:DesktopReferenceRow[],workspaces:DesktopReferenceWorkspace[]):string{
  const workspace=rows.filter(referenceListed).sort(recentOrder)[0]?.workspaceId;
  return (workspaces.find(item=>item.id===workspace)??workspaces[0])?.id??'';
}
export function projectDesktopReference(rows:DesktopReferenceRow[],workspaces:DesktopReferenceWorkspace[],query:string,toggled:string[]):DesktopReferenceProjection {
  const listed=rows.filter(referenceListed),archived=rows.filter(referenceArchived).sort(updatedOrder);
  const trimmed=query.trim().toLowerCase();
  if(trimmed.length>0){return {groups:[],results:listed.concat(archived).filter(row=>row.title.toLowerCase().includes(trimmed)).sort(updatedOrder),searching:true,showRecent:false};}
  const base:DesktopReferenceGroup[]=workspaces.map((w:DesktopReferenceWorkspace):DesktopReferenceGroup=>({key:'workspace:'+w.id,title:w.title,rows:listed.filter(r=>r.workspaceId===w.id).sort(groupOrder),kind:'workspace',expanded:false}));
  const other=listed.filter(r=>!workspaces.some(w=>w.id===r.workspaceId)).sort(groupOrder);
  if(other.length>0)base.push({key:'other',title:'',rows:other,kind:'other',expanded:false});
  const showRecent=listed.length>DESKTOP_RECENT_LIMIT||base.filter(g=>g.rows.length>0).length>1;
  const groups:DesktopReferenceGroup[]=[];
  if(showRecent)groups.push({key:'recent',title:'',rows:listed.slice().sort(recentOrder).slice(0,DESKTOP_RECENT_LIMIT),kind:'recent',expanded:!toggled.includes('recent')});
  base.forEach(g=>{g.expanded=toggled.includes(g.key)===showRecent;groups.push(g);});
  if(archived.length>0)groups.push({key:'archived',title:'',rows:archived,kind:'archived',expanded:toggled.includes('archived')});
  return {groups,results:[],searching:false,showRecent};
}
export function toggleDesktopReferenceGroup(toggled:string[],key:string):string[]{return toggled.includes(key)?toggled.filter(item=>item!==key):toggled.concat([key]);}
// Values sourced from Android DesktopScreensRenderTest's harmless synthetic presentation rows.
function sampleRow(id:string,title:string,workspaceId:string|null,updatedAt:number,pinned:boolean,busy:boolean,attention:boolean,unread:boolean,archived:boolean,blank:boolean):DesktopReferenceRow {
  return {id,title,workspaceId,updatedAt,pinned,busy,attention,unread,archived,blank,subagent:false};
}
export function desktopReferenceRows():DesktopReferenceRow[]{return [
  sampleRow('s1','修复登录页的空指针','w1',500,false,true,true,false,false,false),
  sampleRow('s2','整理 CI 缓存','w1',300,true,false,false,false,false,false),
  sampleRow('s3','',null,100,false,false,false,false,false,true),
  sampleRow('s4','生成周报',null,200,false,false,true,false,false,false),
  sampleRow('s5','迁移旧数据库','w1',50,false,false,false,false,true,false),
  sampleRow('s6','设计新首页','w1',400,false,false,false,true,false,false),
];}
export function desktopReferenceWorkspaces():DesktopReferenceWorkspace[]{return [{id:'w1',title:'web'}];}
