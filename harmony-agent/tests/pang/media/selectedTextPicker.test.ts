import test from 'node:test';
import assert from 'node:assert/strict';
import { chooseSelectedText,SelectedTextHandle,SelectedTextPickerPort,SelectedTextStamp,textMime } from '../../../entry/src/main/ets/core/pang/media/selectedTextPicker';
const stamp=(size:number):SelectedTextStamp=>({regular:true,size,ino:'9007199254740993',mtime:2,ctime:3});
class Synthetic implements SelectedTextHandle {
  closes=0;reads=0;stats=0; mutate=false;badRead=false;closeFault=false;regular=true;limitSize=0;
  constructor(readonly name:string,private source:Uint8Array,private afterRead?:()=>void){}
  async stat(){this.stats++;return {...stamp(this.limitSize||this.source.length),regular:this.regular,mtime:this.mutate&&this.stats>1?9:2};}
  async read(buffer:ArrayBuffer,offset:number){this.reads++;const n=Math.min(5,buffer.byteLength,this.source.length-offset);if(n>0)new Uint8Array(buffer).set(this.source.subarray(offset,offset+n));this.afterRead?.();return this.badRead?0:n;}
  async close(){this.closes++;if(this.closeFault)throw Error('synthetic close');}
}
const fixture=(name='synthetic.md',text='# Sample\nLiteral [link](https://example.invalid)')=>new Synthetic(name,new TextEncoder().encode(text));
const port=(h:SelectedTextHandle|null):SelectedTextPickerPort=>({selectOpen:async()=>h});
test('picker session consumes exact synthetic selected handle, paged literal text and closes it',async()=>{
 const h=fixture(),r=await chooseSelectedText(port(h),()=>true);
 assert.equal(r.status,'opened');assert.match(r.pages[0].slice.text,/Literal \[link\]\(https:\/\/example.invalid\)/);assert.equal(h.closes,1);assert.ok(h.reads>1);assert.equal(h.stats,2);
 assert.equal('uri' in r,false);assert.equal('bytes' in r,false);
});
test('product complete-file preview retains final text beyond the legacy 512-byte prefix',async()=>{
 const source='第 1 行\n'+Array.from({length:123},(_,i)=>'sample '+i+' '+'.'.repeat(70)).join('\n')+'\n最后一行';
 const h=fixture('larger.md',source),r=await chooseSelectedText(port(h),()=>true);
 assert.equal(r.status,'opened');assert.equal(r.pages.length,2);assert.match(r.pages[1].slice.text,/最后一行/);assert.equal(h.closes,1);
});
test('picker cancelled or stale does not read, even with a late selected handle',async()=>{
 assert.equal((await chooseSelectedText(port(null),()=>true)).status,'cancelled');
 let called=0;assert.equal((await chooseSelectedText({selectOpen:async()=>{called++;return null;}},()=>false)).status,'cancelled');assert.equal(called,0);
 let current=true;const h=fixture();const late={selectOpen:async()=>{current=false;return h;}};
 assert.equal((await chooseSelectedText(late,()=>current)).status,'cancelled');assert.equal(h.reads,0);assert.equal(h.closes,1);
});
test('owner change while reading closes and never produces pages',async()=>{
 let current=true;const h=new Synthetic('fixture.txt',new TextEncoder().encode('some synthetic text'),()=>{current=false;});
 const r=await chooseSelectedText(port(h),()=>current);assert.equal(r.status,'cancelled');assert.equal(r.pages.length,0);assert.equal(h.closes,1);
});
test('invalid extension/name and empty/oversized/nonregular data never read',async()=>{
 assert.equal(textMime('Sample.MD'),'text/markdown');assert.equal(textMime('a.txt'),'text/plain');
 for(const h of [fixture('document.pdf'),fixture('../a.txt'),fixture('example.txt ','abc'),fixture('empty.md',''),fixture('big.txt','x'.repeat(16001))]) {
  const r=await chooseSelectedText(port(h),()=>true);assert.equal(r.status,'invalid');assert.equal(h.reads,0);assert.equal(h.closes,1);
 }
 const h=fixture();h.regular=false;assert.equal((await chooseSelectedText(port(h),()=>true)).status,'invalid');assert.equal(h.reads,0);assert.equal(h.closes,1);
});
test('binary signatures, malformed UTF-8, changed content stamp, short reads and failed closes do not render',async()=>{
 const changed=fixture();changed.mutate=true;
 const short=fixture();short.badRead=true;
 const close=fixture();close.closeFault=true;
 for(const h of [new Synthetic('bad.txt',new Uint8Array([255,0,255])), fixture('bad.txt','%PDF-1.fake'),changed,short,close]){
  const r=await chooseSelectedText(port(h),()=>true);assert.equal(r.status,h===close?'close-failed':'invalid');assert.equal(r.pages.length,0);assert.equal(h.closes,1);
 }
});
