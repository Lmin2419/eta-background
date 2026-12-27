// PANG Harmony: bounded writes to one already-selected local Markdown document.
// No path, picker, network, sharing or permission handling belongs in this pure byte helper.
export const MARKDOWN_EXPORT_CHUNK_BYTES=64*1024;
export async function writeMarkdownBytes(bytes:Uint8Array,write:(chunk:Uint8Array)=>Promise<number>,failureMessage:string):Promise<void>{
  let offset=0;
  while(offset<bytes.byteLength){
    const chunk=bytes.slice(offset,Math.min(bytes.byteLength,offset+MARKDOWN_EXPORT_CHUNK_BYTES));
    const written=await write(chunk);
    if(!Number.isInteger(written)||written<=0||written>chunk.byteLength)throw new Error(failureMessage);
    offset+=written;
  }
}

export const MARKDOWN_EXPORT_MAX_BYTES=8*1024*1024;
/** Prepare a snapshot before opening any picker. UTF-16 units are a safe
 * lower bound for UTF-8 bytes, so reject obviously oversized text before
 * encoding, require the exact byte limit afterward, and keep platform
 * encoding error details out of the caller's diagnostic message. */
export function prepareMarkdownExportBytes(markdown:string,encode:(text:string)=>Uint8Array,failureMessage:string):Uint8Array{
  if(markdown.length===0||markdown.length>MARKDOWN_EXPORT_MAX_BYTES)throw Error(failureMessage);
  try{
    const bytes=encode(markdown);
    if(bytes.byteLength===0||bytes.byteLength>MARKDOWN_EXPORT_MAX_BYTES)throw Error(failureMessage);
    return bytes;
  }catch(_){throw Error(failureMessage);}
}
export interface MarkdownDestinationState { size:number; regular:boolean }
export interface MarkdownDestination {
  stat:()=>Promise<MarkdownDestinationState>;
  write:(chunk:Uint8Array)=>Promise<number>;
  flush:()=>Promise<void>;
}
/** Only the single local Documents URI returned by the system picker is accepted.
 * No URI construction, conversion to a path, external provider, upload or storage scan. */
export function selectedMarkdownDocument(uris:readonly string[]):string|null{
  if(uris.length===0)return null;
  if(uris.length!==1||!/^file:\/\/docs\/[^?#\u0000-\u0020]+\.md$/i.test(uris[0]))throw Error('Invalid local Markdown destination');
  return uris[0];
}

/** Same opened FD before and after writing. No create, truncate, retry or deletion.
 * The picker precreates the empty file; stat/write is not an atomic ownership proof,
 * so a concurrent writer can still race it. Report incomplete writes; never clean up
 * a user-selected URI whose ownership cannot be proven. */
export async function writeVerifiedMarkdown(bytes:Uint8Array,destination:MarkdownDestination,failureMessage:string):Promise<void>{
  if(bytes.byteLength===0||bytes.byteLength>MARKDOWN_EXPORT_MAX_BYTES)throw Error(failureMessage);
  const before=await destination.stat();
  if(!before.regular||before.size!==0)throw Error(failureMessage);
  await writeMarkdownBytes(bytes,destination.write,failureMessage);
  await destination.flush();
  const after=await destination.stat();
  if(!after.regular||after.size!==bytes.byteLength)throw Error(failureMessage);
}
