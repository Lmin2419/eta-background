// Ported from app/src/test/kotlin/io/github/mangi/eta/ui/layout/WorkspaceSizes37Test.kt
// @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { WorkspaceMetrics as W, workspacePaneSizes } from '../../../entry/src/main/ets/core/pang/shell/workspaceSizing';

test('compact',()=>assert.deepEqual(workspacePaneSizes(411,312),{listVp:0,railVp:0,detailVp:411,reservedVp:0}));
test('minimumFold',()=>assert.deepEqual(workspacePaneSizes(600,360),{listVp:280,railVp:0,detailVp:320,reservedVp:280}));
test('innerDisplay',()=>assert.deepEqual(workspacePaneSizes(750,312),{listVp:312,railVp:0,detailVp:438,reservedVp:312}));
test('rail',()=>assert.deepEqual(workspacePaneSizes(840,260),{listVp:280,railVp:80,detailVp:480,reservedVp:360}));
test('desktop',()=>assert.deepEqual(workspacePaneSizes(1100,480),{listVp:360,railVp:80,detailVp:660,reservedVp:440}));
test('actual Android default, clamp and breakpoint behavior',()=>{
  assert.equal(workspacePaneSizes(599.9,312).reservedVp,0);
  const fold=workspacePaneSizes(600,W.DefaultListWidth);
  assert.equal(fold.listVp,280);assert.equal(fold.detailVp,320);
  assert.equal(workspacePaneSizes(632,W.DefaultListWidth).listVp,312);
  assert.equal(workspacePaneSizes(839.9,W.DefaultListWidth).railVp,0);
  const wide=workspacePaneSizes(840,W.DefaultListWidth);
  assert.equal(wide.listVp,312);assert.equal(wide.railVp,80);assert.equal(wide.detailVp,448);
  assert.deepEqual(workspacePaneSizes(840,312,false),{listVp:0,railVp:0,detailVp:840,reservedVp:0});
});
test('all valid expanded widths reserve at least 320vp for the detail, with no overflow',()=>{
  for(let width=600;width<=1300;width++){
    for(const preferred of [-1,280,312,360,1000,NaN]){
      const sizes=workspacePaneSizes(width,preferred);
      assert.equal(sizes.listVp+sizes.railVp+sizes.detailVp,width);
      assert.ok(sizes.detailVp>=W.DetailMinWidth);
      assert.ok(sizes.listVp>=W.ListMinWidth&&sizes.listVp<=W.ListMaxWidth);
    }
  }
});
test('actual component keeps exactly one permanent detail slot outside breakpoint conditions',()=>{
  const source=readFileSync(new URL('../../../entry/src/main/ets/ui/pang/shell/PangAdaptiveWorkspace.ets',import.meta.url),'utf8');
  assert.equal(source.match(/this\.detailContent\(\)/g)?.length,1);
  assert.match(source,/Column\(\)\{this\.detailContent\(\)\}\s*\.id\('pang-workspace-detail'\)\.layoutWeight\(1\)/);
  assert.match(source,/if\(this\.sizes\(\)\.listVp>0\)/);
  assert.match(source,/if\(this\.sizes\(\)\.railVp>0\)/);
});

import { createWorkspacePreviewFixture } from '../../../entry/src/main/ets/core/pang/shell/workspacePreviewFixture';
test('workspace fixture has retained selected conversation and local draft, all transport unused',async()=>{
  const fixture=createWorkspacePreviewFixture();
  await fixture.controller.initialize();
  assert.equal(fixture.controller.snapshot().chat.id,'workspace-selected');
  assert.ok(fixture.controller.snapshot().conversations.some(c=>c.id==='workspace-selected'));
  assert.equal(fixture.controller.snapshot().chat.rows[0].reply,'Saved workspace answer');
  fixture.controller.draft('resize fixture');
  assert.equal(fixture.controller.snapshot().chat.input,'resize fixture');
  assert.equal(fixture.nextDetailMount(),1);
  assert.equal(fixture.transportAttempts(),0);
});

test('draft witness reads written data on existing delayed flush without shell keystroke notifications',{timeout:3000},async()=>{
  const fixture=createWorkspacePreviewFixture();
  await fixture.controller.initialize();
  let shellNotifications=0;
  const unsubShell=fixture.controller.subscribe(()=>shellNotifications++);
  let unsubscribe:()=>void=()=>{};
  const receipt=new Promise<void>(resolve=>{unsubscribe=fixture.subscribePersistedDraft(()=>resolve());});
  assert.equal(fixture.persistedDraftText(),'');
  fixture.controller.draft('independent persisted draft');
  assert.equal(fixture.controller.snapshot().chat.input,'independent persisted draft');
  assert.equal(fixture.persistedDraftText(),'');
  await receipt;
  assert.equal(fixture.persistedDraftText(),'independent persisted draft');
  assert.equal(shellNotifications,0);
  assert.equal(fixture.transportAttempts(),0);
  unsubscribe();unsubShell();
});

test('a new settings route starts with its own detail width, including when it closes the list',()=>{
  const shell=(file:string)=>readFileSync(new URL('../../../entry/src/main/ets/ui/'+file+'.ets',import.meta.url),'utf8');
  const split=shell('pang/shell/PangAdaptiveWorkspace');
  assert.match(split,/@Provide\('pangDetailWidthVp'\)/);
  assert.match(split,/@Watch\('publishDetailWidth'\) showList/);
  assert.match(split,/this\.detailWidthVp=this\.sizes\(\)\.detailVp/);
  assert.match(shell('pang/shell/PangSettingsHome'),/this\.contentWidth=Math\.min\(width,P\.MaxPageContentWidth\)/);
  assert.match(shell('eta/components/MiuixScaffoldPage'),/if\(this\.detailWidthVp>0\)this\.widthVp=this\.detailWidthVp/);
  assert.equal(workspacePaneSizes(320,312,true).detailVp,320);
  assert.equal(workspacePaneSizes(840,312,true).detailVp,448);
  assert.equal(workspacePaneSizes(840,312,false).detailVp,840);
});
