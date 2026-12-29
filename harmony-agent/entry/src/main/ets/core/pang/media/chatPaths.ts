// Ported from AgentChatFileAttachments.kt, AgentFileReferenceGateway.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { safeWorkspaceName } from '../../workspace';
import { projectDirectoryLabel,projectUri } from '../library/projectDirectory';
import { attachmentKey,attachmentExt } from './attachmentKeys';

export interface AttachmentPath {
  path:string;
  workspace?:string;
  pickerDirectory?:string;
}
export function attachmentPath(raw:string):AttachmentPath|null{
  const path=raw.trim().replace(/\/+$/,'');
  if(!path.startsWith('/')||/[\\\x00-\x1f\x7f]/.test(path))return null;
  const names=path.slice(1).split('/');
  if(!names.every(n=>!!n&&n!=='.'&&n!=='..'))return null;
  if(names[0]==='workspace'){
    if(names.length===1)return {path,workspace:''};
    if(names.length!==2||/^MEMORY(?:-role-.*)?\.md$/i.test(names[1]))return null;
    try{return {path,workspace:safeWorkspaceName(names[1])};}catch(_){return null;}
  }
  // An entered path is a target, never a grant. File access must use the
  // single, matching URI the user selects, including inside a project.
  try{
    const parent=names.slice(0,-1);
    const pickerDirectory=parent.length?projectUri('file://docs/'+parent.map(encodeURIComponent).join('/')):undefined;
    return {path,pickerDirectory};
  }catch(_){return null;}
}
export function pickedAttachmentPath(uri:string,requested:string|null):string{
  const approved=projectUri(uri.replace(/\/+$/,''));
  if(!approved||requested!==null&&attachmentPath(requested)?.path!==projectDirectoryLabel(approved))throw Error('path mismatch');
  return approved;
}
export function folderReference(uuid:string,name:string):string{
  const key=attachmentKey(uuid,'directory.txt').replace('.txt~','.folder49~');
  const label=attachmentKey(uuid,name).split('~').slice(1).join('~');
  const prefix=key.slice(0,key.indexOf('~')+1);
  return prefix+label.slice(0,128-prefix.length).replace(/[\ud800-\udbff]$/,'');
}
export function isFolderReference(key:string):boolean{return attachmentExt(key)==='folder49';}
export interface FolderItem {name:string;directory:boolean;bytes:number;}
export function folderManifest(name:string,items:FolderItem[]):string{
  const visible=items.filter(item=>item.name&&item.name!=='.'&&item.name!=='..'&&!/[\x00-\x1f\x7f\\/]/.test(item.name));
  visible.sort((a,b)=>Number(b.directory)-Number(a.directory)||a.name.localeCompare(b.name));
  // No recursive reads or implicit transmission of document contents.
  return JSON.stringify({directory:name,entries:visible.map(item=>item.directory?
    {name:item.name+'/'}:{name:item.name,bytes:item.bytes})},null,2);
}
export function fileSizeLabel(bytes:number):string{
  if(bytes<1024)return bytes+' B';
  if(bytes<1048576)return (bytes/1024).toFixed(1)+' KB';
  return (bytes/1048576).toFixed(1)+' MB';
}
