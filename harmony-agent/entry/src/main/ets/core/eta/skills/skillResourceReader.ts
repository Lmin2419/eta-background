// Ported from agent/skill/{SkillResourceReader,SkillRuntime}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {SkillEntry,SKILL_ROOT} from './skillTypes';
import type {SkillIndexService} from './skillIndex';
import {parseSkillText} from './skillParser';

export function skillResourcePath(value:string):string{
  const parts=value.replace(/\/$/,'').split('/');
  if(!value||/[\\\x00-\x1f\x7f-\x9f]/.test(value)||parts.length>16||
    parts.some(part=>!part.trim()||part==='.'||part==='..'))throw Error('INVALID_RELATIVE_PATH');
  return parts.join('/');
}
export function referenceNames(paths:string[],base=''):string[]{
  const prefix=base+'references/',list=paths.filter(path=>path.startsWith(prefix)).map(path=>skillResourcePath(path.slice(base.length)));
  return list.length>512?[]:list.sort();
}
export class SkillResourceReader {
  private index:SkillIndexService;
  private maxTextBytes:number;
  constructor(index:SkillIndexService,maxTextBytes=512*1024){this.index=index;this.maxTextBytes=maxTextBytes;}
  private async root(entry:SkillEntry):Promise<string>{
    const path=entry.rootPath,fs=this.index.fs;
    if(entry.readable===false||!entry.installed||!path.startsWith(SKILL_ROOT+'/')||entry.skillFilePath!==path+'/SKILL.md')throw Error('INVALID_SKILL_ROOT');
    try{
      let current=SKILL_ROOT;
      for(const part of skillResourcePath(path.slice(current.length+1)).split('/')){
        current+='/'+part;
        if(await fs.kind(current)!=='directory')throw Error('INVALID_SKILL_ROOT');
      }
      if(await fs.kind(path+'/SKILL.md')!=='file')throw Error('INVALID_SKILL_ROOT');
    }catch{throw Error('INVALID_SKILL_ROOT');}
    return path;
  }
  private async resolve(root:string,path:string):Promise<string>{
    let current=root;
    for(const part of skillResourcePath(path).split('/')){
      current+='/'+part;
      const kind=await this.index.fs.kind(current);
      if(kind==='link')throw Error('INVALID_RELATIVE_PATH');
      if(!kind)throw Error('RESOURCE_NOT_FOUND');
    }
    return current;
  }
  private async list(root:string,directory:string):Promise<string[]>{
    const start=!directory.trim()||directory==='.'?root:await this.resolve(root,directory);
    const fs=this.index.fs,pending=[start],paths:string[]=[];
    if(await fs.kind(start)!=='directory')throw Error('RESOURCE_NOT_FOUND');
    for(let i=0;i<pending.length;i++){
      for(const name of await fs.list(pending[i])){
        const path=pending[i]+'/'+name,relative=skillResourcePath(path.slice(root.length+1));
        const kind=await fs.kind(path);
        if(kind==='link')throw Error('INVALID_RELATIVE_PATH');
        if(kind==='directory')pending.push(path);
        if(kind==='file')paths.push(relative);
        if(paths.length>512)throw Error('TOO_MANY_RESOURCES');
      }
    }
    return paths.sort();
  }
  listResources(entry:SkillEntry,directory='.'):Promise<string[]>{
    return this.index.locked(async()=>this.list(await this.root(entry),directory));
  }
  readText(entry:SkillEntry,path:string):Promise<string>{
    return this.index.locked(async()=>{
      const file=await this.resolve(await this.root(entry),path),fs=this.index.fs;
      if(await fs.kind(file)!=='file')throw Error('RESOURCE_NOT_FOUND');
      let bytes:Uint8Array;
      try{bytes=await fs.read(file,this.maxTextBytes);}
      catch(e){throw Error((e as Error).message==='TOO_LARGE'?'RESOURCE_TOO_LARGE':'IO_ERROR');}
      if(bytes.length>this.maxTextBytes)throw Error('RESOURCE_TOO_LARGE');
      let text:string;
      try{text=fs.decode(bytes);}catch{throw Error('BINARY_RESOURCE');}
      if(/[\x00-\x08\x0b\x0c\x0e-\x1f\x7f-\x9f]/.test(text))throw Error('BINARY_RESOURCE');
      return text;
    });
  }
  load(entry:SkillEntry):Promise<{body:string;loadedReferences:string[]}>{
    return this.index.locked(async()=>{
      const root=await this.root(entry),fs=this.index.fs;
      const document=parseSkillText(fs.decode(await fs.read(root+'/SKILL.md',512*1024)));
      if(!Object.keys(document.frontmatter).length)throw Error('INVALID_SKILL');
      const body=document.body;
      const loadedReferences=await this.list(root,'references').catch(()=>[] as string[]);
      return {body,loadedReferences};
    });
  }
}
