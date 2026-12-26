import test from 'node:test';
import assert from 'node:assert/strict';
import { PhoneTrial, commandWorked, entryAbility, parseTrialAddress, readTree, safeRow, trialTargets } from '../../entry/src/main/ets/core/trial/phoneTrial';
import { FakeTrialPhone } from '../../entry/src/main/ets/core/trial/fakeTrialPhone';

const PORT = '10.0.0.8:43210';
function trial(phone: FakeTrialPhone) {
  let clock = 0;
  return new PhoneTrial(phone, () => {}, async ms => { clock += ms; phone.wait(ms); }, () => clock);
}
const states = (steps: { id: string; state: string }[]) => steps.map(s => s.id + ':' + s.state).join(' ');

test('only local network addresses are accepted, with either kind of colon', () => {
  assert.deepEqual(parseTrialAddress(' 43210 '), { host: '', port: 43210 });
  assert.deepEqual(parseTrialAddress('10.0.0.8：43210'), { host: '10.0.0.8', port: 43210 });
  for (const bad of ['', '0', '70000', '8.8.8.8:43210', '10.0.0.300:1', '10.0.0.8', 'abc:1', '172.32.0.1:5']) assert.equal(parseTrialAddress(bad), null, bad);
});
test('this phone and its Wi-Fi address are both tried, without repeats', () => {
  assert.deepEqual(trialTargets({ host: '10.0.0.8', port: 5 }).map(t => t.target), ['127.0.0.1:5', '10.0.0.8:5']);
  assert.deepEqual(trialTargets({ host: '127.0.0.1', port: 5 }).map(t => t.name), ['本机地址']);
  assert.deepEqual(trialTargets({ host: '', port: 5 }).map(t => t.target), ['127.0.0.1:5']);
});
test('each address reports its own result and the first working one is kept', async () => {
  const phone = new FakeTrialPhone(); phone.refuse = ['127.0.0.1'];
  const t = trial(phone);
  assert.equal(await t.connect(PORT), true);
  const s = t.snapshot();
  assert.deepEqual(s.links.map(l => l.title + ':' + l.state), ['本机地址:bad', 'Wi-Fi 地址:ok']);
  assert.equal(s.connected, true);
  assert.equal(await t.heartbeat(), true);
});
test('two working addresses leave exactly one connection', async () => {
  const phone = new FakeTrialPhone(); const t = trial(phone);
  await t.connect(PORT);
  assert.deepEqual(phone.linked, ['127.0.0.1:43210']);
});
test('waiting for the permission dialog is shown, then connects', async () => {
  const phone = new FakeTrialPhone(); phone.trustAfterMs = 4000;
  const phases: string[] = []; let clock = 0;
  const t: PhoneTrial = new PhoneTrial(phone, () => { phases.push(t.snapshot().phase); }, async ms => { clock += ms; phone.wait(ms); }, () => clock);
  await t.connect(PORT);
  assert.ok(phases.includes('trust'));
  assert.equal(t.snapshot().links[0].detail, '已连接（你点了允许）');
});
test('denied and never answered are told apart', async () => {
  const denied = new FakeTrialPhone(); denied.deny = true; const a = trial(denied); await a.connect(PORT);
  assert.equal(a.snapshot().links[0].detail, '手机上点了拒绝'); assert.equal(a.snapshot().connected, false);
  const silent = new FakeTrialPhone(); silent.trustAfterMs = Number.MAX_SAFE_INTEGER; const b = trial(silent); await b.connect(PORT);
  assert.match(b.snapshot().links[0].detail, /60 秒/);
});
test('look, screenshot, open, tap, back and return all compare before and after', async () => {
  const phone = new FakeTrialPhone(); const t = trial(phone);
  await t.connect(PORT); await t.operate();
  assert.equal(states(t.snapshot().actions), 'look:ok shot:ok open:ok tap:ok back:ok home:ok');
  assert.equal(phone.front, 'com.example.harmonyagent');
  assert.deepEqual(phone.files, []);
});
test('a tap that changes nothing is a failure even though the command said No Error', async () => {
  const phone = new FakeTrialPhone(); phone.deafTap = true; const t = trial(phone);
  await t.connect(PORT); await t.operate();
  assert.equal(states(t.snapshot().actions), 'look:ok shot:ok open:ok tap:bad home:ok');
  assert.match(t.snapshot().actions[3].detail, /画面没变/);
});
test('without a safe row nothing is tapped', async () => {
  const phone = new FakeTrialPhone(); phone.rows = ['恢复出厂设置', '清除数据']; const t = trial(phone);
  await t.connect(PORT); await t.operate();
  assert.equal(phone.taps, 0);
  assert.equal(states(t.snapshot().actions), 'look:ok shot:ok open:ok tap:bad home:ok');
});
test('the safe row is found after scrolling', async () => {
  const phone = new FakeTrialPhone(); phone.rows = ['甲', '乙', '丙', '丁', '戊', '己', '关于本机']; const t = trial(phone);
  await t.connect(PORT); await t.operate();
  assert.match(states(t.snapshot().actions), /tap:ok back:ok home:ok/);
});
test('a dropped link stops the run and is not reported as connected', async () => {
  const phone = new FakeTrialPhone(); phone.dropAt = 'uiInput click'; const t = trial(phone);
  await t.connect(PORT); await t.operate();
  assert.match(states(t.snapshot().actions), /open:ok stop:bad$/);
  assert.equal(t.snapshot().connected, false); assert.equal(t.snapshot().phase, 'idle');
});
test('the status bar clock does not count as a page change', () => {
  const page = (clock: string) => JSON.stringify({ attributes: { bounds: '[0,0][100,200]' }, children: [
    { attributes: { bundleName: 'com.ohos.sceneboard', text: clock, bounds: '[0,0][100,20]' } },
    { attributes: { bundleName: 'com.demo.app', text: 'a', bounds: '[0,20][100,200]' } }] });
  const a = readTree(page('10:01'))!, b = readTree('No Error\n' + page('10:02'))!;
  assert.equal(a.mark, b.mark); assert.equal(a.front, 'com.demo.app'); assert.equal(a.nodes, 2);
  assert.equal(readTree('dump failed'), null);
});
test('a row outside the screen is not tapped', () => {
  const tree = readTree(JSON.stringify({ attributes: { bounds: '[0,0][100,200]' }, children: [
    { attributes: { bundleName: 'com.ohos.settings', text: '电池', bounds: '[0,190][100,240]' } }] }))!;
  assert.equal(safeRow(tree, 'com.ohos.settings'), null);
});
test('command and ability parsing follow what the tools print', () => {
  assert.equal(commandWorked({ code: 0, text: 'No Error' }), true);
  assert.equal(commandWorked({ code: 0, text: 'error: failed to start ability.' }), false);
  assert.equal(commandWorked({ code: 1, text: '' }), false);
  assert.equal(entryAbility('com.x:\n{"entryModuleName":"phone","hapModuleInfos":[{"moduleName":"a","mainAbility":"A"},{"moduleName":"phone","mainAbility":"Main"}]}'), 'Main');
  assert.equal(entryAbility('error'), ''); assert.equal(entryAbility('{"hapModuleInfos":[{"mainAbility":"x; rm"}]}'), '');
});
test('the report has no address and no screen text', async () => {
  const phone = new FakeTrialPhone(); phone.rows = ['私人备注', '电池']; phone.refuse = ['127.0.0.1']; const t = trial(phone);
  await t.connect(PORT); await t.operate();
  const report = t.report().join('\n');
  assert.doesNotMatch(report, /\d+\.\d+\.\d+\.\d+|私人备注|43210/);
  assert.match(report, /点「电池」：成/);
});
