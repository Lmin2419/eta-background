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

import {readFileSync,readdirSync} from 'node:fs';
function labels(locale:string):Map<string,string>{
  const dir='entry/src/main/resources/'+locale+'/element/';
  const strings=new Map<string,string>();
  for(const name of readdirSync(dir).filter(n=>n.endsWith('.json'))){
    const data=JSON.parse(readFileSync(dir+name,'utf8'));
    for(const row of data.string||[]){
      assert.ok(!strings.has(row.name),locale+' '+row.name+' duplicate');
      strings.set(row.name,row.value);
    }
  }
  return strings;
}

test('all app strings resolve in three locales and English UI has no untranslated Han labels',()=>{
  const base=labels('base'),english=labels('en_US'),traditional=labels('zh_Hant');
  for(const key of base.keys()){
    assert.ok(english.has(key),'Missing English '+key);
    assert.ok(traditional.has(key),'Missing Traditional Chinese '+key);
  }
  // Author credit is mandatory. Language names are displayed as endonyms.
  // The original converter test pins module_desc in all locales. Manifest
  // descriptions now use the separate, translated pang_module_summary.
  const manifest=readFileSync('entry/src/main/module.json5','utf8');
  assert.ok(manifest.includes('$string:pang_module_summary'));
  assert.ok(!manifest.includes('$string:module_desc'));
  for(const [key,value] of english){
    if(key==='module_desc'||key==='eta_language_hans'||key==='eta_language_hant')continue;
    assert.doesNotMatch(value.replaceAll('蛮吉',''),/\p{Script=Han}/u,key);
  }
  assert.equal(english.get('web_tools_settings_title'),'Web Search and Reading');
  assert.equal(english.get('chat_queue_steer_now'),'Send now');
  assert.equal(english.get('speech_recognition_enabled'),'Enable speech recognition');
});

test('ArkUI alert actions use explicit theme colours including cancel and destructive actions',()=>{
  const root='entry/src/main/ets';
  const found=new Set<string>();
  for(const file of readdirSync(root,{recursive:true,encoding:'utf8'})){
    if(!file.endsWith('.ets'))continue;
    const source=readFileSync(root+'/'+file,'utf8');
    for(const match of source.matchAll(/\b(primaryButton|secondaryButton|confirm)\s*:\s*\{([^{}]*)/g)){
      const fields=match[2];
      if(!/\bvalue\s*:/.test(fields))continue;
      found.add(match[1]);
      assert.match(fields,/\bfontColor\s*:[^,]*\$r\(['"]app\.color\./,file+' '+match[1]);
      if(/\.action_cancel['"]/.test(fields))assert.match(fields,/\.pang_text_primary['"]/,file);
      if(/\.(action_delete|ui_delete_3755f5|eta_diagnostics_clear|memory_clear)['"]/.test(fields)){
        assert.match(fields,/\.miuix_error['"]/,file);
      }
    }
  }
  assert.deepEqual([...found].sort(),['confirm','primaryButton','secondaryButton']);
});
