import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, readdirSync, existsSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

// Literal source values from app/src/main/res/values*/strings.xml
// @ 263f2bc56ece32beb98600f8da55a3b8d1eba6a1.
const keys=['data_backup_title','ui_about_bed172','ui_model_provider_e8c7f5','fold37_recent','command_skill_draft'];
const expected:Record<string,string[]>={
  base:['数据备份','关于','模型提供商','最近对话','请使用「%1$s」帮我'],
  en_US:['Data Backup','About','Model Providers','Recent conversations','Use the skill “%1$s” to '],
  zh_Hant:['資料備份','關於','模型供應商','最近對話','請使用「%1$s」幫我'],
};
const glowNames=["appearance_runtime_glow_shape_edge", "appearance_runtime_glow_shape_top", "run_indicators_desktop_glow_summary", "run_indicators_desktop_group", "run_indicators_desktop_off", "run_indicators_glow", "run_indicators_glow_off", "run_indicators_phone_group"];
const glowExpected:Record<string,string[]>={
  "base": [
    "整圈边框",
    "顶部光条",
    "电脑上有任务在跑时亮起",
    "电脑任务运行时",
    "先在「设置 › 电脑」里打开电脑同步",
    "屏幕流光",
    "关",
    "手机任务运行时"
  ],
  "en_US": [
    "Full Border",
    "Top Strip",
    "Lights up while a task runs on your computer",
    "While a computer task runs",
    "Turn on computer sync in Settings › Computer first",
    "Screen Glow",
    "Off",
    "While a phone task runs"
  ],
  "zh_Hant": [
    "整圈邊框",
    "頂部光條",
    "電腦上有任務在跑時亮起",
    "電腦任務執行時",
    "先在「設定 › 電腦」裡開啟電腦同步",
    "螢幕流光",
    "關",
    "手機任務執行時"
  ]
};
interface StringRow {name:string;value:string;}
test('ordinary settings labels use exact fixed Android text in each locale without duplicate declarations',()=>{
  const project=new URL('../../../',import.meta.url);
  const manifest=readFileSync(new URL('scripts/eta-port/pang-keys/shell.txt',project),'utf8').split(/\r?\n/);
  for(const key of keys) assert.equal(manifest.filter(line=>line.trim()===key).length,1,key);
  const report=JSON.parse(readFileSync(new URL('docs/pang-assets.json',project),'utf8'));
  assert.equal(report.pangCommit,'263f2bc56ece32beb98600f8da55a3b8d1eba6a1');
  for(const [locale,values] of Object.entries(expected)){
    const folder=new URL('entry/src/main/resources/'+locale+'/element/',project);
    const rows=readdirSync(folder).filter(name=>name.endsWith('.json')).flatMap(name=>{
      const content=JSON.parse(readFileSync(new URL(name,folder),'utf8'));
      return (content.string??[]) as StringRow[];
    });
    for(const [index,key] of keys.entries()){
      const matches=rows.filter(row=>row.name===key);
      assert.equal(matches.length,1,locale+': '+key);
      assert.equal(matches[0].value,values[index],locale+': '+key);
    }
  }
});

test('generated line resources omit empty files and arrays without hiding stale generated drift',()=>{
  const project=new URL('../../../',import.meta.url);
  execFileSync('python3',[fileURLToPath(new URL('pangLineResources.test.py',import.meta.url))],{stdio:'pipe'});
  for(const locale of Object.keys(expected)){
    const folder=new URL('entry/src/main/resources/'+locale+'/element/',project);
    // Match the complete ordered resource, including Android punctuation and trailing spaces.
    const shellFile=new URL('pang_line_shell.json',folder);
    assert.equal(existsSync(shellFile),true,locale);
    const glow=glowNames.map((name,i)=>({name,value:glowExpected[locale][i]}));
    assert.deepEqual(JSON.parse(readFileSync(shellFile,'utf8')),{string:[...glow.slice(0,2),
      {name:'command_skill_draft',value:expected[locale][4]},{name:'fold37_recent',value:expected[locale][3]},...glow.slice(2)]},locale);
    for(const name of readdirSync(folder).filter(name=>/^pang_line_.*\.json$/.test(name))){
      const file=JSON.parse(readFileSync(new URL(name,folder),'utf8'));
      assert.ok(Object.keys(file).length>0,locale+': '+name);
      for(const rows of Object.values(file)){
        assert.ok(Array.isArray(rows)&&rows.length>0,locale+': '+name);
      }
    }
  }
});
