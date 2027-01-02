import assert from 'node:assert/strict';
import test from 'node:test';
import {readFileSync} from 'node:fs';
import { DEFAULT_BAR, barTabs, decodeBar, encodeBar, pickBar, pinBar, sidebarDestinations } from '../../../entry/src/main/ets/core/pang/shell/hubBar';
import { AppearanceSettingsRepository } from '../../../entry/src/main/ets/core/eta/appearanceSettings';

test('MainHubScreensTest.barRules uses Android names, keeps the first occurrence and preserves empty slots',()=>{
  assert.equal(encodeBar(decodeBar()),DEFAULT_BAR);
  assert.equal(encodeBar(decodeBar('Projects,Desktop')),DEFAULT_BAR);
  assert.equal(encodeBar(decodeBar('Projects,Projects,Missing')),'Projects,-,-');
  assert.deepEqual(barTabs(decodeBar('-,-,-')),['chat']);
  assert.deepEqual(barTabs(decodeBar('Projects,Terminal,-')),['chat','projects']);
  assert.deepEqual(barTabs(decodeBar('Images,Characters,Memory')),['chat','images','characters','memory']);
});
test('draft selection exchanges duplicates, sidebar pin fills a hole or replaces the last item',()=>{
  const original=decodeBar();
  assert.deepEqual(pickBar(original,0,'Tasks'),['Tasks','Desktop','Projects']);
  assert.deepEqual(pinBar(original,'Skills'),['Projects','Desktop','Skills']);
  assert.deepEqual(pinBar(original,'Projects'),original);
  assert.deepEqual(pinBar(pickBar(original,1,null),'Scheduled'),['Projects','Scheduled','Tasks']);
  assert.deepEqual(original,['Projects','Desktop','Tasks']);
});
test('only a confirmed successful write survives reopening. A failed write leaves the previous slots intact',async()=>{
  let value='',failed=false;
  function reopen(){
    return new AppearanceSettingsRepository({read:async()=>value,write:async next=>{
      if(failed)throw Error('storage full');value=next;
    }},{apply:async()=>{}});
  }
  const a=reopen();
  await a.update({barSlots:'Desktop,Projects,-'});
  const b=reopen();
  await b.load();
  assert.equal(b.snapshot().barSlots,'Desktop,Projects,-');
  failed=true;
  await assert.rejects(b.update({barSlots:'-,-,-'}),/storage full/);
  assert.equal(b.snapshot().barSlots,'Desktop,Projects,-');
  const c=reopen();await c.load();
  assert.equal(c.snapshot().barSlots,'Desktop,Projects,-');
  failed=false;await c.update({barSlots:DEFAULT_BAR});
  const d=reopen();await d.load();assert.equal(d.snapshot().barSlots,DEFAULT_BAR);
});

test('PangDrawer keeps pinned shortcuts reachable and re-exposes any core tab that was replaced',()=>{
  const ordinary=['Images','Scheduled','Skills','Memory','Characters'];
  assert.deepEqual(sidebarDestinations(),ordinary);
  const pinned=encodeBar(pinBar(decodeBar(),'Memory'));
  assert.deepEqual(sidebarDestinations(pinned),['Tasks',...ordinary]);
  assert.deepEqual(sidebarDestinations('-,Tasks,-'),['Projects','Desktop',...ordinary]);
  assert.deepEqual(sidebarDestinations('Tasks,Tasks,Images'),['Projects','Desktop',...ordinary]);
  assert.deepEqual(sidebarDestinations(encodeBar(pinBar(decodeBar(pinned),'Tasks'))),ordinary);
});

test('folding or showing the keyboard may remove the tab strip but keeps its editor on the shell',()=>{
  const ui='entry/src/main/ets/ui/';
  const tabs=readFileSync(ui+'eta/components/PangHomeTabs.ets','utf8');
  assert.match(tabs,/@Consume\('pangHubBarEditing'\) private editing:boolean/);
  assert.match(tabs,/new BarLongPress\(.*this\.editing=true/);
  assert.doesNotMatch(tabs,/\.bindSheet\(|HubBarEditor\(\{/);
  for(const shell of ['pang/shell/PangShellWorkspace.ets','eta/navigation/AgentAppShell.ets']){
    const source=readFileSync(ui+shell,'utf8');
    assert.match(source,/@Provide\(.*'pangHubBarEditing'.*\) private editingBar:boolean/);
    const root=source.slice(source.lastIndexOf('  build(){'));
    assert.match(root,/^    Stack\(/m);
    assert.match(root,/^    \}\.width\('100%'\)\.height\('100%'\)\s*\.bindSheet\(\$\$this\.editingBar,this\.editBar,/m);
  }
});
