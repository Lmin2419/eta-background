// Ported from agent/operate/ScreenLoop.kt @ bc97071（看一屏 → 问一次 → 照做 → 看新的一屏）。
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// 做法参考了 freedive（MIT，Larry Wang）：每步全新的小请求、完成要说出屏幕依据、不确定的动作不重放。
import {areaOf,boxOf,entersSearch,findRow,Json,jsonObject,jsonObjects,MAX_ROWS,namedRow,numberOf,rowToggles,screenRows,ScreenRow,textOf} from './screenTable';
import {askSystem,askUser,handBack,parseReading,parseReply,PointAct,READ_PICTURE,ScreenAct,ScreenReply,Spot,spotOf,vagueLabel} from './screenAct';
import {comparePictures,GrayPicture,PictureCodec,pictureMoved,placeOf,plainPictures,SentPicture,toScreen} from './screenPicture';

/** 屏幕工具的结果：json 和安卓版同样的字段；images 是截图的 data 地址。 */
export interface PhoneResult {json:Json;images:string[]}
export type PhoneCall=(name:string,args:Json)=>Promise<PhoneResult>;
export type AskScreen=(system:string,user:string,images:string[])=>Promise<string>;
/** 做过的每一步留给「操作记录」：出错也不影响操作。 */
export interface LoopReview {
  keepFrames:boolean;
  decide(act:ScreenAct,target:ScreenRow|undefined,nodes:Json[]):void;
  frame(app:string,nodes:Json[],image:string,size:Json|undefined):void;
  called?(tool:string):void;
  measure<T>(phase:'model'|'observe'|'action'|'wait'|'recheck',work:()=>Promise<T>):Promise<T>;
  result(status:string,elapsedMs:number):void;
  finish(code:string,nodes:Json[],elapsedMs:number):void;
}
const noReview:LoopReview={keepFrames:false,decide(){},frame(){},measure:(_phase,work)=>work(),result(){},finish(){}};
export interface LoopPorts {
  tools:PhoneCall;ask:AskScreen;
  /** 能看截图（主会话的模型能看，或者借到了能看图的模型）。 */
  sees?:boolean;
  /** 交回时带不带最后一屏的截图：主会话的模型自己能看图才带。 */
  attachImages?:boolean;
  /** 取消时抛出、暂停时等着。 */
  checkpoint?:()=>Promise<void>;
  /** 用户中途补充了话。 */
  interrupted?:()=>boolean;
  sleep?:(ms:number)=>Promise<void>;now?:()=>number;pictures?:PictureCodec;review?:LoopReview;
  onStep?:(number:number,act:ScreenAct,target:string)=>void;
}

export const MAX_STEPS=40,OBSERVE_NODES=160;
const MAX_MS=5*60_000,WAIT_MS=1000,FOCUS_WAIT_MS=350,MAX_LOOKS=8,ASK_TRIES=2,ASK_RETRY_MS=500,MAX_CONFUSED=2,MAX_UNCHANGED=4,MAX_SEEK=5,
  MAX_SAME=2,MAX_SAME_PICTURE=6,MAX_STALE=2,MAX_HIDE_IME=4,MAX_PAST_END=2,LOOK_TRIES=3,LOOK_RETRY_MS=300,MIN_READABLE=3,MAX_NOTES=12,
  MAX_FEEDBACK=8,LINE_CHARS=60,DETAIL_CHARS=300,RESULT_CHARS=1200;
const LOAD_WAITS_MS=[400,800,1200],LOADING_WAITS_MS=[400,600,800,1200,1600,2000],OPEN_WAITS_MS=[300,500,800,1200,1600],RECHECK_WAITS_MS=[0,500];
/** 系统的授权窗口：只能由用户决定。 */
export function permissionApp(bundle:string):boolean{return /(^|\.)permission(manager|controller)$/.test(bundle);}
const LOAD_LABELS=new Set(['加载中','正在加载','載入中','loading']),ANNOUNCEMENTS=new Set(['公告','新功能介绍','新功能介紹',"what's new",'announcement']),
  DISMISS=new Set(['关闭','關閉','close','dismiss']);
const SEARCH_NAMES=['搜','search','查找','网址'],SECRET_NAMES=['密码','密碼','口令','password','passcode'];
const BUNDLE_NAME=/^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$/;
/** 安全闸、防重试在动作之前拦下的：屏幕没有动过。 */
const UNTOUCHED=new Set(['USER_CONFIRMATION_REQUIRED','NO_PROGRESS']);
/** 看屏幕也会被同样拒绝的，不用再试。 */
const NO_LOOK=new Set(['APP_PROTECTED','SCREEN_LOCKED','TOOL_DISABLED','OWN_APP','PHONE_LINK_LOST']);
/** 停在这些地方时，补一张画面才有用（付款、密码、权限窗口不留）。 */
const FRAMED=new Set(['LIST_END','STILL_LOADING','KEYBOARD_BLOCKING','GAVE_UP','LIMIT','CONFUSED','NO_CHANGE','LOOPING','ACTION_FAILED']);
const SCREEN_KEYS=['observation_id','package','focus','screen','keyboard','ui_tree_truncated','coordinate_contract'];
const TRUE_FLAGS=['clickable','long_clickable','scrollable','editable','focused','selected','password'];
const PASSWORD_REASON='停在密码框前。告诉用户位置，由用户本人填写，不要自己输，也不要重试';
const REASONS:Record<string,string>={
  PERMISSION_REQUIRED:'系统权限窗口需要你决定，请先检查用途，再选择允许或拒绝。',
  STILL_LOADING:'当前页面一直显示加载中，请检查网络，等内容出现后继续。',
  LIST_END:'列表已经到头，请核对筛选条件或返回上一页。',
  KEYBOARD_BLOCKING:'键盘仍遮住目标，请收起键盘后继续。',
  SENSITIVE:'下一步是付款、发送、登录这类要慎重的按钮，没有按。核对这一屏的对象和内容，该按就用 tap_element 按 next.index；next 里是 x、y 就用 tap 按位置点，name 照写。拿不准就告诉用户，由他决定',
  GAVE_UP:'看着这一屏做不下去，原因在 detail',
  USER_MESSAGE:'用户刚补充了话，先看那句话再决定',
  LIMIT:'步数或时间到了，还没做完',
  UNREADABLE:'这个应用不给文字节点，当前模型又不能看图。换一个能看图的模型就能接着做',
  MODEL_FAILED:'看屏幕的请求没有成功',
  CONFUSED:'连着两次没能给出可用的动作',
  NO_CHANGE:'连着几步屏幕都没有变化',
  LOOPING:'在同一屏上重复同样的动作',
  OBSERVE_FAILED:'屏幕没有读到',
  ACTION_FAILED:'有一步没做成'
};
/** 读不出几个字的一屏：多半在加载，或者是网页、小程序这类读不出内容的页面。 */
export function unreadable(nodes:unknown):boolean{return screenRows(nodes).filter(row=>row.name.trim()).length<MIN_READABLE;}
export function staleCode(json:Json):boolean{
  if(json.operationMayHaveRun===true)return false;
  const code=textOf(json,'code');
  return code.startsWith('STALE_')||code==='NO_OBSERVATION'||code==='OBSERVATION_STALE';
}

class Screen {
  readonly id:string;readonly nodes:Json[];readonly rows:ScreenRow[];readonly app:string;readonly sparse:boolean;
  picture:GrayPicture|undefined;
  private mark='';
  constructor(readonly json:Json,readonly images:string[],readonly reviewImage=''){
    this.id=textOf(json,'observation_id');this.nodes=jsonObjects(json.ui_nodes);this.rows=screenRows(this.nodes);
    this.app=textOf(jsonObject(json.focus),'package')||textOf(json,'package');
    this.sparse=this.rows.filter(row=>row.name.trim()).length<MIN_READABLE;
  }
  /** 看得见的内容和状态，用来判断动作之后屏幕变没变。 */
  get signature():string{return this.mark||(this.mark=this.app+'\n'+this.rows.map(row=>`${row.top},${row.left} ${row.line}`).join('\n'));}
  /** 没有节点、只能看截图的一屏。 */
  get visual():boolean{return this.sparse&&this.images.length>0;}
  /** 截图上那个位置（0–999）正好是个有节点的按钮：它自己的字。模型说错名字时，付款、发送照样认得出来。 */
  labelAt(x:number,y:number):string{return nodeAt(this.json,this.nodes,x,y);}
  get loading():boolean{
    return this.rows.length<=8&&!this.rows.some(row=>row.actionable&&!row.scrollable)&&this.rows.some(row=>LOAD_LABELS.has(row.name.toLowerCase().replace(/[.…]+$/,'')));
  }
  /** 只认小的说明公告、而且只有一个「关闭」；征求同意的窗口不算。 */
  get announcementClose():ScreenRow|undefined{
    if(!this.app||this.rows.length<2||this.rows.length>6||this.rows.some(row=>row.editable||row.password||handBack(row.name,this.rows)))return undefined;
    if(!this.rows.some(row=>!row.actionable&&ANNOUNCEMENTS.has(row.name.toLowerCase())))return undefined;
    const buttons=this.rows.filter(row=>row.actionable);
    return buttons.length===1&&DISMISS.has(buttons[0].name.toLowerCase())?buttons[0]:undefined;
  }
  /** 键盘正好盖住要点的东西。 */
  covers(target:ScreenRow):boolean{
    const ime=jsonObject(this.json.keyboard),key=boxOf(ime?.bounds),hit=boxOf(this.nodes.find(node=>numberOf(node,'index',-1)===target.index)?.bounds);
    if(!ime||ime.known!==true||ime.visible!==true||!key||!hit)return false;
    const x=(hit.left+hit.right)/2,y=(hit.top+hit.bottom)/2;
    return x>=key.left&&x<key.right&&y>=key.top&&y<key.bottom;
  }
}
export function nodeAt(json:Json,nodes:Json[],x:number,y:number):string{
  const size=jsonObject(json.screen),boxes=nodes.map(node=>({node,box:boxOf(node.bounds)}));
  const width=numberOf(size,'width')||Math.max(0,...boxes.map(item=>item.box?.right||0)),height=numberOf(size,'height')||Math.max(0,...boxes.map(item=>item.box?.bottom||0));
  if(!width||!height)return '';
  const px=x*width/999,py=y*height/999;
  const hits=boxes.filter(({node,box})=>box&&node.clickable===true&&px>=box.left&&px<=box.right&&py>=box.top&&py<=box.bottom);
  const best=hits.reduce<typeof hits[number]|undefined>((small,item)=>!small||areaOf(item.box!)<areaOf(small.box!)?item:small,undefined);
  return best?textOf(best.node,'text')||textOf(best.node,'desc'):'';
}

interface Stop {code:string;screen?:Screen;detail?:string;failure?:Json;next?:ScreenRow;spot?:PointAct}
/** skipped：屏幕在做之前已经变了，这一步没做，要重新问；resume：恢复那一步做完、要点的还在，就接着点。 */
interface Outcome {screen?:Screen;stop?:Stop;skipped?:boolean;recovery?:ScreenAct;resume?:boolean}

export class ScreenLoop {
  private modelMs=0;private requests=0;private lastFailure:Json|undefined;private unchanged=0;private steps=0;
  private looks=0;private dismissedPopup=false;private hidIme=0;private pastEnd=0;private endHint=false;private reopened=false;private lastShown='';
  private history:string[]=[];private notes:string[]=[];private feedback:string[]=[];
  /** 同一屏上同一个动作做过几次。 */
  private tried=new Map<string,number>();
  /** 读不出节点、已经改看截图的应用：之后每一步直接截图，不再等节点出来。 */
  private pictureApps=new Set<string>();private exhausted=new Set<string>();
  private readonly sees:boolean;private readonly attachImages:boolean;private readonly checkpoint:()=>Promise<void>;private readonly interrupted:()=>boolean;
  private readonly sleep:(ms:number)=>Promise<void>;private readonly now:()=>number;private readonly pictures:PictureCodec;private readonly review:LoopReview;
  constructor(private readonly ports:LoopPorts){
    this.sees=ports.sees===true;this.attachImages=ports.attachImages??this.sees;this.checkpoint=ports.checkpoint||(async()=>{});
    this.interrupted=ports.interrupted||(()=>false);this.sleep=ports.sleep||(ms=>new Promise(resolve=>setTimeout(resolve,ms)));
    this.now=ports.now||Date.now;this.pictures=ports.pictures||plainPictures;this.review=ports.review||noReview;
  }

  async execute(args:Json):Promise<PhoneResult>{
    const started=this.now(),goal=textOf(args,'goal').trim(),app=textOf(args,'app').trim(),doneWhen=textOf(args,'done_when');
    if(!goal)return {json:{ok:false,code:'INVALID_ARGUMENT',message:'缺少 goal：写清要在手机上做成什么'},images:[]};
    let screen:Screen;
    if(app){
      const opened=await this.perform({kind:'open',app},undefined);
      if(opened.stop)return this.stopped(started,opened.stop);
      screen=opened.screen!;
    }else{
      let first=await this.look();
      // 用户多半是在 PANG 里说的这句话，没写应用时前台就是 PANG 自己：回到桌面，从那里开始。
      if(!first&&textOf(this.lastFailure||{},'code')==='OWN_APP'){
        const left=await this.run('press_key',{button:'HOME'});
        first=left.json.ok===false?undefined:await this.after(left,left.json)||await this.look();
      }
      if(!first)return this.stopped(started,this.unseen());
      screen=first;
    }
    let confused=0,hint='';
    while(true){
      await this.checkpoint();
      if(this.interrupted())return this.stopped(started,{code:'USER_MESSAGE',screen});
      if(this.steps>=MAX_STEPS||this.now()-started>MAX_MS)return this.stopped(started,{code:'LIMIT',screen});
      screen=await this.settled(screen);
      if(permissionApp(screen.app))return this.stopped(started,{code:'PERMISSION_REQUIRED',screen});
      if(screen.loading)return this.stopped(started,{code:'STILL_LOADING',screen});
      const close=this.dismissedPopup?undefined:screen.announcementClose;
      if(close){
        this.dismissedPopup=true;
        const closed=await this.perform({kind:'tap',spot:{index:close.index,name:''}},screen,close);
        if(closed.stop)return this.stopped(started,closed.stop);
        screen=closed.screen!;continue;
      }
      if(screen.sparse&&!screen.images.length)return this.stopped(started,{code:'UNREADABLE',screen});
      const answer=await this.question(goal,doneWhen,screen,hint);
      if(answer.failed!==undefined)return this.stopped(started,{code:'MODEL_FAILED',screen,detail:answer.failed});
      const reply=answer.reply;
      hint='';
      // 回复读不懂、点了表里没有的编号：说明原因再问一次，连着两次就交回。
      const problem=reply?this.wrong(reply,screen):'上一次的回复不是要求的 JSON';
      if(!reply||problem){
        if(++confused>=MAX_CONFUSED)return this.stopped(started,{code:'CONFUSED',screen,detail:`${problem}。它回的是：${answer.raw.trim().slice(0,LINE_CHARS)}`});
        hint=problem||'';continue;
      }
      confused=0;
      if(reply.note&&!this.notes.includes(reply.note)&&this.notes.length<MAX_NOTES)this.notes.push(reply.note);
      const first=reply.acts[0];
      if(first.kind==='done')return this.finished(started,screen,first.result);
      if(first.kind==='stop')return this.stopped(started,{code:'GAVE_UP',screen,detail:first.reason});
      if(first.kind==='look'){
        this.looks++;
        const seen=await this.look(true);
        if(!seen)return this.stopped(started,this.unseen());
        screen=seen;if(!screen.images.length)hint='截图没有拿到，只能用表里的';
        continue;
      }
      const seen=screen;let elsewhere=false;
      for(let position=0;position<reply.acts.length;position++){
        const act=reply.acts[position],later=reply.acts[position+1];
        if(position>0){
          await this.checkpoint();
          if(this.interrupted())break;
          // 模型没看到做完之后的样子：最后那步要真的有效果，才按它说的算做完；主模型会看着最后一屏核对。
          if(act.kind==='done'&&this.unchanged===0)return this.finished(started,screen,act.result);
          if(act.kind==='done'||act.kind==='stop'||act.kind==='wait'||act.kind==='look')break;
          // 位置是照那一屏的截图说的：没看过截图、画面大变过，都不能再用。
          if(act.kind==='point'&&(elsewhere||!seen.images.length||this.unnamed(act,seen)))break;
        }
        // 后面的动作在现在这一屏上找不到对象，就重新看过再问。
        let target:ScreenRow|undefined;
        if(position===0)target=this.targetOf(act,screen);
        else if(!spotOf(act)&&act.kind!=='type'){if(elsewhere)break;}
        else{target=this.follow(act,seen,screen,elsewhere);if(!target)break;}
        if(permissionApp(screen.app))return this.stopped(started,{code:'PERMISSION_REQUIRED',screen});
        // 写字不用先点输入框。
        if(act.kind==='tap'&&target?.editable&&later?.kind==='type')continue;
        if(act.kind==='turn'&&target?.on===act.on){this.note(act,target,act.on?'本来就开着，没有点':'本来就关着，没有点');continue;}
        const before=screen;
        // 接着还要点这一屏上看得见的（按键）：这一下有没有反应不影响下一下，不用等着看。
        const nextSpot=later&&spotOf(later);
        const hurry=!elsewhere&&!!later&&(later.kind==='point'||!!nextSpot&&!!this.locate(nextSpot,seen,later.kind==='turn'));
        const outcome=act.kind==='scroll'&&act.until&&!screen.visual?await this.seek(act,screen,target):await this.perform(act,screen,target,hurry);
        if(outcome.stop)return this.stopped(started,outcome.stop);
        screen=outcome.screen!;
        if(outcome.skipped)break;
        if(this.unchanged>=MAX_UNCHANGED)return this.stopped(started,{code:'NO_CHANGE',screen});
        if(this.moved(before,screen)){elsewhere=true;screen=await this.settled(screen);}
      }
      const last=reply.acts[reply.acts.length-1];
      if(this.endHint){this.endHint=false;hint='这个方向已经滑到头了，再滑也不会动。从表里找，或者往回滑、换个入口；确实没有就回 stop 说明';}
      else if(this.unchanged>0)hint=screen.visual&&last.kind==='point'?`刚才点的「${last.name}」没有反应：看清楚它在哪，点正中间，或者换个办法`:'刚才那步没有反应，不要再做一样的，换个办法';
    }
  }

  // ---------- 问 ----------
  private async question(goal:string,doneWhen:string,screen:Screen,hint:string):Promise<{failed?:string;reply?:ScreenReply;raw:string}>{
    const sent=screen.images.length?await this.pictures.light(screen.images[0]):undefined;
    const system=askSystem(this.sees,screen.visual);
    const prompt=askUser({goal,doneWhen,history:this.history,notes:this.notes,app:screen.app,rows:screen.rows,image:!!sent,hint,only:screen.visual});
    let failure='';
    for(let attempt=0;attempt<ASK_TRIES;attempt++){
      await this.checkpoint();
      const at=this.now();let raw:string|undefined;
      try{raw=await this.review.measure('model',()=>this.ports.ask(system,prompt,sent?[sent.image]:[]));}
      catch(error){await this.checkpoint();failure=error instanceof Error&&error.message||'请求失败';}
      finally{this.modelMs+=this.now()-at;this.requests++;}
      if(raw!==undefined){const reply=parseReply(raw);return {reply:reply&&this.placed(reply,sent),raw};}
      if(attempt<ASK_TRIES-1)await this.sleep(ASK_RETRY_MS);
    }
    return {failed:failure,raw:''};
  }
  /** 图上的位置换成屏幕上的；落在图外的（补的黑边里）标成 -1，等 wrong 说明。 */
  private placed(reply:ScreenReply,sent:SentPicture|undefined):ScreenReply{
    return sent?{...reply,acts:reply.acts.map(act=>act.kind==='point'?{...act,...(toScreen(sent,act.x,act.y)||{x:-1,y:-1})}:act)}:reply;
  }
  /** 回复里第一个动作在这一屏上做不了的原因；能做为空。 */
  private wrong(reply:ScreenReply,screen:Screen):string|undefined{
    const act=reply.acts[0];
    switch(act.kind){
      case 'tap':case 'long':return this.missing(act.spot,screen);
      case 'turn':return this.missing(act.spot,screen,true);
      case 'scroll':{const spot=spotOf(act);return spot&&this.missing(spot,screen);}
      case 'point':
        if(!screen.images.length)return this.sees?'这一屏没有截图，不能按位置点；要看图先回 {"look":true}':'没有截图，不能按位置点';
        if(act.x<0)return '位置在画面外面（黑边里）';
        if(!act.name)return '按位置点时要写 name';
        return this.unnamed(act,screen)?`name 里写明这个「${act.name}」在问什么，例如「${act.name}（删除照片）」`:undefined;
      case 'look':return !this.sees?'看不了截图，只能用表里的':screen.images.length?'截图已经在后面了，照着点':this.looks>=MAX_LOOKS?'截图要过好几次了，用表里的或者换个办法':undefined;
      case 'type':{
        if(!act.text)return '要写的字是空的';
        if(act.into)return this.missing(act.into,screen);
        const boxes=screen.rows.filter(row=>row.editable).length;
        if(boxes===1)return undefined;
        return boxes?'有几个输入框，写明 into':screen.images.length?'表里没有输入框：按截图里的位置写，{"xy":[横,竖],"name":"提示字","type":"要写的字"}':'这一屏没有输入框';
      }
      default:return undefined;
    }
  }
  /** 看截图点的「确定」没写在问什么（表里也没有这个对话框）。写字不算点按钮。 */
  private unnamed(act:PointAct,screen:Screen):boolean{return !act.name||act.x<0||act.text===undefined&&screen.visual&&vagueLabel(act.name);}
  private missing(spot:Spot,screen:Screen,toggle=false):string|undefined{
    if(screen.visual)return `这一屏只有截图，没有编号：写位置和名字，{"xy":[横,竖],"name":"${spot.name}"}`;
    const row=this.locate(spot,screen,toggle);
    if(!row)return spot.index===undefined?`这一屏上没有（或不止一个）叫「${spot.name}」的，写编号`:`屏幕上没有能点的编号 ${spot.index}`;
    return toggle&&row.on===null?`${spot.index??spot.name} 不是开关，看不出开着还是关着`:undefined;
  }
  private locate(spot:Spot,screen:Screen,toggle=false):ScreenRow|undefined{
    const numbered=(index:number):ScreenRow|undefined=>screen.rows.slice(0,MAX_ROWS).find(row=>row.index===index&&row.actionable);
    if(spot.index!==undefined)return numbered(spot.index);
    return namedRow(spot.name,screen.rows,toggle)||(/^\d+$/.test(spot.name)?numbered(Number(spot.name)):undefined);
  }
  private targetOf(act:ScreenAct,screen:Screen):ScreenRow|undefined{
    const spot=spotOf(act);if(spot)return this.locate(spot,screen,act.kind==='turn');
    const boxes=act.kind==='type'?screen.rows.filter(row=>row.editable):[];
    return boxes.length===1?boxes[0]:undefined;
  }
  /** 一次给了几个动作时，后面那个在现在这一屏上的对象。编号是照 seen 写的，换过屏就不能再用；
   * 名字是猜的下一屏，上一步没反应时不找，也不拿它去点状态没看过的开关。 */
  private follow(act:ScreenAct,seen:Screen,screen:Screen,elsewhere:boolean):ScreenRow|undefined{
    const spot=spotOf(act),toggle=act.kind==='turn';
    if(!spot)return this.targetOf(act,screen);
    if(spot.index!==undefined){const row=elsewhere?undefined:this.locate(spot,seen,toggle);return row&&findRow(row,screen.rows);}
    if(!elsewhere&&this.locate(spot,seen,toggle))return this.locate(spot,screen,toggle);
    if(this.unchanged>0)return undefined;
    const row=this.locate(spot,screen,toggle);
    return row&&act.kind==='tap'&&rowToggles(row)?undefined:row;
  }

  // ---------- 做 ----------
  private remember(screen:Screen|undefined):void{
    const image=screen?.reviewImage||screen?.images[0];
    if(this.review.keepFrames&&screen&&image)try{this.review.frame(screen.app,screen.nodes,image,jsonObject(screen.json.screen));}catch{/* 画面没留下不影响操作。 */}
  }
  private async perform(act:ScreenAct,start?:Screen,wanted?:ScreenRow,hurry=false):Promise<Outcome>{
    const before=this.now();
    this.review.decide(act,wanted,start?.nodes||[]);this.remember(start);
    const outcome=await this.dispatch(act,start,wanted,hurry);
    if(!start)this.remember(outcome.screen||outcome.stop?.screen);
    this.review.result(outcome.stop?.code||(outcome.skipped?'SKIPPED':this.unchanged>0?'UNCHANGED':'RETURNED'),this.now()-before);
    // 先记下被打断的那一步，再做恢复那一步。
    if(!outcome.recovery)return outcome;
    const recovered=await this.perform(outcome.recovery,outcome.screen);
    if(recovered.stop)return {stop:recovered.stop};
    const now=recovered.screen!;
    if(outcome.resume&&wanted&&now.app===start?.app){
      // 收起键盘后编号可能换了，重新找到同一个再点。按了返回还挡着就停下，再按会退出这一页。
      const found=this.unmoved(wanted,now);
      if(found)return now.covers(found)?{stop:{code:'KEYBOARD_BLOCKING',screen:now}}:this.perform(act,now,found,hurry);
    }
    return {screen:now,skipped:true};
  }
  private async dispatch(act:ScreenAct,start:Screen|undefined,wanted:ScreenRow|undefined,hurry:boolean):Promise<Outcome>{
    const label=act.kind==='point'?act.name:act.kind==='open'?act.app:wanted?.name||'';
    if(start){
      const point=act.kind==='point'?act:undefined,entering=act.kind==='type'||point?.text!==undefined,secret=(value:string):boolean=>SECRET_NAMES.some(word=>value.toLowerCase().includes(word));
      // 密码框不管模型叫它什么、按不按位置，都只能由用户自己填。
      if(wanted?.password||(entering||wanted?.editable||point)&&secret(label)||point&&start.rows.some(row=>row.editable&&(row.password||secret(row.name))))
        return {stop:{code:'SENSITIVE',screen:start,detail:'密码框需要本人输入，请在此页手动填写。'}};
      if(permissionApp(start.app))return {stop:{code:'PERMISSION_REQUIRED',screen:start}};
      const presses=!['scroll','back','wait','open'].includes(act.kind)&&point?.text===undefined,under=point?start.labelAt(point.x,point.y):'';
      if((presses&&!wanted?.editable||point||act.kind==='type'&&wanted?.editable===false)&&(handBack(label,start.rows)||handBack(under,start.rows))){
        const actual=handBack(under,start.rows)?under:label;
        return {stop:{code:'SENSITIVE',screen:start,detail:`停在「${actual}」，还没有按。`,next:wanted,spot:point}};
      }
      if(act.kind==='tap'&&wanted&&!wanted.editable&&start.covers(wanted)){
        if(++this.hidIme>MAX_HIDE_IME)return {stop:{code:'KEYBOARD_BLOCKING',screen:start}};
        return {screen:start,skipped:true,recovery:{kind:'back'},resume:true};
      }
      if(act.kind==='scroll'&&this.exhausted.has(this.scrollKey(start,act))){
        // 先让它换个办法，再滑一样的才交回。
        if(++this.pastEnd>=MAX_PAST_END)return {stop:{code:'LIST_END',screen:start}};
        this.endHint=true;return {screen:start,skipped:true};
      }
      const key=`${start.signature}\n${start.visual?placeOf(start.picture):''}\n${JSON.stringify(act)}`,times=(this.tried.get(key)||0)+1;
      this.tried.set(key,times);
      // 看截图时只能粗略认是不是同一屏（计算器连按几个 3）：放宽，一直没反应的由 MAX_UNCHANGED 停。
      if(times>(start.visual?MAX_SAME_PICTURE:MAX_SAME)&&act.kind!=='wait')return {stop:{code:'LOOPING',screen:start,detail:this.describe(act,wanted)}};
    }
    this.steps++;
    this.ports.onStep?.(this.steps,act,label);
    if(act.kind==='wait'){
      await this.review.measure('wait',()=>this.sleep(WAIT_MS));
      const next=await this.again(start);if(!next)return {stop:this.unseen()};
      this.unchanged=start&&this.same(start,next)?this.unchanged+1:0;
      this.note(act,undefined,'');return {screen:next};
    }
    if(act.kind==='open')return this.open(act.app,start);
    return this.press(act,start!,wanted,hurry);
  }
  private async press(act:ScreenAct,start:Screen,wanted:ScreenRow|undefined,hurry:boolean):Promise<Outcome>{
    let screen=start,target=wanted,stale=0;
    // 假的搜索框（点了才出来真的输入框）：先点它。
    const typing=act.kind==='type'&&target?.editable!==false;
    while(true){
      await this.checkpoint();
      const enter=act.kind==='type'&&act.enter&&!!target&&entersSearch(target,screen.rows);
      let name='press_key',args:Json={button:'BACK'};
      if(act.kind==='tap'||act.kind==='turn'||act.kind==='type'&&!typing){name='tap_element';args={index:target!.index};}
      else if(act.kind==='long'){name='long_press_element';args={index:target!.index};}
      // 写字前那一下点的是输入框，不是按钮。
      else if(act.kind==='point'){name=act.long?'long_press':'tap';args={x:act.x,y:act.y,coordinate_space:'normalized',...(act.text===undefined?{name:act.name}:{})};}
      else if(act.kind==='type'){name='type_text';args={index:target!.index,text:act.text,mode:'replace',submit:enter};}
      else if(act.kind==='scroll'){name=target?'scroll_element':'scroll';args={direction:act.direction,...(target?{index:target.index}:{})};}
      if(hurry)args.after_hurry=true;
      let result=await this.run(name,{...args,observation_id:screen.id,after_nodes:OBSERVE_NODES}),json=result.json;
      const ok=json.ok===true,uncertain=json.code==='ACTION_OUTCOME_UNKNOWN';
      // 模型在想的时候屏幕已经换了：没有执行。要点的还在就照点，不在了就重新问。
      if(!ok&&!uncertain&&staleCode(json)&&stale<MAX_STALE){
        stale++;
        const again=await this.again(screen);if(!again)return {stop:this.unseen()};
        screen=again;
        if(act.kind==='point'||act.kind==='back'||screen.app!==start.app)return {screen,skipped:true};
        if(target){
          const match=this.unmoved(target,screen);
          if(!match||match.on!==target.on||handBack(match.name,screen.rows))return {screen,skipped:true};
          target=match;
        }
        continue;
      }
      if(!ok&&!uncertain&&!this.reopened&&json.code==='APP_CRASHED'&&json.operationMayHaveRun===false&&BUNDLE_NAME.test(screen.app)&&!this.interrupted()&&this.steps<MAX_STEPS){
        // 只有明确说「没执行」的崩溃才重开一次，被打断的那一下不重放。
        this.reopened=true;return {screen,skipped:true,recovery:{kind:'open',app:screen.app}};
      }
      if(!ok&&!uncertain)return {stop:await this.failed(json,result,screen)};
      let written='';
      if(act.kind==='point'&&act.text!==undefined){
        // 按位置写字：点了输入框，等它拿到光标，再往当前输入框里写。
        await this.pause(FOCUS_WAIT_MS);
        const submit=act.enter&&SEARCH_NAMES.some(word=>act.name.toLowerCase().includes(word));
        result=await this.run('type_text',{text:act.text,mode:'replace',submit,after_nodes:OBSERVE_NODES});json=result.json;
        written=json.ok!==true?`点了，但字没写进去（${textOf(json,'message').slice(0,LINE_CHARS)}）`:act.enter&&!submit?'写好了，没有按回车（不是搜索框）；要提交就点屏幕上的按钮':'写好了';
      }
      let next=await this.after(result,json)||await this.again(screen);
      if(!next)return {stop:this.unseen()};
      if(!hurry)next=await this.caughtUp(act,target,screen,next);
      const same=this.same(screen,next),atEnd=act.kind==='scroll'&&(same||json.moved===false);
      if(act.kind==='scroll'&&atEnd)this.exhausted.add(this.scrollKey(next,act));
      let effect='画面有变化';
      if(written)effect=written;
      else if(atEnd)effect='已经到头了，没有动';
      else if(act.kind==='type')effect=!typing?'点开了，还没写字':act.enter&&!enter?'写好了，没有按回车（这一屏回车可能是发送）；要提交就点屏幕上的按钮':'写好了';
      else if(same)effect='没有变化';
      else if(next.app!==screen.app)effect='到了 '+next.app;
      else if(target&&target.on!==null){const on=findRow(target,next.rows)?.on;effect=on===undefined||on===null?'画面变了':on?'现在开着':'现在关着';}
      else if(this.moved(screen,next))effect='换了一屏';
      // 点输入框、写同样的字，本来就可能没有变化。
      this.unchanged=atEnd||same&&!target?.editable?this.unchanged+1:0;
      this.note(act,target,effect);
      return {screen:next};
    }
  }
  private scrollKey(screen:Screen,act:Extract<ScreenAct,{kind:'scroll'}>):string{return `${screen.signature}:${placeOf(screen.picture)}:${act.index}:${act.direction}`;}
  /** 换过屏之后还认得出是同一个的那一行；同名的有好几个时，编号和位置都没动才算。 */
  private unmoved(row:ScreenRow,screen:Screen):ScreenRow|undefined{
    const match=findRow(row,screen.rows);
    if(!match||match.password||match.editable!==row.editable)return undefined;
    const twins=screen.rows.filter(other=>other.actionable&&other.name===row.name).length>1;
    return twins&&(match.index!==row.index||match.top!==row.top||match.left!==row.left)?undefined:match;
  }
  /** 一直滑到看见写着那些字的一行；滑不动、滑够几次还没有，就停在那儿重新问。 */
  private async seek(act:Extract<ScreenAct,{kind:'scroll'}>,start:Screen,list?:ScreenRow):Promise<Outcome>{
    let screen=start,target=list;
    for(let turn=0;turn<MAX_SEEK;turn++){
      const outcome=await this.perform(act,screen,target);
      if(outcome.stop||outcome.skipped)return outcome;
      screen=outcome.screen!;
      if(screen.rows.some(row=>row.line.includes(act.until)))return outcome;
      if(this.unchanged>0)return {screen,skipped:true};
      if(target){target=findRow(target,screen.rows);if(!target)return {screen,skipped:true};}
      await this.checkpoint();
      if(this.interrupted()||this.steps>=MAX_STEPS)break;
    }
    return {screen,skipped:true};
  }
  private async open(app:string,before?:Screen):Promise<Outcome>{
    const result=await this.run('launch_app',BUNDLE_NAME.test(app)?{package_name:app}:{app_name:app}),json=result.json;
    if(json.ok!==true)return {stop:await this.failed(json,result,before)};
    const expected=textOf(json,'package_name')||(BUNDLE_NAME.test(app)?app:'');
    let screen=await this.after(result,json);
    if(screen&&expected&&screen.app!==expected)screen=undefined;
    for(const wait of OPEN_WAITS_MS){
      if(screen&&(!expected||screen.app===expected))break;
      await this.pause(wait);screen=await this.look(false,true)||screen;
    }
    if(!screen)return {stop:this.unseen()};
    this.unchanged=0;
    this.note({kind:'open',app},undefined,!expected||screen.app===expected?'':`现在在 ${screen.app||'?'}`);
    return {screen};
  }
  /** 点了还没变化、开关还没跟上：再看一两眼，免得模型以为没点上。 */
  private async caughtUp(act:ScreenAct,target:ScreenRow|undefined,before:Screen,first:Screen):Promise<Screen>{
    if(act.kind==='scroll'||act.kind==='type'||act.kind==='point'&&act.text!==undefined||target?.editable)return first;
    let next=first;
    for(const wait of RECHECK_WAITS_MS){
      if(!this.same(before,next)&&!(target&&target.on!==null&&findRow(target,next.rows)?.on===target.on))break;
      await this.pause(wait);
      const again=await this.again(before);if(!again)return next;
      next=again;
    }
    return next;
  }
  /** 几乎读不出字：多半在加载，等一等；还是读不出就是这个应用不给节点，能看图就从此改看截图。判断过一次的应用不再等。 */
  private async settled(start:Screen):Promise<Screen>{
    let screen=start;
    if(screen.loading)for(const wait of LOADING_WAITS_MS){
      if(this.interrupted())break;
      await this.pause(wait);
      const next=await this.look(false,true);if(!next)return screen;
      screen=next;if(!screen.loading||screen.app!==start.app)break;
    }
    if(!screen.sparse)return screen;
    if(!this.pictureApps.has(screen.app)){
      for(const wait of this.sees?LOAD_WAITS_MS.slice(0,2):LOAD_WAITS_MS){
        await this.pause(wait);
        const next=await this.look(false,true);if(!next)return screen;
        screen=next;if(!screen.sparse)return screen;
      }
      if(!this.sees)return screen;
      this.pictureApps.add(screen.app);
    }
    return screen.images.length?screen:await this.look(true,true)||screen;
  }
  /** 动作之后再看一眼：上一屏是看截图的，这次也直接截图。 */
  private again(before?:Screen):Promise<Screen|undefined>{return this.look(this.sees&&before?.visual===true,true);}
  /** 两屏是不是一样：节点一样；只能看截图的，再比画面。 */
  private same(before:Screen,after:Screen):boolean{
    if(before.signature!==after.signature)return false;
    if(!before.images.length||!after.images.length)return !before.visual&&!after.visual;
    const change=comparePictures(before.picture,after.picture);
    return change?change.cells===0:!before.visual;
  }
  /** 是不是换了一屏：应用换了，或者原来的行大半不见了。 */
  private moved(before:Screen,after:Screen):boolean{
    if(before.app!==after.app)return true;
    if(before.visual&&after.visual){const change=comparePictures(before.picture,after.picture);return !change||pictureMoved(change);}
    const old=new Set(before.rows.map(row=>row.name).filter(name=>name.trim()));
    if(!old.size)return before.signature!==after.signature;
    const now=new Set(after.rows.map(row=>row.name));
    return [...old].filter(name=>now.has(name)).length*2<old.size;
  }
  private note(act:ScreenAct,target:ScreenRow|undefined,effect:string):void{
    const said=this.feedback[this.feedback.length-1]||'',fresh=said&&said!==this.lastShown?said:'';
    if(fresh)this.lastShown=fresh;
    this.history.push(this.describe(act,target)+(effect?' → '+effect:'')+(fresh?`，提示「${fresh}」`:''));
  }
  private describe(act:ScreenAct,target?:ScreenRow):string{
    const named=(verb:string,line?:string):string=>`${verb}「${(line||'?').slice(0,LINE_CHARS)}」`;
    switch(act.kind){
      case 'tap':return named('点',target?.line);
      case 'long':return named('长按',target?.line);
      case 'turn':return named(act.on?'打开':'关掉',target?.name);
      case 'point':return act.text!==undefined?`在「${act.name.slice(0,LINE_CHARS)}」`+named('写',act.text):named(act.long?'长按':'点',act.name);
      case 'type':return named('写',target?.password?'••••':act.text);
      case 'scroll':return ({down:'往下滑',up:'往上滑',left:'往左滑'} as Record<string,string>)[act.direction]||'往右滑';
      case 'open':return named('打开',act.app);
      case 'back':return '返回';
      case 'wait':return '等了一下';
      default:return '';
    }
  }

  // ---------- 看屏幕、调工具 ----------
  private unseen():Stop{return {code:'OBSERVE_FAILED',failure:this.lastFailure||{}};}
  private async screenFrom(json:Json,result:PhoneResult):Promise<Screen>{
    const screen=new Screen(json,this.sees?result.images:[],this.review.keepFrames?result.images[0]||'':'');
    if(screen.images.length)screen.picture=await this.pictures.gray(screen.images[0]).catch(()=>undefined);
    return screen;
  }
  private async look(screenshot=false,recheck=false):Promise<Screen|undefined>{
    for(let attempt=0;attempt<LOOK_TRIES;attempt++){
      await this.checkpoint();
      const result=await this.run('observe_screen',{include_screenshot:screenshot,max_nodes:OBSERVE_NODES},recheck?'recheck':'observe');
      if(result.json.ok!==false&&textOf(result.json,'observation_id'))return this.screenFrom(result.json,result);
      this.lastFailure=result.json;
      // 只有「看的时候窗口正好在变」才值得马上再看一次。
      if(!staleCode(result.json))return undefined;
      if(attempt<LOOK_TRIES-1)await this.pause(LOOK_RETRY_MS);
    }
    return undefined;
  }
  /** 动作结果里顺带的新一屏：有编号、读得出字才用，省掉一次单独的观察。 */
  private async after(result:PhoneResult,json:Json):Promise<Screen|undefined>{
    const after=jsonObject(json.after);
    if(!after||!textOf(after,'observation_id')||!jsonObjects(after.ui_nodes).some(node=>boxOf(node.bounds)))return undefined;
    const screen=await this.screenFrom(after,result);
    return screen.sparse&&!screen.images.length?undefined:screen;
  }
  private async run(name:string,args:Json,phase:'observe'|'action'|'recheck'='action'):Promise<PhoneResult>{
    await this.checkpoint();
    this.review.called?.(name);
    const result=await this.review.measure(phase,()=>this.ports.tools(name,args));
    for(const item of jsonObjects(jsonObject(result.json.action_feedback)?.texts)){
      const text=textOf(item,'text').trim();
      if(text&&this.feedback.length<MAX_FEEDBACK)this.feedback.push(text.slice(0,DETAIL_CHARS));
    }
    return result;
  }
  private async pause(ms:number):Promise<void>{await this.checkpoint();if(ms>0)await this.review.measure('wait',()=>this.sleep(ms));}
  /** 动作没做成：带上当前屏幕交回。被安全闸拦下的没有碰屏幕，current 照样有效；其他情况重新看一眼。 */
  private async failed(json:Json,result:PhoneResult,current?:Screen):Promise<Stop>{
    const code=textOf(json,'code');
    const screen=current&&UNTOUCHED.has(code)?current:NO_LOOK.has(code)?undefined:await this.after(result,json)||await this.look(false,true);
    return {code:'ACTION_FAILED',screen,failure:json};
  }

  // ---------- 交回 ----------
  private finished(started:number,screen:Screen,claim:string):Promise<PhoneResult>{
    return this.result(started,screen,{ok:true,completed:true,result:claim.slice(0,RESULT_CHARS),note:'先看 screen 核对 result 说的对不对；对上了直接告诉用户结果，不用再观察或重做'});
  }
  private stopped(started:number,stop:Stop):Promise<PhoneResult>{
    // 密码框没有下一步可交：只能由用户自己填。按钮则交回主会话核对，用户要它按的照样能按。
    const json:Json={ok:!stop.failure,completed:false,stopped:stop.code,reason:stop.code==='SENSITIVE'&&!stop.next&&!stop.spot?PASSWORD_REASON:REASONS[stop.code]||stop.code};
    if(stop.detail)json.detail=stop.detail.slice(0,DETAIL_CHARS);
    if(stop.next)json.next={index:stop.next.index,name:stop.next.line.slice(0,LINE_CHARS)};
    if(stop.spot)json.next={name:stop.spot.name,x:stop.spot.x,y:stop.spot.y,coordinate_space:'normalized'};
    if(stop.failure){
      for(const key of ['code','kind'])if(textOf(stop.failure,key))json[key]=stop.failure[key];
      if(textOf(stop.failure,'message'))json.message=textOf(stop.failure,'message').slice(0,DETAIL_CHARS);
      if(Array.isArray(stop.failure.candidates))json.candidates=stop.failure.candidates;
    }
    if(!stop.screen)json.note='当前屏幕没有附上：先 observe_screen 再接着做';
    return this.result(started,stop.screen,json);
  }
  private async result(started:number,shown:Screen|undefined,json:Json):Promise<PhoneResult>{
    const code=textOf(json,'stopped');
    let screen=shown;
    // 没做成、又开着「失败时多留一份画面」：停下以后补一张带图的，只留在本机，不发给模型。重新看过，交回的也是这一屏。
    if(this.review.keepFrames&&screen&&!screen.images.length&&FRAMED.has(code)){
      const extra=await this.run('observe_screen',{include_screenshot:true,max_nodes:OBSERVE_NODES},'recheck').catch(()=>undefined);
      if(extra&&extra.json.ok!==false&&textOf(extra.json,'observation_id'))screen=new Screen(extra.json,[],extra.images[0]||'');
      else screen=await this.look(false,true)||screen;
      this.remember(screen);
    }
    this.review.finish(code||'DONE',screen?.nodes||[],this.now()-started);
    json.steps=this.history.slice(-MAX_STEPS);
    if(this.notes.length)json.notes=this.notes;
    if(this.feedback.length)json.feedback=this.feedback;
    if(screen){
      const shownScreen=project(screen);
      // 主会话的模型看不了图：这一屏对它是空的，会猜着点。请求刚失败过就不再试。
      if(screen.visual&&this.sees&&!this.attachImages&&code!=='MODEL_FAILED'){
        const at=this.now();this.requests++;
        shownScreen.picture_text=await pictureInWords(screen.images[0],this.ports.ask,this.pictures,this.checkpoint);
        this.modelMs+=this.now()-at;
      }
      json.screen=shownScreen;
    }
    json.elapsed_ms=this.now()-started;json.timing_ms={screen_model:this.modelMs};json.requests=this.requests;
    return {json,images:this.attachImages?screen?.images||[]:[]};
  }
}
/** 交给主模型的最后一屏：省掉位置框（center 足够点坐标）。 */
function project(screen:Screen):Json{
  const out:Json={};
  for(const key of SCREEN_KEYS)if(screen.json[key]!==undefined)out[key]=screen.json[key];
  out.ui_nodes=screen.nodes.map((node,at)=>{
    const item:Json={index:numberOf(node,'index',at)};
    for(const key of ['text','desc','hint'])if(textOf(node,key))item[key]=node[key];
    const type=textOf(node,'class').split('.').pop(),id=textOf(node,'view_id').split('/').pop();
    if(type)item.class=type;if(id)item.view_id=id;
    if(node.center)item.center=node.center;
    for(const flag of TRUE_FLAGS)if(node[flag]===true)item[flag]=true;
    if(node.enabled===false)item.enabled=false;
    if(typeof node.checked==='boolean')item.checked=node.checked;
    return item;
  });
  return out;
}
/** 给看不到图的主模型：让看图的模型把截图读成文字和位置（位置换成屏幕上的）。读不出就直说，免得它猜着点。 */
export async function pictureInWords(image:string,ask:AskScreen,pictures:PictureCodec,checkpoint:()=>Promise<void>=async()=>{}):Promise<Json>{
  const sent=await pictures.light(image);
  let reading:ReturnType<typeof parseReading>;
  try{reading=parseReading(await ask(READ_PICTURE,'就是后面这张截图。',[sent.image]));}catch{await checkpoint();}
  if(!reading)return {ok:false,note:'这一屏只有截图，你看不到，也没读出文字。不要猜位置点：用 observe_screen 再看一次，或者用 operate_screen 接着做'};
  return {page:reading.page,items:reading.items.flatMap(item=>{const at=toScreen(sent,item.x,item.y);return at?[{name:item.name,...at}]:[];}),
    note:'这一屏读不出节点，这是看图模型替你从截图读的。要点就用 tap，coordinate_space=normalized，x、y、name 照抄；想知道点完的样子就 observe_screen'};
}
/** 对话里那一行和操作胶囊共用的进度：「第 3 步 · 点「蓝牙」」。写的字不显示。文案由界面给。 */
export type StepWords=(key:'open'|'type'|'tap'|'tap_plain'|'long'|'scroll'|'back'|'wait',name:string)=>string;
export function stepProgress(act:ScreenAct,target:string,words:StepWords):string{
  const name=target.slice(0,16);
  switch(act.kind){
    case 'open':return words('open',name);
    case 'point':return act.text!==undefined?words('type',''):words('tap',name);
    case 'tap':case 'turn':return name.trim()?words('tap',name):words('tap_plain','');
    case 'long':return words('long',name);
    case 'type':return words('type','');
    case 'scroll':return words('scroll','');
    case 'back':return words('back','');
    default:return words('wait','');
  }
}
