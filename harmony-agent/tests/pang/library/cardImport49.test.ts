// CharacterCardImportMessages.kt, CharacterCardCodec.kt, CharacterShareLink.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import { crc32 } from '../../../entry/src/main/ets/core/backup';
import { PangLocalRoleRepository } from '../../../entry/src/main/ets/core/role/localRoleLibrary';
import { attachmentKey } from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';
import { CardEncoding,cardExcerpt,cardLimit,compatibility,exportCard,linkLimit,parseCharacter,previewCharacter,
  previewCharacterLink,shareCharacterLink } from '../../../entry/src/main/ets/core/pang/library/characterCodec';
import { importCharacter,prepareCharacterFile,exportCharacterPng } from '../../../entry/src/main/ets/core/pang/library/characterFiles';

const codec:CardEncoding={
  utf8:s=>new Uint8Array(Buffer.from(s)),text:b=>new TextDecoder('utf-8',{fatal:true}).decode(b),
  base64:b=>Buffer.from(b).toString('base64'),decode64:v=>new Uint8Array(Buffer.from(v,'base64'))
};
const image=codec.decode64('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGP4//8/AAX+Av4N70a4AAAAAElFTkSuQmCC');
const source={name:'Nova',description:'Astro 🐈',first_mes:'Hi',extensions:{fav:true},creatorcomment:'note',tags:['space']};
const role={id:'r',name:'Nova',description:'Astro 🐈',favorite:true,cardJson:JSON.stringify(source)};
const png=()=>exportCharacterPng(role,image,codec);
const read=()=>Promise.resolve(null);
test('Character imports strictly validate UTF-8, metadata and worldbook fields, including Android byte limits',()=>{
  assert.throws(()=>previewCharacter(new Uint8Array([0xc0,0x80]),codec),/CARD_INVALID_UTF8/);
  assert.throws(()=>previewCharacter(new Uint8Array(cardLimit+1),codec),/CARD_TOO_LARGE/);
  assert.throws(()=>parseCharacter('{'),/CARD_INVALID_JSON/);
  assert.throws(()=>parseCharacter('[]'),/CARD_INVALID_JSON/);
  assert.throws(()=>parseCharacter('{"spec":"chara_card_v9"}'),/CARD_UNSUPPORTED_SPEC/);
  for(const bad of [{},{name:' '},{...source,tags:[3]},{...source,scenario:false},{...source,alternate_greetings:[null]},
    {...source,extensions:[]},{...source,character_book:null},{spec:'chara_card_v3'}]){
    assert.throws(()=>parseCharacter(JSON.stringify(bad)),/CARD_INVALID_DATA/);
  }
  for(const book of [{scan_depth:-1},{token_budget:1.5},{recursive_scanning:0},{extensions:[]},{entries:{}},
    {entries:[null]},...['keys','secondary_keys','content','enabled','constant','selective','case_sensitive','use_regex',
      'insertion_order','priority','extensions'].map(key=>({entries:[{[key]:null}]}))]){
    assert.throws(()=>parseCharacter(JSON.stringify({...source,character_book:book})),/CARD_INVALID_DATA/);
  }
  assert.equal(cardExcerpt('文字🐈尾巴',3),'文字…');assert.equal(cardExcerpt('ab',2),'ab');
});
test('Compatibility notes classify unsupported features without executing scripts or resolving external assets',()=>{
  const feature={...source,first_mes:'{{odd:param}} {{//ignore}} <p>example</p>',character_book:{entries:[
    {content:'{{unknown}}',use_regex:true,keys:['/role/']},{content:'plain'}]},group_only_greetings:['welcome'],assets:[{uri:'https://invalid.example'}],
    extensions:{advanced:{Regex:{enabled:true},script:['never()']},depth_prompt:{depth:-1,prompt:'bad'}}};
  const loneFlag=parseCharacter(JSON.stringify({...source,character_book:{entries:[{content:'plain',use_regex:true}]}}));
  assert.deepEqual(compatibility(loneFlag),[]);
  const card=parseCharacter(JSON.stringify(feature));
  assert.deepEqual(compatibility(card).map(n=>n.issue),['macros','html','regex','script','depth','worldbook','assets','group']);
  assert.equal(compatibility(card).find(n=>n.issue==='worldbook')!.count,1);
  assert.deepEqual(compatibility(parseCharacter(JSON.stringify({...source,first_mes:'{{char}} {{//ignored}} <CHAR>',extensions:{regex:false,script:[]}}))),[]);
  assert.equal(JSON.parse(exportCard({...role,cardJson:JSON.stringify(feature)},3)).data.extensions.advanced.script[0],'never()');
});
test('Offline links strictly round trip the canonical base64url card without padding or remote requests',()=>{
  const link=shareCharacterLink(role,codec)!;
  assert.match(link,/^etax:\/\/character\/v1#[A-Za-z0-9_-]+$/);
  const imported=previewCharacterLink(' '+link+' ',codec);
  assert.equal(imported.name,role.name);assert.equal(imported.description,role.description);assert.equal(imported.favorite,true);
  assert.equal(JSON.parse(imported.cardJson).data.creator_notes,'note');
  for(const bad of ['etax://character/v1#','etax://character/v1#A',link+'=','https://example.com','not a card']){
    assert.throws(()=>previewCharacterLink(bad,codec),/CARD_LINK_INVALID/);
    assert.throws(()=>previewCharacterLink(bad,codec,true),/CARD_QR_FOREIGN/);
  }
  assert.equal(shareCharacterLink({...role,description:'猫'.repeat(5000)},codec),null);
  assert.throws(()=>previewCharacterLink('x'.repeat(linkLimit+1),codec),/CARD_LINK_TOO_LARGE/);
});
test('PNG prioritizes V3, validates CRC, never falls back to V2 if damaged and replaces both payloads on export',async()=>{
  const data=png();
  const file=await prepareCharacterFile(data,codec,async()=>{throw Error('unneeded');});
  assert.equal(file.original,data);assert.equal(file.card.format,'PNG');
  assert.equal(JSON.parse(file.card.cardJson).spec,'chara_card_v3');assert.equal(file.card.favorite,true);
  const round=exportCharacterPng({...role,name:'New',favorite:false},data,codec);
  assert.equal(Buffer.from(round).toString('latin1').split('chara\0').length,2);
  assert.equal(Buffer.from(round).toString('latin1').split('ccv3\0').length,2);
  const current=await prepareCharacterFile(round,codec,read);
  assert.equal(current.card.name,'New');assert.equal(current.card.favorite,false);
  const corrupt=data.slice();corrupt[20]^=1;
  await assert.rejects(prepareCharacterFile(corrupt,codec,read),/CARD_INVALID_PNG/);
  const offset=Buffer.from(data).indexOf('ccv3\0'),view=new DataView(data.buffer);
  const end=offset+view.getUint32(offset-8);
  data[offset+5]=33;
  view.setUint32(end,crc32(data.subarray(offset-4,end)));
  await assert.rejects(prepareCharacterFile(data,codec,async()=>shareCharacterLink(role,codec)),/CARD_V3_INVALID/);
});
test('An untagged PNG or JPEG can contain an offline link. No QR, foreign code and oversized images are distinct',async()=>{
  const jpeg=new Uint8Array([255,216,255]);
  await assert.rejects(prepareCharacterFile(jpeg,codec,read),/CARD_QR_MISSING/);
  await assert.rejects(prepareCharacterFile(image,codec,read),/CARD_METADATA_MISSING/);
  await assert.rejects(prepareCharacterFile(new Uint8Array(32*1024*1024+1),codec,read),/CARD_TOO_LARGE/);
  for(const bytes of [jpeg,image]){
    await assert.rejects(prepareCharacterFile(bytes,codec,async()=> 'http://example.org'),/CARD_QR_FOREIGN/);
    const file=await prepareCharacterFile(bytes,codec,async()=>shareCharacterLink(role,codec));
    assert.equal(file.card.name,'Nova');assert.equal(file.original,undefined);
  }
});
test('Preview does not write. Confirming same name twice preserves both cards, favorite and photo. Failure rolls staging back',async()=>{
  let state='',next=0,reject=false;
  const storage={read:async()=>state,write:async(text:string)=>{if(reject)throw Error('save');state=text;}};
  const repo=new PangLocalRoleRepository(storage,()=>String(++next));
  const photos=new Set<string>(),key=attachmentKey('11111111-1111-1111-1111-111111111111','portrait.png');
  const images={store:async(id:string,data:Uint8Array)=>{assert.ok(data.length>image.length);photos.add(id);return key;},
    discard:async(id:string)=>{photos.delete(id);}};
  const file=await prepareCharacterFile(png(),codec,read);
  assert.equal(state,'');assert.equal(photos.size,0);
  await importCharacter(file,repo,images);await importCharacter(file,repo,images);
  const restored=await new PangLocalRoleRepository(storage,()=>String(++next)).list();
  assert.equal(restored.length,2);assert.notEqual(restored[0].id,restored[1].id);
  for(const item of restored){assert.equal(item.favorite,true);assert.equal(item.name,'Nova');assert.equal(item.avatarKey,key);}
  reject=true;
  await assert.rejects(importCharacter(file,repo,images),/save/);
  assert.equal(photos.size,2);assert.equal((await repo.list()).length,2);
});
