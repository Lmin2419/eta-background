import test from 'node:test';import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';import {readFileSync,readdirSync} from 'node:fs';import {join} from 'node:path';
import {EMPTY_SHA256} from '../entry/src/main/ets/core/emptySha256';
const platform='entry/src/main/ets/platform';
test('the empty digest is the real one',()=>assert.equal(EMPTY_SHA256,createHash('sha256').update('').digest('hex')));
// Md.update 收到空数据会报错。新装的应用记忆是空的，曾经因此永远打不开。
test('text is hashed in one place that handles empty content',()=>{
  const own=readdirSync(platform).filter(f=>f.endsWith('.ets')&&f!=='TextSha256.ets')
    .filter(f=>/createMd\('SHA256'\)[\s\S]{0,120}update\(\{ ?data: ?(?:new util\.TextEncoder|this\.encode|utf8Bytes)/.test(readFileSync(join(platform,f),'utf8')));
  assert.deepEqual(own,['McpAuthorization.ets']); // PKCE 的校验串最少 43 个字，不会是空的
  assert.match(readFileSync(join(platform,'TextSha256.ets'),'utf8'),/if \(!text\) return EMPTY_SHA256;[^\n]*\n\s*const data = /);
});
// 系统的 encodeInto 碰到空文字返回 undefined，一取长度就报错。在模拟器里实测过，预览里试不出来。
test('text becomes bytes in one place that handles empty content',()=>{
  const root='entry/src/main/ets',own=(readdirSync(root,{recursive:true}) as string[]).filter(f=>/\.e?ts$/.test(f)&&!f.endsWith('Utf8.ets'))
    .filter(f=>/\.(?:encodeInto|encodeIntoUint8Array)\(/.test(readFileSync(join(root,f),'utf8')));
  assert.deepEqual(own,[]);
  assert.match(readFileSync(join(platform,'Utf8.ets'),'utf8'),/return text \? new util\.TextEncoder\(\)\.encodeInto\(text\) : new Uint8Array\(0\);/);
});
