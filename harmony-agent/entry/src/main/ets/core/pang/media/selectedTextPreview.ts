// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/document/DocumentReader.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Read-only bounded TXT/Markdown local preview subset. The caller must already hold an
// explicit local selection and its complete byte buffer; no URI, filesystem or send path.
import { AttachmentPreviewCandidate, AttachmentPreviewSelection, ATTACHMENT_PREFIX_BYTES } from '../../attachment/selectedAttachmentPreview';

export interface SelectedTextBytes {
  candidate:AttachmentPreviewCandidate;
  bytes:Uint8Array;
}
export interface LocalTextSlice {
  readonly displayName:string;
  readonly count:number;
  readonly text:string;
  readonly outline:readonly string[];
  readonly more:boolean;
}

/** Strict complete UTF-8 only, bounded to the already-authorized prefix size.
 * Reject incomplete buffers rather than pretending the prefix is a full document.
 */
export interface LocalTextPage { readonly first:number; readonly slice:LocalTextSlice; }
export const LOCAL_TEXT_PAGE_LINES=100;
// Android DocumentPreview.kt asks DocumentReader for a 16,000-character excerpt.
// The complete-file product presentation uses a conservative byte bound within
// that budget, independently of the existing 512-byte fixture contract.
export const PRODUCT_TEXT_MAX_BYTES=16000;

/** The prepared pages contain only the already-selected literal display text.
 * No byte buffer, URI or path remains in the page receipt. */
function prepareTextPagesWithin(input:SelectedTextBytes,maxBytes:number):readonly LocalTextPage[]|null {
  if(!input)return null;
  const c=input.candidate,b=input.bytes;
  if(!c||!c.id||c.status!=='preflight-only'||!['text/plain','text/markdown'].includes(c.mimeType)||
    !(b instanceof Uint8Array)||b.length!==c.sizeBytes||b.length>maxBytes||b.length===0)return null;
  const copy=new Uint8Array(b.length);copy.set(b);
  try {
    const preflight=new AttachmentPreviewSelection(),generation=preflight.begin();
    if(preflight.complete(generation,[{displayName:c.displayName,mimeType:c.mimeType,sizeBytes:c.sizeBytes,header:copy.slice(0,ATTACHMENT_PREFIX_BYTES)}])!=='accepted')return null;
    let source:string;
    // decodeURIComponent rejects overlong sequences, malformed surrogates and truncated UTF-8.
    try{source=decodeURIComponent(Array.from(copy,v=>'%'+v.toString(16).padStart(2,'0')).join(''));}catch(_){return null;}
    if(source.charCodeAt(0)===0xfeff)source=source.slice(1);
    if(/[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/.test(source))return null;
    const lines=source.split(/\r\n|\n|\r/);
    // Android increments line numbers once per line ending but does not add an empty line at EOF.
    if(lines[lines.length-1]==='')lines.pop();
    if(lines.length===0)return null;
    const outline:string[]=[];
    for(let n=0;n<lines.length&&outline.length<24;n++){
      const line=lines[n];
      if(line.startsWith('# ')||line.startsWith('## ')){
        let heading=line.trim().slice(0,96);
        if(/[\ud800-\udbff]$/.test(heading))heading=heading.slice(0,-1);
        outline.push((n+1)+' '+heading);
      }
    }
    const pages:LocalTextPage[]=[];
    const fixedOutline=Object.freeze(outline);
    for(let start=0;start<lines.length;start+=LOCAL_TEXT_PAGE_LINES){
      const text=lines.slice(start,start+LOCAL_TEXT_PAGE_LINES).map((line,i)=>'L'+(start+i+1)+' '+line).join('\n').trimEnd();
      const slice:LocalTextSlice=Object.freeze({displayName:c.displayName,count:lines.length,text,outline:fixedOutline,more:start+LOCAL_TEXT_PAGE_LINES<lines.length});
      pages.push(Object.freeze({first:start+1,slice}));
    }
    return Object.freeze(pages);
  }finally{copy.fill(0);}
}

/** Preserve the existing bounded fixture and preview contract. */
export function prepareSelectedTextPages(input:SelectedTextBytes):readonly LocalTextPage[]|null {
  return prepareTextPagesWithin(input,ATTACHMENT_PREFIX_BYTES);
}
/** A complete selected file, bounded to the product preview budget. */
export function prepareProductSelectedTextPages(input:SelectedTextBytes):readonly LocalTextPage[]|null {
  return prepareTextPagesWithin(input,PRODUCT_TEXT_MAX_BYTES);
}

/** Preserve the initial preview contract for existing callers. */
export function prepareSelectedText(input:SelectedTextBytes):LocalTextSlice|null {
  return prepareSelectedTextPages(input)?.[0].slice??null;
}
