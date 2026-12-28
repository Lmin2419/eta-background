// Ported from agent/skill/PublicGitHubSkillSource.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export interface GitHubSkillRepository {owner:string;repository:string;ref?:string;path?:string;}
const invalid=():never=>{throw Error('INVALID_GITHUB_SOURCE');};
export function relativeSkillPath(value:string):string{
  const path=value.trim();
  if(path==='.')return path;
  if(!path||path.length>1000||path.startsWith('/')||/[\\\x00-\x1f\x7f-\x9f]/.test(path))return invalid();
  const parts=path.replace(/\/+$/,'').split('/');
  if(parts.some(part=>!part.trim()||part==='.'||part==='..'))return invalid();
  return parts.join('/');
}
export function skillRef(value:string):string{
  const ref=value.trim();
  if(!/^[A-Za-z0-9._/-]{1,200}$/.test(ref)||ref.split('/').some(part=>!part||part==='.'||part==='..'||part.endsWith('.lock')))return invalid();
  return ref;
}
export function parseSkillRepository(value:string,explicitRef?:string,explicitPath?:string):GitHubSkillRepository{
  const raw=value.trim();
  if(!raw||raw.length>2048)return invalid();
  const url=raw.includes('://');
  let parts:string[];
  if(url){
    const match=/^https:\/\/(?:www\.)?github\.com\/([^?#\s\\]+)$/i.exec(raw);
    if(!match||match[1].includes('//'))return invalid();
    try{parts=match[1].replace(/\/$/,'').split('/').map(part=>decodeURIComponent(part));}
    catch{return invalid();}
    if(parts.some(part=>part.includes('/')||part.includes('\\')))return invalid();
  }else parts=raw.split('/');
  if(parts.length<2||(!url&&parts.length!==2))return invalid();
  const owner=parts[0],repository=parts[1].replace(/\.git$/,'');
  if(!/^[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?$/.test(owner)||
    !/^[A-Za-z0-9_.-]{1,100}$/.test(repository)||repository==='.'||repository==='..')return invalid();
  const result:GitHubSkillRepository={owner,repository};
  if(parts.length>2){
    if(parts.length<4||!['tree','blob'].includes(parts[2]))return invalid();
    result.ref=skillRef(parts[3]);
    if(parts.length>4){
      const path=relativeSkillPath(parts.slice(4).join('/'));
      result.path=parts[2]==='blob'&&parts[parts.length-1]==='SKILL.md'?parts.slice(4,-1).join('/')||'.':path;
    }
  }
  if(explicitRef?.trim()){
    const ref=skillRef(explicitRef);
    if(result.ref&&result.ref!==ref)return invalid();
    result.ref=ref;
  }
  if(explicitPath!==undefined){
    const path=relativeSkillPath(explicitPath);
    if(result.path&&result.path!==path)return invalid();
    result.path=path;
  }
  return result;
}
