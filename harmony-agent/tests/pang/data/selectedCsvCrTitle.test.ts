import test from 'node:test';
import assert from 'node:assert/strict';
import {ConversationRepository} from '../../../entry/src/main/ets/core/conversations';
import {localArtifactCatalog,previewLocalArtifact} from '../../../entry/src/main/ets/core/eta/presentation/localArtifactCatalog';
import {openSelectedCsvArtifact} from '../../../entry/src/main/ets/core/pang/data/selectedCsvArtifact';

class Store{raw='';async read(){return this.raw;}async write(value:string){this.raw=value;}}

test('admitted LF fences with CR-only CSV or TSV rows match Android first-line title without changing stored body',async()=>{
  const storage=new Store();let seq=0;
  const repo=new ConversationRepository(storage,()=>`cr-table-${++seq}`,()=>1000);
  await repo.load();const id=await repo.create('fixed-profile','chat');
  const turn=await repo.begin(id,'Synthetic own table','fixed-model','fixed-profile','chat','fixed-run');
  // Android Artifact.read uses lineSequence().first(); the surrounding fence
  // remains LF-delimited, so this checks existing accepted data, not new fence formats.
  const csv=['Header,Value','"quoted, comma",1','"multi\rline",2','C,3','D,4','E,5','F,6','G,7','H,8'].join('\r')+'\n';
  const tsv=['\tValue\t','a\t1\t','b\t2\t','c\t3\t','d\t4\t','e\t5\t','f\t6\t','g\t7\t','h\t8\t'].join('\r')+'\n';
  await repo.finish(id,turn.turnId,'completed','```csv\n'+csv+'```\n~~~tsv\n'+tsv+'~~~\n');
  const snapshot=repo.snapshot(),catalog=localArtifactCatalog(snapshot);
  assert.equal(catalog.complete,true);assert.equal(catalog.entries.length,2);
  const selected=catalog.entries.map(e=>openSelectedCsvArtifact(repo.get(id)!,e));
  const fullCsv=selected.find(x=>x?.format==='csv')!,fullTsv=selected.find(x=>x?.format==='tsv')!;
  assert.ok(fullCsv&&fullTsv);
  assert.equal(fullCsv.body,csv);assert.equal(fullTsv.body,tsv);
  assert.equal(fullCsv.title,'Header,Value');assert.equal(fullTsv.title,'\tValue\t');
  const sample=previewLocalArtifact(snapshot,fullCsv.reference);
  assert.deepEqual(sample,{kind:'table',rows:[['Header','Value'],['quoted, comma','1'],['multi\rline','2'],['C','3']],hasMore:true});
});
