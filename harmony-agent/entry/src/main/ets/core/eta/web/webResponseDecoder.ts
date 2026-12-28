// Ported from agent/web/WebResponseDecoder.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type DecodeBytes=(bytes:Uint8Array,charset:string,fatal:boolean,stream:boolean)=>string;
export interface WebDecoded {text:string;contentType:string;charset:string;lossy:boolean}
export const WEB_MAX_BYTES=2*1024*1024;
const binaryPrefixes=[[37,80,68,70,45],[137,80,78,71,13,10,26,10],[255,216,255],[71,73,70,56,55,97],
  [71,73,70,56,57,97],[80,75,3,4],[80,75,5,6],[80,75,7,8],[31,139]];
const binaryControls=/[\x00-\x08\x0b\x0e-\x1a\x1c-\x1f]/;
export function guessWebMime(prefix:string):string{
  return /^\s*(?:<!doctype\s+html|<!--|<(?:html|head|body|main|article|script|iframe|h[1-6]|div|font|table|a|style|title|b|br|p)(?=[\s/>]))/i.test(prefix)?
    'text/html':'text/plain';
}
function declaredCharset(raw:string):string{
  return /\bcharset\s*=\s*["']?([^"'\s;/>]+)/i.exec(raw)?.[1]||'';
}
export function decodeWebResponse(bytes:Uint8Array,type:string,truncated:boolean,decode:DecodeBytes,allowXml=false):WebDecoded{
  if(bytes.length>WEB_MAX_BYTES)throw Error('WEB_DECODE_LIMIT');
  const bom=bytes[0]===239&&bytes[1]===187&&bytes[2]===191?'UTF-8':bytes[0]===255&&bytes[1]===254?'UTF-16LE':
    bytes[0]===254&&bytes[1]===255?'UTF-16BE':'';
  const body=bytes.subarray(bom==='UTF-8'?3:bom?2:0),head=body.subarray(0,8192);
  const preview=decode(head,bom||'ISO-8859-1',false,true);
  const declared=type.split(';')[0].trim().toLowerCase();
  if(!declared&&!bom&&(binaryPrefixes.some(signature=>signature.every((byte,i)=>byte===head[i]))||binaryControls.test(preview)))throw Error('BINARY_CONTENT');
  const contentType=declared||guessWebMime(preview);
  if(!contentType.startsWith('text/')&&!['application/json','application/xhtml+xml'].includes(contentType)&&
    !/^application\/.+\+json$/.test(contentType)&&!(allowXml&&['application/xml','application/rss+xml'].includes(contentType)))
    throw Error('UNSUPPORTED_CONTENT_TYPE');
  let charset=bom||declaredCharset(type);
  if(!charset&&contentType==='text/html'){
    const meta=preview.match(/<meta\b[^>]*>/gi)||[];
    const direct=meta.find(tag=>/\scharset\s*=/i.test(tag)&&!(/\bhttp-equiv\s*=/i.test(tag)));
    const http=meta.find(tag=>/\bhttp-equiv\s*=\s*["']?content-type/i.test(tag));
    charset=declaredCharset(direct||http||'');
  }
  charset=(charset||'UTF-8').toUpperCase();
  let text='',lossy=false;
  try{text=decode(body,charset,true,truncated);}
  catch{
    try{text=decode(body,charset,false,truncated);lossy=true;}
    catch{throw Error('UNSUPPORTED_CHARSET');}
  }
  if(binaryControls.test(text))throw Error('BINARY_CONTENT');
  return {text,charset,contentType,lossy};
}
