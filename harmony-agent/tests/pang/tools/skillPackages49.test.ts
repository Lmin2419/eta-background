import test from 'node:test';
import assert from 'node:assert/strict';
import {codec,skill,zip} from '../../eta/support/skillFixture';
import {readSkill,skillShareZip,UserSkills} from '../../../entry/src/main/ets/core/pang/tools/userSkills';
import {keepSkillZip,restoreSkillZip} from '../../../entry/src/main/ets/core/eta/skills/skillArchive';
import {SKILL_LINK_BYTES} from '../../../entry/src/main/ets/core/eta/skills/skillTransfer';

const codec49={...codec,decode:(bytes:Uint8Array)=>new TextDecoder('utf-8',{fatal:true}).decode(bytes)};
function archive(size:number):Uint8Array{
  const bytes=Uint8Array.from({length:size},(_,i)=>(i*19)%255);
  return zip([['timer/SKILL.md',skill('timer','Daily reminders.')],['timer/assets/sample.bin',bytes]],false);
}
test('SkillShareDialog offers the original ZIP even after reopening a package too large for a link',async()=>{
  let stored='';
  const fresh=()=>new UserSkills({read:async()=>stored,write:async value=>{stored=value;}},async()=>null);
  for(const size of [13,2*SKILL_LINK_BYTES,8*SKILL_LINK_BYTES+1]){
    const zipped=archive(size);
    const reviewed=await readSkill(zipped,codec49,true);
    const store=fresh();await store.load();await store.change(reviewed.id,reviewed);
    const reopened=fresh();await reopened.load();
    const saved=reopened.list()[0];
    assert.equal(Boolean(saved.transferLink),size===13);
    assert.equal(Boolean(saved.archiveParts),size!==13);
    assert.deepEqual(saved.assetPaths,['assets/sample.bin']);
    const exported=await skillShareZip(saved,codec49);
    assert.deepEqual(Array.from(exported),Array.from(zipped));
    await assert.rejects(skillShareZip({...saved,instructions:'modified'},codec49));
    assert.equal(reopened.guidance(),'');
  }
});
test('failed or incomplete package review never shares stale bytes',async()=>{
  const reviewed=await readSkill(archive(20000),codec49,true);
  const pieces=reviewed.archiveParts!;
  assert.throws(()=>restoreSkillZip([]));
  assert.throws(()=>keepSkillZip(new Uint8Array()));
  assert.throws(()=>restoreSkillZip(pieces.slice().reverse()));
  assert.throws(()=>restoreSkillZip([...pieces,'bad']));
  await assert.rejects(skillShareZip({...reviewed,assetPaths:[]},codec49));
  const extra=await readSkill(zip([['timer/SKILL.md',skill('timer','Daily reminders.')],
    ['timer/export.txt','not included in the review']]),codec49,true);
  assert.equal(extra.archiveParts,undefined);
  assert.equal(extra.transferLink,undefined);
  await assert.rejects(skillShareZip(extra,codec49));
});

import {skillUtf8} from '../../../entry/src/main/ets/core/eta/skills/skillUtf8';
test('on-device ZIP decoding respects view boundaries, UTF-8 BOM, empty files and malformed text',()=>{
  assert.equal(skillUtf8(new Uint8Array()),'');
  const sample=Buffer.from('前\ufeff提醒⏱️🕐\ufeff后');
  assert.equal(skillUtf8(sample.subarray(3,sample.length-3)),'提醒⏱️🕐\ufeff');
  for(const seq of [[0xc0,0x80],[0xe0,0x80,0x80],[0x80],[0xed,0xa0,0x80],[0xf4,0x90,0x80,0x80],[0xe6,0x88]]){
    assert.throws(()=>skillUtf8(Uint8Array.from(seq)),/INVALID_UTF8/);
  }
});
