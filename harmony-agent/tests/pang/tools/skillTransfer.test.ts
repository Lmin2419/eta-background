// Ported from agent/skill/SkillPackageInstallerTest.kt and SkillTransferImageTest.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11). Local offline archive handoff.
import test from 'node:test';
import assert from 'node:assert/strict';
import {codec,fixture,skill,zip} from '../../eta/support/skillFixture';
import {readSkillLink,skillLink,SKILL_LINK_BYTES} from '../../../entry/src/main/ets/core/eta/skills/skillTransfer';
import {readSkill,reviewSkillLink,UserSkills} from '../../../entry/src/main/ets/core/pang/tools/userSkills';

const reader={...codec,decode:(b:Uint8Array)=>new TextDecoder('utf-8',{fatal:true}).decode(b)};
const document=skill('share','Share a package.');
const asset=Uint8Array.of(0,1,2,127);
const archive=zip([['share/SKILL.md',document],['share/assets/sample.bin',asset]]);

test('installedSkillExportsWithAssetsAndImportsFromTheReviewedLink',async()=>{
  let saved='';
  const sender=()=>new UserSkills({read:async()=>saved,write:async raw=>{saved=raw;}},async()=>readSkill(archive,reader,true));
  const source=sender(),preview=(await source.pick())!;
  assert.equal(preview.id,'share');
  assert.deepEqual(preview.assetPaths,['assets/sample.bin']);
  assert.equal(saved,'');
  await source.installReviewed([preview],source.version);
  await source.change('share',true);
  const reopened=sender();
  await reopened.load();
  const link=reopened.list()[0].transferLink!;
  assert.equal(link,'etax://skill/v1#'+Buffer.from(archive).toString('base64url'));
  assert.ok(!reopened.guidance().includes(link));
  const reviewed=await reviewSkillLink(link,reader);
  assert.equal(reviewed.id,'share');
  assert.equal(reviewed.active,false);
  assert.deepEqual(reviewed.assetPaths,['assets/sample.bin']);
  const receiver=await fixture();
  const open=async()=>readSkillLink(reviewed.transferLink!)!;
  const inspected=await receiver.installer.inspectLocalZip(open);
  assert.equal(inspected.kind,'inspection');
  if(inspected.kind!=='inspection')assert.fail('missing review');
  assert.deepEqual(inspected.candidates.map(item=>item.id),['share']);
  assert.equal(await receiver.fs.kind('skills/share'),null);
  const result=await receiver.installer.installLocalZip(open,{expectedArchiveSha256:inspected.archiveSha256});
  assert.equal(result.kind,'success');
  assert.deepEqual([...await receiver.fs.read('skills/share/assets/sample.bin',4)],[...asset]);
  assert.equal(skillLink(new Uint8Array(SKILL_LINK_BYTES+1)),null);
  assert.equal(readSkillLink(link+'='),null);
  assert.equal(readSkillLink(link.replace('etax://skill/','https://example.com/')),null);
});

test('review preserves canonical Android links at byte boundaries and rejects other payloads',async()=>{
  for(const n of [1,2,3,4,127,1024,SKILL_LINK_BYTES-1,SKILL_LINK_BYTES]){
    const bytes=Uint8Array.from({length:n},(_,i)=>(i*39+87)%256);
    const link=skillLink(bytes)!;
    assert.equal(link,'etax://skill/v1#'+Buffer.from(bytes).toString('base64url'));
    assert.deepEqual(readSkillLink(link),bytes);
  }
  assert.equal(skillLink(new Uint8Array()),null);
  for(const value of ['','etax://skill/v1#','etax://skill/v1#A','etax://skill/v1#AB','etax://skill/v1#AA==',
    'etax://skill/v2#AQ','https://example.com/','etax://skill/v1#A/+A']){
    assert.equal(readSkillLink(value),null);
    await assert.rejects(reviewSkillLink(value,reader));
  }
  await assert.rejects(reviewSkillLink(skillLink(asset)!,reader));
});

test('a local review retains only the selected documentation when unrelated files accompany it',async()=>{
  for(const path of ['other/readme.txt','share/scripts/example.txt','share/references/binary.dat']){
    const bytes=zip([['share/SKILL.md',document],[path,asset]]);
    const item=await readSkill(bytes,reader,true);
    assert.equal(item.id,'share');
    assert.equal(item.transferLink,undefined);
    assert.equal(item.assetPaths,undefined);
    await assert.rejects(reviewSkillLink(skillLink(bytes)!,reader),/UNREVIEWED_SKILL_FILES/);
  }
});

test('a reviewed link cannot replace an entry that changed while the confirmation was visible',async()=>{
  let saved='';
  const store=new UserSkills({read:async()=>saved,write:async value=>{saved=value;}},async()=>null);
  const selected=await reviewSkillLink(skillLink(archive)!,reader);
  const activeAtSelection=store.version;
  assert.equal(saved,'');
  await store.change('share',{id:'share',name:'share',instructions:'other',description:'local',active:false});
  await assert.rejects(store.installReviewed([selected],activeAtSelection,'share'),/SKILL_CHANGED/);
  assert.equal(store.list()[0].instructions,'other');
  await store.installReviewed([selected],store.version,'share');
  assert.equal(store.list()[0].active,false);
  assert.deepEqual(store.list()[0].assetPaths,['assets/sample.bin']);
  assert.equal(store.guidance(),'');
  assert.deepEqual(await readSkillLink(store.list()[0].transferLink!),new Uint8Array(archive));
});
