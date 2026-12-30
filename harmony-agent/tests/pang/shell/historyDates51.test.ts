// ConversationTimeLabels.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import ts from 'typescript';
import * as dates from '../../../entry/src/main/ets/core/eta/conversationTimeLabels';
import {conversationTimeLabel,groupForDrawer,PaneDateContext,ConversationSummaryUi} from '../../../entry/src/main/ets/core/eta/conversationDrawer';

const code=ts.transpileModule(readFileSync('entry/src/main/ets/platform/EtaConversations.ets','utf8'),
  {compilerOptions:{target:ts.ScriptTarget.ES2022,module:ts.ModuleKind.CommonJS}}).outputText;
function open(initial:string){
  const fault={current:initial},api={
    getSystemLocaleInstance:()=>read('en-US'),
    is24HourClock:()=>read(false)
  };
  function read<T>(value:T):T{
    if(fault.current==='denied')throw Error('service refused');
    return fault.current==='empty'?undefined as T:value;
  }
  const i18n={System:api,getTimeZone:()=>read({getID:()=>read('UTC')}),
    getCalendar:()=>{
      if(fault.current==='calendar')throw Error('calendar stopped');
      let time=new Date();
      return read({setTime:(ms:number)=>{time=new Date(ms);},get:(field:string)=>fault.current==='invalid'?NaN:
        field==='year'?time.getUTCFullYear():field==='month'?time.getUTCMonth():time.getUTCDate()});
    }};
  class Clock extends Date{static now(){return Date.UTC(2026,7,16,12);}}
  const module:{EtaConversations?:new(ctx:object)=>{dateContext():PaneDateContext}}={};
  runInNewContext(code,{exports:module,Date:Clock,$r:(id:string)=>({id}),require:(path:string)=>{
    if(path.endsWith('conversationTimeLabels'))return dates;
    if(path==='@kit.LocalizationKit')return {i18n};
    if(['@kit.CoreFileKit','./Utf8','../core/eta/conversationDrawer','../core/eta/conversationMarkdownExporter',
      '../core/eta/markdownExportWriter'].includes(path))return {};
    throw Error('unexpected adapter '+path);
  },Intl:{DateTimeFormat:class{
    constructor(locale:string,options:Intl.DateTimeFormatOptions){
      if(fault.current==='clock')throw Error('formatter unavailable');
      if(fault.current==='blank')return {format:()=> '  '};
      return new Intl.DateTimeFormat(locale,options);
    }
  }}});
  const pane=new module.EtaConversations!({resourceManager:{getStringSync:(id:string)=>read(id.endsWith('recent')?'Recent':'Yesterday')}});
  return {fault,context:()=>pane.dateContext()};
}
function history(context:PaneDateContext){
  const rows:ConversationSummaryUi[]=[0,86400000,3*86400000,400*86400000].map((age,index)=>{
    const stamp=context.now-age;
    return {id:String(index),title:'Example',preview:'',isActiveRun:false,runStatus:null,isPinned:false,updatedAtMillis:stamp,
      timeLabel:conversationTimeLabel(stamp,context)};
  });
  assert.equal(groupForDrawer(rows,context).flatMap(g=>g.items).length,4);
  for(const row of rows)assert.ok(row.timeLabel.trim()&&!/undefined|NaN|Invalid/.test(row.timeLabel),row.timeLabel);
  assert.ok(conversationTimeLabel(0,context).trim());
  return rows;
}
for(const mode of ['empty','denied','calendar','invalid','clock','blank']){
  test('history opens with '+mode+' date service and retries the same rows when reopened',()=>{
    const {fault,context}=open(mode);
    history(context());
    fault.current='';
    const values=context(),rows=history(values);
    assert.equal(values.timeZone,'UTC');assert.equal(values.locale,'en-US');
    assert.equal(rows[1].timeLabel,'Yesterday');
    assert.equal(rows[2].timeLabel,'Thu');
    assert.match(rows[0].timeLabel,/12:00.*PM/);
    assert.equal(conversationTimeLabel(0,values),'Recent');
  });
}
