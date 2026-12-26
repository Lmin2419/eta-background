// Fixed PANG EtaColors.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816:
// barButtonFill = if (isDark) surfaceRaised else surfaceSunken.
// The local resource alias preserves the exact two generated roles without runtime color lookup.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
interface ColorItem { name:string;value:string; }
interface ColorDocument { color:ColorItem[]; }
const read=(mode:string,file:string):ColorItem[]=>{
 const source=new URL('../../entry/src/main/resources/'+mode+'/element/'+file,import.meta.url);
 return (JSON.parse(readFileSync(source,'utf8')) as ColorDocument).color;
};
test('home bar fill matches canonical light sunken and dark raised; dark stays unchanged',()=>{
 for(const mode of ['base','dark']){
  const colors=read(mode,'pang_color.json');
  const byName=new Map(colors.map(c=>[c.name,c.value]));
  assert.equal(byName.has('pang_bar_button_fill'),false);
  const role=mode==='dark'?'pang_surface_raised':'pang_surface_sunken';
  const value=byName.get(role)!;
  assert.match(value,/^#FF[0-9A-F]{6}$/);
  assert.deepEqual(read(mode,'pang_top_bar_button_color.json'),[{name:'pang_bar_button_fill',value}]);
  if(mode==='dark')assert.equal(value,read(mode,'color.json').find(c=>c.name==='miuix_surface_container_high')?.value);
  else assert.notEqual(value,byName.get('pang_canvas'));
 }
});
