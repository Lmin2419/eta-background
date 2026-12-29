// Ported from PANG app/src/main/kotlin/io/github/mangi/eta/ui/artifact/{Artifact,Chart}.kt
// and data/library/{LibraryIndex,LibraryPreview}.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Harmony adapter for committed, explicitly supplied app-local conversation snapshots only.
// No storage discovery, URL/file reads, HTML/SVG execution, model calls, or publication.
import type { ConversationDocument, Conversation, ChatTurn } from '../../conversations';
import { fenceMarker, sourceLines } from '../markdown/sourceLines';
import { parseStaticGraphic, StaticGraphic } from '../../pang/data/staticGraphic';

export type ArtifactKind = 'page' | 'graphic' | 'chart' | 'table' | 'image' | 'file';
export type ChartKind = 'bar' | 'line' | 'area' | 'share' | 'number';
export interface ChartMark { label: string; value: number }
export interface LocalChart { kind: ChartKind; title: string; points: ChartMark[] }
export interface ArtifactReference { conversationId: string; turnId: string; offset: number; kind: ArtifactKind }
export interface CatalogEntry { id: string; reference: ArtifactReference; title: string; time: number; graphicPreview?:boolean;asset?:string;versions?:CatalogEntry[] }
export interface CatalogResult { entries: CatalogEntry[]; complete: boolean }
export type LocalPreview =
  | { kind: 'chart'; chart: LocalChart }
  | { kind: 'table'; rows: string[][]; hasMore: boolean }
  | { kind: 'graphic'; graphic: StaticGraphic }
  | { kind: 'openOriginal' }
  | { kind: 'missing' };

// Keep the bounded, synchronous preview API for lightweight callers. The
// production library uses the incremental scanner and Android's card budget.
const MAX_CARD_MESSAGE=660_000;
const MAX_MESSAGE = 32_000;
const MAX_CATALOG_CHARS = 2_000_000;
const MAX_ITEMS = 2_000;
const MAX_CHART = 24_000;
const MAX_ARTIFACT_BODY=320_000;

interface ClosedFence { offset: number; language: string; body: string }
interface Candidate { offset: number; kind: ArtifactKind; title: string; preview: LocalPreview; graphicPreview?:boolean }

function safeTitle(value: string): string {
  return value.replace(/[\u0000-\u001f\u007f]+/g, ' ').trim().slice(0, 64);
}
function closedFences(text: string): ClosedFence[] {
  const result: ClosedFence[] = [];
  const lines = sourceLines(text);
  for (let i = 0; i < lines.length; i++) {
    const marker = fenceMarker(lines[i].text);
    if (!marker) continue;
    const opening = lines[i];
    const indent = opening.text.length - opening.text.trimStart().length;
    const info = opening.text.trimStart().slice(marker.length).trim();
    const language = info.split(/\s+/,1)[0].toLowerCase();
    const body: string[] = [];
    let closed = false;
    while (++i < lines.length) {
      const next = fenceMarker(lines[i].text);
      if (next && next.marker === marker.marker && next.length >= marker.length && next.isClosing) {
        closed = true;
        break;
      }
      body.push(lines[i].text);
    }
    // Conservative Harmony subset: only explicit, unindented, closed top-level fences.
    // Ignore all nested fences and ordinary source-code fences, even if they contain
    // a string which happens to look like an artifact.
    if (closed && indent === 0 && ['html','htm','svg','chart','csv','tsv'].includes(language))
      result.push({ offset: opening.start, language, body: body.join('\n') });
  }
  return result;
}

function chartDepthAllowed(text: string): boolean {
  let depth = 0; let quoted = false; let escaped = false;
  for (const c of text) {
    if (quoted) {
      if (escaped) escaped = false;
      else if (c === '\\') escaped = true;
      else if (c === '"') quoted = false;
    } else if (c === '"') quoted = true;
    else if (c === '[' || c === '{') { if (++depth > 6) return false; }
    else if (c === ']' || c === '}') { if (--depth < 0) return false; }
  }
  return !quoted && depth === 0;
}

function record(value: unknown): value is Record<string, unknown> {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

export function parseLocalChart(text: string): LocalChart | null {
  if (text.length > MAX_CHART || !chartDepthAllowed(text)) return null;
  let raw: unknown;
  try { raw = JSON.parse(text); } catch (_) { return null; }
  if (!record(raw) || Object.keys(raw).some(key => !['kind','title','data'].includes(key)) ||
      typeof raw.kind !== 'string' || (raw.title !== undefined && typeof raw.title !== 'string')) return null;
  const kind = raw.kind.toLowerCase() as ChartKind;
  if (!['bar','line','area','share','number'].includes(kind) || !Array.isArray(raw.data) ||
      raw.data.length < 1 || raw.data.length > 256 || (kind === 'number' && raw.data.length !== 1)) return null;
  const points: ChartMark[] = [];
  for (const pair of raw.data) {
    if (!Array.isArray(pair) || pair.length !== 2 || typeof pair[0] !== 'string' || typeof pair[1] !== 'number') return null;
    const label = pair[0].trim(); const value = pair[1];
    if (!label || label.length > 80 || !Number.isFinite(value) || Math.abs(value) > 1e15 ||
        (kind === 'share' && value < 0)) return null;
    points.push({ label, value });
  }
  if (kind === 'share' && !points.some(mark => mark.value > 0)) return null;
  // Preserve all validated marks; no fake geometry or invented bucket label.
  // A future renderer may show a limited sample, with its own explicit count.
  return { kind, title: safeTitle(typeof raw.title === 'string' ? raw.title : ''), points };
}

interface TableSample { title: string; rows: string[][]; hasMore: boolean }
function tableSample(body: string, separator: string): TableSample | null {
  const text = body.replace(/^[\r\n]+|[\r\n]+$/g,'');
  const rows: string[][] = [];
  let first: string[] = []; let cell = ''; let count = 0; let columns = 0;
  let quoted = false; let closedQuote = false;
  const finishCell = (): boolean => {
    ++columns;
    if (count < 4 && columns <= 3) first.push(cell.slice(0, 72));
    cell = ''; closedQuote = false; return true;
  };
  const finishRow = (): boolean => {
    if (!finishCell() || columns < 2) return false;
    ++count;
    if (count <= 4) rows.push(first);
    first = []; columns = 0; return true;
  };
  for (let i=0; i<text.length; i++) {
    const c=text[i];
    if (quoted) {
      if (c === '"') {
        if (text[i+1] === '"') { cell += '"'; i++; }
        else { quoted = false; closedQuote = true; }
      } else cell += c;
      continue;
    }
    if (c === separator) { if (!finishCell()) return null; continue; }
    if (c === '\n' || c === '\r') {
      if (c==='\r' && text[i+1]==='\n') i++;
      if (!finishRow()) return null;
      continue;
    }
    if (closedQuote) return null;
    if (c === '"') {
      if (cell.length) return null;
      quoted = true;
    } else cell += c;
  }
  if (quoted || !finishRow() || count < 9) return null;
  return { title: safeTitle(rows[0].join(' · ')), rows, hasMore: count > rows.length };
}

function candidates(reply: string,selectedGraphicOffset?:number): Candidate[] {
  if (!reply || reply.length > MAX_CARD_MESSAGE) return [];
  const result: Candidate[] = [];
  for (const fence of closedFences(reply)) {
    if(fence.body.length>MAX_ARTIFACT_BODY)continue;
    const body = fence.body.trim();
    if (!body) continue;
    switch (fence.language) {
      case 'html': case 'htm': {
        if (!/^\s*(?:<!doctype\s+html\s*>\s*)?<html(?:\s|>)/i.test(body) || !/<\/html>$/i.test(body)) break;
        const heading = /<title\b[^>]*>([^<]{1,180})<\/title\s*>/i.exec(body);
        result.push({ offset:fence.offset, kind:'page', title:safeTitle(heading?.[1] ?? ''), preview:{kind:'openOriginal'} });
        break;
      }
      case 'svg': {
        if (!/^<svg(?:\s|>)/i.test(body) || !/<\/svg>$/i.test(body)) break;
        // The catalog retains just an eligibility flag. Numeric geometry is
        // released only when the caller explicitly resolves this current offset.
        const graphic=parseStaticGraphic(fence.body.replace(/^[ \t\r\n]+|[ \t\r\n]+$/g,''));
        const row:Candidate={offset:fence.offset,kind:'graphic',title:'',preview:
          graphic&&selectedGraphicOffset===fence.offset?{kind:'graphic',graphic}:{kind:'openOriginal'}};
        if(graphic)row.graphicPreview=true;
        result.push(row);
        break;
      }
      case 'chart': {
        const chart=parseLocalChart(body);
        if (chart) result.push({ offset:fence.offset, kind:'chart', title:chart.title, preview:{kind:'chart',chart} });
        break;
      }
      case 'csv': case 'tsv': {
        const table=tableSample(fence.body, fence.language==='tsv'?'\t':',');
        if (table) result.push({ offset:fence.offset, kind:'table', title:table.title,
          preview:{kind:'table',rows:table.rows,hasMore:table.hasMore} });
        break;
      }
    }
  }
  return result;
}
function completed(turn: ChatTurn): boolean { return turn.status === 'completed'; }
function idFor(reference: ArtifactReference): string {
  return JSON.stringify([reference.conversationId,reference.turnId,reference.offset,reference.kind]);
}
function entriesFor(conversation: Conversation, turn: ChatTurn): CatalogEntry[] {
  return candidates(turn.reply).map(candidate => {
    const reference: ArtifactReference = { conversationId:conversation.id,turnId:turn.id,offset:candidate.offset,kind:candidate.kind };
    const entry:CatalogEntry={id:idFor(reference),reference,title:candidate.title,time:turn.endedAt??turn.startedAt};
    if(candidate.graphicPreview)entry.graphicPreview=true;
    return entry;
  });
}
export function libraryCardsForTurn(conversation:Conversation,turn:ChatTurn):CatalogEntry[]{
  if(!completed(turn)||turn.deletedAssistant||!turn.reply||turn.reply.length>MAX_CARD_MESSAGE||
     !turn.reply.includes('```')&&!turn.reply.includes('~~~'))return [];
  return entriesFor(conversation,turn);
}
export function selectedLibraryCards(doc:ConversationDocument):CatalogResult{
  const conversation=doc.conversations[0];
  if(doc.conversations.length!==1||conversation.turns.length!==1)return {entries:[],complete:false};
  return {entries:libraryCardsForTurn(conversation,conversation.turns[0]),complete:true};
}
/** Pure, transient metadata projection. Caller owns the already-loaded snapshot;
 * no background scanning, separate persistent index, or copy of artifact bodies. */
export function localArtifactCatalog(document: ConversationDocument): CatalogResult {
  let chars=0;
  const entries: CatalogEntry[]=[];
  const sorted=[...document.conversations].sort((a,b)=>b.updatedAt-a.updatedAt);
  function finish(complete: boolean): CatalogResult {
    entries.sort((a,b)=>b.time-a.time || a.id.localeCompare(b.id));
    return {entries, complete};
  }
  for (const conversation of sorted) {
    for (let i=conversation.turns.length-1; i>=0; i--) {
      const turn=conversation.turns[i];
      if (!completed(turn)) continue;
      chars+=turn.reply.length;
      if (chars>MAX_CATALOG_CHARS || turn.reply.length>MAX_MESSAGE) return finish(false);
      for (const entry of entriesFor(conversation,turn)) {
        if (entries.length>=MAX_ITEMS) return finish(false);
        entries.push(entry);
      }
    }
  }
  return finish(true);
}
/** Only title search and the explicit type filter, never free-text scanning of body or request. */
export function filterLocalArtifacts(entries: readonly CatalogEntry[], query: string, kind: ArtifactKind | null): CatalogEntry[] {
  const term=query.trim().toLocaleLowerCase();
  return entries.filter(entry=>(kind===null||entry.reference.kind===kind)&&(!term||entry.title.toLocaleLowerCase().includes(term)));
}
/** Resolves an explicit reference against a current snapshot; removed/stopped sources vanish.
 * Local text and bounded numeric geometry only. Other web/graphic references remain open original. */
export function previewLocalArtifact(document: ConversationDocument, reference: ArtifactReference): LocalPreview {
  const conversation=document.conversations.find(item=>item.id===reference.conversationId);
  const turn=conversation?.turns.find(item=>item.id===reference.turnId);
  if (!turn||!completed(turn)) return {kind:'missing'};
  const candidate=candidates(turn.reply,reference.kind==='graphic'?reference.offset:undefined).find(item=>item.offset===reference.offset && item.kind===reference.kind);
  return candidate?.preview??{kind:'missing'};
}
