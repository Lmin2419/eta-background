// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/artifact/{Chart,ChartPlot}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ChartMark,LocalChart } from '../../eta/presentation/localArtifactCatalog';
import { homeTextLength, scaledTextLength } from '../shell/homeType50';

// Compact panels use the same small width breakpoint as the toggle padding.
// At 200% the 250dp Android cover leaves a slightly narrower four-letter label.
export function chartToggleText(width:number,scale:number):string{
  return width<320?scaledTextLength(16,16,scale,27.5):homeTextLength(16,16,scale);
}

export function chartSeries(chart:LocalChart,other:string):ChartMark[]{
  const source=chart.points;
  if(source.length<=6||chart.kind==='line'||chart.kind==='area')return source.slice();
  const marks=source.slice(0,5);
  marks.push({label:other,value:source.slice(5).reduce((sum,point)=>sum+point.value,0)});
  return marks;
}

export function chartTicks(points:ChartMark[]):number[]{
  const high=points.reduce((n,p)=>Math.max(n,p.value),0);
  const low=points.reduce((n,p)=>Math.min(n,p.value),0);
  if(high===low)return [0,1,2];
  const width=(high-low)/3,unit=Math.pow(10,Math.floor(Math.log10(width)));
  if(!unit)return [low,high];
  const step=([1,2,2.5,5,10].find(n=>n*unit>=width)??10)*unit;
  const ticks:number[]=[];
  for(let n=Math.floor(low/step);n<=Math.ceil(high/step);n++)ticks.push(n*step);
  return ticks;
}

export function tickLabel(n:number):string{
  const full=String(n);
  return full.length<=7?full:n.toPrecision(2);
}

export function chartSelection(chart:LocalChart,marks:ChartMark[],x:number,y:number,
    width:number,height:number,gutter:number):number{
  if(!(width>0&&height>0&&x>=0&&x<=width&&y>=0&&y<=height)||!marks.length)return -1;
  if(chart.kind==='number')return 0;
  if(chart.kind!=='share'){
    const offset=Math.min(gutter,width*.32);
    return Math.min(marks.length-1,Math.max(0,Math.floor((x-offset)/(width-offset)*marks.length)));
  }
  const dx=x-width/2,dy=y-height/2,radius=Math.min(width,height)/2,distance=Math.hypot(dx,dy);
  if(distance<radius*.45||distance>radius)return -1;
  const fraction=(Math.atan2(dy,dx)/(2*Math.PI)+1.25)%1;
  const target=marks.reduce((sum,mark)=>sum+mark.value,0)*fraction;
  let sum=0;
  for(let i=0;i<marks.length;i++){sum+=marks[i].value;if(sum>target)return i;}
  return -1;
}

/** In vp except the SVG path strings, which ArkUI Path consumes in physical px. */
export interface PlotPoint { x:number;y:number;label:string;arc:string }
export interface GridLine { y:number;label:string;origin:boolean }
export interface PlotLayout { baseline:number;step:number;left:number;line:string;fill:string;dots:PlotPoint[];grid:GridLine[];radius:number }
export function plotLayout(chart:LocalChart,points:ChartMark[],width:number,height:number,
    row:number,scale:number,measure?:(text:string)=>number):PlotLayout{
  const ticks=chartTicks(points),top=ticks[ticks.length-1],bottom=ticks[0];
  const labels=ticks.map(tickLabel);
  const margin=Math.max(...labels.map(label=>measure?measure(label):row*.48*label.length));
  const gutter=Math.min(width*.32,10+margin);
  const y=(value:number)=>row*1.5+(top-value)/(top-bottom)*Math.max(0,height-4*row);
  const step=(width-gutter)/points.length,baseline=y(0);
  const coord=(x:number,y:number)=>(x*scale)+' '+(y*scale);
  const radius=Math.min(width,height)*.36;
  const total=points.reduce((n,p)=>n+p.value,0);
  const radial=(a:number)=>coord(width/2+radius*Math.cos(a),height/2+radius*Math.sin(a));
  let angle=-Math.PI/2;
  const dots=points.map((point,i)=>{
    let arc='';
    if(chart.kind==='share'&&point.value>0){
      const span=point.value/total*Math.PI*2,gap=point.value===total?0:Math.min(Math.PI/72,span*.08);
      const arcTo=' A '+coord(radius,radius)+' 0 0 1 ';
      arc='M '+radial(angle+gap/2)+arcTo+radial(angle+span/2)+arcTo+radial(angle+span-gap/2);
      angle+=span;
    }
    return {x:gutter+(i+.5)*step,y:y(point.value),label:point.label,arc};
  });
  const line=dots.map((p,i)=>(i?' L ':'M ')+coord(p.x,p.y)).join('');
  const fill=dots.length?line+' L '+coord(dots[dots.length-1].x,baseline)+' L '+coord(dots[0].x,baseline)+' Z':'';
  const grid=ticks.map((tick,i)=>({label:labels[i],y:y(tick),origin:tick===0}));
  return {baseline,step,left:gutter,line,fill,dots,grid,radius};
}
