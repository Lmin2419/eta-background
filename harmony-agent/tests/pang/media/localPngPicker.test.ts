import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {LocalPngPickerSession,LocalPngPickerPort,LocalPngHandle,LocalPngStamp,selectedLocalPngName} from '../../../entry/src/main/ets/core/pang/media/localPngPicker';
const PNG=new Uint8Array([137,80,78,71,13,10,26,10,0,0,0,13,73,72,68,82,0,0,0,2,0,0,0,1,8,6,0,0,0,244,34,127,138,0,0,0,14,73,68,65,84,120,156,99,248,207,192,240,31,4,1,16,248,3,253,78,149,193,111,0,0,0,0,73,69,78,68,174,66,96,130]);
const BASE='file://docs/storage/Users/currentUser/Download/';const URI=BASE+'fixture.png';
const stamp:LocalPngStamp={regular:true,localOnly:true,ino:7n,size:PNG.length,mtime:5,ctime:6,mtimeNs:5000000001n,ctimeNs:6000000001n};
function fixture(){const calls:string[]=[];let read=PNG;let before={...stamp},after={...stamp};let stat=0;
 const handle:LocalPngHandle={stat:async()=>{calls.push('stat');return stat++===0?before:after;},read:async(buffer)=>{calls.push('read');new Uint8Array(buffer).set(read);return read.length;},close:async()=>{calls.push('close');}};
 const port:LocalPngPickerPort={select:async()=>{calls.push('pick');return [URI]},isRemote:(uri)=>{assert.equal(uri,URI);calls.push('remote');return false;},canReadLocal:async(uri)=>{assert.equal(uri,URI);calls.push('local');return true;},openReadOnly:async(uri)=>{assert.equal(uri,URI);calls.push('open');return handle;}};
 return {calls,handle,port,setBefore:(s:Partial<LocalPngStamp>)=>{before={...stamp,...s};},setAfter:(s:Partial<LocalPngStamp>)=>{after={...stamp,...s};},setBytes:(b:Uint8Array)=>{read=b;}};}
test('only exact current user Download top-level PNG URI, decoded segment is name never access path',()=>{
 assert.equal(selectedLocalPngName(URI),'fixture.png');assert.equal(selectedLocalPngName(BASE+'%E5%9B%BE%20A.PNG'),'图 A.PNG');
 for(const uri of ['file://media/Photo/fixture.png','file://remote/a.png','https://example.invalid/a.png','file://docs/storage/Users/currentUser/Documents/a.png',BASE+'folder/a.png',BASE+'../a.png',BASE+'%2Fa.png',BASE+'%5Ca.png',BASE+'%252Fa.png',BASE+'a.png?networkid=x',BASE+'a.png#x',BASE+'.hidden.png',BASE+'x.jpg',BASE+'a%00.png',BASE+'%zz.png'])assert.equal(selectedLocalPngName(uri),null,uri);
});
test('explicit choice, local validation, same FD read/stat/close then only selected bytes; no URI in output',async()=>{
 const f=fixture(),session=new LocalPngPickerSession(f.port);const result=await session.choose(()=>true);assert.equal(result.status,'opened');assert.deepEqual(f.calls,['pick','remote','local','open','stat','read','stat','close']);if(result.status==='opened'){assert.deepEqual(result.selection.bytes,PNG);assert.equal(result.selection.candidate.displayName,'fixture.png');assert.ok(!JSON.stringify(result.selection.candidate).includes('file://'));}
});
test('no foreground/picker cancellation/multiple/invalid URI/remote/local unsupported stop before open',async()=>{
 let f=fixture();assert.deepEqual(await new LocalPngPickerSession(f.port).choose(()=>false),{status:'cancelled'});assert.deepEqual(f.calls,[]);
 for(const picked of [[],[URI,URI],[BASE+'x.jpg'],['file://docs/storage/Users/currentUser/other/x.png']]){f=fixture();f.port.select=async()=>picked;const result=await new LocalPngPickerSession(f.port).choose(()=>true);assert.equal(result.status,picked.length?'invalid':'cancelled');assert.ok(!f.calls.includes('open'));}
 f=fixture();f.port.isRemote=()=>true;assert.equal((await new LocalPngPickerSession(f.port).choose(()=>true)).status,'invalid');assert.ok(!f.calls.includes('open'));
 for(const unsupported of [async()=>false,async()=>{throw Error('unsupported URI');}]){f=fixture();f.port.canReadLocal=unsupported;assert.equal((await new LocalPngPickerSession(f.port).choose(()=>true)).status,'invalid');assert.ok(!f.calls.includes('open'));}
});
test('nonregular/cloud/invalid inode/size/missing precise times never read; all successfully opened handles close',async()=>{
 for(const bad of [{regular:false},{localOnly:false},{ino:0n},{size:4_000_001},{size:0},{mtimeNs:undefined},{ctimeNs:undefined}]){const f=fixture();f.setBefore(bad);assert.equal((await new LocalPngPickerSession(f.port).choose(()=>true)).status,'invalid');assert.deepEqual(f.calls.slice(-2),['stat','close']);assert.ok(!f.calls.includes('read'));}
});
test('short read, bad PNG, same-length change/change of inode or location rejected without retry',async()=>{
 for(const bad of [{size:PNG.length+1},{ino:8n},{localOnly:false},{mtimeNs:5000000002n},{ctime:7}]){const f=fixture();f.setAfter(bad);assert.equal((await new LocalPngPickerSession(f.port).choose(()=>true)).status,'invalid');assert.deepEqual(f.calls.slice(-4),['stat','read','stat','close']);}
 for(const bytes of [PNG.slice(0,-1),new Uint8Array(PNG.length)]){const f=fixture();f.setBytes(bytes);assert.equal((await new LocalPngPickerSession(f.port).choose(()=>true)).status,'invalid');assert.equal(f.calls.filter(c=>c==='read').length,1);assert.equal(f.calls.at(-1),'close');}
});
test('FD close uncertainty never publishes image and blocks further selection',async()=>{
 const f=fixture();f.handle.close=async()=>{f.calls.push('close');throw Error('unknown close');};const session=new LocalPngPickerSession(f.port);assert.equal((await session.choose(()=>true)).status,'close-failed');const before=f.calls.slice();assert.equal((await session.choose(()=>true)).status,'close-failed');assert.deepEqual(f.calls,before);
});
test('late selection after cancellation does not inspect or open; stale after FD acquisition closes without reading',async()=>{
 let f=fixture();let deliver!:(uris:string[])=>void;f.port.select=()=>new Promise(resolve=>{deliver=resolve;});let session=new LocalPngPickerSession(f.port);const late=session.choose(()=>true);assert.equal((await session.choose(()=>true)).status,'busy');session.cancel();deliver([URI]);assert.equal((await late).status,'cancelled');assert.deepEqual(f.calls,[]);
 f=fixture();let open!:(handle:LocalPngHandle)=>void;f.port.openReadOnly=()=>new Promise(resolve=>{open=resolve;});session=new LocalPngPickerSession(f.port);let active=true;const pending=session.choose(()=>active);while(!open)await new Promise(r=>setImmediate(r));active=false;open(f.handle);assert.equal((await pending).status,'cancelled');assert.equal(f.calls.at(-1),'close');assert.ok(!f.calls.includes('stat')&&!f.calls.includes('read'));
});
test('platform uses exact original URI local gate and only native readonly FD; product registration remains unchanged',()=>{
 const root=new URL('../../../entry/src/main/',import.meta.url),adapter=readFileSync(new URL('ets/platform/pang/media/LocalPngDocumentPicker.ets',root),'utf8'),ui=readFileSync(new URL('ets/ui/pang/media/LocalPngPickerSurface.ets',root),'utf8');
 assert.match(adapter,/maxSelectNumber=1/);assert.match(adapter,/fileSuffixFilters=\['\.png'\]/);assert.match(adapter,/fileIo\.access\(uri,fileIo\.AccessModeType\.READ,fileIo\.AccessFlagType\.LOCAL\)/);assert.match(adapter,/fileIo\.OpenMode\.READ_ONLY\|fileIo\.OpenMode\.NOFOLLOW\|fileIo\.OpenMode\.NONBLOCK/);assert.match(adapter,/s\.location===fileIo\.LocationType\.LOCAL/);assert.doesNotMatch(adapter,/\.path\b|write|copyFile|listFile|save\(|fetch\(|http/);assert.match(ui,/currentForeground:\(\)=>boolean=\(\)=>false/);assert.match(ui,/SelectedPngViewer/);
 const pages=JSON.parse(readFileSync(new URL('resources/base/profile/main_pages.json',root),'utf8')).src;assert.ok(!pages.some((p:string)=>p.includes('LocalPngPicker')));
});
