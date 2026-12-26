// Metadata-only preflight for a user-initiated file picker. This module does not
// open files, use URIs, decode media, upload content, or enter the send runtime.
export type PreviewMime = 'image/png' | 'image/jpeg' | 'image/webp' | 'application/pdf' | 'text/plain' | 'text/markdown' | 'text/csv';
export interface SelectedAttachmentMetadata {
  readonly displayName: string;
  readonly mimeType: string;
  readonly sizeBytes: number;
  // Caller reads only this bounded prefix of the explicitly selected file.
  readonly header: Uint8Array;
}
export interface AttachmentPreviewCandidate {
  readonly id: string;
  readonly displayName: string;
  readonly mimeType: PreviewMime;
  readonly sizeBytes: number;
  readonly status: 'preflight-only';
}
export type SelectionResult = 'accepted' | 'cancelled' | 'rejected' | 'stale';
const MAX_COUNT = 5;
export const ATTACHMENT_MAX_SINGLE_BYTES = 4_000_000; // matches the existing workspace file size cap
const MAX_TOTAL = 12_000_000;
export const ATTACHMENT_PREFIX_BYTES = 512;
function invalid(): never { throw new Error('附件类型、大小或名称不符合本地预检限制。'); }
function checkedName(value: string): string {
  if (typeof value !== 'string' || !value.trim() || value !== value.trim() || value.length > 120 ||
      value.startsWith('.') || /[\\/:\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/.test(value) ||
      value.endsWith('.') || value.includes('\u0000')) return invalid();
  return value;
}
function filenameMime(name: string): PreviewMime {
  const extension = name.slice(name.lastIndexOf('.') + 1).toLowerCase();
  switch (extension) {
    case 'png': return 'image/png';
    case 'jpeg': case 'jpg': return 'image/jpeg';
    case 'webp': return 'image/webp';
    case 'pdf': return 'application/pdf';
    case 'txt': return 'text/plain';
    case 'md': return 'text/markdown';
    case 'csv': return 'text/csv';
    default: return invalid();
  }
}
/** Expected MIME from the extension only; native picker has no verified MIME field.
 * This is never an independent MIME claim; the actual prefix must still pass preflight. */
export function attachmentMimeForName(value: string): PreviewMime | undefined {
  try {
    const name=checkedName(value);
    return name.includes('.') ? filenameMime(name) : undefined;
  } catch (_) { return undefined; }
}

function prefix(h: Uint8Array, offset: number, bytes: number[]): boolean {
  return h.length >= offset + bytes.length && bytes.every((b, i) => h[offset+i] === b);
}
function ascii(h: Uint8Array, offset: number, value: string): boolean {
  return h.length >= offset + value.length && Array.from(value).every((c, i) => h[offset+i] === c.charCodeAt(0));
}
function big(h: Uint8Array, offset: number): number {
  return h[offset] * 16777216 + h[offset+1] * 65536 + h[offset+2] * 256 + h[offset+3];
}
function little(h: Uint8Array, offset: number): number {
  return h[offset] + h[offset+1] * 256 + h[offset+2] * 65536 + h[offset+3] * 16777216;
}
function matchesPrefix(mime: PreviewMime, h: Uint8Array, size: number): boolean {
  switch (mime) {
    case 'image/png': {
      if (h.length < 24 || !prefix(h,0,[137,80,78,71,13,10,26,10]) || big(h,8)!==13 || !ascii(h,12,'IHDR')) return false;
      const w=big(h,16), z=big(h,20);
      return w>0 && z>0 && w<=8192 && z<=8192 && w*z<=32_000_000;
    }
    case 'image/jpeg': return prefix(h,0,[255,216,255]) && size>=4;
    case 'image/webp': return h.length>=16 && ascii(h,0,'RIFF') && little(h,4)+8===size &&
      ascii(h,8,'WEBP') && (ascii(h,12,'VP8 ') || ascii(h,12,'VP8L') || ascii(h,12,'VP8X'));
    case 'application/pdf': return h.length>=8 && (ascii(h,0,'%PDF-1.') || ascii(h,0,'%PDF-2.')) && h[7]>=48 && h[7]<=57;
    default: {
      // Text prefix excludes binary control bytes; UTF-8 can be partial at a
      // prefix boundary, and complete decoding is intentionally NOT attempted.
      if (h.length===0) return false;
      return !h.some(b => b < 32 && b !== 9 && b !== 10 && b !== 13 || b === 127);
    }
  }
}
function checkedCandidate(item: SelectedAttachmentMetadata, id: string): AttachmentPreviewCandidate {
  const name=checkedName(item.displayName);
  if (!name.includes('.')) return invalid();
  const mime=filenameMime(name);
  if (item.mimeType.toLowerCase()!==mime || !Number.isSafeInteger(item.sizeBytes) || item.sizeBytes<=0 ||
      item.sizeBytes>ATTACHMENT_MAX_SINGLE_BYTES || !(item.header instanceof Uint8Array) ||
      item.header.length!==Math.min(item.sizeBytes, ATTACHMENT_PREFIX_BYTES) ||
      !matchesPrefix(mime,item.header,item.sizeBytes)) return invalid();
  // A candidate deliberately carries neither the header nor the file location.
  return Object.freeze({id,displayName:name,mimeType:mime,sizeBytes:item.sizeBytes,status:'preflight-only'});
}
export class AttachmentPreviewSelection {
  private sequence=0;
  private pending: number | undefined;
  private candidates: AttachmentPreviewCandidate[]=[];
  // Called exactly once on explicit selection action; stale picker completion
  // cannot attach a file to a different draft or resurrect a cancelled choice.
  begin(): number {
    this.clear();
    this.pending=this.sequence;
    return this.sequence;
  }
  complete(generation: number, selected: readonly SelectedAttachmentMetadata[]): SelectionResult {
    if (this.pending!==generation) return 'stale';
    this.pending=undefined;
    this.candidates=[];
    if (selected.length===0) return 'cancelled';
    if (selected.length>MAX_COUNT) return 'rejected';
    try {
      const candidates: AttachmentPreviewCandidate[]=[];
      let bytes=0, images=0;
      for (const [index,item] of selected.entries()) {
        const candidate=checkedCandidate(item,'local-preview-'+generation+'-'+index);
        bytes+=candidate.sizeBytes;
        if (candidate.mimeType.startsWith('image/')) images++;
        // Existing downstream chat is limited to two images. This is still a
        // preview only and does not call or imply compatibility with that send path.
        if(bytes>MAX_TOTAL || images>2) return 'rejected';
        candidates.push(candidate);
      }
      this.candidates=candidates;
      return 'accepted';
    } catch (_) { return 'rejected'; }
  }
  snapshot(): readonly AttachmentPreviewCandidate[] { return Object.freeze(this.candidates.slice()); }
  remove(id: string): void { this.candidates=this.candidates.filter(candidate=>candidate.id!==id); }
  clear(): void { this.sequence++; this.pending=undefined; this.candidates=[]; }
}
