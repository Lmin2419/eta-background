// DesktopFileReferenceDialog.kt and DesktopBridge.FileCandidate @ bc970716.
import test from 'node:test';
import assert from 'node:assert/strict';
import {DeskPeer} from './deskPeer';
import {appendMention,fileCandidates,fileLabel} from '../../../entry/src/main/ets/core/pang/desktop/desktopFileReference';

test('Android path projection discards private payload and refuses outside, quoted and control paths',()=>{
 const files=fileCandidates(['docs/file x.md','folder/',...['../out','a/../out','file\rname','a"b','a\\b','x'.repeat(1025),'','/root','~','D:foo']]
   .map((path,i)=>({path,kind:i===1?'directory':'file',body:'not displayed'})));
 assert.deepEqual(files,[{path:'docs/file x.md',directory:false},{path:'folder/',directory:true}]);
 assert.equal(fileLabel(files[1]),'folder/');
 assert.equal(appendMention('please see',files[0]),'please see @"docs/file x.md" ');
 assert.equal(appendMention('open ',files[1]),'open @folder/ ');
 assert.equal(fileCandidates(Array.from({length:30},(_,i)=>({path:String(i),kind:'file'}))).length,24);
});

test('references stay local until explicit send and cannot cross a session or another pairing',async t=>{
 const host=new DeskPeer();t.after(()=>host.client.stop());
 host.reply=r=>r.op==='files.complete'?{items:[{path:'docs',kind:'directory'}]}:undefined;
 const client=await host.open(['file-references']);
 const result=await client.completeFiles('desk',' doc ');
 assert.deepEqual(result,[{path:'docs',directory:true}]);
 assert.equal(host.all('files.complete')[0].query,'doc');
 assert.equal(await client.completeFiles('other',''),null);
 assert.equal(host.all('files.complete').length,1);
 client.setDraft('desk',appendMention('review',result![0]));
 client.select('');
 assert.equal(client.draft('desk'),'review @docs/ ');
 assert.equal(client.draft('other'),'');
 assert.equal(host.all('sessions.prompt').length,0);
 await client.pair('');
 assert.equal(client.draft('desk'),'');
});

test('a refused path lookup reports the local error, retries the same query and leaves no stale global warning',async t=>{
 const host=new DeskPeer();t.after(()=>host.client.stop());
 let first=true;
 host.reply=r=>{
   if(r.op!=='files.complete')return undefined;
   if(first){
     first=false;
     host.push({t:'res',id:r.id,ok:false,error:{code:'refused',message:'test detail'}});
     return null;
   }
   return {items:[{path:'README.md',kind:'file'}]};
 };
 const client=await host.open(['file-references']);
 client.setDraft('desk','unsent');
 const issues:string[]=[];
 const report=(code:string)=>{issues.push(code);};
 assert.equal(await client.completeFiles('desk',' README ',report),null);
 assert.deepEqual(issues,['refused']);
 assert.equal(client.snapshot().error,'');
 assert.equal(client.snapshot().requestError,'');
 assert.deepEqual(await client.completeFiles('desk',' README ',report),[{path:'README.md',directory:false}]);
 assert.deepEqual(host.all('files.complete').map(r=>r.query),['README','README']);
 assert.deepEqual(issues,['refused']);
 assert.equal(client.draft('desk'),'unsent');
 assert.equal(client.snapshot().error,'');
});

test('path lookup obeys the Android dialog query limit and never sends a truncated path',async t=>{
 const host=new DeskPeer();t.after(()=>host.client.stop());
 host.reply=r=>r.op==='files.complete'?{items:[]}:undefined;
 const client=await host.open(['file-references']);
 const query='甲'.repeat(1024);
 assert.deepEqual(await client.completeFiles('desk',query),[]);
 assert.equal(await client.completeFiles('desk',query+'x'),null);
 assert.deepEqual(host.all('files.complete').map(r=>r.query),[query]);
});
