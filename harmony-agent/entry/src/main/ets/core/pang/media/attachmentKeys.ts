// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/document/DocumentShelf.kt,
// DocumentReader.kt, DocumentTools.kt and agent/media/AgentModelImageEncoder.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export const MAX_IMAGES=8;
const imageExts=['png','jpg','jpeg','webp','heic','heif','gif','bmp'];
const textExts=('txt text log md markdown json jsonl xml html htm yaml yml toml ini conf properties rst tex css js mjs jsx ts tsx vue py go java kt kts rs rb php c h cpp hpp cc cs swift sql sh scala dart gradle lua r bat ps1 zsh m mm ipynb srt vtt csv tsv').split(' ');
const keyPattern=/^([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.[a-z0-9]{1,12})~([^/\\\u0000-\u001f\u007f-\u009f]{1,90})$/;
export function attachmentKey(uuid:string,label:string,photo=false):string {
  const safe=label.split(/[\\/]/).pop()?.replace(/[\u0000-\u001f\u007f-\u009f]/g,'').trim()||'file.bin';
  const original=safe.match(/\.([a-zA-Z0-9]{1,12})$/)?.[1].toLowerCase()||'bin';
  const ext=photo&&!imageExts.includes(original)?'jpg':original==='folder49'?'bin':original;
  const prefix=uuid+'.'+ext+'~';
  const key=prefix+safe.slice(0,Math.min(90,128-prefix.length)).replace(/[\ud800-\udbff]$/,'');
  if(!validAttachment(key))throw Error('附件标识无效');
  return key;
}
export function validAttachment(key:string):boolean{return key.length<=128&&keyPattern.test(key);}
export function attachmentAlias(key:string):string{
  const alias=keyPattern.exec(key)?.[1];
  if(!alias||key.length>128)throw Error('附件标识无效');
  return alias;
}
export function attachmentLabel(key:string):string{return keyPattern.exec(key)?.[2]||'';}
export function attachmentExt(key:string):string{return attachmentAlias(key).slice(37);}
export function isChatImage(key:string):boolean{return validAttachment(key)&&imageExts.includes(attachmentExt(key));}
export function isTextDocument(key:string):boolean{return validAttachment(key)&&textExts.includes(attachmentExt(key));}
export function checkAttachmentKeys(keys:string[]):void{
  if(keys.some(key=>!validAttachment(key))||new Set(keys.map(attachmentAlias)).size!==keys.length)throw Error('附件引用无效');
  if(keys.filter(isChatImage).length>MAX_IMAGES)throw Error('一次最多发送 8 张图片');
}
