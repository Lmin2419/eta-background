// Ported platform boundaries from app/src/main/kotlin/io/github/mangi/eta/ui/app/AgentAppRoot.kt,
// ConversationTimeLabels.kt, ConversationMarkdownExporter.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { utf8Bytes } from './Utf8';
import { common } from '@kit.AbilityKit';
import { i18n } from '@kit.LocalizationKit';
import { picker, fileIo } from '@kit.CoreFileKit';
import { CalendarDate, ConversationDateFormat, DrawerDateCache } from '../core/eta/conversationTimeLabels';
import { PaneDateContext, conversationCaseFold } from '../core/eta/conversationDrawer';
import { ExportLabels, ConversationMarkdownExporter } from '../core/eta/conversationMarkdownExporter';
import { SystemNoticeCode } from '../core/eta/model/conversation';
import { prepareMarkdownExportBytes, selectedMarkdownDocument, writeVerifiedMarkdown, MarkdownDestinationState } from '../core/eta/markdownExportWriter';
class HarmonyConversationDates implements ConversationDateFormat {
  calendarDate(timestamp:number,timeZone:string):CalendarDate {
    const calendar=i18n.getCalendar(timeZone,'gregory');calendar.setTime(timestamp);
    const year=calendar.get('year'),month=calendar.get('month')+1,day=calendar.get('date');
    if(!Number.isInteger(year)||!Number.isInteger(month)||!Number.isInteger(day)||month<1||month>12||day<1||day>31)
      throw Error('calendar');
    return {year,month,day};
  }
  format(timestamp:number,pattern:string,locale:string,timeZone:string):string {
    const date=new Date(timestamp);
    if(pattern==='HH:mm'||pattern==='h:mm a')return new Intl.DateTimeFormat(locale,{hour:pattern==='HH:mm'?'2-digit':'numeric',minute:'2-digit',hour12:pattern==='h:mm a',timeZone}).format(date);
    if(pattern==='EEE')return new Intl.DateTimeFormat(locale,{weekday:'short',timeZone}).format(date);
    if(pattern!=='MMM d'){const d=this.calendarDate(timestamp,timeZone);return pattern.replace('M',String(d.month)).replace('d',String(d.day));}
    return new Intl.DateTimeFormat(locale,{month:'short',day:'numeric',timeZone}).format(date);
  }
  mediumDate(timestamp:number,locale:string,timeZone:string):string{return new Intl.DateTimeFormat(locale,{year:'numeric',month:'short',day:'numeric',timeZone}).format(new Date(timestamp));}
}
// Fall back outside DrawerDateCache. A temporary service failure must not
// replace a valid label in the next drawer render.
function dateText(read:()=>string,fallback:()=>string):string{
  try{
    const text=read();
    if(text?.trim())return text;
  }catch(_){ /* The system service may be starting or unavailable. */ }
  return fallback();
}

function numericDate(date:Date):string{
  return Number.isFinite(date.getTime())?date.getFullYear()+'-'+String(date.getMonth()+1).padStart(2,'0')+'-'+String(date.getDate()).padStart(2,'0'):'—';
}

class SafeConversationDates implements ConversationDateFormat{
  private readonly source:ConversationDateFormat;
  constructor(source:ConversationDateFormat){this.source=source;}
  calendarDate(time:number,zone:string):CalendarDate{
    if(zone){
      try{return this.source.calendarDate(time,zone);}catch(_){ /* Use the local wall clock. */ }
    }
    const date=new Date(time);
    return {year:date.getFullYear(),month:date.getMonth()+1,day:date.getDate()};
  }
  format(time:number,pattern:string,locale:string,zone:string):string{
    return dateText(()=>zone?this.source.format(time,pattern,locale,zone):'',()=>{
      const date=new Date(time);
      if(Number.isFinite(date.getTime())&&(pattern==='HH:mm'||pattern==='h:mm a'))
        return String(date.getHours()).padStart(2,'0')+':'+String(date.getMinutes()).padStart(2,'0');
      return numericDate(date);
    });
  }
  mediumDate(time:number,locale:string,zone:string):string{
    return dateText(()=>zone?this.source.mediumDate(time,locale,zone):'',()=>numericDate(new Date(time)));
  }
}
export class EtaConversations {
  private dates:DrawerDateCache=new DrawerDateCache(new HarmonyConversationDates());
  private context:common.UIAbilityContext;
  constructor(context:common.UIAbilityContext){this.context=context;}
  private string(resource:Resource):string{return this.context.resourceManager.getStringSync(resource.id);}
  dateContext():PaneDateContext{
    const now=Date.now(),locale=dateText(()=>i18n.System.getSystemLocaleInstance().toString(),()=>'en-US');
    const timeZone=dateText(()=>i18n.getTimeZone().getID(),()=>'');
    let use24HourClock=true;
    try{use24HourClock=i18n.System.is24HourClock()!==false;}catch(_){ /* Use a numeric time. */ }
    const yesterdayLabel=dateText(()=>this.string($r('app.string.time_yesterday')),()=>{
      const date=new Date(now);
      date.setDate(date.getDate()-1);
      return numericDate(date);
    });
    const recentLabel=dateText(()=>this.string($r('app.string.time_recent')),()=>'—');
    return {now,locale,timeZone,use24HourClock,yesterdayLabel,recentLabel,
      formatter:new SafeConversationDates(this.dates.begin(locale,timeZone))};
  }
  fileName(title:string):string{return ConversationMarkdownExporter.defaultFileName(title,this.string($r('app.string.conversation_export_default_name')));}
  labels():ExportLabels{return {
    user:this.string($r('app.string.conversation_export_user')),assistant:this.string($r('app.string.conversation_export_assistant')),thinking:this.string($r('app.string.conversation_export_thinking')),
    toolLineFormat:this.string($r('app.string.conversation_export_tool_line')),toolsLineFormat:this.string($r('app.string.conversation_export_tools_line')),
    argumentsFormat:this.string($r('app.string.conversation_export_tool_arguments')),resultFormat:this.string($r('app.string.conversation_export_tool_result')),imagesFormat:this.string($r('app.string.conversation_export_images')),
    toolStatusRunning:this.string($r('app.string.tool_status_running')),toolStatusSuccess:this.string($r('app.string.tool_status_success')),toolStatusFailed:this.string($r('app.string.tool_status_failed')),toolStatusUnknown:this.string($r('app.string.tool_status_unknown')),
    noticeStopped:this.string($r('app.string.system_notice_stopped')),noticeEmptyResult:this.string($r('app.string.system_notice_empty_result')),noticeModelRetry:this.string($r('app.string.system_notice_model_retry')),
    noticeReview:this.string($r('app.string.completion_review_marker')),
    noticeWaitingNetwork:this.string($r('app.string.refine37_wait_net')),
    noticeRuntimeFailed:this.string($r('app.string.system_notice_runtime_failed')),noticeInterrupted:this.string($r('app.string.system_notice_interrupted')),noticeContextCompaction:this.string($r('app.string.context_compaction'))
  };}
  noticeSearch(query:string):SystemNoticeCode[]{
    if(!query.trim())return [];
    const keys:SystemNoticeCode[]=['Stopped','EmptyResult','RuntimeFailed','ModelRetry','ContextCompaction','Interrupted','Marker'];
    const l=this.labels(),values=[l.noticeStopped,l.noticeEmptyResult,l.noticeRuntimeFailed,l.noticeModelRetry,l.noticeContextCompaction||'',l.noticeInterrupted,l.noticeWaitingNetwork||''];
    return keys.filter((_code,index)=>conversationCaseFold(values[index]).includes(conversationCaseFold(query.trim())));
  }
  async exportMarkdown(fileName:string,markdown:string):Promise<boolean>{
    const message=this.string($r('app.string.pang_markdown_export_failed'));
    // Stage only in memory before opening a destination; no hidden temporary file.
    const bytes=prepareMarkdownExportBytes(markdown,(text:string)=>utf8Bytes(text),message);
    try{
      const uris=await new picker.DocumentViewPicker(this.context).save({newFileNames:[fileName],fileSuffixChoices:['Markdown|.md']});
      const uri=selectedMarkdownDocument(uris);if(uri===null)return false;
      // The system picker precreates the chosen document. Never CREATE or TRUNC an
      // existing destination. Refuse a nonempty file before the first byte.
      const file=await fileIo.open(uri,fileIo.OpenMode.READ_WRITE|fileIo.OpenMode.NOFOLLOW);
      try{
        await writeVerifiedMarkdown(bytes,{
          stat:async():Promise<MarkdownDestinationState>=>{const state=await fileIo.stat(file.fd);return {size:state.size,regular:state.isFile()};},
          write:(chunk:Uint8Array)=>fileIo.write(file.fd,chunk.buffer),
          flush:()=>fileIo.fsync(file.fd)
        },message);
      }finally{await fileIo.close(file);}
      return true;
    }catch(_){throw Error(message);} // no URI or platform data in controller diagnostics
  }
}
