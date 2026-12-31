// 手机操作的总管：一次只让一个任务动手机；暂停、继续、接管；离开 PANG 时让任务接着跑。
// 行为照安卓 ScreenOperatorRunner、界面租约和操作胶囊 @ bc97071。
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type {ChatTools} from '../../foundation/chatTools';
import type {RunControl,ToolResult} from '../../types';
import {CriticalLedger,defaultSafety,readSafety,readTimeline,SafetySettings,TIMELINE_MAX,TimelineEntry,ProtectedApp} from './actionSafety';
import {PhoneLink} from './phoneLink';
import {SYSTEM_UI} from './harmonyScreen';
import {PhoneDevice} from './phoneDevice';
import {LoopReview,PhoneResult,pictureInWords,ScreenLoop,StepWords,stepProgress,unreadable} from './screenLoop';
import {PictureCodec,plainPictures} from './screenPicture';
import {OPERATE,PHONE_DEFINITIONS} from './phoneTools';
import {Json,jsonObject,textOf} from './screenTable';
import {MaskPicture,ReviewArchive,ScreenReview} from './screenReview';

/** 正在聊的那个模型：看屏幕的小请求用它，不带聊天记录。sees 看得了截图；借来的看图模型也算。 */
export interface QuickModel {runId:string;sees:boolean;ownEyes:boolean;ask(system:string,user:string,images:string[],control:RunControl):Promise<string>;interrupted():boolean}
export type SafetyDocument='safety'|'timeline'|'review';
export interface SafetyStore {read(name:SafetyDocument):Promise<unknown>;write(name:SafetyDocument,value:unknown):Promise<void>}
/** 离开 PANG 以后让系统别把任务停掉；悬浮的提示也归它。say 是「第 3 步 · 点「蓝牙」」。 */
export interface KeepRunning {start():Promise<void>;say(text:string):void;stop():Promise<void>}
export interface PhoneWorkPorts {
  link:PhoneLink;store:SafetyStore;keep:KeepRunning;ownBundle:string;now?:()=>number;sleep?:(ms:number)=>Promise<void>;
  pictures?:PictureCodec;shrink?:(image:string)=>Promise<string>;words?:StepWords;stepText?:(step:number,what:string)=>string;disabled?:()=>readonly string[];
  /** 逐步复盘存在哪、截图怎么打码；没有就不留。 */
  reviews?:ReviewArchive;mask?:MaskPicture;
}
export type WorkPhase='idle'|'operating'|'paused';
/** waiting：排在后面等手机的会话。text 是正在做的那一步。 */
export interface WorkState {phase:WorkPhase;conversation:string;runId:string;step:number;text:string;app:string;waiting:string[];byReturn:boolean}
interface Holder {conversation:string;runId:string;control:RunControl;device:PhoneDevice;away:boolean}
/** 点了「继续」以后，最多等这么久让 PANG 退到后面。 */
const LEAVE_MS=4000;
const plainWords:StepWords=(key,name)=>({open:`打开「${name}」`,type:'输入文字',tap:`点「${name}」`,tap_plain:'点一下',long:`长按「${name}」`,scroll:'滑动',back:'返回上一页',wait:'等页面加载'})[key];
const SINGLE:Record<string,Parameters<StepWords>[0]>={tap:'tap_plain',tap_area:'tap_plain',tap_element:'tap_plain',long_press:'tap_plain',long_press_element:'tap_plain',swipe:'scroll',scroll:'scroll',scroll_element:'scroll',type_text:'type',wait:'wait',wait_for_text:'wait',wait_for_package:'wait'};

export class PhoneWork {
  readonly ledger=new CriticalLedger();
  private holder:Holder|undefined;private waiting:string[]=[];private paused=false;private going=false;private byReturn=false;private step=0;private text='';
  private safety:SafetySettings=defaultSafety();private entries:TimelineEntry[]=[];private loaded:Promise<void>|undefined;private saving:Promise<void>=Promise.resolve();
  private listeners=new Set<()=>void>();private visible=true;private frames=false;
  private readonly now:()=>number;private readonly sleep:(ms:number)=>Promise<void>;private readonly words:StepWords;
  constructor(private readonly ports:PhoneWorkPorts){
    this.now=ports.now||Date.now;this.sleep=ports.sleep||(ms=>new Promise(resolve=>setTimeout(resolve,ms)));this.words=ports.words||plainWords;
  }
  load():Promise<void>{
    if(!this.loaded)this.loaded=(async()=>{
      this.safety=readSafety(await this.ports.store.read('safety').catch(()=>undefined));
      this.entries=readTimeline(await this.ports.store.read('timeline').catch(()=>undefined));
      this.frames=jsonObject(await this.ports.store.read('review').catch(()=>undefined))?.keep===true;
      await this.ports.link.load();this.changed();
    })();
    return this.loaded;
  }
  subscribe(listener:()=>void):()=>void{this.listeners.add(listener);return ()=>{this.listeners.delete(listener);};}
  linkChanged():void{this.changed();}
  get link():PhoneLink{return this.ports.link;}
  private changed():void{for(const listener of [...this.listeners])listener();}
  get state():WorkState{
    const held=this.holder;
    return {phase:!held?'idle':this.paused?'paused':'operating',conversation:held?.conversation||'',runId:held?.runId||'',step:this.step,text:this.text,app:held?.device?.app||'',waiting:[...this.waiting],byReturn:this.byReturn};
  }
  /** 这个会话正拿着手机：离开 PANG 也接着做，新的模型请求照发。 */
  holds(conversation:string):boolean{return this.holder?.conversation===conversation;}

  // ---------- 安全设置和操作记录 ----------
  get settings():SafetySettings{return {apps:this.safety.apps.map(app=>({...app})),confirm:[...this.safety.confirm]};}
  async saveSettings(next:SafetySettings):Promise<void>{const clean=readSafety(next);await this.ports.store.write('safety',clean);this.safety=clean;this.changed();}
  get timeline():TimelineEntry[]{return this.entries.map(entry=>({...entry}));}
  /** 操作记录和逐步复盘一起清。 */
  async clearTimeline():Promise<void>{this.entries=[];await this.saveTimeline();await this.ports.reviews?.clear();this.changed();}
  get reviews():ReviewArchive|undefined{return this.ports.reviews;}
  get keepFrames():boolean{return this.frames;}
  async setKeepFrames(value:boolean):Promise<void>{await this.ports.store.write('review',{keep:value});this.frames=value;this.changed();}
  private newReview():LoopReview|undefined{
    const archive=this.ports.reviews;
    return archive?new ScreenReview(this.frames&&!!this.ports.mask,()=>this.safety.apps,this.ports.mask||(async()=>undefined),async task=>{await archive.save(task);this.changed();},this.now):undefined;
  }
  private record(entry:TimelineEntry):void{this.entries=[...this.entries,entry].slice(-TIMELINE_MAX);this.changed();void this.saveTimeline();}
  private saveTimeline():Promise<void>{this.saving=this.saving.then(()=>this.ports.store.write('timeline',this.entries)).catch(()=>{});return this.saving;}

  /** 手机上装着的应用，给「AI 不碰的应用」挑；没连上时是空的，不为了这个去连。 */
  async installed():Promise<ProtectedApp[]>{
    if(this.ports.link.state.phase!=='ready')return [];
    try{
      const screen=this.ports.link.screen,names=await screen.names(),bundles=await screen.bundles();
      return bundles.filter(bundle=>bundle!==this.ports.ownBundle).map(bundle=>({bundle,label:names.get(bundle)||bundle})).sort((a,b)=>a.label.toLowerCase()<b.label.toLowerCase()?-1:1);
    }catch{return [];}
  }

  // ---------- 停、继续、接管 ----------
  pause():void{if(this.holder&&!this.paused){this.paused=true;this.byReturn=false;this.holder.control.pause();this.ports.keep.say('');this.changed();}}
  /** 继续：先回到刚才那个应用，再接着做。 */
  async resume():Promise<void>{
    const held=this.holder,app=held?.device.app;if(!held||!this.paused||this.going)return;
    this.going=true;
    try{
      if(this.visible&&app&&await this.ports.link.ensure()){
        const screen=this.ports.link.screen;
        if(app===SYSTEM_UI||(await screen.launch(app)).code!==0)await screen.key('Home');
        // 命令回得比切换快：等 PANG 真的退到后面、那个应用站稳了再接着做，不然看到的还是自己。
        for(let waited=0;this.visible&&waited<LEAVE_MS;waited+=200)await this.sleep(200);
        await this.sleep(500);
      }
    }finally{this.going=false;}
    if(this.holder!==held||!this.paused)return;
    this.paused=false;this.byReturn=false;held.away=!this.visible;held.control.resume();this.changed();
  }
  /** 用户自己回到 PANG 就是接管：先停在这里，不抢着又切走。 */
  foreground(value:boolean):void{
    this.visible=value;const held=this.holder;
    if(!held){if(value)void this.ports.link.glance().catch(()=>{});return;}
    if(!value){held.away=true;return;}
    if(held.away&&!this.paused){this.paused=true;this.byReturn=true;held.control.pause();this.changed();}
  }
  /** 这一轮结束：放开手机，让排着的接上。 */
  async settled(conversation:string,runId:string):Promise<void>{
    if(this.holder?.conversation===conversation&&this.holder.runId===runId){this.holder=undefined;this.paused=false;this.byReturn=false;this.step=0;this.text='';this.changed();await this.ports.keep.stop().catch(()=>{});}
  }
  private async take(conversation:string,quick:QuickModel,control:RunControl):Promise<Holder>{
    await this.load();control.check();
    if(this.holder?.conversation===conversation&&this.holder.runId===quick.runId){this.holder.control=control;return this.holder;}
    if(this.holder||this.waiting.length)try{
      if(!this.waiting.includes(conversation)){this.waiting.push(conversation);this.changed();}
      while(this.holder||this.waiting[0]!==conversation){control.check();await this.sleep(300);}
    }finally{this.waiting=this.waiting.filter(id=>id!==conversation);this.changed();}
    control.check();
    const held:Holder={conversation,runId:quick.runId,control,away:!this.visible,device:undefined as unknown as PhoneDevice};
    held.device=new PhoneDevice({screen:this.ports.link.screen,ownBundle:this.ports.ownBundle,ensure:()=>this.ports.link.ensure(),
      gate:{conversation,runId:quick.runId,ledger:this.ledger,settings:()=>this.safety,now:this.now},record:entry=>this.record(entry),
      checkpoint:()=>held.control.checkpoint(),sleep:this.sleep,shrink:this.ports.shrink});
    this.holder=held;this.step=0;this.text='';this.changed();
    await this.ports.keep.start().catch(()=>{});
    return held;
  }
  private progress(text:string):void{this.step++;this.text=text;this.changed();this.ports.keep.say(this.ports.stepText?.(this.step,text)??`第 ${this.step} 步 · ${text}`);}

  // ---------- 给聊天用的工具 ----------
  get available():boolean{return this.ports.link.available;}
  tools(conversation:string,quick:QuickModel):ChatTools|undefined{
    if(!this.ports.link.paired)return undefined;
    const off=new Set(this.ports.disabled?.()||[]),definitions=PHONE_DEFINITIONS.filter(item=>!off.has((item.function as {name:string}).name));
    if(!definitions.length)return undefined;
    return {definitions,device:{invalidate:()=>{},execute:async(name,args,control):Promise<ToolResult>=>{
      const held=await this.take(conversation,quick,control);
      const run=name===OPERATE?await this.operate(held,args,quick):await this.single(held,name,args,quick);
      return {...run.json,ok:run.json.ok!==false,...(run.images.length?{images:run.images.map(url=>({type:'image_url',image_url:{url}}))}:{})} as ToolResult;
    }}};
  }
  private async single(held:Holder,name:string,args:Json,quick:QuickModel):Promise<PhoneResult>{
    const app=textOf(args,'app_name')||textOf(args,'package_name');
    if(name==='launch_app')this.progress(this.words('open',app));
    else if(name==='press_key')this.progress(this.words(textOf(args,'button')==='BACK'?'back':'tap_plain',''));
    else if(SINGLE[name])this.progress(this.words(SINGLE[name],''));
    const result=await held.device.execute(name,args);
    if(quick.ownEyes)return result;
    // 主会话的模型看不了图：能借到看图的模型就读成文字，借不到就明说，免得它猜着点。
    const shown=jsonObject(result.json.after)||result.json,nodes=shown.ui_nodes;
    if(!result.images.length&&!(Array.isArray(nodes)&&unreadable(nodes)))return result;
    if(!quick.sees)return {json:{...result.json,...(result.images.length?{picture_note:'当前模型看不了截图，这一屏的图没有给你'}:{})},images:[]};
    let image=result.images[0];
    if(!image){image=(await held.device.execute('observe_screen',{include_screenshot:true,include_ui_tree:true,max_nodes:60})).images[0];if(!image)return result;}
    shown.picture_text=await pictureInWords(image,(system,user,images)=>quick.ask(system,user,images,held.control),this.ports.pictures||plainPictures,()=>held.control.checkpoint());
    return {json:result.json,images:[]};
  }
  private operate(held:Holder,args:Json,quick:QuickModel):Promise<PhoneResult>{
    return new ScreenLoop({
      tools:held.device.execute,ask:(system,user,images)=>quick.ask(system,user,images,held.control),sees:quick.sees,attachImages:quick.ownEyes,
      checkpoint:()=>held.control.checkpoint(),interrupted:()=>quick.interrupted(),sleep:this.sleep,now:this.now,pictures:this.ports.pictures,
      review:this.newReview(),onStep:(_number,act,target)=>this.progress(stepProgress(act,target,this.words))
    }).execute(args);
  }
}
