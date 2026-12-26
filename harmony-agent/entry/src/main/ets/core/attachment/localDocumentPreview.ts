// Explicit user-selected ordinary local document URI policy, no file opening or send path.
import { attachmentMimeForName, PreviewMime } from './selectedAttachmentPreview';

export interface LocalDocumentName {
  displayName: string;
  expectedMime: PreviewMime;
}

/** Only direct children of documented local current-user Download/Documents directories from the system picker.
 * Reject source URIs from media/cloud/provider/other sandbox, ambiguous URL syntax and
 * encoded traversal. Return just the final approved filename, never the URI/path.
 * Picker authorization remains mandatory; this is an additional restriction, not a resolver.
 */
export function localDocumentPreviewName(uri: string): LocalDocumentName | undefined {
  const root='file://docs/storage/Users/currentUser/';
  if (typeof uri !== 'string' || uri.length > 4096 || !uri.startsWith(root) ||
      /[?#\\\u0000-\u0020\u007f]/.test(uri)) return undefined;
  const parts=uri.slice(root.length).split('/');
  if(parts.length!==2 || (parts[0]!=='Download' && parts[0]!=='Documents')) return undefined;
  const names:string[]=[];
  try {
    for(const part of parts){
      if(!part || /%(?:2f|5c|25)/i.test(part)) return undefined;
      const name=decodeURIComponent(part);
      if(!name || name==='.' || name==='..' || name.startsWith('.') ||
         /[\\/:?#%\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/.test(name)) return undefined;
      names.push(name);
    }
  } catch (_) { return undefined; }
  const displayName=names[names.length-1], expectedMime=attachmentMimeForName(displayName);
  return expectedMime ? {displayName,expectedMime} : undefined;
}
