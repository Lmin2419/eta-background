import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { execFileSync } from 'node:child_process';
const {messages} = createRequire(import.meta.url)('../scripts/check-ui-language.cjs');

test('ArkUI display text must use localized resources',()=>{
  assert.deepEqual(messages('// 中文注释\nswitch(alias){case "工具": return $r("app.string.tool");}'),[]);
  assert.equal(messages("Text('写死的中文')").length,1);
  assert.equal(messages("Button(`提交 ${label}`)").length,1);
  assert.equal(messages("let a='\\u4e2d';").length,1);
  assert.equal(messages("Button(`${label}提交`)").length,1);
  assert.equal(messages("Text(`${f({label:`${nested}终`})}续`)").length,2);
  assert.equal(messages("Text(`${label}`); // 注释").length,0);
  execFileSync(process.execPath,['scripts/check-ui-language.cjs'],{stdio:'inherit'});
});
