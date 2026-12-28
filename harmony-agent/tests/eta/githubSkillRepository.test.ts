// Ported from agent/skill/GitHubSkillRepositoryParserTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {parseSkillRepository as parse,relativeSkillPath} from '../../entry/src/main/ets/core/eta/skills/githubSkillRepository';

test('parses slug and repository URLs',()=>{
  const result={owner:'openai',repository:'skills'};
  for(const input of ['openai/skills','https://github.com/openai/skills.git','https://www.github.com/openai/skills/'])
    assert.deepEqual(parse(input),result);
});
test('parses tree and skill blob URLs into explicit candidate root',()=>{
  const result={owner:'openai',repository:'skills',ref:'main',path:'skills/.curated/openai-docs'};
  assert.deepEqual(parse('https://github.com/openai/skills/tree/main/skills/.curated/openai-docs'),result);
  assert.deepEqual(parse('https://github.com/openai/skills/blob/main/skills/.curated/openai-docs/SKILL.md'),result);
  assert.equal(parse('https://github.com/openai/skills/blob/main/SKILL.md').path,'.');
});
test('explicit values fill missing URL fields but cannot contradict them',()=>{
  assert.deepEqual(parse('openai/skills','release/skills-v2','skills/example'),{
    owner:'openai',repository:'skills',path:'skills/example',ref:'release/skills-v2'});
  const path='https://github.com/openai/skills/tree/main/skills/.curated';
  assert.throws(()=>parse(path,'release'),/INVALID_GITHUB_SOURCE/);
  assert.throws(()=>parse(path,'main','skills/example'),/INVALID_GITHUB_SOURCE/);
});
test('rejects non GitHub hosts credentials ports and traversal',()=>{
  for(const input of ['https://example.com/openai/skills','http://github.com/openai/skills',
    'https://user@github.com/openai/skills','https://github.com:443/openai/skills','https://github.com/openai/skills/issues',
    'https://github.com/openai/skills/tree/main/a//b','openai/..'])
    assert.throws(()=>parse(input),/INVALID_GITHUB_SOURCE/);
  assert.throws(()=>relativeSkillPath('skills/../other'),/INVALID_GITHUB_SOURCE/);
});
test('repository root has no implicit ref or path',()=>{
  const result=parse('https://github.com/openai/skills');
  assert.equal(result.ref,undefined);assert.equal(result.path,undefined);
});
test('slash refs are accepted only when structurally safe',()=>{
  assert.equal(parse('openai/skills','feature/skill-install').ref,'feature/skill-install');
  for(const ref of ['/main','main/','main//next','main/../other','main\\next','x.lock'])
    assert.throws(()=>parse('openai/skills',ref),/INVALID_GITHUB_SOURCE/);
});
