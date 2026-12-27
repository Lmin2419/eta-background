// 各条线自己的页面栈，盖在原来的页面上面。只认总表里登记成 linePage 的页。
import { PangAndroidRouteName, PangRouteDeclaration } from './routeContract';
import { PANG_ROUTE_DECLARATIONS } from './routeRegistry';
export interface PangLinePage { readonly name:PangAndroidRouteName; readonly argument:string }
export function linePageDeclaration(name:string):PangRouteDeclaration|null{
  const found=PANG_ROUTE_DECLARATIONS.find(item=>item.name===name);
  return found&&found.available&&found.linePage===true?found:null;
}
/** 已经能打开的页在设置里对应的行，顺序由设置页自己的分类表定。 */
export function linePageSettingRows():string[]{
  return PANG_ROUTE_DECLARATIONS.filter(item=>item.available&&item.linePage===true&&!!item.settingsRow).map(item=>item.settingsRow as string);
}
export function linePageForSettingRow(row:string):PangAndroidRouteName|null{
  const found=PANG_ROUTE_DECLARATIONS.find(item=>item.settingsRow===row);
  return found&&linePageDeclaration(found.name)?found.name:null;
}
function argumentFits(declared:PangRouteDeclaration,argument:string):boolean{
  if(declared.name==='ModelProviderNew')return ['chat_completions','responses','anthropic','gemini'].includes(argument);
  if(declared.argument==='none')return argument==='';
  if(declared.argument==='local-id'||declared.argument==='category')return argument.trim()!=='';
  return true;
}
export class PangLinePageStack{
  private items:PangLinePage[]=[];
  private holdBack:(()=>boolean)|null=null;
  snapshot():PangLinePage[]{return this.items.map(item=>({name:item.name,argument:item.argument}));}
  get size():number{return this.items.length;}
  open(name:string,argument:string=''):boolean{
    const declared=linePageDeclaration(name);
    if(!declared||!argumentFits(declared,argument))return false;
    const top=this.items[this.items.length-1];
    if(top&&top.name===declared.name&&top.argument===argument)return false;
    this.holdBack=null;this.items=[...this.items,{name:declared.name,argument}];return true;
  }
  /** 页面里有没保存的内容、开着的面板时登记一下；返回 true 表示这次返回由页面自己处理。 */
  onBack(handler:(()=>boolean)|null):void{this.holdBack=handler;}
  /** Page-owned registration: a leaving page must not clear a newer page callback. */
  attachBack(handler:()=>boolean):()=>void{this.holdBack=handler;return ()=>{if(this.holdBack===handler)this.holdBack=null;};}
  back():boolean{
    if(!this.items.length)return false;
    if(this.holdBack?.())return true;
    this.holdBack=null;this.items=this.items.slice(0,-1);return true;
  }
  clear():void{this.holdBack=null;this.items=[];}
}
const PREFIX='PangPage:';
/** 导航栈里的名字带上层数和参数，页面退出动画放完之前内容不会变空。 */
export function linePageIdentity(page:PangLinePage,depth:number):string{return PREFIX+depth+':'+page.name+':'+page.argument;}
export function linePageFromIdentity(identity:string):PangLinePage|null{
  if(!identity.startsWith(PREFIX))return null;
  const parts=identity.slice(PREFIX.length).split(':');
  const declared=linePageDeclaration(parts[1]||'');
  return declared?{name:declared.name,argument:parts.slice(2).join(':')}:null;
}
