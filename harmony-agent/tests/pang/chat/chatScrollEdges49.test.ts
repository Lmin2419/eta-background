import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

for(const theme of ['base','dark']){
  test('chat scroll edge uses the Android cubic opacity ramp over the '+theme+' canvas',()=>{
    const colors=(name:string):Array<{name:string,value:string}>=>
      JSON.parse(readFileSync(new URL('../../../entry/src/main/resources/'+theme+'/element/'+name+'.json',import.meta.url),'utf8')).color;
    const rgb=colors('pang_color').find(c=>c.name==='pang_canvas')!.value.slice(3);
    const stops=colors('pang_chat_fog49_color');
    assert.equal(stops.length,17);
    for(let i=0;i<=16;i++){
      const t=i/16;
      assert.equal(stops[i].name,'pang_chat_fog_'+i);
      assert.equal(stops[i].value.slice(3),rgb);
      assert.equal(Number.parseInt(stops[i].value.slice(1,3),16),Math.round((1-t*t*(3-2*t))*255));
    }
  });
}
