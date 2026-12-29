// Scheduler contract. Real SDK rendering stays in scripts/ui-preview/uitest.py.
import test from 'node:test';
import assert from 'node:assert/strict';
import {copyFileSync,mkdtempSync,readFileSync,rmSync,writeFileSync,existsSync} from 'node:fs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {spawnSync} from 'node:child_process';

function schedule(names:string[],shard:string){
  const root=mkdtempSync(join(tmpdir(),'pang-runner-'));
  try{
    copyFileSync('scripts/ui-preview/run-scenes.sh',join(root,'run-scenes.sh'));
    writeFileSync(join(root,'uitest.py'),String.raw`
import json,sys,time
from pathlib import Path
_,out,scenario,report=sys.argv
name=json.loads(Path(scenario).read_text())["name"]
dest=Path(report)/name
dest.mkdir()
if name=='missing': sys.exit(0)
if name=='native' and not (Path(report)/(name+'-attempt1')).exists():
    (dest/'previewer.log').write_text('Error: signal :')
    sys.exit(1)
if name=='slow': time.sleep(.15)
ok=name!='broken'
(dest/'result.json').write_text(json.dumps(dict(ok=ok,steps=[dict(step=2,action="tap",ok=ok,error=None if ok else "control missing")])))
if name=='badexit': sys.exit(2)
`);
    const inputs=names.map(name=>{
      const file=join(root,name+'.json');
      writeFileSync(file,JSON.stringify({name}));return file;
    });
    const result=spawnSync('bash',[join(root,'run-scenes.sh'),root,root,...inputs],
      {env:{...process.env,UI_SHARD:shard},encoding:'utf8'});
    const rows=readFileSync(join(root,'summary.md'),'utf8').trim().split('\n').slice(4);
    assert.deepEqual(rows.map(line=>line.split('|')[1].trim()),names,result.stderr);
    return {status:result.status,rows,nativeLog:existsSync(join(root,'native-attempt1','previewer.log'))};
  }finally{rmSync(root,{recursive:true,force:true});}
}
test('CI and local previews retain every result in input order including a native retry',()=>{
  for(const shard of ['1','']){
    const result=schedule(['slow','fast','native','last'],shard);
    assert.equal(result.status,0);
    assert.ok(result.nativeLog);
    assert.ok(result.rows.every(row=>row.includes('| pass')));
  }
});
test('either lane failing fails the batch, preserves later cases and requires both exit and report success',()=>{
  for(const names of [['slow','broken','last'],['broken','fast','last'],['missing','badexit','last']]){
    const result=schedule(names,'2');
    assert.equal(result.status,1);
    assert.match(result.rows.at(-1)!,/\| last \| pass/);
    assert.equal(result.rows.filter(row=>row.includes('**FAIL**')).length,names.includes('missing')?2:1);
    if(names.includes('broken'))assert.match(result.rows.join('\n'),/step 02 tap: control missing/);
  }
});
