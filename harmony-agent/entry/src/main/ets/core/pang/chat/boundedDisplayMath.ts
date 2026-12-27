// Native bounded display-math fallback port, based on Android MarkdownMathContent.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// This is not RaTeX: the supported grammar is intentionally small and unsupported input never partially renders.
export interface MathGlyph {kind:'glyph';text:string}
export interface MathSequence {kind:'sequence';children:MathExpression[]}
export interface MathFraction {kind:'fraction';numerator:MathExpression;denominator:MathExpression}
export interface MathScripts {kind:'scripts';base:MathExpression;superscript:MathExpression|null;subscript:MathExpression|null}
export type MathExpression=MathGlyph|MathSequence|MathFraction|MathScripts;
const MAX_SOURCE=256;
const MAX_ATOMS=100;
const MAX_DEPTH=5;
const MAX_BOX=4096;
const MAX_HEIGHT=1024;
function symbol(name:string):string|null{
  switch(name){
    case 'alpha':return 'α';case 'beta':return 'β';case 'gamma':return 'γ';case 'delta':return 'δ';
    case 'theta':return 'θ';case 'lambda':return 'λ';case 'mu':return 'μ';case 'pi':return 'π';
    case 'sigma':return 'σ';case 'phi':return 'φ';case 'omega':return 'ω';
    case 'Gamma':return 'Γ';case 'Delta':return 'Δ';case 'Theta':return 'Θ';case 'Lambda':return 'Λ';case 'Sigma':return 'Σ';case 'Omega':return 'Ω';
    case 'times':return '×';case 'cdot':return '·';case 'pm':return '±';case 'le':case 'leq':return '≤';case 'ge':case 'geq':return '≥';case 'ne':case 'neq':return '≠';
    default:return null;
  }
}
class BoundedMathParser {
  private index=0;
  private atoms=0;
  constructor(private readonly source:string){}
  parse():MathExpression{
    const value=this.sequence(0,false);
    this.space();if(this.index!==this.source.length)throw Error('extra math input');return value;
  }
  private space():void{while(this.index<this.source.length&&/\s/.test(this.source[this.index]))this.index++;}
  private sequence(depth:number,group:boolean):MathExpression{
    if(depth>MAX_DEPTH)throw Error('math depth');
    const children:MathExpression[]=[];
    this.space();
    while(this.index<this.source.length&&this.source[this.index]!=='}'){
      let base=this.atom(depth);let sup:MathExpression|null=null,sub:MathExpression|null=null;
      this.space();
      while(this.source[this.index]==='^'||this.source[this.index]==='_'){
        const kind=this.source[this.index++];const arg=this.atom(depth+1);
        if(kind==='^'){if(sup!==null)throw Error('duplicate superscript');sup=arg;}
        else{if(sub!==null)throw Error('duplicate subscript');sub=arg;}
        this.space();
      }
      if(sup!==null||sub!==null)base={kind:'scripts',base,superscript:sup,subscript:sub};
      children.push(base);this.space();
    }
    if(group){if(this.source[this.index]!=='}')throw Error('unclosed group');this.index++;}
    if(!children.length)throw Error('empty expression');
    return children.length===1?children[0]:{kind:'sequence',children};
  }
  private group(depth:number):MathExpression{
    this.space();if(this.source[this.index]!=='{')throw Error('expected group');this.index++;
    return this.sequence(depth+1,true);
  }
  private atom(depth:number):MathExpression{
    this.space();if(depth>MAX_DEPTH||++this.atoms>MAX_ATOMS||this.index>=this.source.length)throw Error('math bound');
    const c=this.source[this.index++];
    if(c==='{')return this.sequence(depth+1,true);
    if(c==='\\'){
      const start=this.index;while(this.index<this.source.length&&/[a-zA-Z]/.test(this.source[this.index]))this.index++;
      const name=this.source.slice(start,this.index);if(name==='frac')return {kind:'fraction',numerator:this.group(depth),denominator:this.group(depth)};
      const value=symbol(name);if(value===null)throw Error('unsupported math command');return {kind:'glyph',text:value};
    }
    if(!/^[A-Za-z0-9+\-=()[\]<>.,:;|]$/.test(c))throw Error('unsupported math atom');
    return {kind:'glyph',text:c==='-'?'−':c};
  }
}
/** Every atom must be consumed; a single unsupported token keeps the full source fallback. */
export function parseBoundedDisplayMath(source:string):MathExpression|null{
  if(!source.trim()||source.length>MAX_SOURCE)return null;
  try{return new BoundedMathParser(source).parse();}catch(_){return null;}
}
export interface NativeMathMeasure {width:number;height:number}
export type NativeMathMeasurer=(text:string,fontSize:number)=>NativeMathMeasure;
export interface NativeMathItem {kind:'glyph'|'rule';text:string;fontSize:number;x:number;y:number;width:number;height:number}
export interface NativeMathLayout {width:number;height:number;items:NativeMathItem[]}
interface BaselineBox {width:number;ascent:number;descent:number;items:NativeMathItem[]}
function moved(box:BaselineBox,x:number,y:number):NativeMathItem[]{return box.items.map(item=>({...item,x:item.x+x,y:item.y+y}));}
function validSize(n:number):boolean{return Number.isFinite(n)&&n>0&&n<=MAX_BOX;}
type AtomClass='ordinary'|'binary'|'relation'|'open'|'close'|'punctuation';
function atomClass(node:MathExpression):AtomClass{
  if(node.kind==='scripts')return atomClass(node.base);
  if(node.kind!=='glyph')return 'ordinary';
  switch(node.text){
    case '+':case '−':case '±':case '×':case '·':return 'binary';
    case '=':case '<':case '>':case '≤':case '≥':case '≠':return 'relation';
    case '(':case '[':return 'open';
    case ')':case ']':return 'close';
    case ',':case ';':case ':':return 'punctuation';
    default:return 'ordinary';
  }
}
/** Bounded common TeX operator spacing, not a full RaTeX font/spacing engine.
 * A binary operator at an expression boundary, or after an open delimiter,
 * relation or operator, behaves like an ordinary unary sign.
 */
function sequenceClasses(children:MathExpression[]):AtomClass[]{
  const classes=children.map(child=>atomClass(child));
  for(let i=0;i<classes.length;i++){
    if(classes[i]!=='binary')continue;
    const before=classes[i-1],after=classes[i+1];
    if(i===0||i===classes.length-1||before==='binary'||before==='relation'||before==='open'||before==='punctuation'||
      after==='relation'||after==='close'||after==='punctuation')classes[i]='ordinary';
  }
  return classes;
}
function operatorGap(left:AtomClass,right:AtomClass,em:number):number{
  // Only the supported ordinary/open/close pairs gain relation or binary glue.
  // No invented spaces between digits, scripts or adjacent delimiters.
  if((left==='relation'&&(right==='ordinary'||right==='open'))||
    (right==='relation'&&(left==='ordinary'||left==='close')))return em*5/18;
  if((left==='binary'&&(right==='ordinary'||right==='open'))||
    (right==='binary'&&(left==='ordinary'||left==='close')))return em*4/18;
  return 0;
}
function buildBox(node:MathExpression,font:number,unit:number,measure:NativeMathMeasurer):BaselineBox{
  if(font<5||font>64)throw Error('math font bound');const em=font*unit;
  if(node.kind==='glyph'){
    const measured=measure(node.text,font);
    if(!validSize(measured.width)||!validSize(measured.height))throw Error('invalid measured glyph');
    // Native measurement gives a box rather than typographic baseline. Preserve full ink box,
    // align approximate baselines, and keep a small overhang margin; do not pretend exact TeX metrics.
    const inset=em*0.06,ascent=measured.height*0.8+inset,descent=measured.height*0.2+inset;
    const width=measured.width+inset*2;
    return {width,ascent,descent,items:[{kind:'glyph',text:node.text,fontSize:font,x:inset,y:-ascent,width:width-inset,height:ascent+descent}]};
  }
  if(node.kind==='sequence'){
    let width=0,ascent=0,descent=0;const items:NativeMathItem[]=[];
    const classes=sequenceClasses(node.children);
    for(let index=0;index<node.children.length;index++){
      if(index>0)width+=operatorGap(classes[index-1],classes[index],em);
      const box=buildBox(node.children[index],font,unit,measure);
      items.push(...moved(box,width,0));width+=box.width;ascent=Math.max(ascent,box.ascent);descent=Math.max(descent,box.descent);
    }
    return {width,ascent,descent,items};
  }
  if(node.kind==='fraction'){
    const num=buildBox(node.numerator,font*0.85,unit,measure),den=buildBox(node.denominator,font*0.85,unit,measure);
    const width=Math.max(num.width,den.width)+em*0.35,gap=em*0.14,thickness=Math.max(0.75,em*0.055),barTop=-em*0.24;
    const numBase=barTop-gap-num.descent,denBase=barTop+thickness+gap+den.ascent;
    return {width,ascent:Math.max(0,num.ascent-numBase),descent:Math.max(0,den.descent+denBase),items:[
      ...moved(num,(width-num.width)/2,numBase),{kind:'rule',text:'',fontSize:0,x:0,y:barTop,width,height:thickness},...moved(den,(width-den.width)/2,denBase)]};
  }
  const base=buildBox(node.base,font,unit,measure);const gap=em*0.06;
  let width=base.width,ascent=base.ascent,descent=base.descent;const items=base.items.slice();
  if(node.superscript){const sup=buildBox(node.superscript,font*0.68,unit,measure);const y=-base.ascent*0.63-sup.descent;
    width=Math.max(width,base.width+gap+sup.width);ascent=Math.max(ascent,sup.ascent-y);items.push(...moved(sup,base.width+gap,y));}
  if(node.subscript){const sub=buildBox(node.subscript,font*0.68,unit,measure);const y=Math.max(base.descent*0.5,em*0.08)+sub.ascent*0.72;
    width=Math.max(width,base.width+gap+sub.width);descent=Math.max(descent,y+sub.descent);items.push(...moved(sub,base.width+gap,y));}
  return {width,ascent,descent,items};
}
/** Layout uses host-measured glyph boxes in vp; rule and script positions are structural, not textual substitutions. */
export function layoutBoundedDisplayMath(source:string,font:number,vpPerFp:number,measure:NativeMathMeasurer):NativeMathLayout|null{
  const node=parseBoundedDisplayMath(source);if(!node||!Number.isFinite(font)||!Number.isFinite(vpPerFp)||vpPerFp<=0||vpPerFp>8)return null;
  try{
    const box=buildBox(node,font,vpPerFp,measure);
    const width=box.width,height=box.ascent+box.descent;
    if(!validSize(width)||!validSize(height)||height>MAX_HEIGHT||box.items.length>MAX_ATOMS*2)return null;
    const items=moved(box,0,box.ascent);
    if(items.some(item=>![item.x,item.y,item.width,item.height].every(Number.isFinite)||item.x < -0.01||item.y < -0.01||item.x+item.width>width+0.01||item.y+item.height>height+0.01))return null;
    return {width,height,items};
  }catch(_){return null;}
}
