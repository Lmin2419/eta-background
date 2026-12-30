// DesktopBridge.kt FileCandidate and DesktopFileReferenceDialog.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {list,str} from './desktopControls';
// DesktopFileReferenceDialog.kt checks Kotlin String.length before starting a search.
export const DESK_FILE_QUERY_LENGTH=1024;
export interface DeskFileCandidate {path:string;directory:boolean;}
export function fileCandidates(raw:unknown):DeskFileCandidate[]{
  const paths:DeskFileCandidate[]=[],seen=new Set<string>();
  // Android and files.complete specify the first 24 results and paths up to 1024 UTF-16 units.
  for(const item of list(raw).slice(0,24)){
    const path=str(item.path);
    if(!path.trim()||path.length>1024||seen.has(path)||/^[~/]|^[a-z]:|[\u0000-\u001f\u007f-\u009f"\\]/i.test(path)||
      path.split('/').includes('..')||!['file','directory'].includes(str(item.kind)))continue;
    seen.add(path);paths.push({path,directory:item.kind==='directory'});
  }
  return paths;
}
export function fileLabel(file:DeskFileCandidate):string{
  return file.directory?file.path.replace(/\/+$/,'')+'/':file.path;
}
export function appendMention(draft:string,file:DeskFileCandidate):string{
  const path=fileLabel(file),prefix=draft&&!/\s$/.test(draft)?draft+' ':draft;
  return prefix+(/\s/.test(path)?'@"'+path+'"':'@'+path)+' ';
}
