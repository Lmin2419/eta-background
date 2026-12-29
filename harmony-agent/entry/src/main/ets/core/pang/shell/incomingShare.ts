// Adapted from ui/MainActivityLaunchRequests.kt and ui/app/AgentAppState.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { MAX_IMAGES } from '../media/attachmentKeys';

export interface ShareRecord {text?:string;uri?:string;type?:string}
export interface ShareFile {uri:string;image:boolean}
export interface IncomingShare {text:string;files:ShareFile[]}
export function isShareAction(action:string|undefined):boolean {
  return action==='ohos.want.action.sendData'||action==='ohos.want.action.sendMultipleData';
}

/** Accept only an external application's temporary file grant. A Want cannot
 * name this app's private data, an absolute path or a URL to be fetched. */
export function validExternalUri(uri:string,selfBundle:string):boolean{
  const match=/^file:\/\/([a-zA-Z0-9_-]+(?:\.[a-zA-Z0-9_-]+)*)(\/[^?#]+)(?:\?[^#]*)?$/.exec(uri);
  if(!match||!selfBundle||match[1].toLowerCase()===selfBundle.toLowerCase()||match[1].toLowerCase().startsWith(selfBundle.toLowerCase()+'.')||uri.length>4096)return false;
  const path=decodeURIComponent(match[2]);
  return !/[\\\u0000-\u001f\u007f]/.test(path)&&!path.split('/').some(part=>part==='..'||part==='.');
}
export function normalizeSharedContent(records:ShareRecord[],selfBundle:string,maxText=8000):IncomingShare {
  // MainActivityLaunchRequests.kt deduplicates grants without limiting the document count.
  if(!Array.isArray(records))throw Error('分享内容无效');
  const files:ShareFile[]=[],seen=new Set<string>(),labels:string[]=[];
  for(const record of records){
    if(!record||record.text!==undefined&&typeof record.text!=='string'||record.uri!==undefined&&typeof record.uri!=='string')throw Error('分享内容无效');
    const uri=record.uri?.trim(),type=record.type||'';
    if(uri&&!seen.has(uri)){
      if(!validExternalUri(uri,selfBundle))throw Error('分享附件不可用');
      seen.add(uri);
      files.push({uri,image:type.startsWith('image/')||['general.image','general.jpeg','general.png','general.heic','general.webp'].includes(type)});
    }
    const text=record.text?.trim();
    if(text)labels.push(text);
  }
  const text=labels.filter(value=>!seen.has(value)).join('\n');
  if(!text&&!files.length||text.length>maxText||files.filter(f=>f.image).length>MAX_IMAGES)throw Error('分享内容无效或过大');
  return {text,files};
}
