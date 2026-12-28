// Android DesktopDesk.kt, DesktopDeskSheets.kt, DesktopSessionState.kt @ bc97071.
import {DeskFrame,list,num,object,seq,str} from './desktopControls';
export interface DeskUsage {
  totalsPresent:boolean;pressurePresent:boolean;modelMs:number;toolMs:number;firstMs:number;speed:number;
  system:number;tools:number;messages:number;used:number;window:number;breakdown:boolean;
  uncached:number;cacheRead:number;cacheWrite:number;output:number;turns:number;steps:number;totalMs:number;
}
export function emptyUsage():DeskUsage{
  return {totalsPresent:false,pressurePresent:false,modelMs:0,toolMs:0,firstMs:-1,speed:0,
    system:0,tools:0,messages:0,used:0,window:0,breakdown:false,
    uncached:0,cacheRead:0,cacheWrite:0,output:0,turns:0,steps:0,totalMs:0};
}
export function usageProjection(old:DeskUsage,frame:DeskFrame):DeskUsage{
  const state={...old};
  if('breakdown' in frame){
    const parts=object(frame.breakdown);
    state.system=num(parts.system);state.tools=num(parts.tools);state.messages=num(parts.messages);
    state.breakdown=!!frame.breakdown;
  }
  if(frame.pressure){
    const pressure=object(frame.pressure);
    if(seq(pressure.pressureTokens)>=0){state.used=num(pressure.pressureTokens);state.pressurePresent=true;}
    if(seq(pressure.contextWindow)>=0)state.window=num(pressure.contextWindow);
  }
  if(frame.usage){
    const totals=object(frame.usage);
    state.totalsPresent=true;
    state.uncached=num(totals.uncachedInputTokens);state.cacheRead=num(totals.cacheReadTokens);
    state.cacheWrite=num(totals.cacheWriteTokens);state.output=num(totals.outputTokens);
  }
  if(frame.stats){
    const stats=object(frame.stats);
    state.turns=num(stats.turns);state.steps=num(stats.steps);
    state.modelMs=num(stats.llmMs);state.toolMs=num(stats.toolMs);state.totalMs=state.modelMs+state.toolMs;
    state.firstMs=num(stats.ttftSteps)>0?Math.floor(num(stats.ttftMs)/num(stats.ttftSteps)):-1;
    state.speed=num(stats.decodeMs)>0?num(stats.decodeTokens)*1000/num(stats.decodeMs):0;
  }
  return state;
}
// DesktopChatProjector and DesktopTokenTotals use Kotlin round (ties to even).
function nearestEven(value:number):number{
  const lower=Math.floor(value);
  return value-lower===0.5&&lower%2===0?lower:Math.round(value);
}
export function compactDesktopCount(value:number):string{
  if(value>=1000000)return nearestEven(value/100000)/10+'M';
  if(value>=1000)return nearestEven(value/100)/10+'k';
  return String(value);
}
export function exactDesktopCount(value:number):string{
  return String(value).replace(/(\d)(?=(\d{3})+$)/g,'$1,');
}
export function desktopRate(speed:number):string{
  return String(speed>=100?Math.floor(speed):nearestEven(speed*10)/10);
}
export function contextUsed(usage:DeskUsage):string{
  const used=compactDesktopCount(usage.used);
  if(!usage.window)return used;
  return used+' / '+compactDesktopCount(usage.window)+'（'+Math.floor(usage.used*100/usage.window)+'%）';
}
export function totalTokens(usage:DeskUsage):number{return usage.uncached+usage.cacheRead+usage.cacheWrite+usage.output;}
export function sessionTokens(usage:DeskUsage):string{
  const total=totalTokens(usage);
  return total>0?compactDesktopCount(total):'—';
}
export function cacheHit(usage:DeskUsage):string{
  const input=usage.uncached+usage.cacheRead+usage.cacheWrite;
  return input>0?nearestEven(usage.cacheRead*100/input)+'%':'—';
}
export function elapsedSeconds(ms:number):string{return String(nearestEven(ms/100)/10);}
export interface DeskTurn {
  seq:number;turn:number;prompt:string;scheduled:boolean;wall:number;steps:number;model:number;tools:number;calls:number;
  first:number;speed:number;input:number;output:number;hit:number;peak:number;
}
export interface DeskLedger {items:DeskTurn[];next:number}
export function readLedger(frame:DeskFrame):DeskLedger{
  const items=list(frame.turns).filter(row=>seq(row.seq)>=0&&seq(row.turn)>=0).map(row=>{
    const started=num(row.startedAt),ended=seq(row.endedAt),count=num(row.ttftSteps),decode=num(row.decodeMs);
    const input=num(row.inputTokens);
    return {seq:num(row.seq),turn:num(row.turn),prompt:str(row.prompt),scheduled:row.scheduled===true,
      wall:ended<0?-1:Math.max(0,ended-started),steps:num(row.steps),model:num(row.llmMs),tools:num(row.toolMs),
      calls:num(row.toolCalls),first:count?Math.floor(num(row.ttftMs)/count):-1,
      speed:decode&&num(row.decodeTokens)?num(row.decodeTokens)*1000/decode:0,input,
      output:num(row.outputTokens),hit:input?Math.floor(num(row.cacheReadTokens)*100/input):-1,peak:num(row.peakContext)};
  });
  return {items,next:frame.hasMore===true?seq(frame.nextBefore):-1};
}
export interface DeskFile {path:string;name:string;folder:boolean;size:number}
export interface DeskDirectory {items:DeskFile[];truncated:boolean}
export interface DeskPreview {text:string;image:string;pdf:string;next:number;truncated:boolean}
export function workspacePath(path:string):boolean{
  return path===''||(!/^[a-z]:/i.test(path)&&!/[\\\u0000]/.test(path)&&path.split('/').every(p=>p!==''&&p!=='.'&&p!=='..'));
}
export function directory(frame:DeskFrame,path:string,search:boolean):DeskDirectory{
  const items:DeskFile[]=[];
  for(const row of list(search?frame.matches:frame.entries)){
    const name=search?str(row.path):str(row.name);
    if(!name||(!search&&name.includes('/'))||!workspacePath(name))continue;
    const full=search||!path?name:path+'/'+name;
    if(!workspacePath(full)||!['file','directory'].includes(str(row.type)))continue;
    items.push({path:full,name,folder:row.type==='directory',size:seq(row.size)});
  }
  return {items,truncated:frame.truncated===true};
}
export function workspaceType(path:string):string{
  const ext=path.includes('.')?path.split('.').pop()?.toLowerCase():'';
  if(ext==='pdf')return 'pdf';
  if(ext&&['png','jpg','jpeg','gif','webp','bmp','avif','heic','heif'].includes(ext))return 'image/'+(ext==='jpg'?'jpeg':ext);
  return '';
}
export function workspacePreview(frame:DeskFrame,type:string,offset:number):DeskPreview|null{
  const bytes=str(frame.data);
  if(type&&(!bytes||!/^[a-zA-Z0-9+/]+={0,2}$/.test(bytes)))return null;
  const start=num(frame.offset)||offset;
  return {text:type?'':str(frame.text),image:type.startsWith('image/')?'data:'+type+';base64,'+bytes:'',
    pdf:type==='pdf'?bytes:'',next:!type&&!frame.eof&&num(frame.lines)>0?start+num(frame.lines):0,truncated:frame.truncated===true};
}
