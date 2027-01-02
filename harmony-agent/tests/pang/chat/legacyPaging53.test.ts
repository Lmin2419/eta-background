// Independent installation-only test of migration from the 0.9 conversations table.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {test} from 'node:test';
import {runInNewContext} from 'node:vm';
import {ModuleKind, ScriptTarget, transpileModule} from 'typescript';
import {parseConversationDocument} from '../../../entry/src/main/ets/core/conversations';

test('the isolated upgrade stores 132 turns in a single old row and never rewrites a restarted database',async()=>{
  const js=transpileModule(readFileSync('scripts/pang-ci/native/overlay/NativeBridge.ets','utf8'),
    {compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
  const exports={} as {NativeBridge:{launched:(context:object,want:object)=>void;oldChats:(db:object)=>Promise<void>;
    probe:()=>Promise<void>}};
  runInNewContext(js,{exports,require:()=>({})});
  const bridge=exports.NativeBridge;
  bridge.probe=async()=>{};
  const rows=new Map<string,string>();
  let queried=0;
  const db={
    async querySql(sql:string){
      queried++;assert.equal(sql,"SELECT id FROM documents WHERE id='conversation_meta'");
      return {goToFirstRow:()=>rows.has('conversation_meta'),close(){}};
    },
    async executeSql(sql:string,[id,value]:string[]){
      assert.equal(sql,'INSERT INTO '+(id==='conversation_meta'?'documents':'conversations')+'(id,payload) VALUES(?,?)');
      assert.equal(rows.has(id),false);
      rows.set(id,value);
    }
  };
  async function start(seed:string,page='pages/Index',old=false){
    bridge.launched({filesDir:'test'},{parameters:{pangPage:page,pangSeed:seed,pangOld:old?'yes':''}});
    await bridge.oldChats(db);
  }
  await start('longHistory53','pages/FoundationPreview');
  assert.equal(queried,0);
  await start('longHistory53');
  assert.deepEqual([...rows.keys()],['history53','conversation_meta']);
  const restored=parseConversationDocument(JSON.stringify({...JSON.parse(rows.get('conversation_meta')!),
    conversations:[JSON.parse(rows.get('history53')!)]}));
  assert.equal(restored.selectedId,'history53');
  const chat=restored.conversations[0];
  assert.equal(chat.title,'旧版长对话');
  assert.equal(chat.turns.length,132);
  for(const [i,turn] of chat.turns.entries()){
    const n=String(i+1).padStart(3,'0');
    assert.equal(turn.id,'older53-'+n);
    assert.equal(turn.request,'旧版提问'+n);
    assert.equal(turn.reply,'旧版回答'+n);
    assert.equal(turn.status,'completed');
  }
  await start('no');
  assert.equal(queried,1);
  await start('longHistory53');
  assert.equal(queried,2);
  rows.clear();
  await start('', 'pages/Index',true);
  assert.deepEqual([...rows.keys()],['old-1','old-2','old-5','old-4','old-3','conversation_meta']);
  assert.equal(JSON.parse(rows.get('conversation_meta')!).selectedId,'old-1');
});
