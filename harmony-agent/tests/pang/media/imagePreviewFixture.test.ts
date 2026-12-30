import test from 'node:test';
import assert from 'node:assert/strict';
import {inflateSync} from 'node:zlib';
import {crc32} from '../../../entry/src/main/ets/core/backup';
import {blackPng,whitePng} from '../../../entry/src/main/ets/core/pang/media/imagePreviewFixture';

for(const [name,image,level] of [['black',blackPng,0],['white',whitePng,255]] as const){
  test('synthetic '+name+' PNG has valid chunks and an opaque 1×1 pixel',()=>{
    const bytes=Buffer.from(image,'base64');
    assert.equal(bytes.subarray(0,8).toString('hex'),'89504e470d0a1a0a');
    let at=8;
    for(const chunk of ['IHDR','IDAT','IEND']){
      const end=at+8+bytes.readUInt32BE(at);
      assert.equal(bytes.toString('ascii',at+4,at+8),chunk);
      assert.equal(crc32(bytes.subarray(at+4,end)),bytes.readUInt32BE(end),chunk+' CRC');
      const data=bytes.subarray(at+8,end);
      if(chunk==='IHDR')assert.equal(data.toString('hex'),'00000001000000010804000000');
      if(chunk==='IDAT')assert.deepEqual([...inflateSync(data)],[1,level,255]);
      if(chunk==='IEND')assert.equal(data.length,0);
      at=end+4;
    }
    assert.equal(at,bytes.length);
  });
}
