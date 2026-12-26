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
