import { test } from 'node:test';
import assert from 'node:assert/strict';
import { characterFileName,characterPictureSize } from '../../../entry/src/main/ets/core/pang/library/characterExport';

test('suggested filenames remove control characters and file separators without splitting a surrogate pair',()=>{
  assert.equal(characterFileName('  A/B:C* .','png','role'),'A_B_C_ .png');
  assert.equal(characterFileName('  ... ','json','role'),'role.json');
  assert.equal(characterFileName('x'.repeat(63)+'💫','png','role'),'x'.repeat(63)+'.png');
  assert.equal(characterFileName('\u0000a\u0085b\u007f','json','role'),'_a_b_.json');
});

test('convert camera pictures using Android power-of-two subsampling and 64 MP guard',()=>{
  assert.deepEqual(characterPictureSize(1,4000),{width:1,height:1000});
  assert.deepEqual(characterPictureSize(3200,2400),{width:800,height:600});
  assert.deepEqual(characterPictureSize(1024,700),{width:1024,height:700});
  assert.deepEqual(characterPictureSize(8000,8000),{width:1000,height:1000});
  for(const invalid of [NaN,0,-1,Infinity,1024.5,8001])assert.throws(()=>characterPictureSize(invalid,8000));
});

import { base64Url,readBase64Url } from '../../../entry/src/main/ets/core/eta/portableBase64';

test('offline links match URL-safe unpadded Base64 for UTF-8, partial groups and arbitrary bytes',()=>{
  for(const value of [Buffer.from('小满 💫'),Buffer.from('a'),Buffer.from('xy'),Buffer.from('123'),
    Buffer.from(Array.from({length:256},(_,i)=>i)),Buffer.alloc(12288,255)]){
    const expected=value.toString('base64url');
    assert.equal(base64Url(value),expected);
    assert.deepEqual(readBase64Url(expected),new Uint8Array(value));
  }
  for(const bad of ['%','AB','ABC','Zg=','a','+/','ZG Vz'])assert.equal(readBase64Url(bad),null);
});
