// Deliberately not an XML/SVG renderer. Convert only an exact, bounded ASCII
// shape grammar to numeric rectangles/circles and opaque RGB. The caller never
// receives source markup, URI, text, styles or executable content.
export interface StaticGraphicShape {
  kind:'rect'|'circle';x:number;y:number;width:number;height:number;fill:string;
}
export interface StaticGraphic {
  width:number;height:number;shapes:StaticGraphicShape[];
}
const MAX_SOURCE=4096,MAX_AXIS=2048,MAX_SHAPES=32;
const SPACE=/^[ \t\r\n]+/;
function uint(value:string|undefined):number|null {
  if(value===undefined||!/^(?:0|[1-9][0-9]{0,3})$/.test(value))return null;
  const n=Number(value);return n<=MAX_AXIS?n:null;
}
function exactAttributes(raw:string,kind:'rect'|'circle'):Map<string,string>|null {
  const expected=kind==='rect'?['x','y','width','height','fill']:['cx','cy','r','fill'];
  const values=new Map<string,string>();let rest=raw;
  while(rest.length){
    const part=/^[ \t\r\n]+([a-z]+)="([0-9A-Fa-f#]+)"/.exec(rest);
    if(!part||!expected.includes(part[1])||values.has(part[1]))return null;
    values.set(part[1],part[2]);rest=rest.slice(part[0].length);
  }
  return values.size===expected.length?values:null;
}
export function parseStaticGraphic(source:string):StaticGraphic|null {
  if(typeof source!=='string'||source.length>MAX_SOURCE||!source.length||/[^\x20-\x7e\t\r\n]/.test(source))return null;
  const root=/^<svg[ \t\r\n]+viewBox="0 0 ([1-9][0-9]{0,3}) ([1-9][0-9]{0,3})"[ \t\r\n]*>/.exec(source);
  if(!root||!source.endsWith('</svg>'))return null;
  const width=uint(root[1]),height=uint(root[2]);
  if(width===null||height===null||width===0||height===0||width/height>4||height/width>4)return null;
  let rest=source.slice(root[0].length,-6);
  const shapes:StaticGraphicShape[]=[];
  while(rest.length){
    const space=SPACE.exec(rest);if(space){rest=rest.slice(space[0].length);if(!rest.length)break;}
    if(shapes.length===MAX_SHAPES)return null;
    const mark=/^<(rect|circle)((?:[ \t\r\n]+[a-z]+="[0-9A-Fa-f#]+")+)[ \t\r\n]*\/>/.exec(rest);
    if(!mark)return null;
    const kind=mark[1]==='rect'?'rect':'circle';
    const attrs=exactAttributes(mark[2],kind);if(!attrs)return null;
    const fill=attrs.get('fill');if(!fill||!/^#[0-9A-Fa-f]{6}$/.test(fill))return null;
    let x:number,y:number,w:number,h:number;
    if(kind==='rect'){
      const rx=uint(attrs.get('x')),ry=uint(attrs.get('y')),rw=uint(attrs.get('width')),rh=uint(attrs.get('height'));
      if(rx===null||ry===null||rw===null||rh===null)return null;
      x=rx;y=ry;w=rw;h=rh;
    }else{
      const cx=uint(attrs.get('cx')),cy=uint(attrs.get('cy')),r=uint(attrs.get('r'));
      if(cx===null||cy===null||r===null)return null;
      x=cx-r;y=cy-r;w=2*r;h=w;
    }
    // No cropping, viewBox origins, transform, stroke, alpha, or overflow
    // approximation. Unsupported content means the entire source stays inert.
    if(x<0||y<0||w<=0||h<=0||x+w>width||y+h>height)return null;
    shapes.push({kind,x,y,width:w,height:h,fill:fill.toUpperCase()});
    rest=rest.slice(mark[0].length);
  }
  return shapes.length?{width,height,shapes}:null;
}

export interface StaticGraphicViewShape {
  kind:'rect'|'circle';x:string;y:string;width:string;height:string;fill:string;
}
export interface StaticGraphicView {
  ratio:number;shapes:StaticGraphicViewShape[];
}
/** Repeat finite geometry and RGB validation at the renderer boundary and emit
 * only percentages computed from numbers; no source-derived expression. */
export function staticGraphicView(graphic:StaticGraphic):StaticGraphicView|null {
  if(!graphic||![graphic.width,graphic.height].every(n=>Number.isInteger(n)&&n>0&&n<=MAX_AXIS)||
    graphic.width/graphic.height>4||graphic.height/graphic.width>4||
    !Array.isArray(graphic.shapes)||graphic.shapes.length<1||graphic.shapes.length>MAX_SHAPES)return null;
  const percent=(value:number,total:number):string=>String(100*value/total)+'%';
  const shapes:StaticGraphicViewShape[]=[];
  for(const mark of graphic.shapes){
    if(!mark||(mark.kind!=='rect'&&mark.kind!=='circle')||
      ![mark.x,mark.y,mark.width,mark.height].every(n=>Number.isInteger(n)&&n>=0&&n<=MAX_AXIS)||
      mark.width<=0||mark.height<=0||mark.x+mark.width>graphic.width||mark.y+mark.height>graphic.height||
      (mark.kind==='circle'&&mark.width!==mark.height)||(typeof mark.fill!=='string'||!/^#[0-9A-Fa-f]{6}$/.test(mark.fill)))return null;
    shapes.push({kind:mark.kind,x:percent(mark.x,graphic.width),y:percent(mark.y,graphic.height),
      width:percent(mark.width,graphic.width),height:percent(mark.height,graphic.height),fill:mark.fill.toUpperCase()});
  }
  return {ratio:graphic.width/graphic.height,shapes};
}
