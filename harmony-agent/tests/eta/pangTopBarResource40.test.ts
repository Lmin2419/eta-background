// PANG 40: compare native top-bar resources byte-for-byte with the fixed PANG canvas roles.
// No platform color lookup or runtime RGB/alpha construction.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
interface ColorItem { name:string;value:string; }
interface ColorDocument { color:ColorItem[]; }
const read=(locale:string,file:string):ColorItem[]=>{
 const path=new URL('../../entry/src/main/resources/'+locale+'/element/'+file,import.meta.url);
 return (JSON.parse(readFileSync(path,'utf8')) as ColorDocument).color;
};
test('native PANG bar resources exactly preserve fixed light/dark canvas RGB and old alpha',()=>{
 for(const mode of ['base','dark']){
  const source=read(mode,'pang_color.json'),tints=read(mode,'pang_top_bar_color.json');
  const byName=new Map(source.map(item=>[item.name,item.value]));
  const expected:ColorItem[]=[];
  for(const [page,role] of [['chat','pang_canvas'],['grouped','pang_grouped_canvas']]){
   const value=byName.get(role)!;
   assert.match(value,/^#FF[0-9A-F]{6}$/);
   for(const [kind,alpha] of [['gaussian','CC'],['progressive','4D']]){
    const name='pang_'+page+'_bar_'+kind;
    assert.equal(byName.has(name),false,'no duplicate generated theme key');
    expected.push({name,value:'#'+alpha+value.slice(3)});
   }
  }
  assert.deepEqual(tints,expected);
 }
});
