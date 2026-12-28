import test from 'node:test';
import assert from 'node:assert/strict';
import { PangLocalRoleRepository } from '../../../entry/src/main/ets/core/role/localRoleLibrary';
import { duplicatePortrait,roleThumbnail } from '../../../entry/src/main/ets/core/role/rolePortrait';
import { AttachmentShelf } from '../../../entry/src/main/ets/core/pang/media/chatAttachments';
import { attachmentKey } from '../../../entry/src/main/ets/core/pang/media/attachmentKeys';

test('A15 reserved portrait survives reopen, duplicate owns a separate copy and a stale save cleans up',async()=>{
  let raw='';
  const open=()=>new PangLocalRoleRepository({read:async()=>raw,write:async value=>{raw=value;}},()=> 'unused');
  const key=attachmentKey('00000000-0000-0000-0000-000000000001','portrait.png',true);
  const second=attachmentKey('00000000-0000-0000-0000-000000000002','portrait.png',true);
  const removed:string[]=[];
  const shelf:AttachmentShelf={thumbnail:(id,k)=>id+'/'+k,receive:async()=>[second],select:async()=>[],
    remove:async(id,k)=>{removed.push(id+'/'+k);},read:async()=>{throw Error('no read');}};
  await open().save({name:'角色',description:'设定',avatarKey:key},null,'first');
  const r=(await open().list())[0];
  assert.equal(roleThumbnail(shelf,r.id,r.avatarKey),'role_first/'+key);
  const binding=await open().story(r,false);
  assert.equal(binding.avatarKey,key);assert.equal(binding.characterId,'first');
  await duplicatePortrait(open(),shelf,r,'角色 2','second');
  assert.equal((await open().list())[1].avatarKey,second);
  await open().save({name:r.name,description:r.description,avatarKey:''},r);
  assert.equal((await open().list())[0].avatarKey,undefined);
  await assert.rejects(duplicatePortrait(open(),shelf,r,'角色 3','third'));
  assert.deepEqual(removed,['role_third/'+second]);
  assert.equal(roleThumbnail(shelf,'first','../other'),'');
});
