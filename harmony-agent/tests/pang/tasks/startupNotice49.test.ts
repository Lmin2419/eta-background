import test from 'node:test';
import assert from 'node:assert/strict';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';
import {unseenCrashTime} from '../../../entry/src/main/ets/core/diagnostic/runtimeHealth';

test('only the latest fresh crash or ANR is actionable, not OS resource reclamation',()=>{
 const now=1_800_000_000_000, window=72*60*60*1000;
 assert.equal(unseenCrashTime([{kind:'native',time:now-window-1},{kind:'resource',time:now},
   {kind:'low_memory',time:now-1},{kind:'js',time:now+1}],0,now),0);
 assert.equal(unseenCrashTime([{kind:'js',time:now-window}],0,now),now-window);
 const rows=[{kind:'native' as const,time:now-9},{kind:'anr' as const,time:now-1},{kind:'js' as const,time:now-6}];
 assert.equal(unseenCrashTime(rows,0,now),now-1);
 assert.equal(unseenCrashTime(rows,now-1,now),0);
});
test('an invalid desktop shortcut does not navigate or discard drafts and the crash prompt opens once',async()=>{
 const host=previewController();
 let checks=0;
 host.ports.claimStartupCrash=()=>{checks++;return true;};
 assert.equal(host.takeStartupNotice(),'');
 assert.equal(checks,0);
 await host.initialize();
 const id=host.ports.chats.selectedId;
 host.ports.drafts.setMessage(id,'keep me');
 assert.equal(await host.launchFromDesktop('recent','deleted'),false);
 assert.equal(host.ports.chats.selectedId,id);
 assert.equal(host.ports.drafts.message(id).text,'keep me');
 assert.equal(host.takeStartupNotice(),'missing');
 assert.equal(host.takeStartupNotice(),'crash');
 assert.equal(host.takeStartupNotice(),'');
 assert.equal(checks,1);
 assert.equal(host.openLinePage('LocalDiagnostics'),true);
 assert.equal(host.shellProperties().linePages.at(-1)?.name,'LocalDiagnostics');
 host.back();
 assert.equal(host.takeStartupNotice(),'');
 assert.equal(await host.launchFromDesktop('recent','deleted'),false);
 assert.equal(host.takeStartupNotice(),'missing');
});
