// Android screenshot pages5/{subagent,mcp}-large-after, 398x824 at 2x type.
import test from 'node:test';
import assert from 'node:assert/strict';
import { toolFootnoteLine,toolGroupLine,toolGroupSize,toolHostLine,toolRowSpacing } from '../../../entry/src/main/ets/core/pang/tools/toolSettingsType';
import { homeSpacing,scaledTextLength } from '../../../entry/src/main/ets/core/pang/shell/homeType50';

import { PangTypography as T } from '../../../entry/src/main/ets/core/eta/pangTokens';

const toolTitleLine=(scale:number)=>scaledTextLength(T.RowTitleLineHeight,T.RowTitleLineHeight,scale,43);

test('first 200% screen keeps both task limits and the server row at the Android card edges',()=>{
 const title=parseFloat(toolTitleLine(2)),foot=parseFloat(toolFootnoteLine(2));
 const group=parseFloat(toolGroupLine(2)),body=parseFloat(toolHostLine(2));
 const progress=homeSpacing(2);
 const next=115.5+4+group+3+1.5*progress;
 const enabled=toolRowSpacing(2,false,false,false);
 const model=toolRowSpacing(2,false,true,false);
 const effort=toolRowSpacing(2,false,false,true);
 const server=toolRowSpacing(2,true,true,false);
 const end=next+enabled.top+title+enabled.bottom;
 const detail=end+16+model.top+title+model.summaryGap+2*foot+model.bottom;
 const reasoning=detail+0.5+effort.top+title+2+36+12;
 const limits=reasoning+16+6+6*foot+2+4+group+8;
 assert.deepEqual([next,end,end+16,reasoning,limits],[159,222,238,480.5,761.5]);
 const host=next+server.top+title+server.summaryGap+2*foot+server.bottom+1+body+12;
 const external=host+16+6+group+6;
 const last=external+server.top+title+server.summaryGap+foot+server.bottom;
 assert.deepEqual([host,external,last],[348,411,513]);
});

test('ordinary size keeps native fp, intermediate and larger text continue to grow without fixed row heights',()=>{
 for(const scale of [1,1.15,1.3]){
  assert.equal(toolTitleLine(scale),'22fp');assert.equal(toolFootnoteLine(scale),'18fp');
  assert.equal(toolGroupSize(scale),'14fp');assert.equal(toolHostLine(scale),'22fp');
  assert.deepEqual(toolRowSpacing(scale,true,true,false),{top:12,bottom:10,summaryGap:4});
  assert.deepEqual(toolRowSpacing(scale,false,false,false),{top:10,bottom:10,summaryGap:2});
 }
 for(const measure of [toolTitleLine,toolFootnoteLine,toolGroupLine,toolGroupSize,toolHostLine]){
  const lengths=[1.31,1.5,1.75,2,2.4].map(scale=>parseFloat(measure(scale)));
  lengths.slice(1).forEach((line,index)=>assert.ok(line>lengths[index]));
 }
});
