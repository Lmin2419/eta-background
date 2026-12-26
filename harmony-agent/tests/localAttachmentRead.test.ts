import test from 'node:test';
import assert from 'node:assert/strict';
import { LocalAttachmentReadHandle, LocalAttachmentStat, normalizeLocalAttachmentInode, previewSingleLocalHandle } from '../entry/src/main/ets/core/attachment/localAttachmentRead';
import { AttachmentPreviewSelection } from '../entry/src/main/ets/core/attachment/selectedAttachmentPreview';

class SyntheticHandle implements LocalAttachmentReadHandle {
  calls:string[]=[];
  buffer:Uint8Array|undefined;
  current:LocalAttachmentStat={size:2048,mtime:1,ctime:2,inode:'123',local:true,regular:true};
  short=false; changed=false; failClose=false; failedRead=false; afterRead:()=>void=()=>{};
  stat():LocalAttachmentStat{
    this.calls.push('stat');
    return {...this.current,mtime:this.changed&&this.calls.includes('read')?99:this.current.mtime};
  }
  readPrefix(buffer:ArrayBuffer):number{
    this.calls.push('read');
    this.buffer=new Uint8Array(buffer);this.buffer.fill(65);
    this.afterRead();
    if(this.failedRead)throw Error('synthetic-private');
    return this.short?buffer.byteLength-1:buffer.byteLength;
  }
  close():void{this.calls.push('close');if(this.failClose)throw Error('synthetic-private');}
}
const name={displayName:'fixture.txt',expectedMime:'text/plain'} as const;
function invoke(handle:SyntheticHandle,stillCurrent:()=>boolean=()=>true){
  const selection=new AttachmentPreviewSelection(),generation=selection.begin();
  return {selection,result:previewSingleLocalHandle(handle,name,selection,generation,stillCurrent)};
}
test('one actual bounded read, prefix wiped and candidate only after close succeeds',()=>{
  const h=new SyntheticHandle(),s=new AttachmentPreviewSelection(),g=s.begin();
  h.close=()=>{assert.deepEqual(s.snapshot(),[]);h.calls.push('close');};
  assert.equal(previewSingleLocalHandle(h,name,s,g,()=>true),'accepted');
  assert.deepEqual(h.calls,['stat','read','stat','close']);
  assert.equal(h.buffer?.byteLength,512);assert.equal(h.buffer?.every(b=>b===0),true);
  assert.equal(s.snapshot()[0].sizeBytes,2048);
});
test('unknown or cloud and invalid ordinary file status rejects with no read',()=>{
  for(const change of [{local:false},{regular:false},{size:0},{size:4_000_001},{mtime:NaN},{inode:''},{inode:'undefined'},{inode:'0'},{inode:'18446744073709551616'}]){
    const h=new SyntheticHandle();h.current={...h.current,...change};
    const r=invoke(h);assert.equal(r.result,'rejected');assert.deepEqual(r.selection.snapshot(),[]);
    assert.deepEqual(h.calls,['stat','close']);
  }
});
test('short read, changed stat and native read failure are never retried or accepted',()=>{
  for(const option of ['short','changed','failedRead'] as const){
    const h=new SyntheticHandle();h[option]=true;
    const r=invoke(h);assert.equal(r.result,'rejected');assert.deepEqual(r.selection.snapshot(),[]);
    assert.equal(h.calls.filter(x=>x==='read').length,1);assert.equal(h.calls.at(-1),'close');
    assert.equal(h.buffer?.every(b=>b===0),true);
  }
});
test('close failure prevents candidate even after complete valid prefix, no close retry',()=>{
  const h=new SyntheticHandle();h.failClose=true;
  const r=invoke(h);assert.equal(r.result,'cleanup-failed');assert.deepEqual(r.selection.snapshot(),[]);
  assert.equal(h.calls.filter(x=>x==='close').length,1);assert.equal(h.buffer?.every(b=>b===0),true);
});
test('foreground or scope invalidated before or during read closes without candidate',()=>{
  const before=new SyntheticHandle();
  assert.equal(invoke(before,()=>false).result,'stale');assert.deepEqual(before.calls,['close']);
  const during=new SyntheticHandle();let visible=true;during.afterRead=()=>{visible=false;};
  const r=invoke(during,()=>visible);assert.equal(r.result,'stale');assert.deepEqual(r.selection.snapshot(),[]);
  assert.deepEqual(during.calls,['stat','read','close']);assert.equal(during.buffer?.every(b=>b===0),true);
});


test('native inode normalization refuses missing, non-bigint, nonpositive or overflow values',()=>{
  assert.equal(normalizeLocalAttachmentInode(17n),'17');
  assert.equal(normalizeLocalAttachmentInode(0xffffffffffffffffn),'18446744073709551615');
  for(const invalid of [undefined,null,'17',17,NaN,0n,-1n,0x10000000000000000n]){
    assert.equal(normalizeLocalAttachmentInode(invalid),'');
  }
});
