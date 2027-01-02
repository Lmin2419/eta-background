// Preview-only inputs based on ui/app/SettingsPages36Test.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { UserSkills } from './userSkills';
import { ActiveSkills } from './activeSkills';
import { BUILTIN_SKILLS } from '../../eta/skills/builtinSkills';
import { previewController } from '../../foundation/previewFixture';
import { emptyMcpServer,mcpToEntity } from '../../eta/mcp/mcpTypes';
import { ProfileStorage } from '../../profiles';
import { emptyChildDocument,Subagents } from './subagents';

function memory(raw:string):ProfileStorage{
  return {read:async()=>raw,write:async(value:string)=>{raw=value;}};
}

export function settingsReferenceController(){
  const child=emptyChildDocument();
  child.settings.enabled=true;
  const server=emptyMcpServer('本地天气示例','https://weather.invalid',0);
  server.id='settings36';
  server.enabled=false;
  const controller=previewController(false,undefined,{
    primaryModel:'GPT-6.1 Sol',
    subagents:new Subagents(memory(JSON.stringify(child))),
    mcpStorage:memory(JSON.stringify([mcpToEntity(server)]))
  });
  // SkillRuntimeTest: one unreadable entry does not hide its valid sibling.
  const installed=memory(JSON.stringify([
    {id:'damaged',name:'damaged',active:true,instructions:'',description:''},
    {id:'timer',name:'timer',active:true,instructions:'整理今天的提醒。',description:'日程提醒'}
  ]));
  controller.ports.userSkills=new UserSkills(installed,async()=>({
    id:'damaged',name:'damaged',active:false,instructions:'整理本周的提醒。',description:'每周提醒'
  }));
  controller.ports.activeSkills=new ActiveSkills(memory(JSON.stringify({enabled:[],removed:BUILTIN_SKILLS.map(item=>item.id)})));
  return controller;
}
