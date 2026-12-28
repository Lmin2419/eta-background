import test from 'node:test';
import assert from 'node:assert/strict';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';
import {previewMcpCatalog} from '../../../entry/src/main/ets/core/pang/tools/savedMcpPreview';

async function settings(){
  const c=previewController(false,undefined,{mcpTransport:previewMcpCatalog});
  await c.initialize();
  c.navigate('settings');
  c.openSettingsCategory('Tools');
  assert.ok(c.openLinePage('McpServers'));
  const ui=c.mcp!;
  await ui.open();
  ui.show('add');
  return {c,ui};
}

test('MCP add: none omits even a previously typed bearer, saves discovery and reopens after leaving settings',async()=>{
  const {c,ui}=await settings();
  ui.draft('name','weather');
  ui.draft('token','fixture-only');
  await ui.add('none');
  assert.equal(ui.snapshot().notice,'invalid_url');
  assert.equal(ui.snapshot().draft.name,'weather');
  assert.equal(ui.snapshot().draft.token,'fixture-only');
  ui.draft('url','https://weather.invalid/');
  // The synthetic catalog rejects any Authorization header.
  await ui.add('none');
  const state=ui.snapshot();
  assert.equal(state.notice,'added');
  assert.equal(state.modal,'');
  assert.deepEqual(state.draft,{name:'',url:'',token:''});
  assert.equal(state.servers.length,1);
  const saved=state.servers[0];
  assert.equal(saved.authorizationType,'none');
  assert.equal(await c.ports.mcp!.token(saved.id),'');
  assert.deepEqual(saved.tools.map(t=>t.name),['weather_today','weather_week']);
  assert.deepEqual(saved.enabledToolNames,[]);
  assert.ok(c.back());
  assert.ok(c.openLinePage('McpServers'));
  await ui.open();
  assert.deepEqual(ui.snapshot().servers,[saved]);
  assert.ok(c.openLinePage('McpServerDetail',saved.id));
  await ui.open(saved.id);
  assert.deepEqual(ui.selected(),saved);
});

test('MCP add: chosen bearer is sent only for bearer, a failed discovery stays editable, back clears everything',async()=>{
  const {c,ui}=await settings();
  ui.draft('name','weather');
  ui.draft('url','https://weather.invalid/');
  ui.draft('token','fixture-only');
  await ui.add('bearer');
  assert.equal(ui.snapshot().notice,'connection_failed');
  assert.equal(ui.snapshot().modal,'add');
  assert.equal(ui.snapshot().draft.name,'weather');
  assert.deepEqual(await c.ports.mcp!.list(),[]);
  assert.ok(c.back());
  assert.equal(ui.snapshot().modal,'');
  assert.deepEqual(ui.snapshot().draft,{name:'',url:'',token:''});
  assert.equal(ui.snapshot().notice,'');
  ui.show('add');
  assert.deepEqual(ui.snapshot().draft,{name:'',url:'',token:''});
  ui.dismiss();
  assert.deepEqual(await c.ports.mcp!.list(),[]);
});

test('MCP setup commits the complete native field values together and ignores a late submit after dismissal',async()=>{
  const {ui}=await settings();
  const value={name:'weather',url:'https://weather.invalid/',token:''};
  ui.stageAdd(value);
  value.name='edited later';
  assert.equal(ui.snapshot().draft.name,'weather');
  const pending=ui.add('none');
  assert.equal(ui.snapshot().working,true);
  ui.stageAdd(value);
  assert.equal(ui.snapshot().draft.name,'weather');
  await pending;
  assert.equal(ui.snapshot().servers[0].name,'weather');
  ui.stageAdd(value);
  assert.deepEqual(ui.snapshot().draft,{name:'',url:'',token:''});
});
