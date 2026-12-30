import { DeviceTools, RunControl, ToolResult } from './types';
import { tool, field } from './model';
import { KnownApp } from './extensions';
// A step is persisted with the conversation. Only a validated percentage
// belongs in the card, never the raw platform response or network metadata.
export function batterySummary(raw:string,label:string):string{
  try{
    const record=JSON.parse(raw) as Record<string,unknown>;
    const percent=record?.batteryPercent;
    if(typeof percent==='number'&&Number.isInteger(percent)&&percent>=0&&percent<=100)return label+' '+percent+'%';
  }catch(_){}
  return '';
}
export class InvalidCalendarDraft extends Error {}
// CalendarOperations.eventValues uses a strict offset date and only requires
// end > start. The 366-day limit is for querying instances, not creating one.
function calendarInstant(value:unknown):number{
  if(typeof value!=='string'||value.length>64)throw new InvalidCalendarDraft('日历时间必须包含明确时区');
  const parts=/^([+-]?\d{4,9})-(\d\d)-(\d\d)T(\d\d):(\d\d)(?::(\d\d)(?:\.(\d{0,9}))?)?(Z|([+-])(\d\d)(?::(\d\d)(?::(\d\d))?)?)$/i.exec(value);
  if(!parts)throw new InvalidCalendarDraft('日历时间必须包含明确时区');
  const year=Number(parts[1]),month=Number(parts[2]),day=Number(parts[3]);
  const hour=Number(parts[4]),minute=Number(parts[5]),second=Number(parts[6]||0);
  const zoneHours=Number(parts[10]||0),zoneMinutes=Number(parts[11]||0),zoneSeconds=Number(parts[12]||0);
  const offset=zoneHours*3600+zoneMinutes*60+zoneSeconds;
  const date=new Date(0);
  date.setUTCFullYear(year,month-1,day);
  if(month<1||month>12||date.getUTCDate()!==day||hour>23||minute>59||second>59||
    zoneMinutes>59||zoneSeconds>59||offset>18*3600)throw new InvalidCalendarDraft('日历时间范围无效');
  date.setUTCHours(hour,minute,second,Number(((parts[7]||'')+'000').slice(0,3)));
  return date.getTime()-(parts[9]==='-'?-offset:offset)*1000;
}

export interface SystemPort {batteryLabel?:string;status():Promise<string>;contact():Promise<string>;calendar(title:string,start:number,end:number):Promise<number>;location():Promise<string>;foreground():boolean}
export const SYSTEM_TOOLS=[tool('system_status','读取本机电量、网络类型与时间，不读取设备唯一标识。',{},[]),tool('contact_pick','请用户通过系统选择器主动选择一个联系人，不读取完整通讯录。',{},[]),tool('calendar_draft','打开系统日历编辑页供用户核对并保存；只在前台使用。',{title:field('string','事件标题'),start_time:field('string','包含时区的 ISO 开始时间'),end_time:field('string','包含时区的 ISO 结束时间')},['title','start_time','end_time']),tool('location_once','用户开启系统工具后，按需申请一次大致位置授权；不持续定位。',{},[])];
export const APP_TOOLS=[tool('apps_list','列出用户维护的已知应用入口；未核验条目不能视为已安装。',{},[])];
export class SystemTools implements DeviceTools{
 constructor(private port:SystemPort,private apps:KnownApp[]){}invalidate():void{}
 async execute(name:string,args:Record<string,unknown>,control:RunControl):Promise<ToolResult>{
  await control.checkpoint();if(name==='apps_list')return {ok:true,data:{apps:this.apps}};
  if(name==='system_status'){
    const status=await this.port.status();control.check();
    const message=batterySummary(status,this.port.batteryLabel||'🔋');
    return message?{ok:true,message,data:{status}}:{ok:true,data:{status}};
  }
  if(!this.port.foreground())throw new Error('此系统选择器或位置授权需返回助手前台后使用');
  if(name==='contact_pick'){const data=await this.port.contact();control.check();return {ok:true,data:{selected:data,source:'用户主动选择的联系人'}};}
  if(name==='location_once'){const data=await this.port.location();control.check();return {ok:true,data:{location:data}};}
  if(name==='calendar_draft'){
   if(typeof args.title!=='string'||!args.title.trim()||args.title.includes('\u0000')||Array.from(args.title).length>200)throw new InvalidCalendarDraft('日历标题无效');
   const start=calendarInstant(args.start_time),end=calendarInstant(args.end_time);
   if(!Number.isFinite(start)||!Number.isFinite(end)||end<=start)throw new InvalidCalendarDraft('日历时间范围无效');
   // CalendarKit.editEvent returns a negative ID only on explicit cancellation.
   // No return value means the editor could not confirm a save.
   let id:number|undefined;
   try{id=await this.port.calendar(args.title,start,end);}catch(_){}
   control.check();
   if(typeof id!=='number'||!Number.isSafeInteger(id)||id===0){
    return {ok:false,code:'CALENDAR_UNAVAILABLE',message:'系统日历没有确认保存，请先到日历里检查日程。'};
   }
   if(id<0)return {ok:false,code:'CANCELLED',message:'用户取消了日历编辑，未创建',data:{eventId:id}};
   return {ok:true,message:'系统日历返回保存成功',data:{eventId:id}};
  }
  throw new Error('系统工具未注册');
 }
}
