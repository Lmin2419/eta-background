// Ported from agent/skill/PublicGitHubSkillSourceTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {PublicGitHubSkillSource,SkillResponse} from '../../entry/src/main/ets/core/eta/skills/publicGitHubSkillSource';
import {parseSkillRepository} from '../../entry/src/main/ets/core/eta/skills/githubSkillRepository';
import {RunControl} from '../../entry/src/main/ets/core/types';

const sha='1'.repeat(40),tree='2'.repeat(40),ref=parseSkillRepository('example/skills','main','skills');
const commit={sha,commit:{tree:{sha:tree}}};
const root='https://api.github.com/repos/example/skills';
const nodes={tree:['SKILL.md','skills/alpha/SKILL.md','skills/beta/SKILL.md','other/ignored/SKILL.md'].map(path=>({type:'blob',path}))};
function response(value:object,status=200,headers:Record<string,string>={}):SkillResponse{
  return {status,headers,body:new TextEncoder().encode(JSON.stringify(value))};
}
function fixture(reply:(url:string,headers:Record<string,string>)=>SkillResponse){
  const seen:string[]=[];
  const source=new PublicGitHubSkillSource({
    get:async(url,headers)=>{
      assert.ok(!('Authorization' in headers));assert.ok(!('Cookie' in headers));
      seen.push(url);return reply(url,headers);
    },decode:bytes=>new TextDecoder('utf-8',{fatal:true}).decode(bytes)
  },()=>10000);
  return {source,seen,control:new RunControl()};
}
test('inspection pins ref to commit tree and filters candidates by prefix',async()=>{
  const {source,seen,control}=fixture(url=>url.endsWith('/commits/main')?response(commit):response(nodes));
  const value=await source.inspect(ref,control);
  assert.deepEqual(value.candidates.map(item=>item.path),['skills/alpha','skills/beta']);
  assert.equal(value.commitSha,sha);assert.equal(value.repository,'example/skills');
  assert.deepEqual(seen,[root+'/commits/main',root+'/git/trees/'+tree+'?recursive=1']);
});
test('download skips redundant commit api call when ref is already a commit sha',async()=>{
  const {source,seen,control}=fixture(()=>response({archive:true}));
  assert.deepEqual(await source.download('example/skills',sha,control),response({archive:true}).body);
  assert.deepEqual(seen,['https://codeload.github.com/example/skills/zip/'+sha]);
  source.close();
  await assert.rejects(source.download('example/skills',sha,control),/CANCELLED/);
  assert.equal(seen.length,1);
});
test('redirects are rejected instead of following an untrusted host',async()=>{
  const {source,seen,control}=fixture(()=>response({},302,{location:'https://example.test/not-a-repository'}));
  await assert.rejects(source.inspect(ref,control),/GITHUB_REDIRECT_REJECTED/);assert.equal(seen.length,1);
});
test('inspect revalidates commit metadata with etag 304 and reuses immutable tree cache',async()=>{
  const {source,seen,control}=fixture((url,headers)=>{
    if(url.endsWith('/commits/main'))return headers['If-None-Match']==='"one"'?response({},304):response(commit,200,{etag:'"one"'});
    return response(nodes);
  });
  const first=await source.inspect(ref,control),second=await source.inspect(ref,control);
  assert.deepEqual(first,second);assert.equal(seen.length,3);
  assert.equal(seen.filter(url=>url.includes('/git/trees/')).length,1);
});
test('rate limit error reports reset wait time and distinguishes non rate limit 403',async()=>{
  const limited=fixture(()=>response({},403,{'x-ratelimit-remaining':'0','x-ratelimit-reset':'99'}));
  await assert.rejects(limited.source.inspect(ref,limited.control),/GITHUB_RATE_LIMITED_89/);
  const denied=fixture(()=>response({},403));
  await assert.rejects(denied.source.inspect(ref,denied.control),/GITHUB_HTTP_403/);
  assert.equal(limited.seen.length,1);assert.equal(denied.seen.length,1);
});
test('truncated trees, cancelled requests and mismatched commit metadata are never selected',async()=>{
  const {source,seen,control}=fixture(url=>url.includes('/commits/')?response(commit):response({truncated:true,...nodes}));
  await assert.rejects(source.inspect(ref,control),/REPOSITORY_TREE_TOO_LARGE/);
  await assert.rejects(source.inspect({...ref,ref:'f'.repeat(40)},control),/GITHUB_COMMIT_MISMATCH/);
  control.stop();
  await assert.rejects(source.inspect(ref,control),/CANCELLED/);assert.equal(seen.length,3);
});
