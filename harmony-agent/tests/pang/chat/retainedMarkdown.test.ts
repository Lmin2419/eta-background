import test from 'node:test';
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { previewController, previewReplyChunks } from '../../../entry/src/main/ets/core/foundation/previewFixture';

const partial='```text\nstored source 48\n```';
const thought='Recorded thought 48.';
for(const prompt of ['stop-48','lost-48']){
  test('A4/A5 retained thought and Markdown survive '+prompt+' and history reopen',async()=>{
    const c=previewController();await c.initialize();
    const id=c.snapshot().chat.id;
    let cancelled=false;
    const off=c.subscribe(()=>{
      const row=c.snapshot().chat.rows[0];
      if(prompt==='stop-48'&&!cancelled&&row?.active&&row.reply===partial){
        cancelled=true;
        c.stop();
      }
    });
    try{
      c.draft(prompt);await c.send();await c.runtime.idle();
      const saved=c.snapshot().chat.rows[0];
      assert.equal(cancelled,prompt==='stop-48');
      assert.equal(saved.resultStatus,prompt==='stop-48'?'stopped':'failed');
      assert.match(saved.notice,prompt==='stop-48'?/已停止生成，收到的内容已保留/:/服务返回的数据不完整/);
      assert.equal(saved.reply,partial);assert.equal(saved.reasoning,thought);
      c.draft('draft48');await c.flush();await c.newConversation();
      await c.selectConversation(id);
      const restored=c.snapshot().chat;
      assert.equal(restored.input,'draft48');
      assert.equal(restored.active,false);
      assert.equal(restored.rows.length,1);
      assert.equal(restored.rows[0].resultStatus,saved.resultStatus);
      assert.equal(restored.rows[0].notice,saved.notice);
      assert.equal(restored.rows[0].reply,partial);
      assert.equal(restored.rows[0].reasoning,thought);
      assert.deepEqual(restored.messages.map(m=>m.kind),['user','thinking','assistant','notice']);
    }finally{off();await c.flush();}
  });
}
test('A4/A5 only exact fixture requests receive pending or incomplete text',()=>{
  const root=fileURLToPath(new URL('../../../scripts/pang-ci/native/',import.meta.url));
  const native=JSON.parse(execFileSync('python3',['-B','-c',
    'import model_server as m,json;print(json.dumps([m.chunks(k) for k in ("stop-48","lost-48","other")]))'],
    {cwd:root,encoding:'utf8'})) as string[][];
  assert.deepEqual(native[0],[partial,'\n\nUnexpected late answer.']);
  assert.deepEqual(native[1],[partial]);
  for(const [i,command] of ['stop-48','lost-48'].entries()){
    const result=(input:string)=>previewReplyChunks(JSON.stringify({messages:[{role:'user',content:input}]}));
    assert.deepEqual(result(command),native[i]);
    assert.deepEqual(result(command+'-more'),native[2]);
  }
});

test('A4/A5 local native model drops the completion marker only for the incomplete input',()=>{
  const root=fileURLToPath(new URL('../../../scripts/pang-ci/native/',import.meta.url));
  const rows=JSON.parse(execFileSync('python3',['-B','-c',`
import http.client,json,threading,model_server as m
class Local(m.Handler):
    def log_message(self,*args): pass
with m.ThreadingHTTPServer(('127.0.0.1',0),Local) as server:
    worker=threading.Thread(target=server.serve_forever,daemon=True)
    worker.start()
    def fetch(text):
        c=http.client.HTTPConnection(*server.server_address,timeout=15)
        try:
            body={'stream':True,'messages':[{'role':'user','content':text}]}
            c.request('POST','/v1/chat/completions',json.dumps(body))
            r=c.getresponse()
            assert r.status==200
            parts=[]
            while True:
                line=r.readline()
                if not line: break
                if line.strip():
                    parts.append(line.decode().strip())
                if text=='stop-48' and len(parts)==2: break
            return parts
        finally:
            c.close()
    try:
        print(json.dumps([fetch('stop-48'),fetch('lost-48'),fetch('work-48')]))
    finally:
        server.shutdown()
        worker.join()
`],{cwd:root,encoding:'utf8'})) as string[][];
  assert.deepEqual(rows[0],rows[1]);
  assert.equal(rows[0].length,2);
  const choices=rows[1].map(s=>JSON.parse(s.slice('data: '.length)).choices[0]);
  assert.deepEqual(choices,[{delta:{reasoning_content:thought},finish_reason:null},
                             {delta:{content:partial},finish_reason:null}]);
  assert.equal(rows[2].at(-1),'data: [DONE]');
});
