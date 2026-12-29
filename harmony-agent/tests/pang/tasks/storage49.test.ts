// TaskEvidenceStorageScreen.kt, DataHeadline.kt, DeviceModeScreensTest.storageCleanup @ bc970716.
import test from 'node:test';
import assert from 'node:assert/strict';
import {CleanupDisk, cleanupFiles,cleanupOwned,eraseFiles,transferExpiry,breakdown,
  cleanupSize,StorageCleanup,canClear,StorageUsage} from '../../../entry/src/main/ets/core/pang/tasks/taskStorage';
import {previewCleanup} from '../../../entry/src/main/ets/core/pang/tasks/storagePreview';
import {DiagnosticLog} from '../../../entry/src/main/ets/core/diagnostics';
import {linePageForSettingRow} from '../../../entry/src/main/ets/core/pang/base/linePages';
import {availableShellSettingRows} from '../../../entry/src/main/ets/core/pang/shell/settingsCategories';

test('settings exposes only the registered cleanup page with a backing owner',()=>{
 const state={providers:true,appearance:true,memory:true,language:true,linePages:true};
 assert.equal(linePageForSettingRow('task_evidence_storage'),'EvidenceStorage');
 assert.equal(availableShellSettingRows(state).includes('task_evidence_storage'),false);
 assert.equal(availableShellSettingRows({...state,storageCleanup:true}).includes('task_evidence_storage'),true);
});

test('DeviceModeScreensTest storage samples use decimal formatter, leading category, remeasure and empty status',async()=>{
 const page=previewCleanup();assert.equal(breakdown(page.snapshot().rows).loading,true);
 await page.refresh();
 let rows=page.snapshot().rows;
 assert.deepEqual(rows.map(row=>cleanupSize(row.usage!.bytes)),['256 B','307 kB','615 kB','0.92 MB','1.2 MB']);
 assert.equal(cleanupSize(breakdown(rows).total),'3.1 MB');assert.equal(breakdown(rows).largest,'crashes');
 await page.clear('crashes');rows=page.snapshot().rows;
 assert.equal(canClear(rows[4]),false);assert.equal(breakdown(rows).largest,'logs');
 for(const row of rows)await page.clear(row.kind);
 assert.equal(breakdown(page.snapshot().rows).largest,undefined);
});

test('partial reads offer retry and never allow bulk deletion, failed clears preserve measured remainder',async()=>{
 let broken=true,calls=0;
 const page=new StorageCleanup({
   async usage(kind){if(kind==='logs'&&broken)throw Error('read');return {items:1,bytes:4};},
   async clear(){calls++;throw Error('write');}
 });
 await page.refresh();assert.equal(breakdown(page.snapshot().rows).partial,true);
 await page.clear('logs');assert.equal(calls,0);
 broken=false;await page.refresh();assert.equal(breakdown(page.snapshot().rows).loading,false);
 await Promise.all([page.clear('logs'),page.clear('temporary')]);
 assert.equal(calls,1);assert.equal(page.snapshot().failed,'logs');
 assert.equal(page.snapshot().rows[3].usage!.bytes,4);
});

test('an older pending size read cannot resurrect a category cleared on resume',async()=>{
 let release:(r:StorageUsage)=>void=()=>{};
 let delayed=false,count=1;
 const owner=new StorageCleanup({
   usage:async(kind)=>{
     if(kind==='generated'&&delayed)return new Promise<StorageUsage>(done=>{release=done;});
     return {items:count,bytes:count};
   },
   clear:async()=>{count=0;}
 });
 await owner.refresh();delayed=true;const pending=owner.refresh();delayed=false;
 await owner.clear('generated');release({items:1,bytes:1});await pending;
 assert.equal(owner.snapshot().rows[2].usage!.items,0);
});

test('purge scopes private names to stale camera/share copies and skips changed files or unrelated originals',async()=>{
 const uuid='55140000-2123-41fc-abcd-123456789abc',photo=uuid+'.jpg',share='1710000000000-'+uuid+'.png';
 const now=1750000000000;let stamp=now-transferExpiry,deleted:string[]=[];
 const disk:CleanupDisk={
  names:async()=>[photo,share,'album.jpg','backup.tmp','../'+share],
  file:async(_group,name)=>({name,bytes:8,mtime:stamp}),
  remove:async(_group,name)=>{deleted.push(name);}
 };
 assert.deepEqual(await cleanupFiles(disk,'camera',now),[]);
 stamp--;const camera=await cleanupFiles(disk,'camera',now),copies=await cleanupFiles(disk,'share',now);
 assert.deepEqual(camera.map(row=>row.name),[photo]);assert.deepEqual(copies.map(row=>row.name),[share]);
 await eraseFiles(disk,'camera',camera);stamp=now;
 await assert.rejects(eraseFiles(disk,'share',copies));assert.deepEqual(deleted,[photo]);
 assert.equal(cleanupOwned('evidence',uuid+'.bin'),true);
 for(const name of ['..','download.png','attachments/user.png','/a/'+photo])assert.equal(cleanupOwned('evidence',name),false);
 assert.equal(cleanupOwned('generated','../foo.png'),false);
});

test('diagnostic clear persists on reboot, failed write can be retried without losing records',async()=>{
 let body='',fail=false;
 const storage={read:async()=>body,write:async(text:string)=>{if(fail)throw Error('disk');body=text;}};
 const log=new DiagnosticLog(storage);
 log.record('app','launch');await log.flush();fail=true;
 await assert.rejects(log.clearStored());assert.equal(log.events().length,1);
 fail=false;await log.clearStored();const fresh=new DiagnosticLog(storage);await fresh.load();
 assert.deepEqual(fresh.events(),[]);
});
