// CharacterPagesRenderTest.kt @ bc970716, 411 x 896 dp with Android's status inset removed.
import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';

interface Metric {name:string;value:string}
function typography(locale:string){
  const resource=new URL('../../../entry/src/main/resources/'+locale+'/element/pang_character_float.json',import.meta.url);
  const entries:Metric[]=JSON.parse(readFileSync(resource,'utf8')).float;
  const height=(name:string)=>{
    const metric=entries.find(entry=>entry.name==='pang_character_'+name);
    assert.ok(metric,name);
    assert.match(metric.value,/^\d+(?:\.\d+)?fp$/);
    return Number.parseFloat(metric.value);
  };
  return {
    heading:height('heading_line'),group:height('group_line'),field:height('field_line'),
    message:height('message_line'),summary:height('summary_line'),gap:height('summary_gap'),
  };
}
test('localized font line boxes preserve successive Android form boundaries before and after expanding advanced settings',()=>{
  function compare(locale:string,descriptionLines:number,summaryLines:number,messageLines:number,reference:number[]){
    const t=typography(locale);
    const section=4+t.group+6;
    const description=58+48+section;
    const greeting=description+Math.max(48,20+descriptionLines*t.field)+section;
    const settings=greeting+2*48+0.5+8;
    const fields=settings+Math.max(66,20+t.field+t.gap+summaryLines*t.summary)+8;
    const search=56+2+t.heading+6+4;
    const persona=56+14+messageLines*t.message+14;
    const actual=[search,description,greeting,settings,fields,persona];
    assert.equal(actual.length,reference.length);
    actual.forEach((position,index)=>{
      assert.ok(Math.abs(position-reference[index])<2,locale+' '+index+' '+position+' vs '+reference[index]);
    });
  }
  compare('base',1,1,2,[106.5,135,212,316.5,390.5,124.5]);
  compare('en_US',2,2,3,[97.5,131,218,322.5,405.5,139.5]);
  assert.deepEqual(typography('zh_Hant'),typography('base'));
});
