// Android LibraryScreen.kt @ bc970716: a retained preview must disappear
// when its original no longer exists. Read only the supplied app snapshot.
import type { ConversationDocument } from '../../conversations';
import { CatalogEntry, LocalPreview, localArtifactCatalog, previewLocalArtifact } from '../../eta/presentation/localArtifactCatalog';

/** Resolve only the exact retained chart/table/approved graphic from the original completed
 * turn. Unlike the full-table path, this does not retain or return its body. */
export function currentGallerySample(document:ConversationDocument|null,selected:CatalogEntry):LocalPreview|null {
  if(!document||!selected?.reference)return null;
  const ref=selected.reference;
  if((ref.kind!=='chart'&&ref.kind!=='table'&&ref.kind!=='graphic')||!Number.isSafeInteger(ref.offset)||ref.offset<0||
    selected.id!==JSON.stringify([ref.conversationId,ref.turnId,ref.offset,ref.kind]))return null;
  const conversations=document.conversations.filter(c=>c.id===ref.conversationId);
  if(conversations.length!==1)return null;
  const conversation=conversations[0],turns=conversation.turns.filter(t=>t.id===ref.turnId);
  if(turns.length!==1||turns[0].status!=='completed')return null;
  const slice:ConversationDocument={version:1,selectedId:conversation.id,conversations:[{...conversation,turns}]};
  const catalog=localArtifactCatalog(slice),entry=catalog.entries.find(e=>e.id===selected.id);
  if(!catalog.complete||!entry||entry.title!==selected.title||entry.time!==selected.time)return null;
  const preview=previewLocalArtifact(slice,entry.reference);
  return preview.kind==='chart'||preview.kind==='table'||preview.kind==='graphic'?preview:null;
}

export function gallerySampleMatches(document:ConversationDocument|null,entry:CatalogEntry,retained:LocalPreview):boolean {
  const current=currentGallerySample(document,entry);
  return current!==null&&current.kind===retained.kind&&JSON.stringify(current)===JSON.stringify(retained);
}
