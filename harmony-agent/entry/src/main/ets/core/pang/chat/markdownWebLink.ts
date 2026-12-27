// User-initiated Markdown web-link handoff only. This performs no URL retrieval.
// Android reference: app/src/main/kotlin/io/github/mangi/eta/ui/markdown/MarkdownInline.kt @ bc970716.
// A separate confirmation displays the exact admitted destination before a system open.
import { RenderSpan } from '../../eta/markdown/markdownRendering';

/** Bounded, unambiguous ASCII HTTP(S) URL with a public-looking DNS authority.
 * No credential/encoded authority, IP literal, malformed escape, control or other scheme.
 * Preserve the exact shown destination: no guessing, rewriting, decoding, or resolution.
 */
export function safeMarkdownWebUrl(value:string):string|null{
  if(!value||value.length>768||!/^[\x21-\x7e]+$/.test(value))return null;
  if(/[\\<>"{}|`^]/.test(value)||/%(?![0-9a-f]{2})/i.test(value)||/%(?:0[0-9a-f]|1[0-9a-f]|7f|5c)/i.test(value))return null;
  const match=/^https?:\/\/([a-z0-9.-]+)(?::([0-9]{1,5}))?(?:[/?#][a-z0-9\-._~:/?#[\]@!$&'()*+,;=%]*)?$/i.exec(value);
  if(!match||match[0]!==value)return null;
  // The reserved origin is intercepted only by native attachment previews.
  if(match[1].toLowerCase()==='files.pang.invalid')return null;
  const labels=match[1].split('.');
  if(match[1].length>253||labels.length<2||
      labels.some(label=>!/^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/i.test(label))||
      !/^[a-z][a-z0-9-]{1,62}$/i.test(labels[labels.length-1]))return null;
  if(match[2]!==undefined&&(Number(match[2])<=0||Number(match[2])>65535))return null;
  return value;
}

/** Only visible, actual link spans activate; inline code stays inert. */
export function visibleMarkdownWebLink(span:RenderSpan):string|null{
  return span.visible&&!span.code?safeMarkdownWebUrl(span.url):null;
}
export function currentMarkdownWebLink(destination:string,spans:RenderSpan[]):boolean{
  return safeMarkdownWebUrl(destination)===destination&&spans.some(span=>visibleMarkdownWebLink(span)===destination);
}
