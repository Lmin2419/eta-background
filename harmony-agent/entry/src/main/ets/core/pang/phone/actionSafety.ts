// Ported from agent/safety/ActionSafety.kt and ActionTimeline.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {Json,textOf} from './screenTable';

/** 「交出去放心」：AI 不碰的应用、关键动作先问你。 */
export interface ProtectedApp {bundle:string;label:string}
export type CriticalKind='pay'|'send'|'delete';
export const CRITICAL_KINDS:CriticalKind[]=['pay','send','delete'];
/** 出厂预填的常见银行、支付、证券应用（可以删）；没装的也保留，装上后自动受保护。
 * 包名照安卓版，卓易通里的应用用得上；鸿蒙自己的应用包名不同，不猜，靠手机报的应用名来认（见 protectedApp）。 */
export const DEFAULT_PROTECTED:ProtectedApp[]=([
  ['com.eg.android.AlipayGphone','支付宝'],['com.unionpay','云闪付'],['com.icbc','中国工商银行'],['com.chinamworld.main','中国建设银行'],
  ['com.android.bankabc','中国农业银行'],['com.chinamworld.bocmbci','中国银行'],['cmb.pb','招商银行'],['com.bankcomm.Bankcomm','交通银行'],
  ['com.yitong.mbank.psbc','邮储银行'],['cn.com.spdb.mobilebank.per','浦发银行'],['com.ecitic.bank.mobile','中信银行'],['com.pingan.paces.ccms','平安口袋银行'],
  ['com.cib.cibmb','兴业银行'],['com.cmbc.cc.mbank','民生银行'],['com.jd.jrapp','京东金融'],['com.hexin.plat.android','同花顺'],
  ['com.eastmoney.android.berlin','东方财富'],['com.lphtsccft','涨乐财富通'],['cn.futu.trader','富途牛牛'],['com.tigerbrokers.stock','老虎证券'],
  ['com.paypal.android.p2pmobile','PayPal'],['com.google.android.apps.walletnfcrel','Google Wallet']
] as [string,string][]).map(([bundle,label])=>({bundle,label}));
export interface SafetySettings {apps:ProtectedApp[];confirm:CriticalKind[]}
export function defaultSafety():SafetySettings{return {apps:DEFAULT_PROTECTED.map(app=>({...app})),confirm:[...CRITICAL_KINDS]};}
/** 存过的读不懂时用出厂的：宁可多拦，不能少拦。 */
export function readSafety(raw:unknown):SafetySettings{
  const value=raw as {apps?:unknown;confirm?:unknown}|null|undefined;
  if(!value||typeof value!=='object')return defaultSafety();
  const seen=new Set<string>();
  const apps=Array.isArray(value.apps)?value.apps.flatMap(item=>{
    const bundle=typeof item?.bundle==='string'?item.bundle.trim():'';
    if(!bundle||bundle.length>255||seen.has(bundle))return [];
    seen.add(bundle);return [{bundle,label:typeof item.label==='string'&&item.label.trim()?item.label.trim().slice(0,80):bundle}];
  }):defaultSafety().apps;
  const chosen=value.confirm;
  return {apps,confirm:Array.isArray(chosen)?CRITICAL_KINDS.filter(kind=>chosen.includes(kind)):[...CRITICAL_KINDS]};
}
/** 包名一样，或者手机上这个应用就叫名单里的名字。 */
export function protectedApp(settings:SafetySettings,bundle:string,label=''):ProtectedApp|undefined{
  if(!bundle&&!label)return undefined;
  const wanted=normalizeLabel(label);
  return settings.apps.find(app=>app.bundle===bundle)||(wanted?settings.apps.find(app=>normalizeLabel(app.label)===wanted):undefined);
}
export function normalizeLabel(value:string):string{return value.replace(/\s+/g,'').toLowerCase();}

const KEYWORDS:[CriticalKind,string[]][]=[
  ['pay',['确认支付','立即支付','确认付款','立即付款','去支付','去付款','支付','付款','确认转账','转账','提交订单','确认订单','确认购买','买单',
    'paynow','pay','confirmpayment','placeorder','checkout','transfer','buynow']],
  ['send',['发送','发表','发布','send','post']],
  ['delete',['永久删除','彻底删除','确认删除','删除','清空','移除','卸载','delete','remove','uninstall']]
];
const VIEW_ONLY=['宝','记录','方式','设置','管理','明细','帮助','说明','历史','详情','码','history','settings','method','methods','details'];
const SLACK=4;
function classifyOne(raw:string):CriticalKind|undefined{
  const label=normalizeLabel(raw).replace(/^[()（）]+|[()（）]+$/g,'');
  if(!label||label.length>16)return undefined;
  // 「转账记录」「支付设置」「发送历史」是查看入口；「删除聊天记录」仍是删除。
  const viewEntry=VIEW_ONLY.some(word=>label.endsWith(word));
  for(const [kind,words] of KEYWORDS)for(const word of words){
    if(viewEntry&&kind!=='delete')continue;
    if(label===word)return kind;
    if(label.length>word.length+SLACK)continue;
    // 英文按词：「send」「send(2)」算，「sender」不算。
    if(/^[\x00-\x7f]*$/.test(word)){if(label.startsWith(word)&&!/\p{L}/u.test(label.slice(word.length)))return kind;}
    else if(label.startsWith(word)||label.endsWith(word))return kind;
  }
  return undefined;
}
/** 按要点的按钮上的字判断是不是付款、发送、删除。只看按钮本身的短文字，一大段说明文字不算。 */
export function classifyCritical(text?:string,description?:string):CriticalKind|undefined{
  return classifyOne(text||'')??classifyOne(description||'');
}

/** 「先问你」的记录：某个关键动作第一次被拦下时记一笔；用户回复后的另一轮对同一个目标再做，就放行一次。
 * 同一轮里模型自己再试不放行，所以模型没法替用户确认。15 分钟后作废。 */
export class CriticalLedger {
  private entries=new Map<string,{runId:string;at:number;kind:CriticalKind;label:string}>();
  allow(conversation:string,runId:string,target:string,now:number,kind:CriticalKind,label:string):boolean{
    const key=conversation+'|'+target;
    for(const [name,entry] of [...this.entries])if(now-entry.at>LEDGER_MS)this.entries.delete(name);
    const previous=this.entries.get(key);
    if(previous&&previous.runId!==runId){this.entries.delete(key);return true;}
    if(!previous)this.entries.set(key,{runId,at:now,kind,label});
    return false;
  }
  pendingFor(runId:string,now:number):{kind:CriticalKind;label:string}|undefined{
    let last:{runId:string;at:number;kind:CriticalKind;label:string}|undefined;
    for(const entry of this.entries.values())if(entry.runId===runId&&now-entry.at<=LEDGER_MS&&(!last||entry.at>=last.at))last=entry;
    return last&&{kind:last.kind,label:last.label};
  }
}
const LEDGER_MS=15*60*1000;

/** 要点的那个元素（文字、描述、所在应用）。 */
export interface ActionTarget {text:string;description:string;bundle:string;privateInput?:boolean}
/** 读屏或动屏的工具：前台是「不碰的应用」就不做。 */
export const GUI_TOOLS=new Set(['observe_screen','tap','tap_area','tap_element','long_press','long_press_element','swipe','scroll','scroll_element','type_text','press_key','wait_for_text']);
/** 有明确目标元素的动作（看按钮上的字判断是不是付款、发送、删除）。 */
const PRESSES=new Set(['tap','tap_area','tap_element','long_press','long_press_element']);

export interface GatePorts {conversation:string;runId:string;ledger:CriticalLedger;settings:()=>SafetySettings;foreground:()=>string;now:()=>number;
  /** 手机报的应用名；问不到为空。 */
  labelOf:(bundle:string)=>string}
/** 屏幕工具调用先过这里。返回非空就是拒绝的结果（工具没执行）。 */
export function checkAction(ports:GatePorts,name:string,args:Json,target:ActionTarget|undefined):Json|undefined{
  const safety=ports.settings(),appFor=(bundle:string,label=''):ProtectedApp|undefined=>bundle||label?protectedApp(safety,bundle,label||ports.labelOf(bundle)):undefined;
  if(name==='launch_app'){
    const bundle=textOf(args,'package_name').trim(),app=(bundle?appFor(bundle):undefined)||appFor('',textOf(args,'app_name'));
    if(app)return protectedError(app);
  }
  if(GUI_TOOLS.has(name)){const app=appFor(ports.foreground());if(app)return protectedError(app);}
  if(!PRESSES.has(name)||!safety.confirm.length)return undefined;
  // 没有节点的地方（看截图按位置点）：用调用里写明的那个按钮的名字判断。
  const named=textOf(args,'name').trim();
  const hit=target&&(target.text.trim()||target.description.trim()||!named)?target:named?{text:named,description:'',bundle:target?.bundle||''}:undefined;
  if(!hit)return undefined;
  const owner=appFor(hit.bundle);if(owner)return protectedError(owner);
  const kind=classifyCritical(hit.text,hit.description);
  if(!kind||!safety.confirm.includes(kind))return undefined;
  const label=(hit.text.trim()||hit.description).trim();
  return ports.ledger.allow(ports.conversation,ports.runId,`${hit.bundle}|${kind}|${normalizeLabel(label)}`,ports.now(),kind,label)?undefined:confirmError(kind,label);
}
function protectedError(app:ProtectedApp):Json{
  return {ok:false,code:'APP_PROTECTED',operationMayHaveRun:false,package:app.bundle,
    message:`「${app.label}」在用户设置的「AI 不碰的应用」名单里：不能打开、观察或操作它，本次未执行。`+
      '请停下，告诉用户这一步需要他自己完成（或到「我 › 放心交给 AI」里把它移出名单后再让你做）。不要换别的办法绕过（链接、搜索结果、其他应用里跳进去都不行）。'};
}
function confirmError(kind:CriticalKind,label:string):Json{
  const what=kind==='pay'?'付款':kind==='send'?'发送':'删除';
  return {ok:false,code:'USER_CONFIRMATION_REQUIRED',kind,operationMayHaveRun:false,target:label,
    message:`这一步是「${what}」（按钮「${label}」），用户要求这类操作先问他，本次未执行。`+
      `请结束这一轮：在回复里写清楚要${what}什么（对象、内容、金额或要删的东西），请用户回复确认。`+
      '用户确认后的下一轮再做同一步；没确认就不要做，也不要换坐标、长按或别的按钮绕过。'};
}

export type TimelineOutcome='done'|'failed'|'protected'|'confirm';
/** 操作记录里的一条：AI 在手机上做的一件事（不含输入的文字内容和截图）。 */
export interface TimelineEntry {at:number;conversation:string;tool:string;bundle:string;detail:string;outcome:TimelineOutcome}
const COMMON=new Set(['设置','搜索','返回','确定','发送','設定','搜尋','確定','發送','傳送','Settings','Search','Back','OK','Send']);
const SECRET=/密码|密碼|口令|验证码|驗證碼|校验码|动态码|動態碼|一次性|pass(word|code)|verification.?code|\b(otp|pin)\b|[•●*]{2}|\p{Nd}(?:[ -]?\p{Nd}){3}/iu;
const short=(value:string):string=>value.trim().replace(/\s+/g,' ').slice(0,40);
/** 要记的工具和一句话说明；不在这里的工具不记。输入的文字只记字数；像密码、验证码的按钮名不记。 */
export function describeAction(name:string,args:Json,target?:ActionTarget):string|undefined{
  if(PRESSES.has(name)){
    if(!target||target.privateInput||SECRET.test(target.text)||SECRET.test(target.description))return '';
    return (target.text.trim()||target.description).trim().split('\n')[0].slice(0,80);
  }
  switch(name){
    case 'launch_app':return short(textOf(args,'app_name')||textOf(args,'package_name'));
    case 'open_uri':{const found=/^([A-Za-z][\w+.-]*):(?:\/\/([^/?#]*))?/.exec(textOf(args,'uri').trim());return found?[found[1],found[2]?.replace(/^.*@/,'')].filter(Boolean).join('://'):'';}
    case 'type_text':return String([...textOf(args,'text')].length);
    case 'press_key':return short(textOf(args,'button'));
    case 'swipe':case 'scroll':case 'scroll_element':return short(textOf(args,'direction'));
    default:return undefined;
  }
}
/** 导出给别人看的按钮名：不是常见的字就只留字数，里面可能是联系人。 */
export function exportLabel(name:string,label:string):string{
  return !PRESSES.has(name)||!label||COMMON.has(label)||/^… ×\d+$/.test(label)?label:'… ×'+[...label].length;
}
export function timelineEntry(ports:GatePorts,name:string,args:Json,target:ActionTarget|undefined,result:Json|undefined):TimelineEntry|undefined{
  const code=textOf(result,'code');
  const detail=describeAction(name,args,code==='APP_PROTECTED'?undefined:target);
  if(detail===undefined)return undefined;
  const outcome:TimelineOutcome=code==='APP_PROTECTED'?'protected':code==='USER_CONFIRMATION_REQUIRED'?'confirm':result?.ok===false?'failed':'done';
  const bundle=name==='launch_app'?textOf(args,'package_name')||textOf(result,'package'):name==='open_uri'?'':target?.bundle||ports.foreground();
  return {at:ports.now(),conversation:ports.conversation,tool:name,bundle,detail,outcome};
}
export const TIMELINE_MAX=1000;
export function readTimeline(raw:unknown):TimelineEntry[]{
  return Array.isArray(raw)?raw.filter((item):item is TimelineEntry=>item&&typeof item.at==='number'&&typeof item.tool==='string'&&typeof item.detail==='string'&&
    typeof item.conversation==='string'&&typeof item.bundle==='string'&&['done','failed','protected','confirm'].includes(item.outcome)).slice(-TIMELINE_MAX):[];
}
