// AppearanceColorSection.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import test from 'node:test';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {transpileModule,ScriptTarget} from 'typescript';
import {homeSpacing,homeTextLength} from '../../../entry/src/main/ets/core/pang/shell/homeType50';

const source=readFileSync('entry/src/main/ets/ui/eta/screens/AppearanceColorSection.ets','utf8');
const methods=source.slice(source.indexOf('private textLength('),source.indexOf('private select('));
const code=transpileModule('class Colors {'+methods+'}\nnew Colors()',{
  compilerOptions:{target:ScriptTarget.ES2022}
}).outputText;
for(const mode of ['empty','denied','closed','zero','invalid']){
  test('appearance opens with '+mode+' font service and remeasures after the window recovers',()=>{
    const section=runInNewContext(code,{homeSpacing,homeTextLength});
    let ready=false;
    section.getUIContext=()=>{
      if(!ready&&mode==='closed')throw Error('closed');
      return {fp2px:(value:number)=>{
        if(ready)return value*4;
        if(mode==='denied')throw {code:201};
        if(mode==='empty')return undefined;
        return mode==='invalid'?NaN:0;
      },vp2px:(value:number)=>value*2,px2vp:(value:number)=>value/2};
    };
    assert.equal(section.textLength(17,17),'17fp');
    assert.equal(section.largeText(),0);
    assert.equal(section.fontScaleRatio(),1);
    assert.equal(section.captionLine(),'14fp');
    ready=true;
    assert.equal(section.textLength(17,17),'29vp');
    assert.equal(section.fontScaleRatio(),2);
    assert.equal(section.captionLine(),'14.25fp');
  });
}
