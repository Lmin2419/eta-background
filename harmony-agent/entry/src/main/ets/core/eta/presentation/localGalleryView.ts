import type { ConversationDocument, ConversationRepository } from '../../conversations';
import { CatalogResult, CatalogEntry, ArtifactKind, localArtifactCatalog, selectedLibraryCards, filterLocalArtifacts, previewLocalArtifact } from './localArtifactCatalog';

export interface GalleryView {
  entries: CatalogEntry[];
  total: number;
  more: boolean;
  complete: boolean;
}

export const GALLERY_PAGE_SIZE = 40;

/** Explicitly project the already loaded app repository. No separate read, load, or index. */
export function readLocalGallery(repository: Pick<ConversationRepository, 'snapshot'>): CatalogResult {
  return localArtifactCatalog(repository.snapshot());
}

export function localGalleryView(catalog: CatalogResult, query: string, kind: ArtifactKind | null, pages: number): GalleryView {
  const matches = filterLocalArtifacts(catalog.entries, query, kind);
  const count = Math.max(1, Number.isFinite(pages) ? Math.floor(pages) : 1) * GALLERY_PAGE_SIZE;
  return {entries: matches.slice(0,count), total:matches.length, more:matches.length>count, complete:catalog.complete};
}

/** Return only an existing local conversation identity; no artifact is opened/executed. */
export function localGallerySourceId(document: ConversationDocument, entry: CatalogEntry): string | null {
  if(!entry?.reference)return null;
  const ref=entry.reference;
  if(!Number.isSafeInteger(ref.offset)||ref.offset<0||entry.id!==JSON.stringify([ref.conversationId,ref.turnId,ref.offset,ref.kind]))return null;
  const conversations=document.conversations.filter(c=>c.id===ref.conversationId);
  if(conversations.length!==1)return null;
  const source=conversations[0],turns=source.turns.filter(t=>t.id===ref.turnId);
  if(turns.length!==1||turns[0].status!=='completed')return null;
  const exact:ConversationDocument={version:1,selectedId:source.id,conversations:[{...source,turns}]};
  const catalog=selectedLibraryCards(exact),current=catalog.entries.find(row=>row.id===entry.id);
  if(!catalog.complete||!current||current.title!==entry.title||current.time!==entry.time)return null;
  return previewLocalArtifact(exact,current.reference).kind==='missing'?null:source.id;
}
