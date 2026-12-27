import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, readdirSync } from 'node:fs';
import { TypedText } from '../entry/src/main/ets/core/eta/typedText';

test('晚到的旧快照不会吃掉刚打的字', () => {
  const field=new TypedText();assert.equal(field.show(''),'');
  field.typed('o');field.typed('or');assert.equal(field.show('o'),'or');field.typed('ord');
  assert.equal(field.show('or'),'ord');assert.equal(field.show('ord'),'ord');
  field.typed('orde');assert.equal(field.show('ord'),'orde','追平以后再打，前一次的内容仍算旧的');
});
test('别处改了内容照常显示', () => {
  const field=new TypedText();field.show('旧名字');field.typed('旧名字 x');assert.equal(field.show('旧名字 x'),'旧名字 x');
  assert.equal(field.show(''),'','清空');assert.equal(field.show('另一项'),'另一项','换了一项');
  field.typed('另一项 y');assert.equal(field.show('服务端改过的'),'服务端改过的');
});
test('退格回到刚才的内容也不会卡住', () => {
  const field=new TypedText();field.show('ab');field.typed('abc');field.typed('ab');assert.equal(field.show('abc'),'ab');assert.equal(field.show('ab'),'ab');assert.equal(field.show('abc'),'abc');
});
test('直接显示控制器内容的输入框都经过 TypedText', () => {
  const root=new URL('../entry/src/main/ets/ui/',import.meta.url),missing:string[]=[];
  const walk=(folder:string):void=>{for(const item of readdirSync(new URL(folder,root),{withFileTypes:true})){
    if(item.isDirectory()){if(folder+item.name!=='foundation')walk(folder+item.name+'/');continue;}
    if(!item.name.endsWith('.ets'))continue;
    const source=readFileSync(new URL(folder+item.name,root),'utf8');
    const fromParent=new Set([...source.matchAll(/@(?:Prop|ObjectLink)(?:\s+@Watch\([^)]*\))?\s+(\w+)\s*:/g)].map(found=>found[1]));
    for(const field of source.matchAll(/\b(?:TextInput|TextArea|Search)\(\{[^}]*?\b(?:text|value):this\.(\w+)/g))
      if(fromParent.has(field[1]))missing.push(folder+item.name+': '+field[0].slice(0,90));
  }};
  walk('');assert.deepEqual(missing,[]);
});
