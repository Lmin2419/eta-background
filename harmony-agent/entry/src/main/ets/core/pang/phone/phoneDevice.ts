// 手机上的单步工具。字段和错误码照安卓 agent/device 与 AgentLocalTools（鸿蒙那一支）@ bc97071。
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {areaOf,boxOf,Json,jsonObject,numberOf,textOf} from './screenTable';
import {ActionTarget,checkAction,GatePorts,GUI_TOOLS,timelineEntry,TimelineEntry} from './actionSafety';
import {HarmonyScreen,KEY_ENTER,KEY_PASTE,PhoneLayout,ShellSaid,SYSTEM_UI,validBundle} from './harmonyScreen';
import type {PhoneResult} from './screenLoop';
import {unreadable} from './screenLoop';

export const LINK_LOST='手机连接断开了，自动重连没有成功。请告诉用户到 PANG 的「我 › 权限与安全」看原因、重新连接，不要反复重试';
const OWN_APP='现在在前台的是 PANG 自己。不能操作 PANG 自己的界面；要操作别的应用，先用 launch_app 打开它',
  APPS_NOTE='这是鸿蒙手机：apps 是手机上装的应用。name 为空时按包名猜是哪个，拿不准就问用户';
const MAX_APPS=150,SYSTEM_BUNDLES=['com.ohos.','com.huawei.hmsapp.','ohos.'],FRESH_MS=1500,SETTLE_MS:Record<string,number>={launch_app:900,open_uri:900,open_system_panel:600,scroll:250,scroll_element:250,swipe:250},DEFAULT_SETTLE_MS=350,TURNING_MS=450,HURRY_MS=60;
/** 会动屏幕的工具；动作之后顺带看一眼新的一屏。 */
const ACTIONS=new Set(['tap','tap_area','tap_element','long_press','long_press_element','swipe','scroll','scroll_element','type_text','press_key','launch_app','open_uri','open_system_panel']);
export const PHONE_TOOLS=new Set([...ACTIONS,'observe_screen','search_apps','wait','wait_for_text','wait_for_package']);
export interface DevicePorts {
  screen:HarmonyScreen;ownBundle:string;
  /** 连着就用，断了就自己重连；连不上为 false。 */
  ensure:()=>Promise<boolean>;
  gate:Omit<GatePorts,'foreground'|'labelOf'>;
  record?:(entry:TimelineEntry)=>void;
  checkpoint?:()=>Promise<void>;sleep?:(ms:number)=>Promise<void>;
  /** 发给模型前把截图缩小；比例不变。 */
  shrink?:(image:string)=>Promise<string>;
}
interface Seen {id:string;layout:PhoneLayout;at:number}
const error=(code:string,message:string,more:Json={}):Json=>({ok:false,code,message,...more});
const untouched=(code:string,message:string):Json=>error(code,message,{operationMayHaveRun:false});
const clamp=(value:number,min:number,max:number):number=>Math.max(min,Math.min(max,value));

export class PhoneDevice {
  /** 最近一次看到或打开的那个应用，不算 PANG 自己；接管以后「继续」回到这里。 */
  app='';
  private seen:Seen|undefined;private count=0;private labels=new Map<string,string>();
  private readonly sleep:(ms:number)=>Promise<void>;private readonly checkpoint:()=>Promise<void>;private readonly gate:GatePorts;
  constructor(private readonly ports:DevicePorts){
    this.sleep=ports.sleep||(ms=>new Promise(resolve=>setTimeout(resolve,ms)));this.checkpoint=ports.checkpoint||(async()=>{});
    this.gate={...ports.gate,foreground:()=>this.seen?.layout.front||'',labelOf:bundle=>this.labels.get(bundle)||''};
  }
  readonly execute=async(name:string,args:Json):Promise<PhoneResult>=>{
    await this.checkpoint();
    if(!PHONE_TOOLS.has(name))return {json:error('UNKNOWN_TOOL','没有这个手机工具：'+name),images:[]};
    if(name==='wait'){const ms=clamp(numberOf(args,'duration_ms',1000),100,30_000);await this.pause(ms);return {json:{ok:true,waited_ms:ms},images:[]};}
    if(!await this.ports.ensure())return {json:untouched('PHONE_LINK_LOST',LINK_LOST),images:[]};
    this.labels=await this.ports.screen.names();
    let target:ActionTarget|undefined,json:Json|undefined;
    if(GUI_TOOLS.has(name)&&ACTIONS.has(name)){
      // 模型想的时候屏幕可能已经换了：先确认前台是谁、要点的还在，再过安全闸。
      const ready=await this.ready(name,args);json=ready.problem;args=ready.args;
      target=json?undefined:this.targetOf(name,args);
    }
    // 只看不动的在看完那一刻再过闸：上一次停在名单里的应用，用户可能已经切走了。
    if(!json&&(ACTIONS.has(name)||!GUI_TOOLS.has(name)))json=checkAction(this.gate,name,args,target);
    const before=this.seen?.layout,run=json?{json,images:[]}:await this.dispatch(name,args);
    const entry=timelineEntry(this.gate,name,args,target,run.json);if(entry)this.ports.record?.(entry);
    if(json||!ACTIONS.has(name)||run.json.ok!==true)return run;
    await this.pause(args.after_hurry===true?HURRY_MS:SETTLE_MS[name]??DEFAULT_SETTLE_MS);
    let after=await this.observe({max_nodes:args.after_nodes});
    for(let again=0;again<2&&after.json.ok!==false&&before&&this.seen&&halfTurned(before,this.seen.layout);again++){await this.pause(TURNING_MS);after=await this.observe({max_nodes:args.after_nodes});}
    return {json:{...run.json,...(after.json.ok===false?{after_error:after.json.code}:{after:after.json})},images:after.images};
  };
  private async pause(ms:number):Promise<void>{for(let left=ms;left>0;left-=500){await this.checkpoint();await this.sleep(Math.min(left,500));}}

  // ---------- 看 ----------
  private async look(maxNodes:number):Promise<{seen?:Seen;problem?:Json}>{
    const layout=await this.ports.screen.layout(maxNodes);
    if(!layout){this.seen=undefined;return {problem:error('OBSERVE_FAILED','没有读到屏幕'+(this.ports.screen.problem?'：'+this.ports.screen.problem:'')+'。稍等一下再看一次')};}
    this.seen={id:'phone-'+ ++this.count,layout,at:this.ports.gate.now()};
    if(layout.front===this.ports.ownBundle)return {problem:untouched('OWN_APP',OWN_APP)};
    const problem=checkAction(this.gate,'observe_screen',{},undefined);
    if(problem)return {problem};
    this.app=layout.front;return {seen:this.seen};
  }
  private async observe(args:Json):Promise<PhoneResult>{
    const maxNodes=clamp(numberOf(args,'max_nodes',60),1,200),found=await this.look(maxNodes);
    if(!found.seen)return {json:found.problem!,images:[]};
    const {id,layout}=found.seen,images:string[]=[];
    const json:Json={ok:true,observation_id:id,package:layout.front,app:this.labels.get(layout.front)||undefined,focus:{package:layout.front,component:layout.front,source:'harmony'},
      screen:{width:layout.width,height:layout.height},keyboard:layout.keyboard,ui_tree_truncated:layout.truncated,
      coordinate_contract:'ui_nodes 的位置用 coordinate_space=screen；看截图定的位置用 normalized（0–999，相对整屏）'};
    if(args.include_ui_tree!==false)json.ui_nodes=layout.nodes;
    // 树里读不出内容时自动附图；要看清图片本身时由模型明说。
    if(args.include_screenshot===true||args.include_screenshot===undefined&&args.max_nodes===undefined&&unreadable(layout.nodes)){
      const image=await this.ports.screen.screenshot();
      if(image)images.push(this.ports.shrink?await this.ports.shrink(image).catch(()=>image):image);
      else json.screenshot_error='截图没有拿到'+(this.ports.screen.problem?'：'+this.ports.screen.problem:'');
    }
    return {json,images};
  }
  private nodeOf(index:number):Json|undefined{return this.seen?.layout.nodes.find(node=>numberOf(node,'index',-1)===index);}
  /** 动作之前：编号对得上最近一次观察；看过有一会儿的再看一眼，还是同一个东西才做。 */
  private async ready(name:string,args:Json):Promise<{args:Json;problem?:Json}>{
    const wanted=textOf(args,'observation_id'),index=typeof args.index==='number'?args.index:undefined,before=this.seen;
    if(index!==undefined||name.endsWith('_element')){
      if(index===undefined||!wanted)return {args,problem:untouched('INVALID_ARGUMENT','缺少 index 或 observation_id，两个要来自同一次 observe_screen')};
      if(!before||wanted!==before.id)return {args,problem:untouched('OBSERVATION_STALE','这次观察已经过期，请重新 observe_screen 再用新的编号')};
    }else if(wanted&&before&&wanted!==before.id)return {args,problem:untouched('OBSERVATION_STALE','屏幕已经重新看过，位置请照新的一屏来')};
    // 前台是 PANG 自己时什么都不能点，只放行回桌面：它不碰 PANG 的界面，只是离开。
    if(name==='press_key'&&textOf(args,'button')==='HOME'&&before?.layout.front===this.ports.ownBundle)return {args};
    if(before&&(args.after_hurry===true||this.ports.gate.now()-before.at<FRESH_MS)&&before.layout.front!==this.ports.ownBundle&&!checkAction(this.gate,'observe_screen',{},undefined))return {args};
    const found=await this.look(clamp(before?.layout.nodes.length||0,160,200));
    if(found.problem)return {args,problem:found.problem};
    if(!before)return {args};
    if(before.layout.front!==found.seen!.layout.front)return {args,problem:untouched('STALE_SCREEN','屏幕已经换了应用，本次未执行；请照新的一屏来')};
    if(index===undefined)return {args};
    const node=before.layout.nodes.find(item=>numberOf(item,'index',-1)===index);
    if(!node)return {args,problem:untouched('STALE_NODE','没有编号 '+index+'，请重新观察屏幕')};
    const twins=found.seen!.layout.nodes.filter(item=>['text','desc','class','package','view_id'].every(key=>item[key]===node[key])),same=twins.find(item=>item.bounds===node.bounds)||(twins.length===1?twins[0]:undefined);
    return same?{args:{...args,index:same.index}}:{args,problem:untouched('STALE_NODE','要点的东西已经不在屏幕上，本次未执行；请照新的一屏来')};
  }
  private point(args:Json,x='x',y='y'):{x:number;y:number}|undefined{
    if(typeof args[x]!=='number'||typeof args[y]!=='number')return undefined;
    const size=this.ports.screen.size;if(!size)return undefined;
    const scale=args.coordinate_space==='normalized';
    const at={x:Math.round(scale?numberOf(args,x)*size.width/999:numberOf(args,x)),y:Math.round(scale?numberOf(args,y)*size.height/999:numberOf(args,y))};
    if(at.x<0||at.y<0||at.x>size.width||at.y>size.height)return undefined;
    return {x:Math.min(at.x,size.width-1),y:Math.min(at.y,size.height-1)};
  }
  private targetOf(name:string,args:Json):ActionTarget|undefined{
    let node:Json|undefined;
    if(typeof args.index==='number')node=this.nodeOf(args.index);
    else{
      const from=name==='tap_area'?this.point(args,'x1','y1'):this.point(args),to=name==='tap_area'?this.point(args,'x2','y2'):from;
      if(from&&to){
        const x=(from.x+to.x)/2,y=(from.y+to.y)/2;let size=Infinity;
        for(const item of this.seen?.layout.nodes||[]){const box=boxOf(item.bounds);if(box&&item.clickable===true&&x>=box.left&&x<box.right&&y>=box.top&&y<box.bottom&&areaOf(box)<size){node=item;size=areaOf(box);}}
      }
    }
    if(!node)return undefined;
    // 整行能点、字在里面：把行里的字也算上，安全闸才认得出「删除」这样的按钮。
    let text=textOf(node,'text');const outer=boxOf(node.bounds);
    if(!text.trim()&&!textOf(node,'desc').trim()&&outer){
      const inner=(this.seen?.layout.nodes||[]).filter(item=>{const box=boxOf(item.bounds);return item!==node&&box&&textOf(item,'text').trim()&&box.left>=outer.left&&box.right<=outer.right&&box.top>=outer.top&&box.bottom<=outer.bottom;});
      if(inner.length===1)text=textOf(inner[0],'text');
    }
    return {text,description:textOf(node,'desc'),bundle:textOf(node,'package'),privateInput:node.password===true};
  }

  // ---------- 做 ----------
  private outcome(said:ShellSaid,more:Json={}):Json{
    if(said.code===null)return error('ACTION_OUTCOME_UNKNOWN','手机没有回应，动作可能已经执行；请先重新观察，避免重复操作',{operationMayHaveRun:true});
    return said.code===0?{ok:true,...more}:error('COMMAND_FAILED',said.text.trim().slice(0,300)||'手机说没有做成');
  }
  private async dispatch(name:string,args:Json):Promise<PhoneResult>{
    if(name==='observe_screen')return this.observe(args);
    const only=(json:Json):PhoneResult=>({json,images:[]}),phone=this.ports.screen;
    switch(name){
      case 'tap':case 'long_press':{const at=this.point(args);return only(at?this.outcome(await(name==='tap'?phone.tap(at.x,at.y):phone.longPress(at.x,at.y))):this.badPoint());}
      case 'tap_area':{const a=this.point(args,'x1','y1'),b=this.point(args,'x2','y2');return only(a&&b?this.outcome(await phone.tap(Math.round((a.x+b.x)/2),Math.round((a.y+b.y)/2))):this.badPoint());}
      case 'tap_element':case 'long_press_element':{
        const node=this.nodeOf(numberOf(args,'index',-1)),center=jsonObject(node?.center);if(!node||!center)return only(untouched('STALE_NODE','没有这个编号，请重新观察屏幕'));
        if(node.enabled===false)return only(untouched('NODE_DISABLED','这个按钮现在是灰的，点不了'));
        const at=[numberOf(center,'x'),numberOf(center,'y')] as const;
        return only(this.outcome(await(name==='tap_element'?phone.tap(...at):phone.longPress(...at))));
      }
      case 'swipe':{const a=this.point(args,'x1','y1'),b=this.point(args,'x2','y2');return only(a&&b?this.outcome(await phone.swipe(a.x,a.y,b.x,b.y,clamp(numberOf(args,'duration_ms',500),100,2000))):this.badPoint());}
      case 'scroll':case 'scroll_element':return only(await this.scroll(name,args));
      case 'type_text':return only(await this.type(args));
      case 'press_key':return only(await this.key(textOf(args,'button')));
      case 'open_system_panel':return only(this.outcome(await phone.openPanel(textOf(args,'panel')==='quick_settings'),{panel:textOf(args,'panel')||'notifications'}));
      case 'open_uri':{const uri=textOf(args,'uri').trim();return only(/^[a-z][\w+.-]*:\S+$/i.test(uri)&&uri.length<=2000?this.outcome(await phone.openLink(uri)):error('INVALID_ARGUMENT','不是有效的链接'));}
      case 'launch_app':return only(await this.launch(args));
      case 'search_apps':return only(await this.search(args));
      default:return only(await this.waitFor(name,args));
    }
  }
  private badPoint():Json{return untouched('INVALID_COORDINATE','位置缺失或超出屏幕；看截图定位用 coordinate_space=normalized（0–999）');}
  private async scroll(name:string,args:Json):Promise<Json>{
    const direction=textOf(args,'direction'),nodes=this.seen?.layout.nodes||[],size=this.ports.screen.size;
    if(!['down','up','left','right'].includes(direction))return untouched('INVALID_ARGUMENT','direction 只能是 up、down、left、right');
    let area=name==='scroll_element'?boxOf(this.nodeOf(numberOf(args,'index',-1))?.bounds):undefined;
    if(!area)for(const node of nodes){const box=boxOf(node.bounds);if(node.scrollable===true&&node.package!==SYSTEM_UI&&box&&(!area||areaOf(box)>areaOf(area)))area=box;}
    if(!area&&size)area={left:0,top:0,right:size.width,bottom:size.height};
    if(!area)return untouched('NO_SCREEN_SIZE','还不知道屏幕多大，请先 observe_screen');
    // 键盘开着时只在露出来的那一截里滑；贴着边滑会触发返回、桌面手势，留出一点。
    const key=boxOf(this.seen?.layout.keyboard.bounds),bottom=key&&key.top>area.top+80?Math.min(area.bottom,key.top):area.bottom,high=size?.height||bottom,wide=size?.width||area.right;
    const box={left:Math.max(area.left,wide*0.08),right:Math.min(area.right,wide*0.92),top:Math.max(area.top,high*0.06),bottom:Math.min(bottom,high*0.93)};
    const reach=textOf(args,'amount')==='small'?0.25:0.62,x=(box.left+box.right)/2,y=(box.top+box.bottom)/2,dx=(box.right-box.left)*reach/2,dy=(box.bottom-box.top)*reach/2;
    const move={down:[x,y+dy,x,y-dy],up:[x,y-dy,x,y+dy],right:[x+dx,y,x-dx,y],left:[x-dx,y,x+dx,y]}[direction] as number[];
    const before=this.mark();
    const said=await this.ports.screen.swipe(...move.map(Math.round) as [number,number,number,number],450);
    const json=this.outcome(said,{direction});if(json.ok!==true)return json;
    await this.pause(SETTLE_MS.scroll);
    const now=await this.ports.screen.layout(200);
    if(now&&before){const moved=before!==markOf(now.nodes);json.moved=moved;if(!moved)json.at_boundary=true;}
    return json;
  }
  private mark():string{return this.seen?markOf(this.seen.layout.nodes):'';}
  /** 打字要知道往哪个框里打：给了编号用它，没给就用正在输入的那个；两个都没有时不乱打。 */
  private async type(args:Json):Promise<Json>{
    const text=typeof args.text==='string'?args.text:'',replace=args.mode!=='append',phone=this.ports.screen;
    if(text.length>4000)return untouched('INVALID_ARGUMENT','一次最多写 4000 字');
    if(!text&&!replace)return untouched('INVALID_ARGUMENT','要写的字是空的');
    let node=typeof args.index==='number'?this.nodeOf(args.index):undefined;
    if(!node&&args.index===undefined){
      const boxes=(await phone.layout(200))?.nodes.filter(item=>item.editable===true)||[];
      node=boxes.find(item=>item.focused===true)||(boxes.length===1?boxes[0]:undefined);
      if(!node)return untouched('NO_INPUT_FOCUS','没有正在输入的文本框；请先点一下输入框，或带上它的 index；本次未输入');
    }
    const center=jsonObject(node?.center);
    if(!node||!center||node.editable!==true)return untouched('STALE_NODE','找不到这个输入框，请重新观察屏幕');
    if(node.password===true)return untouched('PASSWORD_FIELD','这是密码框，要由用户本人填写；本次未输入');
    let at={x:numberOf(center,'x'),y:numberOf(center,'y')};
    if(node.focused!==true){
      // 很多搜索框点一下就换到搜索页，真正的输入框在别的位置：点完再看一眼，往光标所在的框里写。
      const tapped=await phone.tap(at.x,at.y);if(tapped.code!==0)return this.outcome(tapped);
      await this.pause(DEFAULT_SETTLE_MS);
      const next=await phone.layout(200),same=!!next&&next.front===textOf(node,'package'),boxes=next?.nodes.filter(item=>item.editable===true)||[];
      const spot=boxes.find(item=>item.focused===true)||(boxes.length===1?boxes[0]:undefined),middle=jsonObject(spot?.center);
      if(!same||!spot||!middle)return {ok:false,code:'NO_INPUT_FOCUS',message:'点了输入框以后没找到可以写字的地方，没有写字；请重新观察屏幕'};
      if(spot.password===true)return {ok:false,code:'PASSWORD_FIELD',message:'这是密码框，要由用户本人填写；没有写字'};
      at={x:numberOf(middle,'x'),y:numberOf(middle,'y')};
    }
    const json=this.outcome(await phone.type(at.x,at.y,text,replace),{length:[...text].length});
    if(json.ok!==true)return json;
    await this.pause(DEFAULT_SETTLE_MS);
    // 读回来核对：输入法可能改了字，或者框换了位置。
    const flat=(value:string):string=>value.replace(/\s+/g,''),now=(await phone.layout(200))?.nodes.filter(item=>item.editable===true)||[],shown=now.find(item=>item.focused===true)||(now.length===1?now[0]:undefined);
    json.verified=!!shown&&(replace?flat(textOf(shown,'text')).slice(0,100)===flat(text).slice(0,100):flat(textOf(shown,'text')).includes(flat(text).slice(0,60)));
    if(!json.verified)json.note='没能核对写进去的字，先看输入框里现在是什么，不要重复输入';
    if(args.submit===true){
      if(!json.verified){json.submitted=false;return json;}
      const enter=await phone.key(KEY_ENTER);
      if(enter.code===null)return this.outcome(enter);
      json.submitted=enter.code===0;
    }
    return json;
  }
  private async key(button:string):Promise<Json>{
    const phone=this.ports.screen;let said:ShellSaid;
    switch(button){
      case 'BACK':said=await phone.key('Back');break;
      case 'HOME':said=await phone.key('Home');break;
      case 'ENTER':said=await phone.key(KEY_ENTER);break;
      case 'PASTE':said=await phone.key(KEY_PASTE);break;
      case 'NOTIFICATIONS':said=await phone.openPanel(false);break;
      case 'QUICK_SETTINGS':said=await phone.openPanel(true);break;
      default:return untouched('DEVICE_UNSUPPORTED','鸿蒙不能打开最近任务；要切换应用请用 launch_app');
    }
    return this.outcome(said,{button});
  }
  private async apps():Promise<{bundle:string;name:string}[]>{const names=await this.ports.screen.names(true);this.labels=names;return (await this.ports.screen.bundles()).map(bundle=>({bundle,name:names.get(bundle)||''}));}
  private async launch(args:Json):Promise<Json>{
    let bundle=textOf(args,'package_name').trim();const wanted=textOf(args,'app_name').trim();
    if(!bundle&&!wanted)return untouched('INVALID_ARGUMENT','写明 package_name 或 app_name');
    if(!bundle){
      const flat=(value:string):string=>value.replace(/\s+/g,'').toLowerCase(),want=flat(wanted),apps=await this.apps();
      const exact=apps.filter(app=>flat(app.name)===want||app.bundle===wanted),near=exact.length?exact:apps.filter(app=>app.name&&(flat(app.name).includes(want)||want.length>1&&want.includes(flat(app.name))));
      if(near.length!==1)return near.length?untouchedWith('AMBIGUOUS_APP',`叫「${wanted}」的不止一个，用 package_name 指定`,{candidates:near.slice(0,10).map(app=>({package_name:app.bundle,name:app.name}))})
        :untouched('APP_NOT_FOUND',`没找到应用：${wanted}。请用 search_apps 查包名，再用 package_name 打开`);
      bundle=near[0].bundle;
      const problem=checkAction(this.gate,'launch_app',{package_name:bundle},undefined);if(problem)return problem;
    }
    if(!validBundle(bundle))return untouched('INVALID_ARGUMENT','不是有效的包名');
    if(bundle===this.ports.ownBundle)return untouched('OWN_APP',OWN_APP);
    const said=await this.ports.screen.launch(bundle);if(said.code===0)this.app=bundle;
    return said.text==='APP_NOT_FOUND'?untouched('APP_NOT_FOUND','手机上没有这个应用：'+bundle):this.outcome(said,{package_name:bundle});
  }
  private async search(args:Json):Promise<Json>{
    const query=textOf(args,'query').replace(/\s+/g,'').toLowerCase(),system=args.include_system===true,all=await this.apps();
    if(!all.length)return error('APPS_UNAVAILABLE','没有读到应用清单');
    const matched=query?all.filter(app=>app.bundle.toLowerCase().includes(query)||app.name.replace(/\s+/g,'').toLowerCase().includes(query)):[];
    const shown=matched.length?matched:all.filter(app=>system||!SYSTEM_BUNDLES.some(head=>app.bundle.startsWith(head)));
    return {ok:true,matched:matched.length,apps:shown.slice(0,matched.length?clamp(numberOf(args,'limit',10),1,20):MAX_APPS).map(app=>({package_name:app.bundle,...(app.name?{name:app.name}:{})})),
      note:matched.length?APPS_NOTE:'没有直接对得上的，下面是手机上的应用，看哪个包名像。'+APPS_NOTE};
  }
  private async waitFor(name:string,args:Json):Promise<Json>{
    const limit=clamp(numberOf(args,'timeout_ms',10_000),500,60_000),start=this.ports.gate.now(),text=textOf(args,'text'),bundle=textOf(args,'package_name');
    if(name==='wait_for_text'?!text:!bundle)return untouched('INVALID_ARGUMENT',name==='wait_for_text'?'缺少 text':'缺少 package_name');
    const hit=matcher(text,textOf(args,'match'));if(!hit)return untouched('INVALID_ARGUMENT','match=regex 时 text 不是有效的表达式');
    while(true){
      const found=await this.look(200);
      if(found.problem&&found.problem.code!=='OBSERVE_FAILED'&&!(name==='wait_for_package'&&found.problem.code==='OWN_APP'))return found.problem;
      const layout=found.seen?.layout;
      if(layout&&(name==='wait_for_package'?layout.front===bundle:layout.nodes.some(node=>hit(textOf(node,'text'))||args.include_desc!==false&&hit(textOf(node,'desc')))))
        return {ok:true,found:true,elapsed_ms:this.ports.gate.now()-start,observation_id:found.seen!.id,package:layout.front};
      if(this.ports.gate.now()-start>=limit)return error('WAIT_TIMEOUT','等了一会儿没有出现',{found:false,elapsed_ms:this.ports.gate.now()-start});
      await this.pause(600);
    }
  }
}
function untouchedWith(code:string,message:string,more:Json):Json{return {...untouched(code,message),...more};}
/** 翻页动画放到一半：旧的一屏还在（正往边上挪，位置会变），新页面的标题栏已经盖上来了，两页的东西混在一起。这时照着点会点到底下那一页。 */
export function halfTurned(before:PhoneLayout,now:PhoneLayout):boolean{
  if(before.front!==now.front||before.nodes.length<6||now.height<=0)return false;
  const sign=(node:Json):string=>`${textOf(node,'class')}|${textOf(node,'view_id')}|${textOf(node,'text')}|${textOf(node,'desc')}`;
  const left=new Map<string,number>();for(const node of before.nodes){const key=sign(node);left.set(key,(left.get(key)||0)+1);}
  let kept=0;const added:Json[]=[];
  for(const node of now.nodes){const key=sign(node),have=left.get(key)||0;if(have){left.set(key,have-1);kept++;}else added.push(node);}
  if(kept<before.nodes.length*0.6||added.length<3)return false;
  return added.some(node=>{const box=boxOf(node.bounds);return !!box&&(box.top+box.bottom)/2<now.height*0.13;});
}
function markOf(nodes:Json[]):string{return nodes.filter(node=>node.package!==SYSTEM_UI).map(node=>`${node.bounds}${node.text}|${node.desc}`).join('\n');}
function matcher(text:string,how:string):((value:string)=>boolean)|undefined{
  if(how==='exact')return value=>value.trim()===text.trim();
  if(how==='prefix')return value=>value.startsWith(text);
  if(how==='regex'){if(text.length>200)return undefined;try{const rule=new RegExp(text);return value=>rule.test(value.slice(0,200));}catch{return undefined;}}
  return value=>value.toLowerCase().includes(text.toLowerCase());
}
