// Android LibraryScreen/LibraryIndex @ bc970716: local conversation dates and
// responsive gallery grid, without changing a catalog entry's source identity.
import type { ConversationDocument } from '../../conversations';
import type { ArtifactKind, CatalogEntry, CatalogResult } from '../../eta/presentation/localArtifactCatalog';
import { localGalleryView } from '../../eta/presentation/localGalleryView';
import { libraryColumns, libraryRowRenderKey } from './localLibraryGallery';
export type GalleryDisplayFilter = ArtifactKind | 'web' | 'image' | 'file' | null;
export interface GalleryConversationDate { id:string; updatedAt:number|null }
export interface GalleryDisplayRow { entries:CatalogEntry[]; columns:number; selected:boolean }
export interface GalleryDisplayDay { key:string; time:number|null; rows:GalleryDisplayRow[] }
export interface GalleryDisplayLayout { days:GalleryDisplayDay[]; total:number; more:boolean; complete:boolean }
function actualTime(time:number|null):number|null {
  return time!==null&&Number.isSafeInteger(time)&&time>=0&&Number.isFinite(new Date(time).getTime())?time:null;
}
/** Project only already-loaded conversation metadata; never use a turn timestamp
 * as a missing conversation date or modify the exact artifact reference/time. */
export function galleryConversationDates(document:ConversationDocument|null):GalleryConversationDate[] {
  return document?document.conversations.map(c=>({id:c.id,updatedAt:actualTime(c.updatedAt)})):[];
}
function dayKey(time:number|null):string {
  if(time===null)return 'unknown';const d=new Date(time);return `${d.getFullYear()}-${d.getMonth()+1}-${d.getDate()}`;
}
/** Same existing search/filter/page contract. Date ordering uses real conversation
 * updatedAt before paging; an expanded selected sample occupies the entire row. */
export function galleryDisplayLayout(catalog:CatalogResult,dates:readonly GalleryConversationDate[],query:string,kind:GalleryDisplayFilter,pages:number,width:number,selectedId:string):GalleryDisplayLayout {
  const byId=new Map<string,number|null>();
  for(const date of dates){byId.set(date.id,byId.has(date.id)?null:actualTime(date.updatedAt));}
  const dateOf=(entry:CatalogEntry):number|null=>byId.get(entry.reference.conversationId)??null;
  const sorted=[...catalog.entries].sort((a,b)=>(dateOf(b)??-1)-(dateOf(a)??-1));
  // Android LibraryScreen's Web includes graphics. Image/File are only
  // filters of this existing text-artifact catalog, not file-system scans.
  const broadFilter=kind==='web'||kind==='image'||kind==='file';
  const candidates=kind==='web'?sorted.filter(entry=>entry.reference.kind==='page'||entry.reference.kind==='graphic'):
    kind==='image'||kind==='file'?[]:sorted;
  const view=localGalleryView({entries:candidates,complete:catalog.complete},query,broadFilter?null:kind as ArtifactKind|null,pages);
  const columns=libraryColumns(width),days:GalleryDisplayDay[]=[];
  for(const entry of view.entries){
    const time=dateOf(entry),key=dayKey(time);let day=days[days.length-1];
    if(!day||day.key!==key){day={key,time,rows:[]};days.push(day);}
    const selected=entry.id===selectedId&&(entry.reference.kind==='chart'||entry.reference.kind==='table'||entry.graphicPreview===true);
    if(selected){day.rows.push({entries:[entry],columns,selected:true});continue;}
    let row=day.rows[day.rows.length-1];
    if(!row||row.selected||row.entries.length>=columns){row={entries:[],columns,selected:false};day.rows.push(row);}
    row.entries.push(entry);
  }
  return {days,total:view.total,more:view.more,complete:view.complete};
}
/** Keep semantic date/source ids stable; rebuild only affected ordered membership
 * and layout shape, so ForEach never retains an old selected/filter/width row. */
export function galleryDisplayRowKey(row:GalleryDisplayRow):string {
  return JSON.stringify([row.columns,row.selected,libraryRowRenderKey(row.entries)]);
}
export function galleryDisplayDayKey(day:GalleryDisplayDay):string {
  return JSON.stringify([day.key,day.time,day.rows.map(galleryDisplayRowKey)]);
}
