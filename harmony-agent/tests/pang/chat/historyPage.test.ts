// Android reference ConversationPanePanel.kt and ConversationTimeLabels.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { ConversationDrawerGroup, ConversationSummaryUi, groupForDrawer, conversationTimeLabel, PaneDateContext } from '../../../entry/src/main/ets/core/eta/conversationDrawer';
import { DrawerDateCache } from '../../../entry/src/main/ets/core/eta/conversationTimeLabels';
import { historyPage, projectPangConversationPane } from '../../../entry/src/main/ets/core/pang/chat/conversationPane';

function records():ConversationSummaryUi[]{
  return Array.from({length:500},(_,i)=>({id:'c'+i,title:'会话 '+i,preview:'x',updatedAtMillis:i+1,timeLabel:'',
    isActiveRun:false,runStatus:null,isPinned:i<7,isArchived:i>=497}));
}

test('history appends 128 rows per page, preserving group keys, archive and global search',()=>{
  const all=records();
  const groups:ConversationDrawerGroup[]=[
    {id:'p',label:'',section:'Pinned',items:all.slice(0,7)},
    {id:'t',label:'',section:'Today',items:all.slice(7,497)},
    {id:'a',label:'',section:'Archived',items:all.slice(497)}
  ];
  const source=projectPangConversationPane(groups,'',false);
  for(let page=1;page<=4;page++){
    const value=historyPage(source,page);
    const rows=value.sections.flatMap(s=>s.items);
    assert.deepEqual(rows,all.slice(0,Math.min(page*128,497)));
    assert.equal(value.sections.filter(s=>s.header!==null).length,2);
    assert.equal(value.archiveCount,3);assert.equal(value.showArchiveEntry,page===4);
    if(page>1){
      const before=historyPage(source,page-1).sections;
      assert.deepEqual(value.sections.slice(0,before.length),before);
    }
  }
  const search=projectPangConversationPane(groups,'x',false);
  assert.equal(historyPage(search,1).sections[0].items[0].id,'c499');
  assert.equal(historyPage(search,4).sections.flatMap(s=>s.items).length,500);
  const archive=projectPangConversationPane(groups,'',true);
  assert.deepEqual(historyPage(archive,1).sections.flatMap(s=>s.items.map(r=>r.id)),['c499','c498','c497']);
});

test('redrawing 500 conversations only formats changed timestamps and respects clock, locale and zone changes',()=>{
  let calendar=0,format=0;
  const cache=new DrawerDateCache({
    calendarDate:()=>{calendar++;return {year:2026,month:1,day:1};},
    format:(time,pattern,locale,zone)=>{format++;return [time,pattern,locale,zone].join('/');},
    mediumDate:()=>{throw Error('same day');}
  });
  const rows=records();
  const render=(now:number,locale='zh',timeZone='UTC',use24HourClock=true)=>{
    const context:PaneDateContext={now,locale,timeZone,use24HourClock,formatter:cache.begin(locale,timeZone),yesterdayLabel:'昨日',recentLabel:'最近'};
    for(const row of rows)row.timeLabel=conversationTimeLabel(row.updatedAtMillis,context);
    return groupForDrawer(rows,context);
  };
  render(1500);assert.equal(format,500);assert.equal(calendar,501);
  render(1501);assert.equal(format,500);assert.equal(calendar,502);
  rows[0].updatedAtMillis=999;
  render(1502);assert.equal(format,501);assert.equal(calendar,504);
  render(1503,'zh','UTC',false);assert.equal(format,1001);
  render(1504,'en','UTC',false);assert.equal(format,1501);
  render(1505,'en','Asia/Shanghai',false);assert.equal(format,2001);
  assert.equal(rows[0].timeLabel,'999/h:mm a/en/Asia/Shanghai');
});
