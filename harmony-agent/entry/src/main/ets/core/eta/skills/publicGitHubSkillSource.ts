// Ported from agent/skill/PublicGitHubSkillSource.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {GitHubSkillRepository,parseSkillRepository,skillRef,relativeSkillPath} from './githubSkillRepository';
import {SKILL_LIMITS} from './skillTypes';
import {RunControl} from '../../types';

export interface SkillResponse {status:number;headers:Record<string,string>;body:Uint8Array;}
export interface SkillNetwork {
  get(url:string,headers:Record<string,string>,maxBytes:number,control:RunControl):Promise<SkillResponse>;
  decode(bytes:Uint8Array):string;
}
export interface SkillInspection {
  repository:string;ref:string;commitSha:string;prefix?:string;candidates:{name:string;path:string}[];
}
interface GitMetadata {
  default_branch?:string;sha?:string;commit?:{tree?:{sha?:string}};tree?:{type:string;path:string;mode?:string}[];truncated?:boolean;
}
interface CachedMetadata {value:GitMetadata;etag:string;}
const commit=/^[0-9a-f]{40,64}$/i;
const invalid=():never=>{throw Error('INVALID_GITHUB_RESPONSE');};
const slug=(r:GitHubSkillRepository):string=>r.owner+'/'+r.repository;
const maxMetadata=1024*1024;
function cache<T>(map:Map<string,T>,key:string,value:T):T{
  map.delete(key);
  if(map.size>=32)map.delete(Array.from(map.keys())[0]);
  map.set(key,value);
  return value;
}
export class PublicGitHubSkillSource {
  private metadata=new Map<string,CachedMetadata>();
  private roots=new Map<string,string[]>();
  private closed=false;
  constructor(private network:SkillNetwork,private now:()=>number=Date.now){}
  close():void{this.closed=true;this.roots.clear();this.metadata.clear();}
  private check(control:RunControl):void{
    control.check();
    if(this.closed)throw Error('CANCELLED');
  }
  private async request(url:string,limit:number,control:RunControl,etag?:string):Promise<SkillResponse>{
    this.check(control);
    const headers:Record<string,string>={'User-Agent':'Eta-Skill-Installer'};
    if(url.startsWith('https://api.github.com/')){
      headers.Accept='application/vnd.github+json';headers['X-GitHub-Api-Version']='2022-11-28';
      if(etag)headers['If-None-Match']=etag;
    }
    const result=await this.network.get(url,headers,limit,control);
    this.check(control);
    if(result.body.length>limit)throw Error('GITHUB_RESPONSE_TOO_LARGE');
    if(result.status===200||result.status===304&&etag)return result;
    if(result.status>=300&&result.status<400)throw Error('GITHUB_REDIRECT_REJECTED');
    if(result.status===404||result.status===401)throw Error('GITHUB_NOT_FOUND');
    const remaining=result.headers['x-ratelimit-remaining'];
    const retry=Number(result.headers['retry-after']);
    if(result.status===429||result.status===403&&(remaining==='0'||retry>0)){
      const wait=retry>0?retry:Number(result.headers['x-ratelimit-reset'])-this.now()/1000;
      throw Error('GITHUB_RATE_LIMITED'+(Number.isFinite(wait)&&wait>0?'_'+Math.ceil(wait):''));
    }
    throw Error('GITHUB_HTTP_'+result.status);
  }
  private async json(url:string,control:RunControl,tree=false):Promise<GitMetadata>{
    const previous=this.metadata.get(url);
    const response=await this.request(url,tree?8*maxMetadata:maxMetadata,control,previous?.etag);
    if(response.status===304&&previous)return previous.value;
    let value:GitMetadata;
    try{value=JSON.parse(this.network.decode(response.body)) as GitMetadata;}catch{return invalid();}
    if(!value||typeof value!=='object'||Array.isArray(value))return invalid();
    const etag=response.headers.etag;
    if(!tree&&etag&&!/[\x00-\x1f\x7f]/.test(etag))cache(this.metadata,url,{value,etag});
    return value;
  }
  listCurated(control:RunControl):Promise<SkillInspection>{
    return this.inspect(parseSkillRepository('openai/skills','main','skills/.curated'),control);
  }
  async inspect(input:GitHubSkillRepository,control:RunControl):Promise<SkillInspection>{
    const selected=parseSkillRepository(slug(input),input.ref,input.path);
    const repository=slug(selected),base='https://api.github.com/repos/'+repository;
    const ref=selected.ref||skillRef((await this.json(base,control)).default_branch||'');
    const data=await this.json(base+'/commits/'+encodeURIComponent(ref),control);
    const commitSha=data.sha,tree=data.commit?.tree?.sha;
    if(typeof commitSha!=='string'||typeof tree!=='string'||!commit.test(commitSha)||!commit.test(tree))return invalid();
    if(commit.test(ref)&&ref.toLowerCase()!==commitSha.toLowerCase())throw Error('GITHUB_COMMIT_MISMATCH');
    const url=base+'/git/trees/'+tree+'?recursive=1';
    let roots=this.roots.get(url);
    if(!roots){
      const payload=await this.json(url,control,true);
      if(payload.truncated)throw Error('REPOSITORY_TREE_TOO_LARGE');
      if(!Array.isArray(payload.tree))return invalid();
      const found=new Set<string>();
      for(const entry of payload.tree){
        if(entry?.type!=='blob'||entry.mode==='120000'||typeof entry.path!=='string')continue;
        if(entry.path==='SKILL.md')found.add('.');
        else if(entry.path.endsWith('/SKILL.md')){
          const root=entry.path.slice(0,-9);
          try{if(relativeSkillPath(root)===root)found.add(root);}catch{/* Ignore invalid entries. */}
        }
      }
      roots=cache(this.roots,url,Array.from(found).sort());
    }
    const prefix=selected.path==='.'?undefined:selected.path;
    const candidates=roots.filter(path=>!prefix||path===prefix||path.startsWith(prefix+'/'))
      .map(path=>({name:path==='.'?selected.repository:path.slice(path.lastIndexOf('/')+1),path}));
    if(candidates.length>200)throw Error('TOO_MANY_SKILL_CANDIDATES');
    return {repository,ref,commitSha,prefix,candidates};
  }
  // Archives never touch a cache directory. Only accept a commit pinned by inspection.
  async download(repository:string,commitSha:string,control:RunControl):Promise<Uint8Array>{
    const target=parseSkillRepository(repository);
    if(target.ref||target.path||!commit.test(commitSha))throw Error('INVALID_GITHUB_SOURCE');
    const response=await this.request('https://codeload.github.com/'+slug(target)+'/zip/'+commitSha,
      SKILL_LIMITS.maxArchiveBytes,control);
    return response.body;
  }
}
