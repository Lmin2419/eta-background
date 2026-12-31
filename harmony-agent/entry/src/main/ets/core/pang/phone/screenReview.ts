// Ported from agent/operate/{ScreenReview,ScreenPhaseTiming,ReviewPicture}.kt, ui/screens/safety/{ReviewOverview38,ReviewPhaseBreakdown39}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// 一次连续操作的逐步复盘：只有位置、代号、动作、时间和结果，没有应用名、模型的话、输入的文字。
// 「失败时多留一份画面」打开时，没做成的那次另留打了马赛克的小图，只在本机。
import {Json,jsonObject,textOf} from './screenTable';
import {handBack,ScreenAct} from './screenAct';
import {LoopReview} from './screenLoop';
import {ScreenRow} from './screenTable';
import {normalizeLabel,ProtectedApp} from './actionSafety';

export type ReviewPhase='observe'|'model'|'action'|'wait'|'recheck';
export const REVIEW_PHASES:ReviewPhase[]=['observe','model','action','wait','recheck'];
export type PhaseTimes=Record<ReviewPhase,number>;
export interface ReviewNode {i:number;kind:string;box:number[];click:boolean;text:string;class:string;length:number;checked?:boolean;long_click?:boolean;confirmation?:boolean}
export interface ReviewStep {decision:string;why:string;target:number;x:number;y:number;calls:string[];ms:number;result:string;nodes:ReviewNode[];phase_ms?:PhaseTimes;on?:boolean;direction?:string;confirmation?:boolean}
export interface ReviewFrame {labels:string[];width?:number;height?:number;jpeg?:string}
export interface ReviewTask {format:number;elapsed:number;stop:string;steps:ReviewStep[];phase_ms?:PhaseTimes;detail?:{labels:string[];frames:Record<string,ReviewFrame>}}
export const RECORDING_LIMIT=48;
const COMMON=new Set(['设置','搜索','返回','确定']);
const none=():PhaseTimes=>({observe:0,model:0,action:0,wait:0,recheck:0});
const whole=(value:number):number=>Math.max(0,Math.round(value));

export function boxOf(node:Json):number[]{return (textOf(node,'bounds').slice(0,96).match(/-?\d+/g)||[]).slice(0,4).map(value=>Math.min(16384,Math.max(0,Number(value))));}

/** 密码页、系统授权页、受保护的应用一张也不留。 */
export function frameAllowed(app:string,nodes:Json[],apps:ProtectedApp[]):boolean{
  const restricted=(name:string):boolean=>/permissionmanager|packageinstaller|bundleinstaller|securitypermission/i.test(name)||apps.some(item=>item.bundle===name);
  if(!app||restricted(app))return false;
  return !nodes.some(node=>node.password===true||restricted(textOf(node,'package'))||node.editable===true&&
    ['text','hint','desc','view_id'].some(key=>/password|passcode|密码|密碼|口令|pin.?code/i.test(textOf(node,key))));
}
/** 要涂掉的地方：所有写着字的、能输入的。 */
export function coveredBoxes(nodes:Json[]):number[][]{
  return nodes.filter(node=>node.editable===true||textOf(node,'text').trim()||textOf(node,'desc').trim()).map(boxOf).filter(box=>box.length===4);
}
/** 整张图打成大块马赛克，再把有字的地方和状态栏涂成一色。data 是 RGBA，直接改。 */
export function maskPixels(data:Uint8Array,width:number,height:number,boxes:number[][],screenWidth:number,screenHeight:number):void{
  const across=Math.max(1,Math.floor(width/12)),down=Math.max(1,Math.floor(height/12));
  const fill=(left:number,top:number,right:number,bottom:number,r:number,g:number,b:number):void=>{
    for(let y=Math.max(0,Math.floor(top));y<Math.min(height,Math.ceil(bottom));y++)for(let x=Math.max(0,Math.floor(left));x<Math.min(width,Math.ceil(right));x++){
      const at=(y*width+x)*4;data[at]=r;data[at+1]=g;data[at+2]=b;data[at+3]=255;
    }
  };
  for(let row=0;row<down;row++)for(let column=0;column<across;column++){
    const left=Math.floor(column*width/across),right=Math.floor((column+1)*width/across),top=Math.floor(row*height/down),bottom=Math.floor((row+1)*height/down);
    let r=0,g=0,b=0,count=0;
    for(let y=top;y<bottom;y++)for(let x=left;x<right;x++){const at=(y*width+x)*4;r+=data[at];g+=data[at+1];b+=data[at+2];count++;}
    if(count)fill(left,top,right,bottom,Math.round(r/count),Math.round(g/count),Math.round(b/count));
  }
  fill(0,0,width,height*.05,116,124,136);
  const sx=width/Math.max(1,screenWidth),sy=height/Math.max(1,screenHeight);
  for(const box of boxes)fill(box[0]*sx-2,box[1]*sy-2,box[2]*sx+2,box[3]*sy+2,116,124,136);
}
/** 把截图变成打码小图；data 地址里的内容，太大或做不出来就不留。 */
export type MaskPicture=(image:string,boxes:number[][],width:number,height:number)=>Promise<string|undefined>;

export class ScreenReview implements LoopReview {
  private steps:ReviewStep[]=[];private frames:Record<string,ReviewFrame>={};private drawing:Promise<void>[]=[];private names=new Map<string,number>();
  private total=none();private current=none();private measured=false;private stepMeasured=false;
  private pending='observe';private why='inspect';private target=-1;private x=-1;private y=-1;private nodes:Json[]=[];private extra:Partial<ReviewStep>={};private calls:string[]=[];
  constructor(readonly keepFrames:boolean,private readonly apps:()=>ProtectedApp[],private readonly mask:MaskPicture,private readonly save:(task:ReviewTask)=>Promise<void>,private readonly now:()=>number=Date.now){}
  async measure<T>(phase:ReviewPhase,work:()=>Promise<T>):Promise<T>{
    const from=this.now();
    try{return await work();}finally{const spent=Math.max(0,this.now()-from);this.total[phase]+=spent;this.current[phase]+=spent;this.measured=this.stepMeasured=true;}
  }
  frame(app:string,nodes:Json[],image:string,size:Json|undefined):void{
    const at=String(this.steps.length);
    if(!this.keepFrames||this.steps.length>=RECORDING_LIMIT||!frameAllowed(app,nodes,this.apps()))return;
    const width=Number(size?.width)||0,height=Number(size?.height)||0,made:ReviewFrame={labels:nodes.filter(node=>node.editable!==true).map(node=>(textOf(node,'text').trim()||textOf(node,'desc').trim())).filter(word=>COMMON.has(word))};
    this.frames[at]=made;
    this.drawing.push(this.mask(image,coveredBoxes(nodes),width,height).then(jpeg=>{if(jpeg&&jpeg.length<=32000){made.jpeg=jpeg;if(width&&height){made.width=width;made.height=height;}}}).catch(()=>{}));
  }
  decide(act:ScreenAct,target:ScreenRow|undefined,nodes:Json[]):void{
    this.nodes=nodes;this.calls=[];this.target=target?.index??-1;this.x=act.kind==='point'?act.x:-1;this.y=act.kind==='point'?act.y:-1;
    this.extra={...(act.kind==='point'&&handBack(act.name)?{confirmation:true}:{}),...(act.kind==='turn'?{on:act.on}:{}),...(act.kind==='scroll'?{direction:act.direction}:{})};
    const typed=act.kind==='type'||act.kind==='point'&&act.text!==undefined,held=act.kind==='long'||act.kind==='point'&&act.long;
    this.pending=typed?'type':held?'hold':act.kind==='point'||act.kind==='tap'?'tap':act.kind==='open'||act.kind==='scroll'||act.kind==='back'||act.kind==='wait'?act.kind:act.kind==='turn'?'switch':'observe';
    this.why=act.kind==='scroll'?'seek':act.kind==='long'?'menu':typed?'fill':act.kind==='back'?'back':act.kind==='turn'?'toggle':act.kind==='wait'?'settle':target?'matched':this.x>=0?'visual':'navigate';
  }
  called(tool:string):void{if(this.calls.length<12)this.calls.push(tool);}
  private project(source:Json[]):ReviewNode[]{
    return source.slice(0,100).filter(node=>node.password!==true).map((node,at)=>{
      const text=(textOf(node,'text').trim()||textOf(node,'desc').trim()).slice(0,256),editable=node.editable===true,known=COMMON.has(text);
      if(text&&!editable&&!known&&!this.names.has(text))this.names.set(text,this.names.size+1);
      return {i:typeof node.index==='number'?node.index:at,kind:editable?'edit':node.scrollable===true?'list':node.clickable===true?'button':'label',box:boxOf(node),
        click:node.clickable===true&&node.enabled!==false,text:!text||editable?'':known?text:'T'+this.names.get(text),
        class:!text?'empty':/^\p{Nd}+$/u.test(text)?'digits':/^\p{L}+$/u.test(text)?'letters':'mixed',length:text.length,
        ...(node.long_clickable===true?{long_click:true}:{}),...(typeof node.checked==='boolean'?{checked:node.checked}:{}),...(!editable&&handBack(normalizeLabel(text))?{confirmation:true}:{})};
    });
  }
  result(status:string,elapsedMs:number):void{
    const phases=this.stepMeasured?{...this.current}:undefined;this.current=none();this.stepMeasured=false;
    if(this.steps.length<RECORDING_LIMIT)this.steps.push({...this.extra,decision:this.pending,why:this.why,target:this.target,x:this.x,y:this.y,calls:[...this.calls],ms:whole(elapsedMs),result:status,nodes:this.project(this.nodes),...(phases?{phase_ms:phases}:{})});
    this.nodes=[];this.extra={};this.calls=[];
  }
  finish(code:string,nodes:Json[],elapsedMs:number):void{
    if(!this.steps.length||code!=='DONE'&&this.steps[this.steps.length-1].result!==code){this.pending='observe';this.why='inspect';this.target=this.x=this.y=-1;this.nodes=nodes;this.result(code,0);}
    const task:ReviewTask={format:1,elapsed:whole(elapsedMs),stop:code,steps:this.steps,...(this.measured?{phase_ms:{...this.total}}:{})};
    void Promise.all(this.drawing).then(()=>{
      if(code!=='DONE'&&this.keepFrames&&Object.keys(this.frames).length)task.detail={labels:[],frames:this.frames};
      return this.save(task);
    }).catch(()=>{});
  }
}

export interface ReviewFile {name:string;bytes:number;at:number}
export interface ReviewDisk {list():Promise<ReviewFile[]>;read(name:string):Promise<string>;write(name:string,text:string):Promise<void>;remove(name:string):Promise<void>}
export const REVIEW_LIMIT=20,REVIEW_AGE=14*24*60*60*1000,REVIEW_BYTES=50*1024*1024;
/** 最多 20 次、14 天、50 MB；放不下时先丢做成了的，再丢旧的。 */
export class ReviewArchive {
  private queue:Promise<unknown>=Promise.resolve();private sequence=0;
  constructor(private readonly disk:ReviewDisk,private readonly now:()=>number=Date.now){}
  private line<T>(work:()=>Promise<T>):Promise<T>{const next=this.queue.then(work,work);this.queue=next.catch(()=>{});return next;}
  save(task:ReviewTask):Promise<void>{
    return this.line(async()=>{
      const {detail,...plain}=task,done=task.stop==='DONE';
      await this.disk.write(`${done?'done-':''}run${this.now()}-${++this.sequence}.json`,JSON.stringify(done||!detail?plain:task));
      await this.tidy();
    });
  }
  recent():Promise<ReviewFile[]>{return this.line(()=>this.tidy());}
  private async tidy():Promise<ReviewFile[]>{
    const files=(await this.disk.list()).filter(file=>file.name.endsWith('.json'));
    files.sort((a,b)=>Number(a.name.startsWith('done-'))-Number(b.name.startsWith('done-'))||b.at-a.at);
    const kept:ReviewFile[]=[];let bytes=0;
    for(const file of files){
      if(kept.length>=REVIEW_LIMIT||file.at<this.now()-REVIEW_AGE||file.bytes>REVIEW_BYTES-bytes)await this.disk.remove(file.name).catch(()=>{});
      else{kept.push(file);bytes+=file.bytes;}
    }
    return kept.sort((a,b)=>b.at-a.at);
  }
  async open(name:string):Promise<ReviewTask|undefined>{
    try{
      const raw=await this.disk.read(name);if(raw.length>4_000_000)return undefined;
      const task=JSON.parse(raw) as ReviewTask;return Array.isArray(task.steps)?task:undefined;
    }catch{return undefined;}
  }
  clear():Promise<void>{return this.line(async()=>{for(const file of await this.disk.list())await this.disk.remove(file.name).catch(()=>{});});}
}
function safePhases(value:unknown):PhaseTimes|undefined{
  const source=jsonObject(value);if(!source)return undefined;
  const out=none();for(const phase of REVIEW_PHASES)out[phase]=whole(Number(source[phase])||0);return out;
}
/** 导出按名单重新拼一遍：以后多记了什么，也不会不声不响地跟着出去。 */
export function exportReview(task:ReviewTask,includeDetail:boolean):string{
  const phases=safePhases(task.phase_ms);
  return JSON.stringify({format:task.format,elapsed:task.elapsed,stop:task.stop,
    steps:task.steps.map(({phase_ms,...step})=>{const own=safePhases(phase_ms);return own?{...step,phase_ms:own}:step;}),...(phases?{phase_ms:phases}:{}),...(includeDetail&&task.detail?{detail:task.detail}:{})});
}
const FINALS:Record<string,string>={DONE:'completed',LOOPING:'loop',NO_CHANGE:'no_change',SENSITIVE:'sensitive',PERMISSION_REQUIRED:'permission',CONFUSED:'confused',STILL_LOADING:'loading',USER_MESSAGE:'interrupted',LIST_END:'list_end',
  KEYBOARD_BLOCKING:'keyboard',GAVE_UP:'gave_up',LIMIT:'limit',UNREADABLE:'unreadable',MODEL_FAILED:'model_failed',OBSERVE_FAILED:'observe_failed',ACTION_FAILED:'action_failed'};
/** 只显示认识的代号，记录里别的字不往外显示。 */
export function finalStatus(stop:string):{key:string;code:string}{return Object.prototype.hasOwnProperty.call(FINALS,stop)?{key:'review_final_'+FINALS[stop],code:stop}:{key:'review_final_unknown',code:''};}
export function stepReason(result:string):string{
  switch(result){
    case 'NO_CHANGE':case 'UNCHANGED':return 'review_nochange';case 'LOOPING':return 'review_loop';case 'SENSITIVE':case 'PERMISSION_REQUIRED':return 'review_private';
    case 'CONFUSED':return 'review_unsure';case 'DONE':case 'RETURNED':return 'review_done';case 'SKIPPED':return 'review_skipped';case 'STILL_LOADING':return 'review_loading';case 'USER_MESSAGE':return 'review_interrupt';default:return 'review_stop';
  }
}
export function stepWhy(why:string):string{
  const names:Record<string,string>={menu:'menu',back:'back',toggle:'toggle',fill:'fill',seek:'seek',settle:'settle',matched:'match',visual:'point',navigate:'move'};
  return 'review_'+(names[why]||'inspect');
}
/** 分段耗时；缺一段、超过一天的不画。 */
export function phaseValues(value:unknown):number[]|undefined{
  const source=jsonObject(value),out=REVIEW_PHASES.map(phase=>source?.[phase]);
  const ok=out.every(item=>typeof item==='number'&&Number.isSafeInteger(item)&&item>=0&&item<=86_400_000);
  return ok&&(out as number[]).reduce((sum,item)=>sum+item,0)<=86_400_000?out as number[]:undefined;
}
export interface MapBox {left:number;top:number;width:number;height:number;click:boolean}
export interface StepMap {width:number;height:number;boxes:MapBox[];point?:{x:number;y:number}}
/** 没有画面时用控件的框画一张示意图；point 是按下去的位置。 */
export function stepMap(step:ReviewStep,frame:ReviewFrame|undefined):StepMap{
  const boxes=step.nodes.filter(node=>node.box.length===4&&node.box[2]>node.box[0]&&node.box[3]>node.box[1]);
  const width=frame?.width||Math.max(1,...boxes.map(node=>node.box[2])),height=frame?.height||Math.max(1,...boxes.map(node=>node.box[3]));
  const hit=step.target>=0?boxes.find(node=>node.i===step.target):undefined;
  const point=step.x>=0?{x:step.x*width/999,y:step.y*height/999}:hit?{x:(hit.box[0]+hit.box[2])/2,y:(hit.box[1]+hit.box[3])/2}:undefined;
  return {width,height,boxes:boxes.map(node=>({left:node.box[0],top:node.box[1],width:node.box[2]-node.box[0],height:node.box[3]-node.box[1],click:node.click})),...(point?{point}:{})};
}

/** 操作记录按天分组，新的在前。 */
export interface DayGroup<T> {key:string;at:number;items:T[]}
export function byDay<T extends {at:number}>(entries:T[]):DayGroup<T>[]{
  const groups:DayGroup<T>[]=[];
  for(const entry of [...entries].sort((a,b)=>b.at-a.at)){
    const date=new Date(entry.at),key=`${date.getFullYear()}-${date.getMonth()+1}-${date.getDate()}`;
    if(groups[groups.length-1]?.key!==key)groups.push({key,at:entry.at,items:[]});
    groups[groups.length-1].items.push(entry);
  }
  return groups;
}
/** 今天 0、昨天 1……按日历算，不按 24 小时。 */
export function daysAgo(at:number,now:number):number{
  const day=(value:number):number=>{const date=new Date(value);return Date.UTC(date.getFullYear(),date.getMonth(),date.getDate())/86_400_000;};
  return day(now)-day(at);
}
