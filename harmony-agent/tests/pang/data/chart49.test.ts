import test from 'node:test';
import assert from 'node:assert/strict';
import { parseLocalChart } from '../../../entry/src/main/ets/core/eta/presentation/localArtifactCatalog';
import { chartSeries,chartSelection,chartTicks,tickLabel } from '../../../entry/src/main/ets/core/pang/data/chart49';

test('Android pie and bar bucket, line and area retain all observations without mutating the source',()=>{
  for(const kind of ['line','area','share','bar']){
    for(const count of [1,6,7,256]){
      const chart=parseLocalChart(JSON.stringify({kind,data:Array.from({length:count},(_,i)=>['row '+i,i+1])}))!;
      const points=chartSeries(chart,'others');
      if(['line','area'].includes(kind)||count<=6)assert.deepEqual(points,chart.points);
      else{assert.equal(points.length,6);assert.deepEqual(points[5],{label:'others',value:count*(count+1)/2-15});}
      assert.equal(chart.points.length,count);
      assert.equal(points.reduce((n,p)=>n+p.value,0),count*(count+1)/2);
    }
  }
});
test('share interaction rejects hole and outer corners and reads clockwise from the top',()=>{
  const chart=parseLocalChart('{"kind":"share","data":[["zero",0],["first",1],["second",3]]}')!;
  const hit=(x:number,y:number)=>chartSelection(chart,chart.points,x,y,200,100,0);
  assert.deepEqual([hit(100,50),hit(0,0),hit(100,5),hit(121,29),hit(135,50),hit(99,92)],[-1,-1,1,1,2,2]);
});
test('negative and zero values retain their true origin, precision and tappable edges',()=>{
  const chart=parseLocalChart('{"kind":"bar","data":[["Loss",-25],["Gain",50],["Zero",0]]}')!;
  assert.deepEqual(chartTicks(chart.points),[-25,0,25,50]);
  assert.deepEqual(chartTicks(chart.points.slice(-1)),[0,1,2]);
  assert.equal(tickLabel(-25),'-25');
  assert.equal(tickLabel(.123456789),'0.12');
  assert.deepEqual([-1,0,45,139,140,240,340,341].map(x=>chartSelection(chart,chart.points,x,30,340,180,40)),[-1,0,0,0,1,2,2,-1]);
});

import { plotLayout } from '../../../entry/src/main/ets/core/pang/data/chart49';
test('bar positions share a real zero and a complete ring uses two arcs, never a zero-length full circle',()=>{
 const bar=parseLocalChart('{"kind":"bar","data":[["a",-25],["b",50],["c",0]]}')!;
 const plot=plotLayout(bar,bar.points,330,206,16,2);
 assert.equal(plot.dots[2].y,plot.baseline);
 assert.ok(plot.dots[0].y>plot.baseline&&plot.dots[1].y<plot.baseline);
 const share=parseLocalChart('{"kind":"share","data":[["a",1],["b",0]]}')!;
 const pie=plotLayout(share,share.points,300,148,16,2);
 assert.equal(pie.dots[0].arc.split(' A ').length,3);assert.equal(pie.dots[1].arc,'');
 assert.doesNotMatch(pie.dots[0].arc,/Infinity|NaN/);
});
