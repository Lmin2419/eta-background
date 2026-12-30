// TaskEvidenceContent.kt: exercise the product handlers and actual store with
// an in-memory system picker, document opener and database.
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {test} from 'node:test';
import {runInNewContext} from 'node:vm';
import {ScriptTarget,transpileModule} from 'typescript';
import {Evidence,EvidenceDevice,EvidenceDoc,TaskEvidence,emptyEvidence,evidenceItems} from '../../../entry/src/main/ets/core/pang/tasks/taskEvidence';

const source=readFileSync('entry/src/main/ets/ui/pang/tasks/TaskEvidenceContent.ets','utf8');
const start=source.indexOf('  private valid()'),end=source.indexOf('  private label(',start);
assert.ok(start>=0&&end>start);
const script=transpileModule('class Card {'+source.slice(start,end)+'} new Card()',
  {compilerOptions:{target:ScriptTarget.ES2022}}).outputText;
interface Card {
  row:Evidence;loading:boolean;busy:boolean;loadFailed:boolean;opening:boolean;issue:string;
  load():Promise<void>;add():Promise<void>;external(doc:EvidenceDoc):Promise<void>;closeViewer():void;
}
function setup(){
  const owner='owner',turn='run';
  let raw='',unavailable=true;
  const log={selections:0,opens:0,writes:0};
  const chats={selectedId:owner};
  const doc:EvidenceDoc={name:'notes.txt',copy:'12345678-1234-1234-1234-000000000002.bin',bytes:6};
  const device:EvidenceDevice={
    select:async()=>{if(++log.selections===1)throw Error('private');return new Uint8Array([1,2,3]);},
    write:async()=>{},read:async()=>'report',discard:async()=>{},photo:async()=>'local',
    open:async()=>{log.opens++;return 'opened';}
  };
  function create(){
    const evidence=new TaskEvidence({read:async()=>{
      if(unavailable)throw Error('private');
      return raw;
    },write:async next=>{log.writes++;raw=next;}},device,()=> '12345678-1234-1234-1234-000000000001');
    const card:Card=Object.assign(runInNewContext(script,{evidenceItems,Error,$r:(key:string)=>key}),{
      controller:{ports:{chats,evidence}},owner,turn,openRequest:0,revision:0,row:emptyEvidence(),
      busy:false,opening:false,loading:false,loadFailed:false,issue:''
    });
    return card;
  }
  return {create,log,chats,device,doc,restore:(withFile=false)=>{
    unavailable=false;
    if(withFile)raw=JSON.stringify([{...emptyEvidence(owner,turn),documents:[doc]}]);
  }};
}

test('unreadable evidence offers retry without selecting or overwriting, then recovers from a denied picker',async()=>{
 const {create,restore,log}=setup();const card=create();
 const pending=card.load();
 assert.equal(card.loading,true);await card.add();await pending;
 assert.equal(card.loadFailed,true);assert.equal(card.loading,false);
 assert.equal(card.issue,'app.string.task_evidence_unavailable');
 await card.add();
 assert.deepEqual(log,{opens:0,writes:0,selections:0});
 restore();await card.load();
 assert.equal(card.loadFailed,false);assert.equal(card.issue,'');
 await card.add();
 assert.equal(log.writes,0);assert.equal(card.issue,'app.string.task_evidence_unavailable');
 await card.add();assert.equal(card.issue,'');assert.equal(log.writes,1);
 const reopened=create();await reopened.load();
 assert.equal(reopened.row.photoBytes,3);assert.equal(reopened.loadFailed,false);
});

test('failed or empty external document opens are retryable, close and owner changes ignore late results',async()=>{
 const {create,restore,doc,chats,device}=setup();restore(true);
 const card=create();await card.load();
 let calls=0;
 device.open=async()=>{calls++;return 'choose';};await card.external(doc);
 assert.equal(card.issue,'app.string.task_evidence_select_named_original');
 device.open=async()=>{throw Error('private');};await card.external(doc);
 assert.equal(card.issue,'app.string.task_evidence_unavailable_named');
 device.open=async()=>undefined as never;await card.external(doc);
 assert.equal(card.issue,'app.string.task_evidence_unavailable_named');
 device.open=async()=>{calls++;return 'opened';};await card.external(doc);
 assert.equal(card.issue,'');assert.equal(card.opening,false);
 let finish:()=>void=()=>{};
 device.open=()=>{calls++;return new Promise(resolve=>{finish=()=>resolve('unavailable');});};
 const pending=card.external(doc);await new Promise(resolve=>setImmediate(resolve));
 assert.equal(card.opening,true);await card.external(doc);assert.equal(calls,3);
 card.closeViewer();finish();await pending;
 assert.equal(card.issue,'');assert.equal(card.opening,false);
 const stale=card.external(doc);await new Promise(resolve=>setImmediate(resolve));
 chats.selectedId='other';finish();await stale;
 assert.equal(card.issue,'');assert.equal(card.opening,false);
});
