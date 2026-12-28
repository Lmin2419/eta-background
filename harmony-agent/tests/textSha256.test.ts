import test from 'node:test';import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';import {readFileSync,readdirSync} from 'node:fs';import {join} from 'node:path';
import {EMPTY_SHA256} from '../entry/src/main/ets/core/emptySha256';
const platform=join(__dirname,'../entry/src/main/ets/platform');
test('the empty digest is the real one',()=>assert.equal(EMPTY_SHA256,createHash('sha256').update('').digest('hex')));
// Md.update 收到空数据会报错。新装的应用记忆是空的，曾经因此永远打不开。
test('text is hashed in one place that handles empty content',()=>{
  const own=readdirSync(platform).filter(f=>f.endsWith('.ets')&&f!=='TextSha256.ets')
    .filter(f=>/createMd\('SHA256'\)[\s\S]{0,120}update\(\{ ?data: ?(?:new util\.TextEncoder|this\.encode)/.test(readFileSync(join(platform,f),'utf8')));
  assert.deepEqual(own,['McpAuthorization.ets']); // PKCE 的校验串最少 43 个字，不会是空的
  assert.match(readFileSync(join(platform,'TextSha256.ets'),'utf8'),/if \(!data\.length\) return EMPTY_SHA256;/);
});
