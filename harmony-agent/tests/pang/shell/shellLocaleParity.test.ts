import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, readdirSync } from 'node:fs';

// Literal source values from app/src/main/res/values*/strings.xml
// @ bc97071646536047e93e2c1f2ca8a19f68e89816.
const keys=['data_backup_title','ui_about_bed172','ui_model_provider_e8c7f5'];
const expected:Record<string,string[]>={
  base:['数据备份','关于','模型提供商'],
  en_US:['Data Backup','About','Model Providers'],
  zh_Hant:['資料備份','關於','模型供應商'],
};
interface StringRow {name:string;value:string;}
test('ordinary settings labels use exact fixed Android text in each locale without duplicate declarations',()=>{
  const project=new URL('../../../',import.meta.url);
  const manifest=readFileSync(new URL('scripts/eta-port/pang-keys/shell.txt',project),'utf8').split(/\r?\n/);
  for(const key of keys) assert.equal(manifest.filter(line=>line.trim()===key).length,1,key);
  const report=JSON.parse(readFileSync(new URL('docs/pang-assets.json',project),'utf8'));
  assert.equal(report.pangCommit,'bc97071646536047e93e2c1f2ca8a19f68e89816');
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
