// Ported from agent/{model/AgentSkillToolCatalog,tool/AgentLocalTools}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {GitHubSkillRepository,parseSkillRepository} from '../../eta/skills/githubSkillRepository';
import {PublicGitHubSkillSource,SkillInspection} from '../../eta/skills/publicGitHubSkillSource';
import {ChatTools} from '../../foundation/chatTools';
import type {ApproveTool} from '../../foundation/productTools';
import {field,tool} from '../../model';
import {ToolResult} from '../../types';
import {ActiveSkills} from './activeSkills';
import {ImportedSkill,UserSkills,SkillInput,readSelectedSkills} from './userSkills';

const repo=field('string','Public GitHub owner/repository or a repository, tree or blob URL');
const ref=field('string','Branch, tag or commit');
const definitions=[
  tool('skills_list_curated','List installable skills from openai/skills. Use commitSha for a later installation.',{},[]),
  tool('skills_inspect_github','List skill roots in a public GitHub repository. Ask the user to choose exact paths before installation.',
    {repository:repo,ref,path:field('string','Optional path prefix')},['repository']),
  tool('skills_install_from_github','Review selected public skills from this run. Use the exact inspected commitSha as ref. New skills stay disabled.',
    {repository:repo,ref:field('string','Inspected commit SHA'),
      paths:{type:'array',items:{type:'string'},uniqueItems:true,minItems:1,maxItems:20},
      replaceExisting:field('boolean','Only after a single replacement conflict'),
      expectedReplacementId:field('string','Exact id from the conflict')},['repository','ref','paths'])
];
const fail=(code:string):ToolResult=>{
  const message=code==='GITHUB_NETWORK_DENIED'?'系统不允许联网，请检查应用的网络设置':
    code==='GITHUB_NETWORK_ERROR'?'获取技能失败，请检查网络后重试':
    code==='INVALID_GITHUB_RESPONSE'?'技能来源返回的内容为空或无法读取，请稍后重试':code;
  return {ok:false,code,message};
};
type Args=Record<string,unknown>;
interface Pending {key:string;id:string;items:ImportedSkill[];version:number;}
function repository(args:Args):GitHubSkillRepository{
  if(typeof args.repository!=='string'||args.repository.length>500||
    args.ref!==undefined&&typeof args.ref!=='string'||args.path!==undefined&&typeof args.path!=='string')throw Error('INVALID_GITHUB_SOURCE');
  return parseSkillRepository(args.repository,args.ref as string|undefined,args.path as string|undefined);
}

// Per-run state. A model cannot install another repository, follow a moving branch,
// or turn a denied request into a replacement without a separate user decision.
export function chatSkillInstaller(active:ActiveSkills,users:UserSkills,source:PublicGitHubSkillSource,
  codec:SkillInput,approve:ApproveTool,visible:()=>boolean):ChatTools{
  const enabled=()=>active.snapshot().includes('skill-installer');
  let generation=0,inspected:SkillInspection|undefined,pending:Pending|undefined;
  let working=false;
  return {definitions:enabled()?definitions:[],device:{
    invalidate(){generation++;inspected=undefined;pending=undefined;},
    async execute(name,args,control){
      control.check();
      if(working)return fail('SKILL_BUSY');
      const start=generation;
      const available=():boolean=>start===generation&&enabled()&&visible()&&!control.cancelled&&!control.paused;
      if(!available())return fail('SKILLS_UNAVAILABLE');
      working=true;
      try{
        if(name==='skills_list_curated'||name==='skills_inspect_github'){
          inspected=undefined;pending=undefined;
          const selected=name==='skills_list_curated'?parseSkillRepository('openai/skills','main','skills/.curated'):repository(args);
          if(!await approve('查看 GitHub 公开技能目录',{...selected})||!available())return fail('DENIED');
          const result=await source.inspect(selected,control);
          if(!available())return fail('CANCELLED');
          inspected=result;
          return {ok:true,message:result.repository,data:{...result,candidates:result.candidates.map(row=>({...row}))}};
        }
        if(name!=='skills_install_from_github')return fail('UNKNOWN_TOOL');
        const input=repository(args);
        if(!inspected||input.owner+'/'+input.repository!==inspected.repository||input.ref!==inspected.commitSha||input.path!==undefined)
          return fail('SKILL_INSPECTION_REQUIRED');
        const paths=args.paths;
        if(!Array.isArray(paths)||paths.length<1||paths.length>20||new Set(paths).size!==paths.length||
          !paths.every(path=>typeof path==='string'&&inspected?.candidates.some(item=>item.path===path)))return fail('INVALID_SELECTION');
        const {repository:slug,commitSha}=inspected;
        const key=JSON.stringify([slug,commitSha,paths]),version=users.version;
        const request={repository:slug,commitSha,paths:paths.slice()};
        const replacing=args.replaceExisting===true;
        let items:ImportedSkill[],replaceId:string|undefined;
        if(replacing){
          if(!pending||pending.key!==key||pending.version!==version||paths.length!==1||args.expectedReplacementId!==pending.id)
            return fail('INVALID_SELECTION');
          replaceId=pending.id;items=pending.items;pending=undefined;
        }else{
          pending=undefined;
          if(args.expectedReplacementId!==undefined||args.replaceExisting!==undefined&&args.replaceExisting!==false)
            return fail('INVALID_SELECTION');
          if(!await approve('下载所选 GitHub 技能以供检查',request)||!available())return fail('DENIED');
          const bytes=await source.download(slug,commitSha,control);
          if(!available())return fail('CANCELLED');
          const root=input.repository+'-'+commitSha;
          items=await readSelectedSkills(bytes,codec,paths.map(path=>path==='.'?root:root+'/'+path),true,()=>!available());
          if(!available()||users.version!==version)return fail('SKILL_CHANGED');
          const previous=users.list();
          const conflicts=items.filter(item=>previous.some(row=>row.id===item.id)).map(item=>item.id);
          if(conflicts.length){
            if(items.length===1)pending={key,id:conflicts[0],items,version};
            return {ok:false,code:'SKILL_CONFLICT',message:'已安装同名技能',data:{...request,conflicts,replaceAllowed:items.length===1}};
          }
        }
        const label=replacing?'替换并停用所选技能':'保存所选技能，默认不启用';
        const selected=items.map(item=>({id:item.id,description:item.description,instructions:item.instructions,references:item.references}));
        if(!await approve(label,{...request,selected})||!available())return fail('DENIED');
        await users.installReviewed(items,version,replaceId);
        inspected=undefined;pending=undefined;
        return {ok:true,message:'已保存，请在技能管理中启用',data:{installed:items.map(item=>item.id),enabled:false}};
      }catch(error){
        control.check();
        const code=(error as Error).message;
        return fail(/^(?:GITHUB_[A-Z0-9_]+|INVALID_[A-Z_]+|SKILL_[A-Z_]+|CANCELLED|TOO_MANY_SKILL_CANDIDATES|REPOSITORY_TREE_TOO_LARGE)$/.test(code)
          ?code:'SKILL_IMPORT_FAILED');
      }finally{working=false;}
    }
  }};
}
