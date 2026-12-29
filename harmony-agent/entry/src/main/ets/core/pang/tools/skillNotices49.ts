// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/app/AgentSkillsStore.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type SkillProblem='format'|'limit'|'unsafe'|'missing'|'multiple'|'manifest'|'changed'|'builtin'|'target'|
  'read'|'store'|'expired'|'choose'|'unavailable'|'invalidImage'|'registry'|'recovery';
export function skillProblem(error:unknown,writing=false):SkillProblem{
  const code=error instanceof Error?error.message:'';
  switch(code){
    case 'INVALID_ARCHIVE':return 'format';
    case 'ARCHIVE_TOO_LARGE':case 'TOO_MANY_ENTRIES':case 'ENTRY_TOO_LARGE':case 'EXTRACTED_CONTENT_TOO_LARGE':
    case 'ENTRY_PATH_TOO_DEEP':case 'RESOURCE_TOO_LARGE':case 'TOO_MANY_RESOURCES':return 'limit';
    case 'DUPLICATE_ENTRY':case 'UNSAFE_ENTRY_PATH':case 'INVALID_RELATIVE_PATH':return 'unsafe';
    case 'NO_SKILL_FOUND':return 'missing';
    case 'MULTIPLE_SKILLS_FOUND':case 'DUPLICATE_SKILL_ID':return 'multiple';
    case 'INVALID_SKILL':case 'INVALID_SKILL_PACKAGE':case 'INVALID_UTF8':return 'manifest';
    case 'PACKAGE_CHANGED':case 'MISMATCH':return 'changed';
    case 'BUILTIN_CONFLICT':return 'builtin';
    case 'TARGET_NOT_REPLACEABLE':case 'SKILL_CONFLICT':return 'target';
    case 'SKILL_CHANGED':return 'expired';
    case 'SKILL_BAD_SELECTION':return 'choose';
    case 'NO_SKILL':return 'unavailable';
    case 'INVALID_SKILL_IMAGE':case 'INVALID_SKILL_LINK':return 'invalidImage';
    case 'SKILL_RECOVERY_REQUIRED':return 'recovery';
    case 'INVALID_SKILLS':return 'registry';
    default:return writing?'store':'read';
  }
}
export function displaySkillName(value:string):string{
  return value.split(/[\r\n]/,1)[0].trim().slice(0,80);
}
