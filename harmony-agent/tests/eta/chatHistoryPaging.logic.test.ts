// Logical subset of app/src/test/kotlin/io/github/mangi/eta/ui/components/ChatHistoryPagingTest.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Robolectric Activity / actual LazyColumn measurement and pixel preservation remain device checks.
import test from 'node:test';
import assert from 'node:assert/strict';
import { historyPrepend, ChatHistoryPagingController, PagingConfiguration, HistoryViewport } from '../../entry/src/main/ets/core/eta/chatHistoryPaging';
test('logic: actualUpwardScrollLoadsOnePageAndPreservesTheVisibleMessageOffset', () => {
  const entries = (start: number) => Array.from({ length: 150 - start }, (_, i) => 'message-' + (start + i));
  let config: PagingConfiguration = { entryKeys: entries(100), messageStartIndex: 100, messageCount: 50, hasEarlier: true, loadState: 'Idle', enabled: true, canReleasePages: true, keepBottomAnchored: true };
  const viewport: HistoryViewport = { measured: true, firstVisibleItemIndex: 2, visibleItems: [{ key: 'message-101', offset: -12 }], isScrollInProgress: false, canScrollForward: true };
  let requests = 0; const restored: number[][] = [];
  const paging = new ChatHistoryPagingController(config, {
    viewportChanged: () => {}, bottomAnchorChanged: value => { config = { ...config, keepBottomAnchored: value }; },
    loadEarlier: () => { requests++; config = { ...config, loadState: 'Loading' }; paging.configure(config, viewport); },
    requestScrollToItem: (index, offset) => restored.push([index, offset])
  });
  paging.maybeLoad(viewport); assert.equal(requests, 0);
  paging.configure(config, viewport); paging.maybeLoad(viewport); assert.equal(requests, 0);
  paging.onPreScroll(10, true, viewport); paging.maybeLoad(viewport); assert.equal(requests, 1);
  config = { ...config, entryKeys: entries(50), messageStartIndex: 50, messageCount: 100, loadState: 'Idle' }; paging.configure(config, viewport);
  for (let i = 0; i < 3; i++) paging.maybeLoad(viewport);
  assert.deepEqual(restored, [[52, 12]]); assert.equal(requests, 1);
});

test('native prefix insertion preserves all row keys, including folded work and paged replies',()=>{
  const visible=['question','work:3','reply:0','reply:1'];
  assert.equal(historyPrepend(visible,['old','answer',...visible]),2);
  assert.equal(historyPrepend(visible,['old','question','work:2','reply:0','reply:1']),0);
  assert.equal(historyPrepend(visible,[...visible,'new']),0);
  assert.equal(historyPrepend([],visible),0);
});

test('loading takes the latest scroll offset, accounts for the disappearing header and never overrides an ongoing drag',()=>{
  for(const dragging of [true,false]){
    const config:PagingConfiguration={entryKeys:['first','second'],messageStartIndex:2,messageCount:2,
      hasEarlier:true,loadState:'Idle',enabled:true,canReleasePages:true,keepBottomAnchored:false};
    const view:HistoryViewport={measured:true,firstVisibleItemIndex:1,visibleItems:[{key:'first',offset:-4}],
      isScrollInProgress:dragging,canScrollForward:true};
    const positions:number[][]=[];
    const paging=new ChatHistoryPagingController(config,{loadEarlier:()=>{},viewportChanged:()=>{},bottomAnchorChanged:()=>{},
      requestScrollToItem:(i,o)=>positions.push([i,o])});
    paging.requestEarlier(view);
    paging.configure({...config,loadState:'Loading'},view);
    paging.onPostScroll(20,{...view,visibleItems:[{key:'second',offset:-24}]});
    const next={...config,messageStartIndex:0,messageCount:4,hasEarlier:false,entryKeys:['old','answer',...config.entryKeys]};
    paging.configure(next,view);
    paging.configure(next,{...view,isScrollInProgress:false});
    assert.deepEqual(positions,dragging?[]:[[3,24]]);
  }
});
