// Android LibraryScreen.kt @ bc970716: title search, Web includes graphics,
// local calendar grouping and responsive columns. Only already-loaded local catalog.
import type { ConversationDocument } from '../../conversations';
import { CatalogEntry, CatalogResult, LocalPreview, selectedLibraryCards, previewLocalArtifact } from '../../eta/presentation/localArtifactCatalog';
import { GALLERY_PAGE_SIZE } from '../../eta/presentation/localGalleryView';
import { SelectedCsvArtifact, openSelectedCsvArtifact } from './selectedCsvArtifact';
export type LibraryFilter = 'all'|'web'|'chart'|'table'|'image'|'file';
export interface LibraryDay { key: string; time: number|null; rows: CatalogEntry[][] }
export interface LibraryGallery { groups: LibraryDay[]; total: number; more: boolean; complete: boolean }
export interface LocalLibrarySelection { entry: CatalogEntry; preview: LocalPreview; fullTable: SelectedCsvArtifact|null }
export function libraryColumns(width: number): number { return !Number.isFinite(width)||width<300?1:width>=680?3:2; }
/** ArkUI ForEach reuses an existing subtree by its key. The semantic date and
 * entry IDs remain stable; renderer keys change only when visible row metadata
 * or column membership changes, so a filter cannot keep an old captured row. */
export function libraryRowRenderKey(row:readonly CatalogEntry[]):string {
  return JSON.stringify(row.map(e=>e.versions||e.asset?
    [e.id,e.title,e.time,e.asset,e.versions?.map(v=>[v.id,v.title,v.time,v.graphicPreview])]:
    e.graphicPreview===true?[e.id,e.title,e.time,true]:[e.id,e.title,e.time]));
}
export function libraryDayRenderKey(day:LibraryDay):string {
  return JSON.stringify([day.key,day.rows.map(row=>libraryRowRenderKey(row))]);
}
function dateKey(time:number):string {
  if(!Number.isSafeInteger(time)||!Number.isFinite(new Date(time).getTime())||time<0)return 'unknown';
  const date=new Date(time);return String(date.getFullYear())+'-'+String(date.getMonth()+1)+'-'+String(date.getDate());
}
export function projectLocalLibrary(catalog:CatalogResult,query:string,filter:LibraryFilter,pages:number,width:number):LibraryGallery {
  const term=query.trim().toLowerCase();
  const entries=catalog.entries.filter(e=>(filter==='all'||(filter==='web'&&(e.reference.kind==='page'||e.reference.kind==='graphic'))||e.reference.kind===filter)&&(!term||e.title.toLowerCase().includes(term)))
    .sort((a,b)=>{const av=dateKey(a.time)==='unknown'?-1:a.time,bv=dateKey(b.time)==='unknown'?-1:b.time;return bv-av||a.id.localeCompare(b.id);});
  const count=Math.max(1,Number.isFinite(pages)?Math.floor(pages):1)*GALLERY_PAGE_SIZE;
  const columns=libraryColumns(width);const groups:LibraryDay[]=[];
  for(const entry of entries.slice(0,count)){
    const key=dateKey(entry.time);let group=groups[groups.length-1];
    if(!group||group.key!==key){group={key,time:key==='unknown'?null:entry.time,rows:[]};groups.push(group);}
    let row=group.rows[group.rows.length-1];if(!row||row.length>=columns){row=[];group.rows.push(row);}row.push(entry);
  }
  return {groups,total:entries.length,more:entries.length>count,complete:catalog.complete};
}
/** Re-resolve a user's explicit row against only its current stored turn. No execution,
 * reads, navigation, or retained artifact body from an earlier snapshot. */
export function resolveLibrarySelection(document:ConversationDocument|null,selected:CatalogEntry):LocalLibrarySelection|null {
  if(!document||!selected?.reference)return null;const ref=selected.reference;
  if(!Number.isSafeInteger(ref.offset)||ref.offset<0||selected.id!==JSON.stringify([ref.conversationId,ref.turnId,ref.offset,ref.kind]))return null;
  const conversations=document.conversations.filter(c=>c.id===ref.conversationId);if(conversations.length!==1)return null;
  const conversation=conversations[0],turns=conversation.turns.filter(t=>t.id===ref.turnId);if(turns.length!==1||turns[0].status!=='completed')return null;
  const slice:ConversationDocument={version:1,selectedId:conversation.id,conversations:[{...conversation,turns}]};
  const current=selectedLibraryCards(slice),entry=current.entries.find(e=>e.id===selected.id);
  if(!current.complete||!entry||entry.title!==selected.title||entry.time!==selected.time)return null;
  const preview=previewLocalArtifact(slice,entry.reference);if(preview.kind==='missing')return null;
  return {entry,preview,fullTable:ref.kind==='table'?openSelectedCsvArtifact(conversation,entry):null};
}
