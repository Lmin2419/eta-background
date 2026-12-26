import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync,readdirSync } from 'node:fs';

interface ReferenceStrings { sourceCommit:string; resources:Record<string,{sourcePath:string;blob:string;strings:Record<string,string>}>; }
interface StringFile { string?:{name:string;value:string}[]; }
const manifest=JSON.parse(readFileSync(new URL('./referenceStrings.reference',import.meta.url),'utf8')) as ReferenceStrings;
const resources=new URL('../../../entry/src/main/resources/',import.meta.url);
test('pinned Android archive strings keep exact three-language text and unique names',()=>{
  assert.equal(manifest.sourceCommit,'bc97071646536047e93e2c1f2ca8a19f68e89816');
  assert.deepEqual(Object.keys(manifest.resources).sort(),['base','en_US','zh_Hant']);
  for(const locale of ['base','en_US','zh_Hant']){
    const source=manifest.resources[locale];
    assert.match(source.blob,/^[0-9a-f]{40}$/);
    assert.match(source.sourcePath,/^app\/src\/main\/res\/values.*\/strings\.xml$/);
    const folder=new URL(locale+'/element/',resources);
    const entries=readdirSync(folder).filter(name=>name.endsWith('.json')).flatMap(name=>
      (JSON.parse(readFileSync(new URL(name,folder),'utf8')) as StringFile).string||[]);
    for(const [name,value] of Object.entries(source.strings)){
      assert.deepEqual(entries.filter(entry=>entry.name===name),[{name,value}]);
    }
    assert.equal(source.strings.eta_archived_count.split('%1$d').length,2);
  }
});
