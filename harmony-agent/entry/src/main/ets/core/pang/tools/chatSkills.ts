// Ported from agent/{model/AgentSkillToolCatalog,tool/RunSkillTools}.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {BUILTIN_SKILLS} from '../../eta/skills/builtinSkills';
import {parseSkillText,normalizeSkillLookup} from '../../eta/skills/skillParser';
import {skillResourcePath} from '../../eta/skills/skillResourceReader';
import {prefix} from '../../eta/web/webPageContent';
import {ChatTools} from '../../foundation/chatTools';
import {tool,field} from '../../model';
import {ToolResult} from '../../types';
import {ActiveSkills} from './activeSkills';
import {ImportedSkill,UserSkills} from './userSkills';

const skillId=field('string','Enabled skill ID, name, or SKILL.md path');
const maxChars=field('integer','Text length from 512 to 64000, defaults to 16000');
const definitions=[
  tool('skills_list','List enabled skills for the current conversation.',{
    query:field('string','Optional keyword'),limit:field('integer','Maximum results from 1 to 200, defaults to 50')
  },[]),
  tool('skills_read','Read an enabled skill document, with reference names only.',{skillId,maxChars},['skillId']),
  tool('skills_read_resource','Read one reviewed UTF-8 reference of an enabled skill. No scripts are run.',{
    skillId,relativePath:field('string','Relative path under references/'),maxChars
  },['skillId','relativePath'])
];
function numberArg(value:unknown,fallback:number,min:number,max:number):number{
  return typeof value==='number'&&Number.isFinite(value)?Math.min(max,Math.max(min,Math.trunc(value))):fallback;
}
interface Entry extends ImportedSkill {source:'builtin'|'user';}
function metadata(entry:Entry){
  const rootPath='skills/'+entry.id;
  return {id:entry.id,name:entry.name,description:entry.description,enabled:true,source:entry.source,rootPath,
    skillFilePath:rootPath+'/SKILL.md',capabilities:entry.references?.length?['references']:[]};
}
function fail(code:string):ToolResult{return {ok:false,code,message:code};}

export function chatSkills(builtin:ActiveSkills,users:UserSkills):ChatTools{
  const enabled=builtin.snapshot();
  const items:Entry[]=[];
  for(const skill of BUILTIN_SKILLS){
    if(!enabled.includes(skill.id))continue;
    const file=skill.files.find(file=>file.path==='SKILL.md');
    if(file)items.push({id:skill.id,name:skill.name,description:skill.description,active:true,
      instructions:parseSkillText(file.content).body,source:'builtin'});
  }
  for(const item of users.list())if(item.active&&item.readable!==false&&!users.unavailable)items.push({...item,source:'user'});
  const revisions=new Map<string,number>();
  const revision=(entry:Entry):number=>entry.source==='builtin'?builtin.revision(entry.id):users.revision(entry.id);
  for(const entry of items)revisions.set(entry.id,revision(entry));
  const visible=(entry:Entry):boolean=>revisions.get(entry.id)===revision(entry);
  let started=false,invalidated=false;
  const available=items.some(entry=>entry.references?.length)?definitions:definitions.slice(0,2);
  return {definitions:items.length?available:[],device:{
    // AgentLoop invalidates before creating a fresh RunControl as well as on stop.
    invalidate(){if(started)invalidated=true;},
    async execute(name,args,control){
      control.check();started=true;
      if(invalidated||users.unavailable||builtin.readFailed)return fail('NEXT_TURN_REQUIRED');
      if(name==='skills_list'){
        const query=typeof args.query==='string'?args.query.trim().toLowerCase():'';
        const list=items.filter(visible).map(metadata).filter(item=>[item.id,item.name,item.description,item.skillFilePath,item.rootPath]
          .some(value=>value.toLowerCase().includes(query))).slice(0,numberArg(args.limit,50,1,200));
        return {ok:true,data:{query,count:list.length,items:list},message:String(list.length)};
      }
      if(name!=='skills_read'&&name!=='skills_read_resource')return fail('UNKNOWN_TOOL');
      const id=typeof args.skillId==='string'?args.skillId.trim():'';
      if(!id)return fail('MISSING_PARAM');
      const lookup=normalizeSkillLookup(id);
      const matches=(item:ImportedSkill):boolean=>!!lookup&&[item.id,item.name,'skills/'+item.id]
        .some(key=>normalizeSkillLookup(key)===lookup);
      const entry=items.find(item=>item.id===id)||items.find(matches);
      if(!entry){
        const added=users.list().some(item=>item.active&&matches(item))||
          builtin.snapshot().some(key=>normalizeSkillLookup(key)===lookup||normalizeSkillLookup('skills/'+key)===lookup);
        return fail(added?'NEXT_TURN_REQUIRED':'NOT_FOUND');
      }
      if(!visible(entry))return fail('NEXT_TURN_REQUIRED');
      const limit=numberArg(args.maxChars,16000,512,64000);
      if(name==='skills_read'){
        const body=prefix(entry.instructions,limit),truncated=body.length<entry.instructions.length;
        return {ok:true,message:entry.name,data:{...metadata(entry),references:entry.references?.map(item=>item.path)||[],
          scriptsDir:null,assetsDir:null,frontmatter:{name:entry.name,description:entry.description},
          bodyMarkdown:body+(truncated?'\n...':''),truncated}};
      }
      if(typeof args.relativePath!=='string'||!args.relativePath.trim())return fail('MISSING_PARAM');
      let path:string;
      try{path=skillResourcePath(args.relativePath.trim());}catch{return fail('INVALID_RELATIVE_PATH');}
      const item=entry.references?.find(ref=>ref.path===path);
      if(!item)return fail('RESOURCE_NOT_FOUND');
      const text=prefix(item.content,limit);
      return {ok:true,message:entry.name,data:{skillId:entry.id,relativePath:path,text,truncated:text.length<item.content.length,totalChars:item.content.length}};
    }
  }};
}
