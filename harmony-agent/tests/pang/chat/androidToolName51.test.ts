// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/components/AgentWorkProcess.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import { androidToolName } from '../../../entry/src/main/ets/core/pang/chat/agentToolActivity';

test('each supported browser step uses the Android browser title and icon, without claiming an unknown action',()=>{
  for(const suffix of ['use','open','snapshot','click','input','scroll','read','readable','batch','back']){
    assert.equal(androidToolName('browser_'+suffix),'browser_use',suffix);
  }
  for(const key of ['browser_future','browser','subagent','update_plan','']){
    assert.equal(androidToolName(key),key);
  }
  assert.equal(androidToolName('file_search'),'grep_files');
  assert.equal(androidToolName('web_fetch'),'fetch_url');
  assert.equal(androidToolName('generate_image'),'image_generation');
});
