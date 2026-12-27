import test from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

// 组件自己的参数不能和系统通用属性同名：预览和 ArkTS 检查都看不出来，真编译（HAP）会直接失败。
const TAKEN='enabled|width|height|size|margin|padding|position|offset|opacity|visibility|border|background|shadow|clip|mask|scale|rotate|align|direction|focusable|key|id|zIndex|flexGrow|layoutWeight';
const MEMBER=new RegExp(`^\\s*(?:@\\w+(?:\\([^)]*\\))?\\s+)+(?:private\\s+)?(?:${TAKEN})\\s*[?:!]`);
test('decorated component members never reuse a common ArkUI attribute name',()=>{
  const root=fileURLToPath(new URL('../entry/src/main/ets/',import.meta.url));
  const bad=readdirSync(root,{recursive:true,encoding:'utf8'}).filter(f=>f.endsWith('.ets')).flatMap(f=>
    readFileSync(root+f,'utf8').split('\n').flatMap((line,i)=>MEMBER.test(line)?[`${f}:${i+1} ${line.trim()}`]:[]));
  assert.deepEqual(bad,[]);
  assert.ok(MEMBER.test('  @Prop enabled:boolean=true;')&&!MEMBER.test('  @Prop rowEnabled:boolean=true;'));
});
