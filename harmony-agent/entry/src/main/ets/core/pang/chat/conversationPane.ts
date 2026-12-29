// Ported from ConversationPaneSections.kt, ConversationPanePanel.kt and PangDrawer.kt
// @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { EtaMessageDefaults } from '../../eta/tokens';
import type { LocalProject } from '../../eta/presentation/localProjects';
import { ConversationDrawerGroup, ConversationSummaryUi, PaneDateContext } from '../../eta/conversationDrawer';

export interface PangConversationPaneSection {
  project?:LocalProject;
  count?:number;
  age?:'today'|'yesterday'|'lastWeek'|'earlier';
  key:string;
  header:ConversationDrawerGroup|null;
  items:ConversationSummaryUi[];
}
export interface PangConversationPaneProjection {
  sections:PangConversationPaneSection[];
  archiveCount:number;
  showArchiveEntry:boolean;
}
export interface PangSidebarProjection {
  pinned:ConversationSummaryUi[];
  recent:ConversationSummaryUi[];
  archiveCount:number;
}

// PangDrawer.kt: the recent area is a quick list, not the complete history.
const RECENT_ROWS=8;
function newestFirst(a:ConversationSummaryUi,b:ConversationSummaryUi):number {
  return b.updatedAtMillis-a.updatedAtMillis||(a.id<b.id?-1:a.id>b.id?1:0);
}
function rowsFrom(groups:ConversationDrawerGroup[]):ConversationSummaryUi[] {
  return groups.flatMap(group=>group.items);
}
/** The controller already resolves title/message search across all retained
 * conversations. Never re-filter those matches by archive status or by title only. */
export function projectPangConversationPane(groups:ConversationDrawerGroup[],searchQuery:string,archived:boolean):PangConversationPaneProjection {
  const rows=rowsFrom(groups);
  const archiveCount=rows.filter(row=>row.isArchived===true).length;
  const searching=searchQuery.trim().length>0;
  if(searching||archived){
    const items=(searching?rows:rows.filter(row=>row.isArchived===true)).sort(newestFirst);
    return {sections:items.length?[{key:'flat',header:null,items}]:[],archiveCount,showArchiveEntry:false};
  }
  const sections:PangConversationPaneSection[]=[];
  for(const group of groups){
    const items=group.items.filter(row=>row.isArchived!==true);
    if(items.length>0)sections.push({key:group.id,header:{...group,items},items});
  }
  return {sections,archiveCount,showArchiveEntry:archiveCount>0};
}
/** No archived row appears in the PANG quick sidebar; the all-conversations
 * screen retains its archive entry. Legacy v1 rows have no pin timestamp, so
 * this uses actual stored update order exactly as PangDrawer.kt does. */
export function projectPangSidebar(groups:ConversationDrawerGroup[]):PangSidebarProjection {
  const rows=rowsFrom(groups);
  const visible=rows.filter(row=>row.isArchived!==true).sort(newestFirst);
  return {pinned:visible.filter(row=>row.isPinned),recent:visible.filter(row=>!row.isPinned).slice(0,RECENT_ROWS),
    archiveCount:rows.filter(row=>row.isArchived===true).length};
}

/** Retain complete search and archive counts, but instantiate only the pages
 * reached by the user. A page boundary inside a date group must not repeat
 * its heading, or change older ListItem keys when the next page is appended. */
export function historyPage(source:PangConversationPaneProjection,pages:number):PangConversationPaneProjection{
  const size=EtaMessageDefaults.PageSize;
  let remaining=Math.max(1,Number.isSafeInteger(pages)?pages:1)*size;
  const sections:PangConversationPaneSection[]=[];
  for(const section of source.sections){
    if(!remaining)return {sections,archiveCount:source.archiveCount,showArchiveEntry:false};
    if(section.project&&!section.items.length){sections.push(section);continue;}
    for(let offset=0;offset<section.items.length;){
      if(!remaining)return {sections,archiveCount:source.archiveCount,showArchiveEntry:false};
      const items=section.items.slice(offset,offset+(remaining%size||size));
      const header=!offset&&section.header?{...section.header,items}:null;
      sections.push({...(!offset?section:{}),key:JSON.stringify([section.key,offset]),header,items});
      remaining-=items.length;offset+=items.length;
    }
  }
  return {sections,archiveCount:source.archiveCount,showArchiveEntry:source.showArchiveEntry};
}

/** Calendar days are evaluated in the shell's zone, including DST boundaries. */
export function historySections(groups:ConversationDrawerGroup[],query:string,archived:boolean,
  projects:LocalProject[],context?:PaneDateContext):PangConversationPaneProjection{
  const base=projectPangConversationPane(groups,query,archived);
  if(!context||archived||query.trim())return base;
  const sections:PangConversationPaneSection[]=[];
  const day=(millis:number):number=>{
    const d=context.formatter.calendarDate(millis,context.timeZone);
    return Date.UTC(d.year,d.month-1,d.day)/86400000;
  };
  const today=day(context.now);
  const ages=['today','yesterday','lastWeek','earlier'] as const;
  const pinned:ConversationSummaryUi[]=[],buckets:ConversationSummaryUi[][]=[[],[],[],[]];
  const byProject=new Map<string,ConversationSummaryUi[]>(projects.map(p=>[p.id,[]]));
  for(const row of rowsFrom(groups)){
    if(row.isArchived)continue;
    if(row.isPinned){pinned.push(row);continue;}
    const project=row.projectId?byProject.get(row.projectId):undefined;
    if(project){project.push(row);continue;}
    const age=row.updatedAtMillis>0?today-day(row.updatedAtMillis):0;
    buckets[age<=0?0:age===1?1:age<=7?2:3].push(row);
  }
  if(pinned.length)sections.push({key:'pinned',header:{id:'pins',section:'Pinned',label:'',items:pinned},items:pinned});
  for(const project of projects){
    const items=byProject.get(project.id)||[];
    sections.push({key:'group:'+project.id,header:null,project,count:items.length,items:project.collapsed?[]:items});
  }
  for(let i=0;i<ages.length;i++)if(buckets[i].length)sections.push({key:ages[i],age:ages[i],header:null,items:buckets[i]});
  return {...base,sections};
}
