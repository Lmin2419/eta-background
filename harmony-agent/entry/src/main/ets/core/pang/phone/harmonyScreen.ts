// Ported from agent/device/harmony/HarmonyScreen.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {Box,boxOf,Json,jsonObject,jsonObjects,textOf} from './screenTable';
/** code 为空：没有回应，动作可能已经执行。 */
export interface ShellSaid {code:number|null;text:string}
export type PhoneShell=(command:string,timeoutMs:number)=>Promise<ShellSaid>;
export interface Keyboard {known:boolean;visible:boolean;bounds?:string}
export interface PhoneLayout {nodes:Json[];front:string;width:number;height:number;truncated:boolean;keyboard:Keyboard}
export const KEY_ENTER='2054',KEY_PASTE='2072 2038';
const KEY_SELECT_ALL='2072 2017',KEY_DELETE='2055',INPUT_MS=10_000,LAYOUT_MS=15_000,SHOT_MS=15_000,QUERY_MS=10_000;
const BUNDLE=/^[A-Za-z]\w*(\.\w+)+$/,EDITABLE=/TextInput|TextArea|TextField|RichEditor|Search|EditText/i;
/** 桌面、状态栏、锁屏、控制中心都是它画的。 */
export const SYSTEM_UI='com.ohos.sceneboard';
const KEYBOARD=/inputmethod|\bime\b|keyboard|\.input$/i;
const SECRET=/密码|密碼|口令|password|passcode/i,MASKED=/^[•●*·]{3,}$/;
export function quote(text:string):string{return "'"+text.replace(/\u0000/g,'').replace(/'/g,"'\\''")+"'";}
export function validBundle(bundle:string):boolean{return BUNDLE.test(bundle);}
/** 这些命令失败时也常常以 0 退出，只在文字里说。成功时 `uitest` 说的是「No Error」。 */
export function checkedSaid(said:ShellSaid):ShellSaid{return said.code===0&&/error|fail|usage|invalid/i.test(said.text.replace(/no error/gi,''))?{...said,code:1}:said;}
export function parseBundles(text:string):string[]{return [...new Set(text.split('\n').map(line=>line.trim()).filter(line=>BUNDLE.test(line)))].sort();}
/** 应用名：带名字的清单里「包名 … 名字」写在一行，或者一段 JSON 里的 label。认不出的不写。 */
export function parseLabels(text:string):Map<string,string>{
  const out=new Map<string,string>();
  const put=(bundle:string,label:string):void=>{const name=label.trim();if(BUNDLE.test(bundle)&&name&&!name.startsWith('$')&&name.length<=80)out.set(bundle,name);};
  for(const line of text.split('\n')){
    const plain=/^\s*([A-Za-z]\w*(?:\.\w+)+)\s*[:：\s]\s*(.+?)\s*$/.exec(line);
    if(plain)put(plain[1],plain[2].replace(/^"|"[,;]?$/g,''));
  }
  for(const match of text.matchAll(/"bundleName"\s*:\s*"([^"]+)"[^{}]*?"label"\s*:\s*"([^"]*)"/g))put(match[1],match[2]);
  return out;
}
export function mainAbility(text:string):string|undefined{
  const start=text.indexOf('{');if(start<0)return undefined;
  let info:Json|undefined;try{info=jsonObject(JSON.parse(text.slice(start)));}catch{return undefined;}
  const entry=textOf(info,'entryModuleName'),main=(module:Json):number=>Number(!!entry&&(module.moduleName===entry||module.name===entry));
  for(const module of [...jsonObjects(info?.hapModuleInfos)].sort((a,b)=>main(b)-main(a)))
    for(const name of [textOf(module,'mainAbility'),textOf(module,'mainElementName'),textOf(jsonObjects(module.abilityInfos)[0],'name')])if(/^[A-Za-z_][\w.]*$/.test(name))return name;
  return undefined;
}
const boundsText=(box:Box):string=>`[${box.left},${box.top}][${box.right},${box.bottom}]`;
/** `uitest dumpLayout` 的 JSON 树摊平成和安卓一样的节点表。应用窗口排在前面，状态栏那些放最后：表有长度上限。
 * 应用名只写在窗口那一层，往下沿用。键盘上的键不进表，只说键盘在哪。 */
export function parseLayout(text:string,maxNodes:number):PhoneLayout|undefined{
  const start=text.indexOf('{');if(start<0)return undefined;
  let root:Json|undefined;try{root=jsonObject(JSON.parse(text.slice(start)));}catch{return undefined;}
  if(!root)return undefined;
  const attributes=(node:Json):Json=>jsonObject(node.attributes)||{},bundle=(node:Json):string=>textOf(attributes(node),'bundleName');
  const screen=boxOf(attributes(root).bounds),all=jsonObjects(root.children);
  const boards=all.filter(node=>KEYBOARD.test(bundle(node))||docked(attributes(node),screen,all.map(attributes))),apps=all.filter(node=>!boards.includes(node));
  // 顶上那一条状态栏（时间、电量）不进表：和任务无关，还占位置。拉下来的通知、控制中心比它高得多。
  const thin=(node:Json):boolean=>{const box=boxOf(attributes(node).bounds);return !!box&&!!screen&&box.bottom-box.top<(screen.bottom-screen.top)*0.08;};
  const others=apps.filter(node=>bundle(node)!==SYSTEM_UI),system=apps.filter(node=>bundle(node)===SYSTEM_UI);
  const windows=[...others,...(others.length?system.filter(node=>!thin(node)):system)];
  const nodes:Json[]=[],stack=windows.map(node=>({node,owner:bundle(root!),lit:false})).reverse();
  let focusedBundle='',typing=false,truncated=false;
  while(stack.length){
    if(nodes.length>=maxNodes){truncated=true;break;}
    const {node,owner:inherited,lit}=stack.pop()!,owner=bundle(node)||inherited,own=attributes(node),box=boxOf(own.bounds),children=jsonObjects(node.children);
    const flag=(name:string):boolean=>String(own[name])==='true';
    // 搜索框是两层：光标记在外层，字写在里层。只留里层那一个。
    const shell=textOf(own,'type')==='Search'&&children.some(child=>textOf(attributes(child),'type')==='SearchField');
    for(const child of [...children].reverse())stack.push({node:child,owner,lit:shell&&flag('focused')&&textOf(attributes(child),'type')==='SearchField'});
    if(!box||String(own.visible)==='false'||box.right-box.left<=2||box.bottom-box.top<=2)continue;
    if(screen&&(box.right<=screen.left||box.left>=screen.right||box.bottom<=screen.top||box.top>=screen.bottom))continue;
    const focused=flag('focused')||lit,label=textOf(own,'text').slice(0,120),desc=textOf(own,'description').slice(0,120),type=textOf(own,'type'),editable=!shell&&EDITABLE.test(type),hint=textOf(own,'hint').slice(0,120);
    if(focused&&!focusedBundle)focusedBundle=owner;
    if(focused&&editable)typing=true;
    if(!label.trim()&&!desc.trim()&&!flag('clickable')&&!flag('scrollable')&&!editable||shell||type==='ScrollBar')continue;
    const id=textOf(own,'id')||textOf(own,'key'),password=editable&&(MASKED.test(label.trim())||SECRET.test(hint+' '+id));
    nodes.push({index:nodes.length,text:password?'':label,desc,class:type,package:owner,view_id:id,bounds:boundsText(box),center:{x:Math.trunc((box.left+box.right)/2),y:Math.trunc((box.top+box.bottom)/2)},
      clickable:flag('clickable'),long_clickable:flag('longClickable'),scrollable:flag('scrollable')&&!editable,focused,editable,password,enabled:String(own.enabled)!=='false',
      ...(flag('checkable')?{checked:flag('checked')}:{}),selected:flag('selected'),...(hint?{hint}:{})});
  }
  const board=boards.map(node=>keyboardBox(node,screen)).find(box=>box!==undefined);
  const front=windows.map(bundle).find(name=>name!=='')||'';
  // 有输入框正拿着光标、又没认出键盘窗口：可能是没见过的输入法，不敢说键盘没开。
  return {nodes,front:focusedBundle&&!KEYBOARD.test(focusedBundle)?focusedBundle:front,width:screen?screen.right-screen.left:0,height:screen?screen.bottom-screen.top:0,truncated,
    keyboard:board?{known:true,visible:true,bounds:boundsText(board)}:{known:!typing,visible:false}};
}
/** 没见过名字的输入法：不是应用页面（没有 abilityName），贴着屏幕底边、和屏幕一样宽、不到三分之二高，上面还有应用。 */
function docked(own:Json,screen:Box|undefined,all:Json[]):boolean{
  const box=boxOf(own.bounds);
  if(!screen||!box||!textOf(own,'bundleName')||textOf(own,'bundleName')===SYSTEM_UI||textOf(own,'abilityName')||textOf(own,'pagePath'))return false;
  return box.left<=screen.left&&box.right>=screen.right&&box.bottom>=screen.bottom&&box.top>screen.top+(screen.bottom-screen.top)*0.35&&all.some(other=>!!textOf(other,'abilityName'));
}
/** 键盘真正占的那一块：窗口常常比键盘大，取里面看得见的按键合起来的范围。 */
function keyboardBox(window:Json,screen:Box|undefined):Box|undefined{
  let left=Infinity,top=Infinity,right=-Infinity,bottom=-Infinity;const stack=[window];
  while(stack.length){
    const node=stack.pop()!,own=jsonObject(node.attributes)||{},box=boxOf(own.bounds);stack.push(...jsonObjects(node.children));
    if(!box||String(own.visible)==='false'||!(textOf(own,'text')||String(own.clickable)==='true')||box.right-box.left<=2||box.bottom-box.top<=2)continue;
    left=Math.min(left,box.left);top=Math.min(top,box.top);right=Math.max(right,box.right);bottom=Math.max(bottom,box.bottom);
  }
  if(right<=left||bottom<=top||screen&&(top>=screen.bottom||bottom<=screen.top))return undefined;
  return {left,top,right,bottom};
}

/** 经调试通道看鸿蒙的屏幕、操作它。用的都是鸿蒙自带的命令。操作的是用户眼前这块屏幕，没有后台虚拟屏。 */
export class HarmonyScreen {
  size:{width:number;height:number}|undefined;
  /** 上一次没看成时手机自己说的话，只给检查结果用。 */
  problem='';
  private labels=new Map<string,string>();private labelled=false;
  constructor(private readonly shell:PhoneShell){}
  private said(answer:ShellSaid):void{
    // 看成了一半的界面树、图片都不算「说的话」，不往外带。
    this.problem=answer.text.length<400&&!answer.text.includes('{')&&!answer.text.includes('\uFFFD')?answer.text.trim().slice(0,80):'';
  }
  async layout(maxNodes:number):Promise<PhoneLayout|undefined>{
    const file='/data/local/tmp/pang_layout.json';
    const answer=await this.shell(`said=$(uitest dumpLayout -p ${file} 2>&1); cat ${file} 2>/dev/null || echo "$said"; rm -f ${file}`,LAYOUT_MS);
    const layout=parseLayout(answer.text,maxNodes);
    if(!layout){this.said(answer);return undefined;}
    if(layout.width>0&&layout.height>0)this.size={width:layout.width,height:layout.height};
    return layout;
  }
  /** 屏幕的 JPEG，data 地址；截不到为 undefined。通道只传文字，所以一律 Base64。 */
  async screenshot():Promise<string|undefined>{
    const file='/data/local/tmp/pang_screen.jpeg';
    const answer=await this.shell(`said=$(snapshot_display -f ${file} 2>&1); base64 ${file} 2>/dev/null || echo "$said"; rm -f ${file}`,SHOT_MS);
    const body=answer.text.replace(/\s+/g,'');
    // JPEG 开头两个字节固定，写成 Base64 就是 /9j。
    if(!/^\/9j[A-Za-z0-9+/]+=*$/.test(body)||body.length<200){this.said(answer);return undefined;}
    return 'data:image/jpeg;base64,'+body;
  }
  tap(x:number,y:number):Promise<ShellSaid>{return this.input(`click ${x} ${y}`);}
  longPress(x:number,y:number):Promise<ShellSaid>{return this.input(`longClick ${x} ${y}`);}
  swipe(x1:number,y1:number,x2:number,y2:number,durationMs:number):Promise<ShellSaid>{
    const speed=Math.trunc(Math.hypot(x2-x1,y2-y1)*1000/Math.max(1,durationMs));
    return this.input(`swipe ${x1} ${y1} ${x2} ${y2} ${Math.max(200,Math.min(40_000,speed))}`);
  }
  key(name:string):Promise<ShellSaid>{return this.input('keyEvent '+name);}
  /** 往 (x, y) 的输入框里打字；clear 先全选删掉原来的。 */
  async type(x:number,y:number,text:string,clear:boolean):Promise<ShellSaid>{
    if(clear){
      for(const step of [()=>this.tap(x,y),()=>this.key(KEY_SELECT_ALL),()=>this.key(KEY_DELETE)]){const answer=await step();if(answer.code!==0)return answer;}
      if(!text)return {code:0,text:''};
    }
    return this.input(`inputText ${x} ${y} ${quote(text)}`);
  }
  /** 从顶边往下拉：左边是通知，右边是控制中心。 */
  async openPanel(quickSettings:boolean):Promise<ShellSaid>{
    const size=this.size||await this.layout(1).then(()=>this.size);if(!size)return {code:1,text:'NO_SCREEN_SIZE'};
    const x=Math.trunc(size.width*(quickSettings?0.85:0.2));
    return this.swipe(x,2,x,Math.trunc(size.height/2),300);
  }
  async launch(bundle:string):Promise<ShellSaid>{
    if(!validBundle(bundle))return {code:1,text:'bad bundle name'};
    const ability=mainAbility((await this.shell('bm dump -n '+bundle,QUERY_MS)).text);
    return ability?checkedSaid(await this.shell(`aa start -b ${bundle} -a ${ability}`,QUERY_MS)):{code:1,text:'APP_NOT_FOUND'};
  }
  async openLink(uri:string):Promise<ShellSaid>{return checkedSaid(await this.shell('aa start -U '+quote(uri),QUERY_MS));}
  async bundles():Promise<string[]>{return parseBundles((await this.shell('bm dump -a',QUERY_MS)).text);}
  /** 应用名，手机不会报的就没有。只问一次，refresh 时重问。 */
  async names(refresh=false):Promise<Map<string,string>>{
    if(!this.labelled||refresh){this.labelled=true;const found=parseLabels((await this.shell('bm dump -a -l',QUERY_MS)).text);if(found.size)this.labels=found;}
    return this.labels;
  }
  async systemVersion():Promise<string>{return (await this.shell('param get const.product.software.version',QUERY_MS)).text.trim().slice(0,80);}
  async inputVersion():Promise<{ok:boolean;text:string}>{const answer=await this.shell('uitest --version',5000);return {ok:answer.code===0,text:answer.text.trim().split('\n')[0].slice(0,40)};}
  private async input(action:string):Promise<ShellSaid>{return checkedSaid(await this.shell('uitest uiInput '+action,INPUT_MS));}
}
