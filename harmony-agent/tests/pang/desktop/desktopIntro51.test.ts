// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/desktop/DesktopSessionsScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import { DesktopIntroStore } from '../../../entry/src/main/ets/core/foundation/controller';
import { previewController } from '../../../entry/src/main/ets/core/foundation/previewFixture';
import { DiagnosticLog } from '../../../entry/src/main/ets/core/diagnostics';

function home(intro:DesktopIntroStore,log=new DiagnosticLog()){
 const app=previewController();app.ports.desktopIntro=intro;app.ports.diagnostics=log;
 return app;
}

test('DesktopSessionsScreen marks first display once even if the user never taps Close',async()=>{
 let reads=0,writes=0,shown=false;
 const intro:DesktopIntroStore={seen(){reads++;return shown;},async markSeen(){writes++;shown=true;}};
 const first=home(intro);await first.initialize();
 assert.deepEqual([reads,writes],[0,0]);
 assert.equal(first.firstDesktopVisit(),true);
 assert.equal(first.firstDesktopVisit(),false);
 assert.deepEqual([reads,writes],[1,1]);
 first.foreground(false);
 const cold=home(intro);
 assert.equal(cold.firstDesktopVisit(),false);
 assert.deepEqual([reads,writes],[2,1]);
});

test('missing port, unreadable flag, permission denial or failed flush affect only the tip, not the setup form',async()=>{
 const preview=previewController();
 assert.equal(preview.firstDesktopVisit(),true);
 assert.equal(preview.firstDesktopVisit(),false);
 for(const stage of ['malformed','denied','write','flush']){
   const log=new DiagnosticLog();let writes=0;
   const app=home({seen(){
     if(stage==='malformed')return undefined;
     if(stage==='denied')throw Error('private');
     return false;
   },markSeen(){
     writes++;if(stage==='write')throw Error('private');
     return Promise.reject(Error('private'));
   }},log);
   await app.initialize();
   assert.equal(app.firstDesktopVisit(),true);await Promise.resolve();
   assert.equal(app.firstDesktopVisit(),false);
   assert.equal(app.openLinePage('DesktopSessions'),true);
   const read=stage==='malformed'||stage==='denied';
   assert.equal(writes,read?0:1);
   assert.ok(JSON.stringify(log.events()).includes(read?'desktop.intro.read':'desktop.intro.write'));
   assert.doesNotMatch(JSON.stringify(log.events()),/private/);
   app.foreground(false);
 }
});
