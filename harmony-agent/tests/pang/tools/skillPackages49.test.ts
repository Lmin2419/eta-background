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

import {skillImageLink,skillImage} from '../../../entry/src/main/ets/core/eta/skills/skillSource';
import {skillLink} from '../../../entry/src/main/ets/core/eta/skills/skillTransfer';
import {reviewSkillLink} from '../../../entry/src/main/ets/core/pang/tools/userSkills';
import {offlineQr} from '../../../entry/src/main/ets/core/eta/offlineQr';
import {readQrLuma} from '../../../entry/src/main/ets/core/eta/offlineQrReader';
test('a selected QR image only supplies the complete, confirmed skill ZIP, never another URL',async()=>{
  const link=skillLink(archive(64))!;
  const qr=offlineQr(link)!,size=(qr.side+8)*4;
  const pixels=new Uint8Array(size*size).fill(255);
  for(let r=0;r<qr.side;r++)for(let c=0;c<qr.side;c++)if(qr.modules[r*qr.side+c]){
    for(let i=0;i<4;i++){
      const at=((r+4)*4+i)*size+(c+4)*4;
      pixels.fill(0,at,at+4);
    }
  }
  const png=new Uint8Array([137,80,78,71,13,10,26,10]),jpeg=new Uint8Array([255,216,255]);
  assert.equal(skillImage(png.subarray(0,7)),false);
  assert.equal(skillImage(archive(4)),false);
  for(const bytes of [png,jpeg]){
    const src=await skillImageLink(bytes,async()=>readQrLuma(pixels,size,size));
    assert.equal(src,link);
    assert.equal((await reviewSkillLink(src,codec49)).name,'timer');
    await assert.rejects(skillImageLink(bytes,async()=>'https://example.org'),/INVALID_SKILL_IMAGE/);
    await assert.rejects(skillImageLink(bytes,async()=>null),/INVALID_SKILL_IMAGE/);
  }
  const over=new Uint8Array(16*1024*1024+1);
  over.set(png);
  await assert.rejects(skillImageLink(over,async()=>link),/INVALID_SKILL_IMAGE/);
});

import {exportBuiltin} from '../../../entry/src/main/ets/core/pang/tools/builtinExport';
import {BUILTIN_SKILLS} from '../../../entry/src/main/ets/core/eta/skills/builtinSkills';
import {visitZipMembers} from '../../../entry/src/main/ets/core/eta/skills/skillZip';
import {SKILL_LIMITS} from '../../../entry/src/main/ets/core/eta/skills/skillTypes';
import {ActiveSkills} from '../../../entry/src/main/ets/core/pang/tools/activeSkills';
test('only original built-in documents can be shared, with exact ZIP payload and no install override',async()=>{
 const encode=(text:string)=>Buffer.from(text);
 assert.throws(()=>exportBuiltin('missing',encode));
 for(const original of BUILTIN_SKILLS){
   const {item,bytes}=exportBuiltin(original.id,encode);
   const visited:string[]=[];
   await visitZipMembers(bytes,skillUtf8,codec49.inflateRaw,SKILL_LIMITS,()=>false,async()=>{},async(path,directory,content)=>{
     assert.equal(directory,false);
     const file=original.files.find(f=>original.id+'/'+f.path===path)!;
     assert.equal(skillUtf8(content),file.content);
     visited.push(path);
   });
   assert.equal(visited.length,original.files.length);
   assert.equal(item.transferLink,skillLink(bytes)??undefined);
   await assert.rejects(readSkill(bytes,codec49,true));
 }
});
test('an Android removed_builtin entry can be reinstalled without activating it when persistence fails',async()=>{
 let raw=JSON.stringify({'skill-creator':{source:'builtin',installState:'removed_builtin',enabled:false}});
 let fail=false;
 const memory={read:async()=>raw,write:async(value:string)=>{if(fail)throw Error('full');raw=value;}};
 const store=new ActiveSkills(memory);
 await store.load();assert.deepEqual(store.unavailable(),['skill-creator']);
 await assert.rejects(store.set('skill-creator',true));assert.equal(store.guidance(),'');
 fail=true;await assert.rejects(store.reinstall('skill-creator'));assert.equal(store.guidance(),'');
 fail=false;await store.reinstall('skill-creator');
 const reopened=new ActiveSkills(memory);await reopened.load();assert.deepEqual(reopened.unavailable(),[]);
 assert.deepEqual(reopened.snapshot(),['skill-creator']);
 await assert.rejects(reopened.reinstall('skill-creator'));
});
