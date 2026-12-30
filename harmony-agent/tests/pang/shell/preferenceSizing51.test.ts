import assert from 'node:assert/strict';
import test from 'node:test';
import {readFileSync} from 'node:fs';
import {runInNewContext} from 'node:vm';
import {transpileModule,ScriptTarget} from 'typescript';
import {measuredChoiceMenu,measurePreferenceRow,settingsMenuWidth} from '../../../entry/src/main/ets/core/eta/etaPreferenceRowLayout';
import {EtaPreferenceDefaults as P,EtaComponentSizes as S,MiuixFontSizes as F} from '../../../entry/src/main/ets/core/eta/tokens';
import {homeTextLength} from '../../../entry/src/main/ets/core/pang/shell/homeType50';

const raw=readFileSync('entry/src/main/ets/ui/eta/components/EtaDropdownPreference.ets','utf8');
const measuring=raw.slice(raw.indexOf('private reservedMenu('),raw.indexOf('private availabilityChanged('));
const methods=transpileModule('class Dropdown {'+measuring+'}\nnew Dropdown()',{
  compilerOptions:{target:ScriptTarget.ES2022}
}).outputText;

test('empty or rejected font measurement leaves menu and arrow accessible, retry uses measured title',()=>{
  for(const mode of ['context','denied','empty','missingChoice'] as const){
    const row=runInNewContext(methods,{measuredChoiceMenu,measurePreferenceRow,settingsMenuWidth,P,S,F,homeTextLength});
    let calls=0,ready=false;
    Object.assign(row,{title:'并发',hasLeading:true,reserveChoiceSpace:true,settingsScale:1,rowWidth:0,
      items:[{label:'4'},{label:'8'}],
      getUIContext:()=>{
        calls++;
        if(!ready&&mode==='context')throw Error('window closed');
        return {px2vp:(value:number)=>value/2,getMeasureUtils:()=>({
          measureTextSize:({textContent}:{textContent:string})=>{
            if(!ready&&mode==='denied')throw {code:201};
            if(!ready&&(mode==='empty'||textContent==='8'))return undefined;
            return {width:textContent==='并发'?68:20,height:40};
          }
        })};
      }});
    assert.equal(row.reservedMenu(),0);assert.equal(Object.keys(row.choiceSize()).length,0);
    assert.equal(calls,0);
    row.rowWidth=288;
    const assigned=mode==='missingChoice'?measuredChoiceMenu(288,true,34):settingsMenuWidth(288);
    assert.equal(row.menuWidth(),assigned);
    assert.equal(row.choiceSize().maxWidth,assigned-28);
    ready=true;
    assert.equal(row.menuWidth(),measuredChoiceMenu(288,true,34));
    assert.equal(row.choiceSize().minWidth,10);
  }
});

test('settings use the actual font scale and stay in the standard inline layout until it is available',()=>{
  const fn=raw.slice(raw.indexOf('export function dropdownTextScale'),raw.indexOf('export class EtaDropdownItem')).replace('export ','');
  const call=runInNewContext(transpileModule(fn+'\ndropdownTextScale;',{
    compilerOptions:{target:ScriptTarget.ES2022}
  }).outputText,{});
  for(const ratio of [0.85,1,1.3,1.5,2,NaN,0,Infinity,-1]){
    assert.equal(call({fp2px:(n:number)=>n*2*ratio,px2vp:(n:number)=>n/2}),Number.isFinite(ratio)&&ratio>0?ratio:1);
  }
  assert.equal(call({fp2px:()=>{throw Error('closed');}}),1);
  assert.equal(call(undefined),1);
});
