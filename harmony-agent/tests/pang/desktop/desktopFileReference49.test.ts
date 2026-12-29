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
