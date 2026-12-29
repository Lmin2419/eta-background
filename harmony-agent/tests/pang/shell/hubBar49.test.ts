import assert from 'node:assert/strict';
import test from 'node:test';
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
