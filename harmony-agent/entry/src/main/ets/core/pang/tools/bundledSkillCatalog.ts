// Metadata-only catalog from the generated Android builtins at bc970716 reference.
// Original metadata source: core/eta/skills/builtinSkills.ts (generated from app/src/main/assets/builtin_skills).
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11). PolyForm Noncommercial 1.0.0.
// No skill bodies, file paths, installation, status claims, or execution are imported.
import { validSkillId } from '../../eta/skills/skillTypes';
import { SkillDirectoryItem } from './skillDirectory';
const BUNDLED_SKILL_METADATA:readonly SkillDirectoryItem[] = [
  {
    "id": "self-improving-agent",
    "name": "self-improving-agent",
    "description": "Built-in self-improvement loop. Use to record non-trivial failures, user corrections, and reusable best practices into structured learnings."
  },
  {
    "id": "skill-creator",
    "name": "skill-creator",
    "description": "Guide for creating and updating effective skills. Use when the user wants to add a new skill or improve an existing skill."
  },
  {
    "id": "skill-installer",
    "name": "skill-installer",
    "description": "从 curated 目录或公共 GitHub 仓库发现并安装 Skills。仅在用户明确请求列出可安装项、安装、更新，或调用 $skill-installer 时使用。"
  }
];

export function projectBundledSkillCatalog(items:readonly SkillDirectoryItem[]):SkillDirectoryItem[]|null {
  if(!Array.isArray(items)||items.length>500)return null;
  const result:SkillDirectoryItem[]=[],ids=new Set<string>();
  for(const item of items){
    if(!item||typeof item.id!=='string'||!validSkillId(item.id)||ids.has(item.id)||
      typeof item.name!=='string'||!item.name.trim()||item.name.length>256||
      typeof item.description!=='string'||item.description.length>4096)return null;
    ids.add(item.id);result.push({id:item.id,name:item.name,description:item.description});
  }
  return result;
}
export function bundledSkillCatalog():SkillDirectoryItem[]|null {
  return projectBundledSkillCatalog(BUNDLED_SKILL_METADATA);
}
