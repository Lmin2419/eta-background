import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

function color(mode:string,file:string,key:string):string{
  const table=JSON.parse(readFileSync('entry/src/main/resources/'+mode+'/element/'+file+'.json','utf8'));
  return table.color.find((row:{name:string})=>row.name===key).value;
}
test('provider and settings switches use Android light and dark tracks with a visible white thumb',()=>{
  for(const [mode,on,off] of [['base','#FF1E8E4E','#29000000'],['dark','#FF5CD08A','#40FFFFFF']]){
    assert.equal(color(mode,'pang_color','pang_success'),on);
    assert.equal(color(mode,'pang_switch_color','pang_switch_track_off'),off);
  }
  const source=readFileSync('entry/src/main/ets/ui/eta/components/EtaControls.ets','utf8').split('export struct EtaSwitch')[1];
  assert.match(source,/pointColor:Color.White/);
  assert.match(source,/unselectedColor:\$r\('app.color.pang_switch_track_off'\)/);
  assert.match(source,/selectedColor\(\$r\('app.color.pang_success'\)\)/);
  assert.match(source,/width:G.MinTouchTarget, height:G.MinTouchTarget/);
  assert.match(source,/this.isEnabled && checked !== this.checked/);
});
