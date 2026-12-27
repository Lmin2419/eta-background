import test from 'node:test';
import assert from 'node:assert/strict';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';
import {linePageForSettingRow} from '../../../entry/src/main/ets/core/pang/base/linePages';

test('settings opens MCP, modal is dismissed before leaving, unknown detail is rejected',async()=>{
  const c=previewController();await c.initialize();
  c.navigate('settings');c.openSettingsCategory('Tools');
  assert.equal(linePageForSettingRow('route_mcp_servers'),'McpServers');
  assert.ok(c.openLinePage('McpServers'));
  await c.mcp!.open();
  c.mcp!.show('add');assert.equal(c.snapshot().mcp.modal,'add');
  c.back();assert.equal(c.snapshot().mcp.modal,'');assert.equal(c.snapshot().linePages.at(-1)?.name,'McpServers');
  assert.equal(c.openLinePage('McpServerDetail','missing'),false);
  c.back();assert.equal(c.snapshot().linePages.length,0);
  assert.deepEqual(c.snapshot().localPanel,{kind:'settingsCategory',category:'Tools'});
});
