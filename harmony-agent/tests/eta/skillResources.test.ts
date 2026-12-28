// Ported from agent/skill/{SkillResourceReader,SkillPackageInstaller,SkillRecoveryJournal}Test.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs/promises';
import {fixture,put,skill,zip,codec} from './support/skillFixture';
import {SkillResourceReader} from '../../entry/src/main/ets/core/eta/skills/skillResourceReader';
import {SkillRecoveryRequired} from '../../entry/src/main/ets/core/eta/skills/skillTypes';
import {makeSkillOperation} from '../../entry/src/main/ets/core/eta/skills/skillFiles';
import {readSkill,UserSkills} from '../../entry/src/main/ets/core/pang/tools/userSkills';
import {projectSkillDirectory} from '../../entry/src/main/ets/core/pang/tools/skillDirectory';
import {projectBundledSkillCatalog} from '../../entry/src/main/ets/core/pang/tools/bundledSkillCatalog';

async function resource(){
  const f=await fixture();await put(f,'reader','Read a guide');
  const entry=(await f.index.listSkillsForManagement(true)).find(row=>row.id==='reader')!;
  const reader=new SkillResourceReader(f.index);
  await f.fs.mkdir('skills/reader/references/nested');
  await f.fs.write('skills/reader/references/nested/guide.md',f.fs.encode('嵌套说明'));
  return {...f,entry,reader};
}
test('listsNestedResourcesAsRelativePathsAndReadsUtf8Text',async()=>{
  const f=await resource();
  assert.deepEqual(await f.reader.listResources(f.entry,'references'),['references/nested/guide.md']);
  assert.equal(await f.reader.readText(f.entry,'references/nested/guide.md'),'嵌套说明');
});
test('rejectsTraversalAbsoluteAndBackslashPaths',async()=>{
  const f=await resource();
  for(const path of ['../secret.txt','/absolute.txt','references\\guide.md','a/../bad','a/./b','a//b','a\0b','a/'.repeat(17)]){
    await assert.rejects(f.reader.readText(f.entry,path),/INVALID_RELATIVE_PATH/);
  }
  await fs.symlink(f.root+'/skills/reader/references/nested',f.root+'/skills/reader/references/symlink');
  await assert.rejects(f.reader.listResources(f.entry,'references'),/INVALID_RELATIVE_PATH/);
  await assert.rejects(f.reader.readText(f.entry,'references/symlink/guide.md'),/INVALID_RELATIVE_PATH/);
});
test('rejectsBinaryAndOversizedResources',async()=>{
  const f=await resource(),reader=new SkillResourceReader(f.index,4);
  for(const bytes of [Uint8Array.of(195,40),Uint8Array.of(0),Uint8Array.of(5,8)]){
    await f.fs.write('skills/reader/references/binary.bin',bytes);
    await assert.rejects(reader.readText(f.entry,'references/binary.bin'),/BINARY_RESOURCE/);
  }
  await f.fs.write('skills/reader/references/large.txt',f.fs.encode('12345'));
  await assert.rejects(reader.readText(f.entry,'references/large.txt'),/RESOURCE_TOO_LARGE/);
});
test('rejectsEntryWhoseRootIsOutsideSkillsDirectory',async()=>{
  const f=await resource();
  for(const rootPath of ['skills','skills/../../bad','outside/reader','/absolute/reader']){
    await assert.rejects(f.reader.readText({...f.entry,rootPath,skillFilePath:rootPath+'/SKILL.md'},'SKILL.md'),/INVALID_SKILL_ROOT/);
  }
});
test('loaderDiscoversNestedReferencesWithoutExposingAbsolutePaths',async()=>{
  const f=await resource(),loaded=await f.reader.load(f.entry);
  assert.deepEqual(loaded.loadedReferences,['references/nested/guide.md']);
  assert.equal(loaded.loadedReferences.some(p=>p.startsWith('/')),false);assert.match(loaded.body,/# reader/);
});
test('malformedJournalFailsClosedBeforeIndexOrLoaderCanReadPartialSkill',async()=>{
  const f=await resource(),op=await makeSkillOperation(f.fs);
  await f.fs.write(op+'/pending-install.json',f.fs.encode('{not-json'));
  await assert.rejects(f.index.listSkillsForManagement(true),SkillRecoveryRequired);
  await assert.rejects(f.reader.load(f.entry),SkillRecoveryRequired);
  await assert.rejects(f.reader.readText(f.entry,'references/nested/guide.md'),SkillRecoveryRequired);
  assert.equal(await f.fs.kind(op+'/pending-install.json'),'file');assert.equal(await f.fs.kind('skills/reader/SKILL.md'),'file');
});
test('reviewedLocalArchiveMustMatchBeforeFirstInstall',async()=>{
  const f=await fixture(),archive=zip([['SKILL.md',skill('zip-demo','Reviewed description.')]]);
  const changed=zip([['SKILL.md',skill('zip-demo','Changed description.')]]);
  const preview=await f.installer.inspectLocalZip(async()=>archive);
  if(preview.kind!=='inspection')return assert.fail('Failed to inspect local skill');
  assert.equal(preview.candidates[0].id,'zip-demo');assert.equal(preview.archiveSha256,await codec.sha256(archive));
  const options={expectedArchiveSha256:preview.archiveSha256};
  assert.equal((await f.installer.installLocalZip(async()=>changed,options)).kind,'failure');
  assert.equal(await f.fs.kind('skills/zip-demo'),null);
  assert.equal((await f.installer.installLocalZip(async()=>archive,options)).kind,'success');
});
test('chat skill import persists only relative reference names and the reviewed instruction',async()=>{
  const archive=zip([['demo/SKILL.md',skill('demo','selected')],['demo/references/nested/guide.md','excluded body'],
    ['other/references/ignored.md','unrelated'],['demo/scripts/main.js','untrusted script']]);
  const selected=await readSkill(archive,{...codec,decode:bytes=>new TextDecoder().decode(bytes)});
  assert.deepEqual(selected.loadedReferences,['references/nested/guide.md']);
  let raw='';
  const open=()=>new UserSkills({read:async()=>raw,write:async text=>{raw=text;}},async()=>selected);
  const first=open();await first.change('demo',selected);await first.change('demo',true);
  const restored=open();await restored.load();
  assert.deepEqual(restored.list()[0].loadedReferences,selected.loadedReferences);
  assert.doesNotMatch(raw,/excluded body|untrusted script|ignored|unrelated/);
  assert.match(restored.guidance(),/# demo/);assert.doesNotMatch(restored.guidance(),/excluded body|main\.js/);
});
test('directory and storage no longer stop at 500 entries or one million characters',async()=>{
  const rows=Array.from({length:501},(_,i)=>({id:'skill-'+i,name:'Skill '+i,description:'demo',installed:true,source:'user'}));
  assert.equal(projectSkillDirectory(rows)?.user.length,501);assert.equal(projectBundledSkillCatalog(rows)?.length,501);
  let raw='';
  const open=()=>new UserSkills({read:async()=>raw,write:async text=>{raw=text;}},async()=>null);
  const first=open();
  for(const row of rows.slice(0,3))await first.change(row.id,{...row,active:false,instructions:'a'.repeat(400000)});
  assert.ok(raw.length>1000000);
  const restored=open();await restored.load();assert.deepEqual(restored.list().map(i=>i.instructions.length),[400000,400000,400000]);
});
