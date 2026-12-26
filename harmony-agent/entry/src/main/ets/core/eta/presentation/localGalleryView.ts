import type { ConversationDocument, ConversationRepository } from '../../conversations';
import { CatalogResult, CatalogEntry, ArtifactKind, localArtifactCatalog, filterLocalArtifacts, previewLocalArtifact } from './localArtifactCatalog';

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
  const count = Math.max(1, Math.min(50, Number.isFinite(pages) ? Math.floor(pages) : 1)) * GALLERY_PAGE_SIZE;
  return {entries: matches.slice(0,count), total:matches.length, more:matches.length>count, complete:catalog.complete};
}

/** Return only an existing local conversation identity; no artifact is opened/executed. */
export function localGallerySourceId(document: ConversationDocument, entry: CatalogEntry): string | null {
  if (previewLocalArtifact(document,entry.reference).kind === 'missing') return null;
  return entry.reference.conversationId;
}
