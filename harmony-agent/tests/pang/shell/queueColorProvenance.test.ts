import assert from 'node:assert/strict';
import test from 'node:test';
import { readFileSync,readdirSync } from 'node:fs';
test('queue count control fill retains exact pinned Android light and dark roles',()=>{
  const reference=JSON.parse(readFileSync(new URL('./queueColorProvenance.reference',import.meta.url),'utf8'));
  assert.equal(reference.androidCommit,'263f2bc56ece32beb98600f8da55a3b8d1eba6a1');
  assert.equal(reference.source,'app/src/main/kotlin/io/github/mangi/eta/ui/theme/EtaColors.kt');
  assert.equal(reference.blobSha256,'700065c37750ede9ed06622841a613379522c697ffd3951a4c9cda499848fc66');
  assert.equal(reference.role,'controlFill');
  assert.equal(reference.base,'#0F1A1A19');assert.equal(reference.dark,'#17F2F1EE');
  for(const theme of ['base','dark']){
    const dir=new URL('../../../entry/src/main/resources/'+theme+'/element/',import.meta.url);
    const colors=readdirSync(dir).filter(n=>n.endsWith('.json')).flatMap(n=>JSON.parse(readFileSync(new URL(n,dir),'utf8')).color??[]);
    assert.deepEqual(colors.filter(c=>c.name==='pang_control_fill'),[{name:'pang_control_fill',value:reference[theme]}]);
  }
});
