import test from 'node:test';
import assert from 'node:assert/strict';
import { AlbumPort,saveArticle } from '../../../entry/src/main/ets/core/pang/data/gallerySave49';

const image={width:1,height:1,data:new Uint8ClampedArray([0,0,0,255])};
const onePixel=Uint8Array.from(Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=','base64')).buffer;

function album(){
  const batches:number[]=[],released:string[]=[],written:string[]=[],removed:string[]=[];
  let count=0;
  const port:AlbumPort={
    encode:async()=>onePixel,
    stage:async()=>{const uri='source-'+count++;return {uri,release:()=>released.push(uri)};},
    create:async(uris,offset)=>{batches.push(uris.length);return uris.map((_,i)=>'new-'+(offset+i));},
    copy:async(from,to)=>{assert.equal(from.replace('source-','new-'),to);written.push(to);},
    rollback:async targets=>{removed.push(...targets);}
  };
  return {port,batches,released,written,removed};
}
test('the Android article budget crosses three album grants and keeps the original page order',async()=>{
  const x=album();const pages:number[]=[];
  assert.deepEqual(await saveArticle(213,i=>{pages.push(i);return image;},x.port,()=>true,()=>false),
    {state:'saved',cleanupComplete:true,pages:213});
  assert.deepEqual(x.batches,[100,100,13]);
  assert.deepEqual(pages,Array.from({length:213},(_,i)=>i));
  assert.equal(x.released.length,213);assert.equal(x.written.length,213);assert.equal(x.removed.length,0);
});
test('cancel after one batch removes only assets created by this attempt, including unfinished pages',async()=>{
  const x=album();
  const receipt=await saveArticle(107,()=>image,x.port,()=>true,()=>x.written.length===103);
  assert.deepEqual(receipt,{state:'cancelled',cleanupComplete:true,pages:0});
  assert.deepEqual(new Set(x.removed),new Set(Array.from({length:107},(_,i)=>'new-'+i)));
  assert.equal(x.released.length,107);assert.equal(x.written.length,103);
});
test('failed writes, refused rollback, stale selection, declined grant and partial target list stay distinct',async()=>{
  for(const issue of ['write','cleanup','stale','declined','partial']){
    const x=album();let valid=true;
    if(issue==='cleanup'||issue==='write')x.port.copy=async()=>{throw Error('disk');};
    if(issue==='cleanup')x.port.rollback=async()=>{throw Error('permission');};
    if(issue==='stale')x.port.copy=async()=>{valid=false;};
    if(issue==='partial')x.port.create=async()=>['new-0'];
    if(issue==='declined')x.port.create=async()=>[];
    const result=await saveArticle(2,()=>image,x.port,()=>valid,()=>false);
    assert.equal(result.state,issue==='stale'?'stale':issue==='declined'?'cancelled':'failed');
    assert.equal(result.cleanupComplete,issue!=='cleanup');
    assert.equal(x.released.length,2);assert.equal(result.pages,0);
    assert.equal(x.removed.length,issue==='declined'||issue==='cleanup'?0:issue==='partial'?1:2);
  }
});
test('no album operation happens before an explicit validated render',async()=>{
  const x=album();
  const failed=await saveArticle(2,()=>({...image,width:20}),x.port,()=>true,()=>false);
  assert.equal(failed.state,'failed');assert.equal(x.batches.length,0);
  x.port.encode=async()=>new ArrayBuffer(2);
  assert.equal((await saveArticle(3,()=>image,x.port,()=>true,()=>false)).state,'failed');
  assert.equal(x.batches.length,0);
});
