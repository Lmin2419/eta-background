// Ported from agent/operate/ScreenTable.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type Json=Record<string,unknown>;
export function jsonObject(value:unknown):Json|undefined{return value&&typeof value==='object'&&!Array.isArray(value)?value as Json:undefined;}
export function jsonObjects(value:unknown):Json[]{return Array.isArray(value)?value.map(jsonObject).filter((item):item is Json=>item!==undefined):[];}
export function textOf(json:Json|undefined,key:string):string{const value=json?.[key];return typeof value==='string'?value:'';}
export function numberOf(json:Json|undefined,key:string,fallback=0):number{const value=json?.[key];return typeof value==='number'&&Number.isFinite(value)?Math.trunc(value):fallback;}

/** 屏幕上的一行：给模型看的一句话，加上执行时要用的东西。index 就是观察里的节点编号；line 是名字和状态（不含编号）。 */
export interface ScreenRow {
  index:number;name:string;line:string;kind:string;actionable:boolean;editable:boolean;scrollable:boolean;
  /** 确定是搜索框：只有它能替用户按回车，别的输入框回车可能就是发送。 */
  searchBox:boolean;
  /** 开关、勾选框的状态；行里只有一个开关时是那个开关的状态；不知道为 null。 */
  on:boolean|null;
  selected:boolean;password:boolean;top:number;left:number;
}
export interface Box {left:number;top:number;right:number;bottom:number}
export function boxOf(raw:unknown):Box|undefined{
  const found=typeof raw==='string'?/^\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]$/.exec(raw.trim()):null;
  if(!found)return undefined;
  const box={left:Number(found[1]),top:Number(found[2]),right:Number(found[3]),bottom:Number(found[4])};
  return areaOf(box)>0?box:undefined;
}
export function areaOf(box:Box):number{return Math.max(0,box.right-box.left)*Math.max(0,box.bottom-box.top);}
function holds(outer:Box,inner:Box):boolean{return inner.left>=outer.left&&inner.top>=outer.top&&inner.right<=outer.right&&inner.bottom<=outer.bottom;}
export function rowToggles(row:ScreenRow):boolean{return row.on!==null&&row.kind!=='';}

export const MAX_ROWS=100;
const TEXT_CHARS=60,FOLD_SHOWN=4,FOLD_LIMIT=6,FOLD_MAX_AREA=0.45,DIGIT_KEYS=9;
const SWITCH='开关',CHECK='勾选';
const SEARCH_BUTTONS=new Set(['搜索','搜寻','搜尋','search']),SEND_BUTTONS=new Set(['发送','發送','傳送','send']);
const squeeze=(value:string):string=>value.replace(/\s+/g,' ').trim().slice(0,TEXT_CHARS);
const plain=(value:string):string=>value.replace(/\s+/g,'').toLowerCase();
const distinct=(values:string[]):string[]=>[...new Set(values)];

interface Item {
  index:number;password:boolean;text:string;desc:string;hint:string;id:string;className:string;clickable:boolean;editable:boolean;scrollable:boolean;
  checked:boolean|null;selected:boolean;enabled:boolean;box?:Box;kind:string;toggle:boolean;actionable:boolean;names:string[];
}
function kindOf(className:string,editable:boolean):string{
  // 鸿蒙的开关叫 Toggle，安卓的叫 Switch；卓易通里的安卓应用两种都会出现。
  if(/(Switch|SwitchCompat|SwitchMaterial|ToggleButton|Toggle)$/.test(className))return SWITCH;
  if(/check_?box$/i.test(className))return CHECK;
  if(/(RadioButton|Radio)$/.test(className))return '单选';
  return editable?'输入框':'';
}
function itemOf(node:Json):Item{
  const text=squeeze(textOf(node,'text')),desc=squeeze(textOf(node,'desc')),hint=squeeze(textOf(node,'hint'));
  const className=textOf(node,'class').split('.').pop()||'',editable=node.editable===true,clickable=node.clickable===true,scrollable=node.scrollable===true;
  const kind=kindOf(className,editable);
  return {index:numberOf(node,'index',-1),password:node.password===true,text,desc,hint,id:(textOf(node,'view_id').split('/').pop()||'').trim(),className,
    clickable,editable,scrollable,checked:typeof node.checked==='boolean'?node.checked:null,selected:node.selected===true,enabled:node.enabled!==false,
    box:boxOf(node.bounds),kind,toggle:kind===SWITCH||kind===CHECK,actionable:clickable||node.long_clickable===true||editable||scrollable,
    // 输入框里的字是内容不是名字：只算描述和提示。
    names:distinct((editable?[desc,hint]:[text,desc]).filter(value=>value!==''))};
}
/** 从严认搜索框：描述、id 或类名写明是搜索；框里的字只认「搜索」「搜索设置」这类短提示。 */
function searchBox(item:Item):boolean{
  const id=item.id.toLowerCase(),text=item.text.toLowerCase();
  return item.editable&&([item.desc,item.hint].some(value=>value.includes('搜索')||value.toLowerCase().includes('search'))||
    id.includes('search')||id.includes('query')||item.className.includes('Search')||
    item.text.length<=8&&(text.startsWith('搜索')||text.startsWith('search')));
}
/** 和 item 在同一行、在它左边、离它最近的那段文字（开关旁边的标题）。 */
function besideName(item:Item,items:Item[]):string|undefined{
  const box=item.box;if(!box)return undefined;
  const middle=Math.trunc((box.top+box.bottom)/2);
  let best:Item|undefined;
  for(const other of items){
    if(other===item||!other.names.length||!other.box||other.actionable)continue;
    if(other.box.top<=middle&&middle<=other.box.bottom&&other.box.right<=box.left+8&&(!best||other.box.right>best.box!.right))best=other;
  }
  return best?.names[0];
}
function rowOf(item:Item,inner:string[],crowded:string|undefined,items:Item[],insideOn:boolean|null):ScreenRow|undefined{
  const beside=item.actionable&&!item.editable&&!item.names.length&&!inner.length&&crowded===undefined?besideName(item,items):undefined;
  const name=item.editable?item.names[0]||'':item.names[0]??inner[0]??crowded??beside??'';
  if(!name&&!item.actionable)return undefined;
  let label:string;
  if(item.editable){
    const content=!item.text||item.text===item.hint?'空':item.password?'已填':`「${item.text}」`;
    label='输入框'+(name&&name!==item.text?`（${name}）`:'')+'：'+content;
  }else if(item.names.length)label=item.names[0]+item.names.slice(1).map(value=>`（${value}）`).join('');
  else if(inner.length)label=inner.slice(0,FOLD_SHOWN).join(' · ');
  else if(crowded!==undefined)label=crowded+'…（整块）';
  else if(beside!==undefined)label=`${beside} ${item.kind||'旁边的按钮'}`;
  else if(item.scrollable&&!item.clickable)label='列表';
  else if(item.id)label='#'+item.id;
  else label=item.kind||'没有名字的按钮';
  const states:string[]=[];
  if(item.toggle&&beside===undefined)states.push(item.kind);
  if(item.checked!==null)states.push(item.kind===SWITCH?(item.checked?'开着':'关着'):item.checked?'已勾':'未勾');
  if(item.selected)states.push('已选中');
  if(!item.enabled)states.push('灰的');
  if(item.scrollable&&!item.clickable)states.push('可滑');
  return {index:item.index,name,line:[label,...states].join('，'),kind:item.kind,actionable:item.actionable,editable:item.editable,scrollable:item.scrollable,
    searchBox:searchBox(item),on:item.toggle?item.checked:insideOn,selected:item.selected,password:item.password,top:item.box?.top??0,left:item.box?.left??0};
}
/** 把节点折成一行一行的表：可点的行把里面自己不能点的文字并进来；没名字的开关借同一行左边那段文字。 */
export function screenRows(nodes:unknown):ScreenRow[]{
  const items=jsonObjects(nodes).map(itemOf),boxes=items.map(item=>item.box).filter((box):box is Box=>box!==undefined);
  const owner=new Map<Item,Item>(),crowded=new Map<Item,string>(),folded=new Map<Item,Item[]>();
  if(boxes.length){
    const screen={left:Math.min(...boxes.map(b=>b.left)),top:Math.min(...boxes.map(b=>b.top)),right:Math.max(...boxes.map(b=>b.right)),bottom:Math.max(...boxes.map(b=>b.bottom))};
    const rows=items.filter(item=>item.clickable&&item.box&&areaOf(item.box)<=areaOf(screen)*FOLD_MAX_AREA);
    for(const item of items){
      if(item.actionable||!item.names.length||!item.box)continue;
      let best:Item|undefined;
      for(const row of rows)if(row!==item&&holds(row.box!,item.box)&&(!best||areaOf(row.box!)<areaOf(best.box!)))best=row;
      if(best){owner.set(item,best);folded.set(best,[...(folded.get(best)||[]),item]);}
    }
    for(const [row,inner] of [...folded])if(inner.length>FOLD_LIMIT){
      crowded.set(row,inner[0].names[0]);inner.forEach(item=>owner.delete(item));folded.delete(row);
    }
  }
  const toggles=items.filter(item=>item.toggle),out:ScreenRow[]=[];
  for(const item of items){
    if(owner.has(item))continue;
    const inner=distinct((folded.get(item)||[]).flatMap(value=>value.names));
    const inside=item.box?toggles.filter(other=>other!==item&&other.box&&holds(item.box!,other.box)):[];
    const row=rowOf(item,inner,crowded.get(item),items,inside.length===1?inside[0].checked:null);
    if(row)out.push(row);
  }
  return out;
}
/** 计算器、拨号、密码键盘上的键：至少有九个数字键时，和它们一样只有一两个字、名字不重复的按钮都算。 */
function keysOf(rows:ScreenRow[]):ScreenRow[]{
  const short=rows.slice(0,MAX_ROWS).filter(row=>row.actionable&&!row.kind&&!row.selected&&row.line===row.name&&[...row.name].length>=1&&[...row.name].length<=2);
  const single=short.filter(row=>short.filter(other=>other.name===row.name).length===1);
  return single.filter(row=>/^\d$/.test(row.name)).length>=DIGIT_KEYS?single:[];
}
/** 给模型看的整张表：「编号 名字，状态」；不能操作的编号写「-」。数字键盘上的键不给编号，排成一行按名字点。 */
export function renderRows(rows:ScreenRow[]):string{
  const keys=keysOf(rows);let out='',previous='';
  for(const row of rows.slice(0,MAX_ROWS)){
    if(keys.includes(row)){
      if(row===keys[0])out+='按键（按名字点）：'+keys.map(key=>`"${key.name}"`).join(' ')+'\n';
      continue;
    }
    const text=`${row.actionable?row.index:'-'} ${row.line}`;
    if(text!==previous)out+=text+'\n';
    previous=text;
  }
  if(rows.length>MAX_ROWS)out+=`（下面还有 ${rows.length-MAX_ROWS} 行没列出，往下滑再看）\n`;
  return out;
}
/** 换了一屏之后，原来那一行现在在哪：编号和名字都没变就是它；不然找名字、种类都一样的，几个同名时取位置最近的。 */
export function findRow(row:ScreenRow,rows:ScreenRow[]):ScreenRow|undefined{
  const same=(other:ScreenRow):boolean=>other.actionable&&other.kind===row.kind&&other.name===row.name;
  const kept=rows.find(other=>other.index===row.index&&same(other));
  if(kept)return kept;
  // 没有名字的（只有图标）只认同一个编号，不猜。
  if(!row.name.trim())return undefined;
  const away=(other:ScreenRow):number=>Math.abs(other.top-row.top)+Math.abs(other.left-row.left);
  return rows.filter(same).reduce<ScreenRow|undefined>((best,other)=>!best||away(other)<away(best)?other:best,undefined);
}
/** 按名字找一行：名字要一样（不计大小写和空格），而且只有一行对得上；差一点的不算——「张三」不能点成「张三丰」。 */
export function namedRow(name:string,rows:ScreenRow[],toggle=false):ScreenRow|undefined{
  const wanted=plain(name);if(!wanted)return undefined;
  const possible=rows.slice(0,MAX_ROWS).filter(row=>row.actionable&&(toggle?rowToggles(row):!row.scrollable));
  const exact=possible.filter(row=>plain(row.name)===wanted);
  if(exact.length)return exact.length===1?exact[0]:undefined;
  const whole=possible.filter(row=>row.name!==''&&plain(row.line)===wanted&&(row.line.includes(' · ')||row.line.includes('（')));
  return whole.length===1?whole[0]:undefined;
}
/** 这一屏上按回车就是搜索：框自己写明是搜索框；或者旁边有「搜索」按钮、又没有「发送」。 */
export function entersSearch(box:ScreenRow,rows:ScreenRow[]):boolean{
  return box.searchBox||rows.some(row=>row.actionable&&!row.editable&&SEARCH_BUTTONS.has(plain(row.name)))&&!rows.some(row=>SEND_BUTTONS.has(plain(row.name)));
}
