import test from 'node:test';
import assert from 'node:assert/strict';
import { outputLongImage,validLongPng,type ImageOutputPort } from '../../../entry/src/main/ets/core/pang/data/longImageOutput';

const image={width:1,height:1,data:new Uint8ClampedArray([0,0,0,255])};
const onePixel=Uint8Array.from(Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=','base64')).buffer;
const uri='file://private/rand.png';
function fixture(){
  const log:string[]=[];
  const port:ImageOutputPort={
    encode:async(i)=>{assert.equal(i,image);log.push('encode');return onePixel;},
    stage:async b=>{assert.equal(b,onePixel);log.push('stage');return uri;},
    share:async u=>{assert.equal(u,uri);log.push('sheet');},
    choose:async u=>{assert.equal(u,uri);log.push('choose');return 'album';},
    write:async(t,b)=>{assert.equal(t,'album');assert.equal(b,onePixel);log.push('write');},
    release:(u,d)=>{assert.equal(u,uri);log.push(d?'later':'release');}
  };
  return {log,port};
}
test('album save confirms only after full write and share opens the native sheet with a delayed release',async()=>{
  const f=fixture();
  assert.equal(await outputLongImage(image,false,()=>true,f.port),'saved');
  assert.deepEqual(f.log,['encode','stage','choose','write','release']);
  f.log.length=0;
  assert.equal(await outputLongImage(image,true,()=>true,f.port),'shown');
  assert.deepEqual(f.log,['encode','stage','sheet','later']);
});
test('closed, superseded and cancelled selections cannot publish, even if they changed in the picker',async()=>{
  for(const at of [0,1,2,3]){
    const f=fixture();
    assert.equal(await outputLongImage(image,false,()=>f.log.length<at,f.port),'stale');
    assert.deepEqual(f.log,['encode','stage','choose'].slice(0,at).concat(at>=2?['release']:[]));
  }
  const f=fixture();f.port.choose=async()=>'';
  assert.equal(await outputLongImage(image,false,()=>true,f.port),'cancelled');
  assert.deepEqual(f.log,['encode','stage','release']);
});
test('truncated or rescaled image, short write and unavailable destination fail without a false receipt',async()=>{
  assert.equal(validLongPng(onePixel,1,1),true);
  assert.equal(validLongPng(onePixel.slice(0,60),1,1),false);
  assert.equal(validLongPng(onePixel,1,2),false);
  const f=fixture();
  assert.equal(await outputLongImage({...image,width:2},false,()=>true,f.port),'failed');
  assert.deepEqual(f.log,[]);
  f.port.write=async()=>{throw Error('short');};
  assert.equal(await outputLongImage(image,false,()=>true,f.port),'failed');
  assert.deepEqual(f.log,['encode','stage','choose','release']);
  f.log.length=0;f.port.share=async()=>{throw Error('unavailable');};
  assert.equal(await outputLongImage(image,true,()=>true,f.port),'failed');
  assert.deepEqual(f.log,['encode','stage','release']);
});
