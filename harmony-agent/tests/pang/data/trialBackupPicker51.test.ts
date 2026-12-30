// The temporary document provider is part of the installed test harness only.
// Execute its actual .ets against a disposable directory, with no accounts.
import {test, type TestContext} from 'node:test';
import assert from 'node:assert/strict';
import * as fs from 'node:fs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {compileFunction} from 'node:vm';
import {ScriptTarget, ModuleKind, transpileModule} from 'typescript';
import {backupFileName, backupFileSuffixes} from '../../../entry/src/main/ets/core/pang/data/backupFile';

interface DocumentProvider {
  save(options:{newFileNames?:string[]}):string[];
  select(options:{maxSelectNumber?:number,fileSuffixFilters?:string[]}):string[];
  resolve(uri:string):string;
}
const source = new URL('../../../scripts/pang-ci/native/overlay/TrialBackupPicker.ets',import.meta.url);
const compiled = compileFunction(transpileModule(fs.readFileSync(source,'utf8'),{
  compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}
}).outputText,['exports','require']);
function provider(t:TestContext,encrypted:boolean){
  const root=fs.mkdtempSync(join(tmpdir(),'trial-backup-'));
  t.after(()=>fs.rmSync(root,{recursive:true,force:true}));
  const kit={
    OpenMode:{READ_WRITE:fs.constants.O_RDWR,CREATE:fs.constants.O_CREAT,NOFOLLOW:fs.constants.O_NOFOLLOW},
    accessSync:fs.existsSync,statSync:fs.statSync,closeSync:fs.closeSync,
    openSync:(path:string,mode:number)=>{
      assert.equal(mode,fs.constants.O_RDWR|fs.constants.O_CREAT|fs.constants.O_NOFOLLOW);
      return fs.openSync(path,mode);
    }
  };
  const out={} as {TrialBackupPicker:new(dir:string,encrypted:boolean,fresh:boolean)=>DocumentProvider};
  compiled(out,(id:string)=>{assert.equal(id,'@kit.CoreFileKit');return {fileIo:kit};});
  return {root,launch:(fresh:boolean)=>new out.TrialBackupPicker(root,encrypted,fresh)};
}

for (const encrypted of [false,true]) {
  const suffix=encrypted?'enc':'json';
  test('trial '+suffix+' picker enforces the shipping options, yields one empty file and never overwrites it',t=>{
    const {root,launch}=provider(t,encrypted);
    const picker=launch(true),at=new Date(2026,1,3,4,5);
    const options={newFileNames:[backupFileName(at,encrypted)]};
    const select={fileSuffixFilters:backupFileSuffixes(),maxSelectNumber:1};
    const name='pang-trial-backup.eta-backup.'+suffix;
    const path=join(root,name),uri='file://docs/'+name;
    for(const names of [undefined,[],['bad.'+suffix],[backupFileName(at,!encrypted)],[...options.newFileNames,'extra']]){
      assert.throws(()=>picker.save({newFileNames:names}));
    }
    assert.throws(()=>picker.select(select));
    assert.throws(()=>picker.resolve(uri));
    assert.throws(()=>launch(false).save(options));
    assert.throws(()=>launch(false).select(select));
    assert.deepEqual(fs.readdirSync(root),[]);
    assert.deepEqual(picker.save(options),[uri]);
    assert.equal(picker.resolve(uri),path);
    assert.equal(fs.statSync(path).size,0);
    assert.throws(()=>picker.select(select));
    assert.throws(()=>picker.save(options));
    // A synthetic marker only exercises the provider. The installed scene
    // instead requires the app's own export, preview, cancellation and restore.
    fs.writeFileSync(path,'local fixture');
    for(const current of [picker,launch(false)]){
      assert.deepEqual(current.select(select),[uri]);
      assert.throws(()=>current.select({...select,maxSelectNumber:2}));
      assert.throws(()=>current.select({...select,fileSuffixFilters:['.json']}));
      assert.throws(()=>current.select({maxSelectNumber:1}));
      assert.throws(()=>current.resolve(uri+'/other'));
      assert.throws(()=>current.resolve(path));
      assert.throws(()=>current.save(options));
      assert.equal(fs.readFileSync(current.resolve(uri),'utf8'),'local fixture');
    }
    assert.throws(()=>launch(true).save(options));
    assert.equal(fs.readFileSync(path,'utf8'),'local fixture');
    assert.deepEqual(fs.readdirSync(root),[name]);
  });
}
