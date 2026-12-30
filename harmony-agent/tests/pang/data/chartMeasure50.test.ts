// Based on ChartScenes38Test.kt and ChartPlot.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import { parseLocalChart } from '../../../entry/src/main/ets/core/eta/presentation/localArtifactCatalog';
import { chartSelection, chartToggleText, plotLayout } from '../../../entry/src/main/ets/core/pang/data/chart49';

test('Weekly chart measures all its tick labels and selects the same visible bar after changing font scale',()=>{
  const chart=parseLocalChart('{"kind":"bar","title":"本周","data":[["周一",12],["周二",7],["周三",15],["周四",6]]}')!;
  for(const scale of [1,2]){
    const labels:string[]=[];
    const plot=plotLayout(chart,chart.points,348,142+56*scale,14*scale,2,label=>{
      labels.push(label);
      return 6.5*label.length*scale;
    });
    assert.deepEqual(labels,['0','5','10','15']);
    assert.equal(plot.left,10+13*scale);
    assert.equal(plot.baseline,142+21*scale);
    assert.equal(plot.dots[2].y,21*scale);
    for(const [index,dot] of plot.dots.entries()){
      assert.equal(chartSelection(chart,chart.points,dot.x,dot.y,348,142+56*scale,plot.left),index);
    }
  }
});

test('Wide scientific notation never takes more than the Android axis gutter or changes the selected value',()=>{
  const chart=parseLocalChart('{"kind":"bar","title":"本周","data":[["非常长的中文分类名称",123456789012345]]}')!;
  const plot=plotLayout(chart,chart.points,288,254,28,1.5625,label=>label.length*16);
  assert.equal(plot.left,288*.32);
  assert.deepEqual(plot.grid.map(t=>t.label),['0','5.0e+13','1.0e+14','1.5e+14']);
  const selected=chartSelection(chart,chart.points,plot.dots[0].x,plot.dots[0].y,288,254,plot.left);
  assert.deepEqual(chart.points[selected],{label:'非常长的中文分类名称',value:123456789012345});
});

test('the 250dp Android cover and the standard chart keep their measured toggle text at large font scale',()=>{
  for(const width of [288,319,320,348]){
    assert.equal(chartToggleText(width,1),'16fp');
    assert.equal(chartToggleText(width,1.3),'16fp');
    assert.equal(chartToggleText(width,2),width<320?'27.5vp':'28vp');
  }
  assert.equal(chartToggleText(288,2.4),'33vp');
});
